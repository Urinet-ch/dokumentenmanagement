// Echtes Backend für die Browser-Szenarien (Aufgabe 2.4, verallgemeinert mit 4.10): Die PWA meldet sich weiter bei der
// Keycloak-Attrappe an, ihre Anfragen an /api/v1/** leitet weiterleiten() aber an das Archiv im Testmodus weiter
// (BrowserBackendTest: PostgreSQL, Keycloak mit Test-Realm, MinIO). Das unsignierte Token der Attrappe wird dabei gegen
// ein echtes Token desselben Testbenutzers aus dem Test-Realm getauscht (Passwort und TOTP mit dem bekannten
// Test-Secret, nur lokal und in Tests). Adressen aus ARCHIV_API_URL und ARCHIV_KEYCLOAK_URL, sonst aus
// ../backend/target/browser-backend.json.
import assert from 'node:assert/strict';
import { createHmac, randomBytes, randomUUID } from 'node:crypto';
import { EventEmitter } from 'node:events';
import { existsSync, mkdirSync, readFileSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { request } from 'playwright';
import { basisUrl } from './keycloak-attrappe.mjs';

const PASSWORT = 'Test-Passwort-1';
const OTP_SECRET = 'urinet-archiv-test-otp-nur-lokal';
const BEREIT = new URL('../../../backend/target/browser-backend.json', import.meta.url);
// Keycloak nimmt denselben TOTP-Code je Benutzer nur einmal an, auch über mehrere Läufe hinweg: Der zuletzt
// verwendete Zeitschritt je Benutzer steht darum in einer Datei neben der Bereit-Datei.
const SCHRITTE = new URL('../../../backend/target/browser-backend-totp.json', import.meta.url);
// Testhilfe für den Status (BrowserBackendTest): Anfrage- und Antwortdateien, nur unter target/
const ANFRAGEN = new URL('../../../backend/target/browser-backend-anfragen/', import.meta.url);

let adressen;

export function backend() {
  if (adressen) {
    return adressen;
  }
  const datei = existsSync(BEREIT) ? JSON.parse(readFileSync(BEREIT, 'utf8')) : {};
  adressen = {
    api: process.env.ARCHIV_API_URL ?? datei.api,
    keycloak: process.env.ARCHIV_KEYCLOAK_URL ?? datei.keycloak,
    // WireMock mit dem simulierten Sprachmodell (Spec 02, 7.4b); steht nur in der Bereit-Datei
    modell: datei.modell,
  };
  if (!adressen.api || !adressen.keycloak) {
    throw new Error(
      'Kein echtes Backend: zuerst «mvn -f backend/pom.xml test -Dtest=BrowserBackendTest -Darchiv.browser-backend=true» starten',
    );
  }
  return adressen;
}

/** RFC 6238 wie Testanmeldung.totp: HmacSHA1, 30 s, 6 Stellen, Schlüssel sind die UTF-8-Bytes des Secrets. */
function totp(schritt) {
  const zaehler = Buffer.alloc(8);
  zaehler.writeBigUInt64BE(BigInt(schritt));
  const hash = createHmac('sha1', Buffer.from(OTP_SECRET, 'utf8')).update(zaehler).digest();
  const versatz = hash[hash.length - 1] & 0x0f;
  return String((hash.readUInt32BE(versatz) & 0x7fffffff) % 1_000_000).padStart(6, '0');
}

const tokens = new Map();
// Laufende Abrufe je Benutzer: Parallele Anfragen der PWA warten auf denselben Abruf, statt einen weiteren
// TOTP-Zeitschritt anzufordern (und bis zum nächsten Schritt zu warten).
const abrufe = new Map();

function letzteSchritte() {
  return existsSync(SCHRITTE) ? JSON.parse(readFileSync(SCHRITTE, 'utf8')) : {};
}

/** Echtes Access-Token des Testbenutzers «<rolle>-<mandant>» (z. B. inhaber-urinet), solange es noch 30 s gilt. */
export async function echtesToken(rolle, mandant, passkey = false) {
  const name = mandant === 'fabian-aschwanden' && rolle === 'inhaber'
    ? 'inhaber-privat-archiv'
    : `${rolle}-${mandant}`;
  const schluessel = `${name}/${passkey ? 'passkey' : 'standard'}`;
  const vorhanden = tokens.get(schluessel);
  if (vorhanden && vorhanden.gueltigBis > Date.now() + 30_000) {
    return vorhanden.wert;
  }
  if (abrufe.has(name)) {
    await abrufe.get(name);
    return echtesToken(rolle, mandant, passkey);
  }
  abrufe.set(name, tokenHolen(name, schluessel, passkey).finally(() => abrufe.delete(name)));
  return abrufe.get(name);
}

async function tokenHolen(name, schluessel, passkey) {
  let schritt = Math.floor(Date.now() / 30_000);
  if ((letzteSchritte()[name] ?? -1) >= schritt || (schritt + 1) * 30_000 - Date.now() < 6_000) {
    await new Promise((weiter) => setTimeout(weiter, (schritt + 1) * 30_000 - Date.now() + 100));
    schritt = Math.floor(Date.now() / 30_000);
  }
  writeFileSync(SCHRITTE, JSON.stringify({ ...letzteSchritte(), [name]: schritt }));
  const inhalt = passkey ? await browserToken(name, schritt) : await direktesToken(name, schritt);
  tokens.set(schluessel, {
    wert: inhalt.access_token,
    gueltigBis: Date.now() + inhalt.expires_in * 1000,
  });
  return inhalt.access_token;
}

async function direktesToken(name, schritt) {
  const antwort = await fetch(`${backend().keycloak}/protocol/openid-connect/token`, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'password',
      client_id: 'archiv-test',
      username: name,
      password: PASSWORT,
      totp: totp(schritt),
    }),
  });
  if (!antwort.ok) {
    throw new Error(`Anmeldung von ${name} am Test-Realm fehlgeschlagen: ${antwort.status}`);
  }
  return antwort.json();
}

async function browserToken(name, schritt) {
  const kontext = await request.newContext();
  const rueckruf = 'https://example.invalid/callback';
  const cookies = new Map();
  try {
    const url = new URL(`${backend().keycloak}/protocol/openid-connect/auth`);
    url.search = new URLSearchParams({
      client_id: 'archiv-test', response_type: 'code', scope: 'openid', redirect_uri: rueckruf,
    }).toString();
    let antwort = await kontext.get(url.toString(), { maxRedirects: 0 });
    cookiesMerken(antwort, cookies);
    antwort = await formular(kontext, cookies, antwort, 'password', { username: name, password: PASSWORT });
    antwort = await formular(kontext, cookies, antwort, 'otp', { otp: totp(schritt) });
    const ziel = antwort.headers().location;
    assert.ok(ziel?.startsWith(`${rueckruf}?`), 'Testanmeldung: unerwartete Weiterleitung');
    const code = new URL(ziel).searchParams.get('code');
    assert.ok(code, 'Testanmeldung: Code fehlt');
    const token = await kontext.post(`${backend().keycloak}/protocol/openid-connect/token`, {
      form: { grant_type: 'authorization_code', client_id: 'archiv-test', redirect_uri: rueckruf, code },
    });
    assert.equal(token.status(), 200, 'Testanmeldung: Token-Endpunkt');
    return token.json();
  } finally {
    await kontext.dispose();
  }
}

function cookiesMerken(antwort, cookies) {
  for (const header of antwort.headersArray().filter((eintrag) => eintrag.name.toLowerCase() === 'set-cookie')) {
    const [paar, ...optionen] = header.value.split(';');
    const trennung = paar.indexOf('=');
    if (trennung < 0) continue;
    const name = paar.slice(0, trennung);
    if (optionen.some((option) => /^\s*max-age=0\s*$/i.test(option))) cookies.delete(name);
    else cookies.set(name, paar.slice(trennung + 1));
  }
}

async function formular(kontext, cookies, antwort, feld, daten) {
  assert.equal(antwort.status(), 200, 'Testanmeldung: Formular nicht erreichbar');
  const html = await antwort.text();
  const formen = [...html.matchAll(/<form\b([^>]*)>([\s\S]*?)<\/form>/gi)];
  const form = formen.find((eintrag) => eintrag[2].includes(`name="${feld}"`));
  assert.ok(form, 'Testanmeldung: Formularfeld fehlt');
  const action = form[1].match(/\baction\s*=\s*['"]([^'"]*)['"]/i)?.[1];
  assert.ok(action, 'Testanmeldung: Formularziel fehlt');
  const versteckt = {};
  for (const input of form[2].matchAll(/<input\b([^>]*)>/gi)) {
    const attribute = Object.fromEntries([...input[1].matchAll(/\b(type|name|value)\s*=\s*['"]([^'"]*)['"]/gi)]
      .map((treffer) => [treffer[1].toLowerCase(), treffer[2]]));
    if (attribute.type?.toLowerCase() === 'hidden' && attribute.name) {
      versteckt[attribute.name] = (attribute.value ?? '').replaceAll('&amp;', '&');
    }
  }
  const folgende = await kontext.post(new URL(action.replaceAll('&amp;', '&'), antwort.url()).toString(), {
    form: { ...versteckt, ...daten }, maxRedirects: 0,
    headers: { cookie: [...cookies].map(([name, wert]) => `${name}=${wert}`).join('; ') },
  });
  cookiesMerken(folgende, cookies);
  return folgende;
}

/**
 * Lädt Dateien direkt über die API hoch (ohne Browser), z. B. um eine Dublette vorzubereiten. Eine Datei mit
 * `name: null` geht als Teil ohne `filename` (wie ein Client ohne Dateinamen); FormData kennt das nicht.
 */
export async function direktHochladen(rolle, mandant, dateien) {
  let body;
  const headers = { authorization: `Bearer ${await echtesToken(rolle, mandant)}` };
  if (dateien.every((datei) => datei.name !== null)) {
    body = new FormData();
    for (const datei of dateien) {
      body.append('dateien', new Blob([datei.buffer], { type: datei.mimeType }), datei.name);
    }
  } else {
    assert.equal(dateien.length, 1, 'ohne Namen nur eine Datei je Upload');
    const grenze = `----archiv-e2e-${zufall()}`;
    const [datei] = dateien;
    body = Buffer.concat([
      Buffer.from(
        `--${grenze}\r\nContent-Disposition: form-data; name="dateien"\r\nContent-Type: ${datei.mimeType}\r\n\r\n`,
      ),
      datei.buffer,
      Buffer.from(`\r\n--${grenze}--\r\n`),
    ]);
    headers['content-type'] = `multipart/form-data; boundary=${grenze}`;
  }
  const antwort = await fetch(`${backend().api}/api/v1/dokumente`, {
    method: 'POST',
    headers,
    body,
  });
  if (antwort.status !== 202) {
    throw new Error(`Upload über die API: Status ${antwort.status}`);
  }
  return antwort.json();
}

/** Dokument direkt über die API lesen (ohne Browser), z. B. um den gespeicherten Titel zu prüfen. */
export async function direktLesen(rolle, mandant, id) {
  const antwort = await fetch(`${backend().api}/api/v1/dokumente/${id}`, {
    headers: { authorization: `Bearer ${await echtesToken(rolle, mandant)}` },
  });
  assert.equal(antwort.status, 200, `GET /dokumente/${id}`);
  return antwort.json();
}

export async function apiTokenAnlegen(rolle, mandant, name, scope) {
  const antwort = await fetch(`${backend().api}/api/v1/api-tokens`, {
    method: 'POST',
    headers: {
      authorization: `Bearer ${await echtesToken(rolle, mandant, true)}`,
      'content-type': 'application/json',
    },
    // Wie die Verwaltungsseite: lesen und generator verlangen die ausdrückliche Bestätigung des Umfangs.
    body: JSON.stringify({ name, scope, umfangBestaetigt: true }),
  });
  assert.equal(antwort.status, 201, `API-Token anlegen: Status ${antwort.status}`);
  return antwort.json();
}

export async function apiTokenVerwenden(token) {
  const name = `api-token-${zufall()}.pdf`;
  const body = new FormData();
  body.append('dateien', new Blob([inhalt(name)], { type: 'application/pdf' }), name);
  const antwort = await fetch(`${backend().api}/api/v1/dokumente`, {
    method: 'POST',
    headers: { authorization: `Bearer ${token}` },
    body,
  });
  return antwort.status;
}

/** Dokumente, die ein Szenario im echten Archiv angelegt hat: Dateiname (oder Bezeichnung) → ID. */
export function echteDokumente(welt) {
  welt.echteDokumente ??= new Map();
  return welt.echteDokumente;
}

/**
 * Testhilfe für den Status (Aufgabe 4.10): Im Testmodus läuft kein Worker, ein hochgeladenes Dokument bleibt in NEU.
 * BrowserBackendTest setzt es auf Anfrage per SQL auf EINGANGSKORB oder FEHLER, ohne Vorschlag und ohne Titel; nur
 * für EINGANGSKORB setzt der optionale `titel` einen Titel (Chat-Quellen tragen den Titel).
 */
export async function statusSetzen(
  mandant,
  id,
  status,
  titel = undefined,
  { art, pdfa, seiten, vorschlag = false } = {},
) {
  await testhilfe({
    mandant,
    dokument: id,
    status,
    ...(titel ? { titel } : {}),
    ...(seiten === undefined ? {} : { seiten }),
    ...(vorschlag ? { vorschlag } : {}),
    ...(art ? { art } : {}),
    ...(pdfa === undefined ? {} : { pdfa }),
  });
}

/** Führt den angegebenen Exportauftrag mit dem echten Handler im Testmodus aus. */
export async function exportAbarbeiten(exportId) {
  await testhilfe({ aktion: 'EXPORT_ABARBEITEN', exportId });
}

/** Führt den Archivierungsauftrag eines Dokuments mit dem echten Handler im Testmodus aus. */
export async function archivieren(mandant, dokument) {
  await testhilfe({ aktion: 'ARCHIVIEREN_ABARBEITEN', mandant, dokument });
}

/** Legt eine synthetische manuelle Steuermarkierung an und bestätigt sie für die Browserprobe. */
export async function steuerMarkierungAnlegen(mandant, dokument) {
  const token = await echtesToken('inhaber', mandant);
  const basis = `${backend().api}/api/v1/dokumente/${dokument}/steuer-markierungen`;
  const angelegt = await fetch(basis, {
    method: 'POST',
    headers: {
      authorization: `Bearer ${token}`,
      'content-type': 'application/json',
    },
    body: JSON.stringify({
      steuerjahr: 2026,
      kategorieCode: 'LOHNAUSWEIS',
      betrag: '123.45',
      waehrung: 'CHF',
      betragQuelle: 'MANUELL',
      teilbetrag: false,
      begruendung: 'Synthetische Browserprobe',
    }),
  });
  if (angelegt.status !== 201) {
    throw new Error(`Manuelle Steuermarkierung konnte nicht angelegt werden: ${angelegt.status}`);
  }
  const markierung = await angelegt.json();
  const etag = angelegt.headers.get('etag');
  if (!markierung.id || !etag) {
    throw new Error('Antwort der manuellen Steuermarkierung ist unvollständig');
  }
  const bestaetigt = await fetch(`${basis}/${markierung.id}/bestaetigen`, {
    method: 'POST',
    headers: { authorization: `Bearer ${token}`, 'if-match': etag },
  });
  if (bestaetigt.status !== 200) {
    throw new Error(`Manuelle Steuermarkierung konnte nicht bestätigt werden: ${bestaetigt.status}`);
  }
}

async function testhilfe(anfrage) {
  mkdirSync(ANFRAGEN, { recursive: true });
  const name = randomUUID();
  const entwurf = new URL(`${name}.tmp`, ANFRAGEN);
  const antwort = new URL(`${name}.antwort.json`, ANFRAGEN);
  writeFileSync(entwurf, JSON.stringify(anfrage));
  renameSync(entwurf, new URL(`${name}.json`, ANFRAGEN));
  for (const ende = Date.now() + 30_000; Date.now() < ende;) {
    if (existsSync(antwort)) {
      const ergebnis = JSON.parse(readFileSync(antwort, 'utf8'));
      rmSync(antwort);
      assert.ok(ergebnis.ok, `Testhilfe für den Status: ${ergebnis.fehler}`);
      return;
    }
    await new Promise((weiter) => setTimeout(weiter, 100));
  }
  throw new Error(
    'Die Testhilfe für den Status antwortet nicht: läuft BrowserBackendTest mit diesem Stand?',
  );
}

/**
 * Sendet eine abgefangene Anfrage der PWA an das Archiv im Testmodus: Methode, Körper, Query und Header (auch
 * If-Match) bleiben, nur die Adresse und das Token ändern sich. Getauscht wird das Token der Keycloak-Attrappe gegen
 * ein echtes Token desselben Testbenutzers; mit `tokenTauschen: false` bleibt es, und das Archiv lehnt es mit 401 ab.
 * continue statt fetch: Den Körper (auch Dateien) sendet der Browser selbst, und die Antwort erreicht die PWA samt
 * Headern (ETag, Location) unverändert.
 */
export async function anfrageWeiterleiten(route, benutzer, { tokenTauschen = true } = {}) {
  const url = new URL(route.request().url());
  const headers = { ...route.request().headers() };
  if (tokenTauschen) {
    const {
      rollen: [rolle],
      mandant,
    } = benutzer;
    // Ausstellen und jede Ablaufänderung verlangen die Passkey-Stufe (Spec 01, 2.5; Entscheide 22./23.12.2026)
    const methode = route.request().method();
    const passkey = (url.pathname === '/api/v1/api-tokens' && methode === 'POST')
      || (/^\/api\/v1\/api-tokens\/[^/]+\/gueltig-bis$/.test(url.pathname) && ['PUT', 'DELETE'].includes(methode));
    headers.authorization = `Bearer ${await echtesToken(rolle, mandant, passkey)}`;
  }
  await route.continue({ url: `${backend().api}${url.pathname}${url.search}`, headers });
}

const istJson = (typ) => /[/+]json\b/.test(typ ?? '');

/**
 * Leitet die Anfragen der PWA an /api/v1/** an das Archiv im Testmodus weiter (einmal je Szenario, vor der Anmeldung
 * oder vor der ersten Anfrage). `passt(anfrage)` wählt aus, Standard alle; die übrigen gehen mit route.fallback() an die
 * Routen dahinter (Attrappen). Jede weitergeleitete Anfrage steht in welt.weiterleitung.anfragen mit Methode, Pfad,
 * Query, If-Match, JSON-Körper und, sobald der Körper der Antwort gelesen ist, zugleich Status, Headern und JSON der
 * Antwort; `merken(anfrage)` ergänzt den Eintrag (z. B. die Felder eines FormData, die Chromium nicht herausgibt).
 * Scheitert die Weiterleitung, bricht die Anfrage ab und der Fehler steht in welt.weiterleitung.fehler. Mit
 * welt.weiterleitung.sitzungAbgelaufen bleibt das Token der Attrappe.
 */
export async function weiterleiten(welt, { passt = () => true, merken = async () => ({}) } = {}) {
  if (welt.weiterleitung) {
    return welt.weiterleitung;
  }
  const zustand = { anfragen: [], fehler: null, sitzungAbgelaufen: false, ereignisse: new EventEmitter() };
  welt.weiterleitung = zustand;
  const eintraege = new Map();
  welt.seite.on('response', async (antwort) => {
    const eintrag = eintraege.get(antwort.request());
    if (eintrag) {
      // Status, Header und Antwort zusammen, erst wenn der Körper gelesen ist (das Ereignis kommt mit den Headern):
      // Wer auf den Status wartet, sieht nie einen Eintrag ohne Antwort.
      const status = antwort.status();
      const headers = antwort.headers();
      const json = istJson(headers['content-type']) ? await antwort.json().catch(() => null) : null;
      Object.assign(eintrag, { status, headers, antwort: json });
      zustand.ereignisse.emit('aenderung');
    }
  });
  const origin = new URL(basisUrl).origin;
  await welt.seite.route(
    (url) => url.origin === origin && url.pathname.startsWith('/api/v1/'),
    async (route) => {
      const anfrage = route.request();
      if (!passt(anfrage)) {
        return route.fallback();
      }
      try {
        const url = new URL(anfrage.url());
        const oeffentlichesBranding = url.pathname === '/api/v1/branding';
        const json = istJson(await anfrage.headerValue('content-type'));
        const eintrag = {
          methode: anfrage.method(),
          pfad: url.pathname,
          query: url.searchParams,
          ifMatch: await anfrage.headerValue('if-match'),
          body: json ? anfrage.postDataJSON() : null,
          ...(await merken(anfrage)),
        };
        zustand.anfragen.push(eintrag);
        eintraege.set(anfrage, eintrag);
        zustand.ereignisse.emit('aenderung');
        if (!oeffentlichesBranding) {
          // Die PWA muss für geschützte Endpunkte das Token der Anmeldung senden; getauscht wird nur dieses.
          assert.equal(await anfrage.headerValue('authorization'), `Bearer ${welt.keycloak.accessToken}`);
        }
        await anfrageWeiterleiten(route, welt.keycloak?.benutzer, {
          tokenTauschen: !oeffentlichesBranding && !zustand.sitzungAbgelaufen,
        });
      } catch (fehler) {
        zustand.fehler ??= fehler;
        zustand.ereignisse.emit('aenderung');
        return route.abort('failed');
      }
    },
  );
  return zustand;
}

// Synthetische Testdateien wie Testdateien.java im Backend: jede mit Zufall, damit keine ungewollten Dubletten entstehen.
const zufall = () => randomBytes(16).toString('hex');

function pdf(groesse) {
  const kopf = Buffer.from(`%PDF-1.4\n% Testdokument ${zufall()}\n`, 'ascii');
  const ende = Buffer.from('\n%%EOF\n', 'ascii');
  if (!groesse) {
    return Buffer.concat([
      kopf,
      Buffer.from('1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>', 'ascii'),
      ende,
    ]);
  }
  const inhalt = Buffer.alloc(groesse, ' ');
  kopf.copy(inhalt, 0);
  inhalt[kopf.length] = '%'.charCodeAt(0);
  ende.copy(inhalt, groesse - ende.length);
  return inhalt;
}

function jpeg() {
  const kommentar = Buffer.from(zufall(), 'ascii');
  return Buffer.concat([
    Buffer.from([
      0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10, 0x4a, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x00, 0x00,
      0x01, 0x00, 0x01, 0x00, 0x00,
    ]),
    Buffer.from([0xff, 0xfe, 0x00, kommentar.length + 2]),
    kommentar,
    Buffer.from([0xff, 0xd9]),
  ]);
}

const CRC_TABELLE = Array.from({ length: 256 }, (_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) {
    c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  }
  return c >>> 0;
});

function crc32(daten) {
  let c = 0xffffffff;
  for (const byte of daten) {
    c = CRC_TABELLE[(c ^ byte) & 0xff] ^ (c >>> 8);
  }
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(typ, daten) {
  const laenge = Buffer.alloc(4);
  laenge.writeUInt32BE(daten.length);
  const name = Buffer.from(typ, 'ascii');
  const pruefsumme = Buffer.alloc(4);
  pruefsumme.writeUInt32BE(crc32(Buffer.concat([name, daten])));
  return Buffer.concat([laenge, name, daten, pruefsumme]);
}

function png() {
  const ihdr = Buffer.from([0, 0, 0, 1, 0, 0, 0, 1, 8, 0, 0, 0, 0]);
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk('IHDR', ihdr),
    chunk('tEXt', Buffer.from(`Comment\0${zufall()}`, 'latin1')),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

function heic() {
  const ftyp = Buffer.alloc(24);
  ftyp.writeUInt32BE(24, 0);
  ftyp.write('ftypheic', 4, 'ascii');
  ftyp.write('mif1heic', 16, 'ascii');
  const inhalt = Buffer.from(zufall(), 'ascii');
  const frei = Buffer.alloc(8);
  frei.writeUInt32BE(8 + inhalt.length, 0);
  frei.write('free', 4, 'ascii');
  return Buffer.concat([ftyp, frei, inhalt]);
}

function tiff() {
  const ifd = Buffer.alloc(26);
  ifd.write('II', 0, 'ascii');
  ifd.writeUInt16LE(42, 2);
  ifd.writeUInt32LE(8, 4);
  ifd.writeUInt16LE(1, 8);
  ifd.writeUInt16LE(256, 10);
  ifd.writeUInt16LE(3, 12);
  ifd.writeUInt32LE(1, 14);
  ifd.writeUInt16LE(1, 18);
  return Buffer.concat([ifd, Buffer.from(zufall(), 'ascii')]);
}

const NACH_ENDUNG = { pdf: () => pdf(), jpg: jpeg, jpeg, png, heic, tif: tiff, tiff };

/** Inhalt nach Endung, oder nach einer Art aus dem Szenario («ein Text», «leer», «abgeschnitten», «grösser als 50 MB»). */
export function inhalt(name, art) {
  switch (art) {
    case 'ein Text':
      return Buffer.from(`Notiz ${zufall()}\n`, 'utf8');
    case 'leer':
      return Buffer.alloc(0);
    case 'abgeschnitten':
      return Buffer.from(
        `%PDF-1.4\n% Testdokument ${zufall()}\n1 0 obj << /Type /Catalog >> endobj\ntrai`,
        'ascii',
      );
    case 'grösser als 50 MB':
      return pdf(50 * 1024 * 1024 + 1);
    case undefined:
      return (NACH_ENDUNG[name.split('.').pop().toLowerCase()] ?? (() => Buffer.from(zufall())))();
    default:
      throw new Error(`Unbekannte Art «${art}»`);
  }
}
