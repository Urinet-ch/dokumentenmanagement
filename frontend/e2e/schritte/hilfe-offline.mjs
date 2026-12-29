import { After, Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { verzeichnisOeffnen } from '../hilfen/hilfe-verzeichnis.mjs';
import { createHash } from 'node:crypto';
import { readdirSync } from 'node:fs';
import { createServer } from 'node:http';
import { archivAttrappe } from '../hilfen/archiv-attrappe.mjs';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';

async function installieren(welt, url) {
  await welt.kontext.close();
  welt.kontext = await welt.browser.newContext({
    locale: 'de-CH',
    viewport: { width: 390, height: 844 },
    serviceWorkers: 'allow',
  });
  welt.seite = await welt.kontext.newPage();
  welt.archiv = undefined;
  welt.keycloak = undefined;
  await archivAttrappe(welt, welt.kontext);
  await welt.seite.goto(url);
  const frist = Date.now() + 110_000;
  let installiert = false;
  while (Date.now() < frist) {
    installiert = await welt.seite.evaluate(async () => {
      const registrierung = await navigator.serviceWorker.getRegistration();
      if (!registrierung?.active) return false;
      const manifest = await (await fetch('/ngsw.json')).json();
      const gruppen = manifest.assetGroups.filter((gruppe) => ['app', 'anleitung'].includes(gruppe.name));
      if (gruppen.length !== 2 || gruppen.some((gruppe) => gruppe.urls.length === 0)) return false;
      for (const gruppe of gruppen) {
        const name = (await caches.keys()).find((n) => n.endsWith(`:assets:${gruppe.name}:cache`));
        if (!name) return false;
        const geladen = (await (await caches.open(name)).keys()).map((anfrage) => new URL(anfrage.url).pathname);
        if (!gruppe.urls.every((url) => geladen.includes(url))) return false;
      }
      return true;
    });
    if (installiert) break;
    await welt.seite.waitForTimeout(Math.max(0, Math.min(500, frist - Date.now())));
  }
  if (!installiert) {
    throw new Error(
      'PWA nicht installiert: Service Worker und App-/Anleitungsdateien waren nach 110 s nicht vollständig',
    );
  }
  const dateien = readdirSync('public/anleitung').map((name) => `/anleitung/${name}`).sort();
  const manifestDateien = await welt.seite.evaluate(async () =>
    (await (await fetch('/ngsw.json')).json()).assetGroups.find((gruppe) => gruppe.name === 'anleitung').urls.sort(),
  );
  assert.deepEqual(manifestDateien, dateien);
  await kontrolliertNachReload(welt.seite);
}

// Nach dem ersten Laden ist die Seite noch nicht vom aktiven Service Worker kontrolliert; auf dem CI-Runner bleibt
// sie nach einem Reload gelegentlich unkontrolliert. Wie in erfassen.mjs: erneut laden statt lange ergebnislos warten.
async function kontrolliertNachReload(seite) {
  await seite.reload();
  for (let versuch = 0; versuch < 5; versuch += 1) {
    const kontrolliert = await seite
      .waitForFunction(() => !!navigator.serviceWorker.controller, undefined, { timeout: 15_000, polling: 250 })
      .then(() => true, () => false);
    if (kontrolliert) return;
    await seite.reload();
  }
  throw new Error('PWA nicht kontrolliert: Der Service Worker steuert die Seite auch nach mehreren Reloads nicht');
}

Given('die PWA mit der Anleitung ist installiert', { timeout: 120_000 }, async function () {
  await installieren(this, basisUrl);
});

Given('die Archiv-Attrappe beantwortet die Anfrage des Service Workers', async function () {
  const vorher = this.archiv.abfragen.length;
  const antwort = await this.seite.evaluate(async (token) => {
    const response = await fetch('/api/v1/eingangskorb', { headers: { authorization: `Bearer ${token}` } });
    return response.status;
  }, this.keycloak.accessToken);
  assert.equal(antwort, 200);
  assert.equal(this.archiv.abfragen.length, vorher + 1);
});

Then('sind alle sichtbaren Abschnitte der Anleitung geladen', async function () {
  const texte = this.seite.locator('app-hilfe-seite app-anleitung-text');
  assert.ok(await texte.count() > 0);
  await this.seite.waitForFunction(() =>
    [...document.querySelectorAll('app-hilfe-seite app-anleitung-text')]
      .every((text) => text.querySelector('.text') && !text.querySelector('[data-test=anleitung-fehler]')),
  );
  assert.equal(await this.seite.locator('app-hilfe-seite [data-test=anleitung-fehler]').count(), 0);
});

Then('sind alle sichtbaren Abschnitte der Hilfe-Leiste geladen', { timeout: 120_000 }, async function () {
  const leiste = this.seite.getByRole('dialog', { name: 'Hilfe', exact: true });
  const nav = await verzeichnisOeffnen(leiste);
  const links = nav.getByRole('link');
  await links.first().waitFor({ state: 'visible' });
  const titel = (await links.allInnerTexts()).map((text) => text.trim());
  assert.ok(titel.length > 0);
  if (this.keycloak?.benutzer) {
    assert.ok(titel.includes('Erfassen'), 'Die Sitzung muss für die vollständige Offline-Anleitung bestehen bleiben');
  }
  for (const name of titel) {
    const link = (await verzeichnisOeffnen(leiste)).getByRole('link', { name, exact: true });
    await link.click({ timeout: 10_000 });
    await this.seite.waitForFunction(
      (titel) => [...document.querySelectorAll('[role="dialog"] nav a')].some(
        (element) => element.textContent?.trim() === titel && element.getAttribute('aria-current') === 'location',
      ),
      name,
    );
    await this.seite.waitForFunction(
      (titel) => {
        const dialog = document.querySelector('[role="dialog"]');
        if (!dialog) return false;
        const ausgewaehlt = [...dialog.querySelectorAll('nav a')].some(
          (element) =>
            element.textContent?.trim() === titel &&
            element.getAttribute('aria-current') === 'location',
        );
        const text = dialog.querySelector('app-anleitung-text');
        return ausgewaehlt &&
          (text?.querySelector('.text') || text?.querySelector('[data-test=anleitung-fehler]'));
      },
      name,
      { timeout: 10_000 },
    );
    const ueberschrift = leiste
      .locator('.hilfe-abschnitt')
      .getByRole('heading', { name, level: 3, exact: true });
    await ueberschrift.waitFor({ timeout: 10_000 });
    assert.equal(await leiste.locator('[data-test=anleitung-fehler]').count(), 0, name);
    assert.ok((await leiste.locator('app-anleitung-text .text').innerText()).trim().length > 0, name);
  }
  if (this.keycloak?.benutzer) {
    assert.ok(await (await verzeichnisOeffnen(leiste)).getByRole('link', { name: 'Erfassen', exact: true }).isVisible(),
      'Die Sitzung wurde während der Prüfung beendet');
  }
});

Then(/^zeigt die Hilfe-Leiste den geladenen Abschnitt «(.+)»$/, async function (titel) {
  const leiste = this.seite.getByRole('dialog', { name: 'Hilfe', exact: true });
  const ueberschrift = leiste
    .locator('.hilfe-abschnitt')
    .getByRole('heading', { name: titel, level: 3, exact: true });
  await ueberschrift.waitFor();
  await leiste.locator('app-anleitung-text .text').waitFor();
  assert.ok((await leiste.locator('app-anleitung-text .text').innerText()).trim().length > 0);
});

Then('zeigt die Offline-Anleitung nur die Abschnitte für Abgemeldete', async function () {
  const anker = await this.seite.locator('app-hilfe-seite .abschnitt').evaluateAll(
    (abschnitte) => abschnitte.map((abschnitt) => abschnitt.dataset.anker),
  );
  assert.deepEqual(anker, ['erste-schritte', 'erfassen-offline', 'probleme']);
  await this.seite.locator('[data-test=hilfe-abgemeldet]').waitFor();
});

const MARKER = 'Synthetische neue Anleitungsversion.';
const APP_MARKER = '<!-- synthetische neue App-Version -->';
const AUFNAHME_ID = 'synthetisch-app-update';
const hash = (inhalt) => createHash('sha1').update(inhalt).digest('hex');

Given('eine PWA mit zwei synthetischen Versionen ist installiert', { timeout: 120_000 }, async function () {
  const holen = async (pfad) => {
    const antwort = await fetch(new URL(pfad, basisUrl));
    if (!antwort.ok) throw new Error(`Testdatei ${pfad}: HTTP ${antwort.status}`);
    return Buffer.from(await antwort.arrayBuffer());
  };
  const datei = '/anleitung/erste-schritte.md';
  const manifest = JSON.parse((await holen('/ngsw.json')).toString());
  const index = Buffer.concat([await holen('/index.html'), Buffer.from(`\n${APP_MARKER}\n`)]);
  const anleitung = Buffer.concat([await holen(datei), Buffer.from(`\n\n${MARKER}\n`)]);
  manifest.hashTable['/index.html'] = hash(index);
  manifest.hashTable[datei] = hash(anleitung);
  const neu = new Map([
    ['/ngsw.json', Buffer.from(JSON.stringify(manifest))],
    ['/index.html', index],
    [datei, anleitung],
  ]);
  this.neueVersion = false;
  this.versionsServer = createServer(async (anfrage, antwort) => {
    try {
      const url = new URL(anfrage.url, basisUrl);
      const upstream = await fetch(url);
      if (!upstream.ok) {
        antwort.writeHead(upstream.status).end();
        return;
      }
      const inhalt = this.neueVersion && neu.get(url.pathname);
      antwort.writeHead(200, {
        'content-type': upstream.headers.get('content-type') ?? 'application/octet-stream',
        'cache-control': 'no-store',
      });
      antwort.end(inhalt || Buffer.from(await upstream.arrayBuffer()));
    } catch (fehler) {
      antwort.writeHead(502).end(String(fehler));
    }
  });
  await new Promise((resolve) => this.versionsServer.listen(0, '127.0.0.1', resolve));
  const adresse = this.versionsServer.address();
  await installieren(this, `http://127.0.0.1:${adresse.port}`);
});

Given('eine synthetische Aufnahme wird in der IndexedDB-Warteschlange gespeichert', async function () {
  await this.seite.evaluate(async (id) => {
    const db = await new Promise((resolve, reject) => {
      const request = indexedDB.open('urinet-archiv', 1);
      request.onupgradeneeded = () => {
        if (!request.result.objectStoreNames.contains('warteschlange')) {
          request.result.createObjectStore('warteschlange', { keyPath: 'id' });
        }
      };
      request.onerror = () => reject(request.error);
      request.onsuccess = () => resolve(request.result);
    });
    try {
      const transaction = db.transaction('warteschlange', 'readwrite');
      transaction.objectStore('warteschlange').put({
        id,
        aufgenommen: '2026-12-01T10:00:00.000Z',
        seiten: [{
          original: new Blob(['synthetisches Original'], { type: 'image/jpeg' }),
          arbeitsfassung: new Blob(['synthetische Arbeitsfassung'], { type: 'image/jpeg' }),
        }],
        fehlversuche: 0,
        zustand: 'wartet',
        benutzer: 'test-benutzer',
        mandant: 'urinet',
      });
      await new Promise((resolve, reject) => {
        transaction.oncomplete = resolve;
        transaction.onerror = () => reject(transaction.error);
        transaction.onabort = () => reject(transaction.error);
      });
    } finally {
      db.close();
    }
  }, AUFNAHME_ID);
});

After(async function () {
  if (this.versionsServer) {
    await new Promise((resolve, reject) => this.versionsServer.close((fehler) => fehler ? reject(fehler) : resolve()));
  }
});

When('eine neue App-Version mit neuer Anleitung bereitsteht', { timeout: 150_000 }, async function () {
  this.neueVersion = true;
  await this.seite.evaluate(() =>
    navigator.serviceWorker.controller.postMessage({ action: 'CHECK_FOR_UPDATES', nonce: 20261121 }),
  );
  await this.seite.locator('[data-test=update-hinweis]').waitFor({ timeout: 120_000 });
});

async function pruefeVersion(seite, neu) {
  const version = await seite.evaluate(async () => ({
    app: await (await fetch('/index.html')).text(),
    anleitung: await (await fetch('/anleitung/erste-schritte.md')).text(),
  }));
  assert.equal(version.app.includes(APP_MARKER), neu);
  assert.equal(version.anleitung.includes(MARKER), neu);
}

Then('zeigt die PWA weiterhin die alte App und die alte Anleitung', async function () {
  await pruefeVersion(this.seite, false);
});

async function updateKnopfImZugänglichkeitsbaum(seite) {
  const sitzung = await seite.context().newCDPSession(seite);
  try {
    const { root } = await sitzung.send('DOM.getDocument');
    const { nodeId } = await sitzung.send('DOM.querySelector', {
      nodeId: root.nodeId,
      selector: '[data-test=update-hinweis] button',
    });
    const { nodes } = await sitzung.send('Accessibility.getPartialAXTree', { nodeId, fetchRelatives: false });
    return !nodes[0].ignored;
  } finally {
    await sitzung.detach();
  }
}

Then('ist der Updateknopf durch die Hilfe abgeschirmt', async function () {
  const hinweis = this.seite.locator('[data-test=update-hinweis]');
  const knopf = hinweis.locator('button');
  await knopf.evaluate((element) => {
    window.updateTestKlicks = 0;
    element.addEventListener('click', (ereignis) => {
      window.updateTestKlicks++;
      ereignis.stopImmediatePropagation();
    }, { capture: true });
  });
  assert.equal(await hinweis.evaluate((element) => element.inert), true);
  assert.equal(await updateKnopfImZugänglichkeitsbaum(this.seite), false);
  assert.equal(await knopf.evaluate((element) => {
    element.focus();
    return document.activeElement === element;
  }), false);
  const box = await knopf.boundingBox();
  assert.ok(box);
  await this.seite.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
  assert.equal(await this.seite.evaluate(() => window.updateTestKlicks), 0);
});

Then('ist der Updateknopf wieder bedienbar', async function () {
  const hinweis = this.seite.locator('[data-test=update-hinweis]');
  assert.equal(await hinweis.evaluate((element) => element.inert), false);
  assert.equal(await updateKnopfImZugänglichkeitsbaum(this.seite), true);
  await hinweis.locator('button').click();
  assert.equal(await this.seite.evaluate(() => window.updateTestKlicks), 1);
});

When('ich die neue App-Version aktiviere', async function () {
  // Die App aktiviert die Version und lädt dann die Seite neu (asynchron). Ohne Marke liefe waitForLoadState sofort
  // auf dem alten Dokument zurück und die nächste Abfrage träfe den Navigationswechsel.
  await this.seite.evaluate(() => { window.altesDokument = true; });
  await this.seite.locator('[data-test=update-hinweis] button').click();
  await this.seite.waitForFunction(() => !window.altesDokument, undefined, { timeout: 60_000, polling: 250 });
  await this.seite.waitForLoadState('load');
  await this.seite.waitForFunction(() => !!navigator.serviceWorker.controller, undefined, { timeout: 60_000, polling: 250 });
});

Then('zeigt die PWA die neue App und die neue Anleitung', async function () {
  await pruefeVersion(this.seite, true);
});

Then('die synthetische Aufnahme ist nach dem Neuladen noch in der IndexedDB-Warteschlange', async function () {
  const aufnahme = await this.seite.evaluate(async (id) => {
    const db = await new Promise((resolve, reject) => {
      const request = indexedDB.open('urinet-archiv', 1);
      request.onerror = () => reject(request.error);
      request.onsuccess = () => resolve(request.result);
    });
    try {
      const transaction = db.transaction('warteschlange', 'readonly');
      const eintrag = await new Promise((resolve, reject) => {
        const request = transaction.objectStore('warteschlange').get(id);
        request.onerror = () => reject(request.error);
        request.onsuccess = () => resolve(request.result);
      });
      if (!eintrag) return null;
      return {
        id: eintrag.id,
        aufgenommen: eintrag.aufgenommen,
        original: await eintrag.seiten[0].original.text(),
        arbeitsfassung: await eintrag.seiten[0].arbeitsfassung.text(),
      };
    } finally {
      db.close();
    }
  }, AUFNAHME_ID);
  assert.deepEqual(aufnahme, {
    id: AUFNAHME_ID,
    aufgenommen: '2026-12-01T10:00:00.000Z',
    original: 'synthetisches Original',
    arbeitsfassung: 'synthetische Arbeitsfassung',
  });
});
