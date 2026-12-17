import assert from 'node:assert/strict';
import { createHmac, randomUUID } from 'node:crypto';
import { lookup } from 'node:dns/promises';
import { EventEmitter } from 'node:events';
import { readFile, stat } from 'node:fs/promises';
import { createReadStream } from 'node:fs';
import { createServer, request } from 'node:http';
import { networkInterfaces } from 'node:os';
import { dirname, extname, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
import { inflateRawSync } from 'node:zlib';
import { chromium } from 'playwright';
import {
  archivieren,
  backend,
  exportAbarbeiten,
  inhalt,
  statusSetzen,
} from '../e2e/hilfen/echtes-backend.mjs';
import { downloadWarten } from '../e2e/hilfen/download-warten.mjs';

const frontend = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const repo = resolve(frontend, '..');
const realm = JSON.parse(await readFile(resolve(repo, 'deploy/keycloak/realm-test.json'), 'utf8'));
const client = realm.clients.find((eintrag) => eintrag.clientId === 'archiv-pwa');
const pwa = new URL(
  client.redirectUris.find((uri) => uri.startsWith('http:') && uri.endsWith('/*')).slice(0, -1),
);
const umgebung = await readFile(resolve(frontend, 'src/umgebung/umgebung.development.ts'), 'utf8');
const aussteller = /aussteller:\s*'([^']+)'/.exec(umgebung)?.[1];
const dienste = backend();
assert.equal(
  dienste.keycloak,
  aussteller,
  'Der lokale Test-Realm muss der Entwicklungsumgebung entsprechen',
);
for (const adresse of [pwa.href, dienste.api, dienste.modell]) {
  assert.equal(
    new URL(adresse).hostname,
    new URL(aussteller).hostname,
    'Nur der lokale Teststack ist zulässig',
  );
}
const interneAdressen = Object.values(networkInterfaces())
  .flat()
  .filter((eintrag) => eintrag?.internal)
  .map((eintrag) => eintrag.address);
const aufgeloest = await lookup(pwa.hostname, { all: true });
assert.ok(
  aufgeloest.length > 0 && aufgeloest.every((eintrag) => interneAdressen.includes(eintrag.address)),
  'Der Teststack muss auf dem eigenen Rechner laufen',
);
const wurzel = resolve(frontend, 'dist/frontend/browser');
assert.ok(
  (await readFile(resolve(wurzel, 'ngsw.json'), 'utf8')).length > 0,
  'PWA-Prod-Build fehlt',
);
const html = await readFile(resolve(wurzel, 'index.html'), 'utf8');
const hauptdatei = /src="([^"]*main-[^"]+\.js)"/.exec(html)?.[1];
assert.ok(hauptdatei && !hauptdatei.includes('/'), 'PWA-Hauptdatei fehlt');
assert.ok(
  (await readFile(resolve(wurzel, hauptdatei), 'utf8')).includes(aussteller),
  'Der PWA-Build verwendet nicht den lokalen Test-Realm',
);
const mime = {
  '.html': 'text/html',
  '.js': 'text/javascript',
  '.css': 'text/css',
  '.json': 'application/json',
  '.webmanifest': 'application/manifest+json',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.woff2': 'font/woff2',
  '.ico': 'image/x-icon',
};

const server = createServer(async (eingang, ausgang) => {
  const pfad = new URL(eingang.url, pwa).pathname;
  if (pfad.startsWith('/api/') || pfad.startsWith('/public/')) {
    const header = { ...eingang.headers };
    delete header.host;
    const weiter = request(
      new URL(eingang.url, dienste.api),
      { method: eingang.method, headers: header },
      (antwort) => {
        ausgang.writeHead(antwort.statusCode, antwort.headers);
        antwort.pipe(ausgang);
      },
    );
    weiter.on('error', (fehler) => {
      console.error('Test-Backend nicht erreichbar:', fehler.message);
      if (!ausgang.headersSent) ausgang.writeHead(502);
      ausgang.end();
    });
    eingang.pipe(weiter);
    return;
  }
  let datei;
  try {
    datei = resolve(wurzel, `.${decodeURIComponent(pfad)}`);
  } catch {
    ausgang.writeHead(400).end();
    return;
  }
  if (datei !== wurzel && !datei.startsWith(`${wurzel}${sep}`)) {
    ausgang.writeHead(400).end();
    return;
  }
  try {
    if (!(await stat(datei)).isFile()) {
      ausgang.setHeader('content-type', 'text/html');
      createReadStream(resolve(wurzel, 'index.html')).pipe(ausgang);
      return;
    }
    ausgang.setHeader('content-type', mime[extname(datei)] ?? 'application/octet-stream');
    createReadStream(datei).pipe(ausgang);
  } catch (fehler) {
    if (fehler.code !== 'ENOENT' && fehler.code !== 'EISDIR') {
      console.error('PWA-Datei nicht lesbar:', fehler.message);
      ausgang.writeHead(500).end();
      return;
    }
    ausgang.setHeader('content-type', 'text/html');
    createReadStream(resolve(wurzel, 'index.html')).pipe(ausgang);
  }
});
await new Promise((fertig, fehler) =>
  server.once('error', fehler).listen(Number(pwa.port), pwa.hostname, fertig),
);

let browser;
let kontext;
let seite;
try {
  browser = await chromium.launch();
  kontext = await browser.newContext({
    locale: 'de-CH',
    serviceWorkers: 'allow',
    acceptDownloads: true,
  });
  seite = await kontext.newPage();
} catch (fehler) {
  await browser?.close();
  await new Promise((fertig) => server.close(fertig));
  throw fehler;
}
const downloads = new EventEmitter();
kontext.on('page', (tab) => tab.on('download', (datei) => downloads.emit('download', datei)));
seite.on('download', (datei) => downloads.emit('download', datei));
seite.setDefaultTimeout(30_000);
let aktiveAnmeldung;
seite.on('request', async (anfrage) => {
  if (new URL(anfrage.url()).pathname.startsWith('/api/')) {
    const kopf = (await anfrage.allHeaders()).authorization;
    if (kopf?.startsWith('Bearer ')) aktiveAnmeldung = kopf;
  }
});
const merker = randomUUID().slice(0, 8);
const otpSchritte = new Map();

async function anmelden(name) {
  const benutzer = realm.users.find((eintrag) => eintrag.username === name);
  const passwort = benutzer.credentials.find((eintrag) => eintrag.type === 'password').value;
  const otp = benutzer.credentials.find((eintrag) => eintrag.type === 'otp');
  const schluessel = JSON.parse(otp.secretData).value;
  const { period, digits, algorithm } = JSON.parse(otp.credentialData);
  aktiveAnmeldung = undefined;
  await seite.goto(new URL('/eingangskorb', pwa).href);
  await seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
  await seite.locator('#username').fill(name);
  await seite.locator('#password').fill(passwort);
  await seite.locator('#kc-login').click();
  const schritt = Math.floor(Date.now() / (period * 1000));
  if ((otpSchritte.get(name) ?? schritt) >= schritt) {
    await new Promise((fertig) =>
      setTimeout(fertig, (schritt + 1) * period * 1000 - Date.now() + 250),
    );
  }
  const aktuell = Math.floor(Date.now() / (period * 1000));
  otpSchritte.set(name, aktuell);
  const zaehler = Buffer.alloc(8);
  zaehler.writeBigUInt64BE(BigInt(aktuell));
  const hash = createHmac(algorithm.replace(/^Hmac/i, '').toLowerCase(), schluessel)
    .update(zaehler)
    .digest();
  const code = String((hash.readUInt32BE(hash.at(-1) & 15) & 0x7fffffff) % 10 ** digits).padStart(
    digits,
    '0',
  );
  await seite.locator('#otp').fill(code);
  await seite.locator('#kc-login').click();
  await seite
    .locator('header.kopf')
    .getByRole('link', { name: /^Mein Konto/ })
    .waitFor();
  for (let versuch = 0; versuch < 50 && !aktiveAnmeldung; versuch++) {
    await seite.waitForTimeout(100);
  }
  assert.ok(aktiveAnmeldung, 'Die aktive Browser-Anmeldung lieferte kein Token');
}

async function abmelden() {
  await seite
    .locator('header.kopf')
    .getByRole('link', { name: /^Mein Konto/ })
    .click();
  await seite.getByRole('button', { name: 'Abmelden', exact: true }).click();
  await seite.getByRole('button', { name: 'Anmelden', exact: true }).waitFor();
}

async function menue(name) {
  await seite
    .getByRole('navigation', { name: 'Hauptnavigation' })
    .getByRole('link', { name: new RegExp(`^${name}(?:\\s|,|$)`) })
    .click();
}

async function erfassen(mandant, art, kurz) {
  await menue('Erfassen');
  const name = `probe-${kurz}-${merker}.pdf`;
  await seite
    .locator('input[type=file]')
    .setInputFiles({ name, mimeType: 'application/pdf', buffer: inhalt(name) });
  const upload = seite.waitForResponse(
    (antwort) =>
      antwort.request().method() === 'POST' &&
      new URL(antwort.url()).pathname === '/api/v1/dokumente',
  );
  await seite.getByRole('button', { name: 'Hochladen', exact: true }).click();
  const antwort = await upload;
  assert.equal(antwort.status(), 202);
  const token = (await antwort.request().allHeaders()).authorization;
  const [{ id }] = await antwort.json();
  assert.ok(id && token);
  const titel = `Trennungsprobe ${kurz} ${merker}`;
  await statusSetzen(mandant, id, 'EINGANGSKORB', titel, { art, pdfa: true, vorschlag: true });
  await menue('Eingangskorb');
  const karte = seite.locator(`[data-test=eintrag][aria-labelledby="titel-${id}"]`);
  const bestaetigung = seite.waitForResponse(
    (antwort) =>
      antwort.request().method() === 'POST' &&
      new URL(antwort.url()).pathname === `/api/v1/dokumente/${id}/bestaetigen`,
  );
  await karte.getByRole('button', { name: 'Bestätigen', exact: true }).click();
  assert.equal((await bestaetigung).status(), 202);
  await archivieren(mandant, id);
  return { id, titel, name, token };
}

async function eigeneDatei(dokument) {
  await menue('Suche');
  const feld = seite.getByRole('searchbox', { name: 'Suchbegriff' });
  await feld.fill(dokument.titel);
  await feld.press('Enter');
  await seite.locator(`[data-test=treffer] a.titel[href="/dokument/${dokument.id}"]`).click();
  const knopf = seite.getByRole('button', { name: 'PDF/A herunterladen', exact: true });
  const datei = await downloadWarten(
    downloads,
    () => knopf.click(),
    (download) => download.suggestedFilename().startsWith(`${dokument.id}-`),
    AbortSignal.timeout(30_000),
  );
  const teile = [];
  for await (const teil of await datei.createReadStream()) teile.push(teil);
  assert.ok(Buffer.concat(teile).subarray(0, 4).equals(Buffer.from('%PDF')));
}

async function exportieren(dokument) {
  await menue('Jahresexport');
  await seite.locator('[data-test=jahr]').fill('2026');
  const anfrage = seite.waitForResponse(
    (antwort) =>
      antwort.request().method() === 'POST' &&
      new URL(antwort.url()).pathname === '/api/v1/exporte',
  );
  await seite.getByRole('button', { name: 'Export starten', exact: true }).click();
  const antwort = await anfrage;
  assert.equal(antwort.status(), 202);
  const { id } = await antwort.json();
  await exportAbarbeiten(id);
  const detail = await seite.evaluate(
    async ({ id, token }) => {
      const antwort = await fetch(`/api/v1/exporte/${id}`, { headers: { authorization: token } });
      return { status: antwort.status, body: await antwort.json() };
    },
    { id, token: dokument.token },
  );
  assert.equal(detail.status, 200);
  assert.equal(detail.body.status, 'FERTIG');
  assert.equal(new URL(detail.body.url).hostname, pwa.hostname, 'Exportziel muss lokal sein');
  const zip = await fetch(detail.body.url);
  assert.equal(zip.status, 200);
  const daten = Buffer.from(await zip.arrayBuffer());
  assert.equal(daten.readUInt32LE(0), 0x04034b50);
  const dateien = zipInhalt(daten);
  assert.ok(dateien.some((datei) => datei.name.includes(dokument.id)));
  return { id, dateien };
}

function zipInhalt(zip) {
  const ende = zip.lastIndexOf(Buffer.from([0x50, 0x4b, 0x05, 0x06]));
  assert.ok(ende >= 0, 'ZIP-Endverzeichnis fehlt');
  const anzahl = zip.readUInt16LE(ende + 10);
  let position = zip.readUInt32LE(ende + 16);
  const dateien = [];
  for (let i = 0; i < anzahl; i++) {
    assert.equal(zip.readUInt32LE(position), 0x02014b50);
    const methode = zip.readUInt16LE(position + 10);
    const groesse = zip.readUInt32LE(position + 20);
    const namenlaenge = zip.readUInt16LE(position + 28);
    const extralaenge = zip.readUInt16LE(position + 30);
    const kommentarlaenge = zip.readUInt16LE(position + 32);
    const name = zip.subarray(position + 46, position + 46 + namenlaenge).toString('utf8');
    const lokal = zip.readUInt32LE(position + 42);
    assert.equal(zip.readUInt32LE(lokal), 0x04034b50);
    const beginn = lokal + 30 + zip.readUInt16LE(lokal + 26) + zip.readUInt16LE(lokal + 28);
    const gepackt = zip.subarray(beginn, beginn + groesse);
    assert.ok(methode === 0 || methode === 8, 'ZIP-Kompression nicht unterstützt');
    dateien.push({ name, inhalt: methode === 8 ? inflateRawSync(gepackt) : gepackt });
    position += 46 + namenlaenge + extralaenge + kommentarlaenge;
  }
  return dateien;
}

async function trennung(eigen, fremd, eigenerExport, fremderExport) {
  const ergebnis = await seite.evaluate(
    async ({ token, eigenId, fremdId, suchwort, exportId }) => {
      const lesen = async (pfad) => {
        const antwort = await fetch(pfad, { headers: { authorization: token } });
        return { status: antwort.status, text: await antwort.text() };
      };
      return {
        liste: await lesen('/api/v1/dokumente'),
        suche: await lesen(`/api/v1/dokumente?q=${encodeURIComponent(suchwort)}`),
        eigen: await lesen(`/api/v1/dokumente/${eigenId}`),
        fremd: await lesen(`/api/v1/dokumente/${fremdId}`),
        datei: await lesen(`/api/v1/dokumente/${fremdId}/datei`),
        exportListe: await lesen('/api/v1/exporte'),
        exportDetail: await lesen(`/api/v1/exporte/${exportId}`),
        exportDatei: await lesen(`/api/v1/exporte/${exportId}/datei`),
      };
    },
    {
      token: eigen.token,
      eigenId: eigen.id,
      fremdId: fremd.id,
      suchwort: fremd.titel,
      exportId: fremderExport.id,
    },
  );
  assert.equal(ergebnis.eigen.status, 200);
  for (const wert of [ergebnis.fremd, ergebnis.datei, ergebnis.exportDetail, ergebnis.exportDatei])
    assert.equal(wert.status, 404);
  for (const wert of [ergebnis.liste, ergebnis.suche]) {
    assert.equal(wert.status, 200);
    assert.ok(!wert.text.includes(fremd.id) && !wert.text.includes(fremd.titel));
  }
  assert.equal(ergebnis.exportListe.status, 200);
  assert.ok(!ergebnis.exportListe.text.includes(fremderExport.id));
  for (const datei of eigenerExport.dateien) {
    assert.ok(!datei.name.includes(fremd.id));
    assert.ok(!datei.inhalt.includes(Buffer.from(fremd.id)));
    assert.ok(!datei.inhalt.includes(Buffer.from(fremd.titel)));
  }
  await menue('Suche');
  await seite.waitForFunction(() => {
    const button = document.querySelector('form.suche button[type=submit]');
    return button instanceof HTMLButtonElement && !button.disabled;
  });
  const feld = seite.getByRole('searchbox', { name: 'Suchbegriff' });
  await feld.fill(fremd.titel);
  const suche = seite.waitForResponse(
    (antwort) =>
      antwort.request().method() === 'GET' &&
      new URL(antwort.url()).pathname === '/api/v1/dokumente' &&
      new URL(antwort.url()).searchParams.get('q') === fremd.titel,
  );
  await feld.press('Enter');
  assert.equal((await suche).status(), 200);
  assert.equal(
    await seite.locator(`[data-test=treffer] a.titel[href="/dokument/${fremd.id}"]`).count(),
    0,
  );
  const detail = seite.waitForResponse(
    (antwort) => new URL(antwort.url()).pathname === `/api/v1/dokumente/${fremd.id}`,
  );
  await seite.evaluate((id) => {
    history.pushState({}, '', `/dokument/${id}`);
    dispatchEvent(new PopStateEvent('popstate', { state: {} }));
  }, fremd.id);
  assert.equal((await detail).status(), 404);
  assert.equal(await seite.getByText(fremd.titel, { exact: true }).count(), 0);
}

function modellstrom(aufrufe) {
  const chunk = (delta, ende) =>
    `data: ${JSON.stringify({
      id: 'chatcmpl-probe',
      object: 'chat.completion.chunk',
      created: 1773565200,
      model: 'e2e-chat',
      choices: [{ index: 0, delta, finish_reason: ende }],
    })}\n\n`;
  let strom = chunk({ role: 'assistant', content: '' }, null);
  if (aufrufe) {
    aufrufe.forEach((aufruf, index) => {
      strom += chunk(
        {
          tool_calls: [
            {
              index,
              id: `call_${index}`,
              type: 'function',
              function: { name: aufruf.name, arguments: JSON.stringify(aufruf.argumente) },
            },
          ],
        },
        null,
      );
    });
  } else {
    strom += chunk({ content: 'Synthetische Prüfung abgeschlossen.' }, null);
  }
  strom += chunk({}, aufrufe ? 'tool_calls' : 'stop');
  strom += `data: ${JSON.stringify({
    id: 'chatcmpl-probe',
    object: 'chat.completion.chunk',
    created: 1773565200,
    model: 'e2e-chat',
    choices: [],
    usage: { prompt_tokens: 100, completion_tokens: 20, total_tokens: 120 },
  })}\n\n`;
  return `${strom}data: [DONE]\n\n`;
}

async function chatpruefung(eigen, fremd) {
  const admin = async (methode, pfad, body) => {
    const antwort = await fetch(`${dienste.modell}/__admin${pfad}`, {
      method: methode,
      headers: { 'content-type': 'application/json' },
      body: body ? JSON.stringify(body) : undefined,
    });
    assert.ok(antwort.ok, `Modell-Simulation: ${antwort.status}`);
    return antwort.status === 204 ? null : antwort.json();
  };
  await admin('DELETE', '/requests');
  const scenarioName = `trennung-${randomUUID()}`;
  const mappings = [];
  try {
    for (const [zustand, naechster, aufrufe] of [
      [
        'Started',
        'nach-werkzeugen',
        [
          { name: 'dokumente_suchen', argumente: { frage: eigen.titel } },
          { name: 'dokumente_suchen', argumente: { frage: fremd.titel } },
          { name: 'dokument_zeigen', argumente: { id: fremd.id } },
        ],
      ],
      ['nach-werkzeugen', undefined, null],
    ]) {
      const mapping = await admin('POST', '/mappings', {
        scenarioName,
        requiredScenarioState: zustand,
        ...(naechster ? { newScenarioState: naechster } : {}),
        priority: 1,
        request: {
          method: 'POST',
          urlPath: '/v1/chat/completions',
          bodyPatterns: [{ matchesJsonPath: { expression: '$.stream', equalTo: 'true' } }],
        },
        response: {
          status: 200,
          headers: { 'Content-Type': 'text/event-stream; charset=utf-8' },
          body: modellstrom(aufrufe),
        },
      });
      mappings.push(mapping.id);
    }
    await menue('Chat');
    const feld = seite.getByRole('textbox', { name: 'Frage', exact: true });
    await feld.fill(`Prüfe synthetische Belege ${merker}`);
    await feld.press('Enter');
    await seite
      .getByText('Synthetische Prüfung abgeschlossen.', { exact: false })
      .waitFor({ timeout: 60_000 });
    const journal = await admin('GET', '/requests');
    const anfragen = journal.requests
      .filter((eintrag) => eintrag.request.url === '/v1/chat/completions')
      .map((eintrag) => JSON.parse(eintrag.request.body));
    const nachWerkzeugen = anfragen.find(
      (anfrage) => anfrage.messages?.filter((nachricht) => nachricht.role === 'tool').length >= 3,
    );
    assert.ok(nachWerkzeugen, 'Werkzeugergebnisse fehlen');
    const ergebnisse = nachWerkzeugen.messages.filter((nachricht) => nachricht.role === 'tool');
    assert.ok(ergebnisse.some((ergebnis) => JSON.stringify(ergebnis).includes(eigen.id)));
    assert.ok(ergebnisse.every((ergebnis) => !JSON.stringify(ergebnis).includes(fremd.titel)));
    const dokumentAblehnung = ergebnisse.find((ergebnis) => ergebnis.tool_call_id === 'call_2');
    assert.ok(dokumentAblehnung, 'Ergebnis für dokument_zeigen fehlt');
    assert.deepEqual(JSON.parse(dokumentAblehnung.content), {
      fehler: 'nicht gefunden: ID unbekannt, zuerst dokumente_suchen verwenden',
    });
  } finally {
    for (const id of mappings) await admin('DELETE', `/mappings/${id}`);
  }
}

try {
  await anmelden('inhaber-urinet');
  await Promise.race([
    seite.evaluate(() => navigator.serviceWorker.ready),
    new Promise((_, fehler) =>
      setTimeout(() => fehler(new Error('Service Worker nicht bereit')), 30_000).unref(),
    ),
  ]);
  const urinet = await erfassen('urinet', 'QUITTUNG', 'Urinet');
  await eigeneDatei(urinet);
  const exportUrinet = await exportieren(urinet);
  assert.ok(
    await seite.evaluate(
      (name) => Object.values(sessionStorage).some((wert) => wert.includes(name)),
      urinet.name,
    ),
  );
  await abmelden();
  await anmelden('inhaber-privat-archiv');
  assert.ok(
    await seite.evaluate(
      (name) => Object.values(sessionStorage).some((wert) => wert.includes(name)),
      urinet.name,
    ),
  );
  assert.equal(await seite.getByText(urinet.name, { exact: true }).count(), 0);
  const privat = await erfassen('fabian-aschwanden', 'VERTRAG', 'Privat');
  await eigeneDatei(privat);
  const exportPrivat = await exportieren(privat);
  await trennung(privat, urinet, exportPrivat, exportUrinet);
  await chatpruefung(privat, urinet);
  await abmelden();
  await anmelden('inhaber-urinet');
  urinet.token = aktiveAnmeldung;
  assert.ok(
    await seite.evaluate(
      (name) => Object.values(sessionStorage).some((wert) => wert.includes(name)),
      privat.name,
    ),
  );
  assert.equal(await seite.getByText(privat.name, { exact: true }).count(), 0);
  await seite.getByText(urinet.name, { exact: true }).waitFor();
  const exportUrinetNachWechsel = await exportieren(urinet);
  await trennung(urinet, privat, exportUrinetNachWechsel, exportPrivat);
  await chatpruefung(urinet, privat);
  await abmelden();
  console.log('Trennungsprüfung mit echter Anmeldung bestanden.');
} finally {
  await kontext.close();
  await browser.close();
  await new Promise((fertig, fehler) =>
    server.close((ursache) => (ursache ? fehler(ursache) : fertig())),
  );
}
