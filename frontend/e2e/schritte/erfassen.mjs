// Handy-Erfassung der PWA (Aufgabe 3.7, Req 4.2–4.9): Chromium mit Fake-Kamera (synthetisches Y4M aus
// hilfen/testbild.mjs), mobilem Kontext und Offline-Schalter von Playwright. Der Scanner (OpenCV.js und jscanify im Web
// Worker) läuft echt. Erfolgreiche Uploads leitet Playwright mit anfrageWeiterleiten() aus hilfen/echtes-backend.mjs an
// das Archiv im Testmodus weiter; Dublette, 5xx, 4xx und 401 beantwortet es auf Wunsch des Szenarios selbst. Alle
// Bilder sind synthetisch, keine echten Belege.
import { After, Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { randomInt } from 'node:crypto';
import { rmSync } from 'node:fs';
import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import { chromium } from 'playwright';
import { archivAttrappe } from '../hilfen/archiv-attrappe.mjs';
import { anfrageWeiterleiten, direktLesen } from '../hilfen/echtes-backend.mjs';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';
import { BREITE, HOEHE, kameraVideo, png } from '../hilfen/testbild.mjs';
import { axeBefunde, darstellungAbwarten, farbschemaSetzen } from './gemeinsam.mjs';

const LANGE_KANTE = 2480;
const MOTIV_DATEI = { 'blatt.png': 'ein Blatt', 'leer.png': 'eine leere Fläche' };

/** Startet den Browser neu als Handy (390 × 844, Touch); mit Motiv filmt die Rückkamera dieses Bild. */
async function handy(welt, { motiv, serviceWorker = false, zeitzone = 'Europe/Zurich' }) {
  await welt.kontext?.close();
  if (welt.browser !== welt.standardBrowser) {
    await welt.browser?.close();
  }
  const args = [];
  welt.kennung = randomInt(2 ** 32);
  if (motiv) {
    welt.kamera = kameraVideo(motiv, welt.kennung);
    args.push(
      '--use-fake-device-for-media-stream',
      '--use-fake-ui-for-media-stream',
      `--use-file-for-fake-video-capture=${welt.kamera.datei}`,
    );
  }
  welt.browser = await chromium.launch({ args });
  welt.kontext = await welt.browser.newContext({
    locale: 'de-CH',
    timezoneId: zeitzone,
    viewport: { width: 390, height: 844 },
    deviceScaleFactor: 2,
    isMobile: true,
    hasTouch: true,
    permissions: motiv ? ['camera'] : [],
    // Service Worker nur für den Offline-Start; sonst liefen seine Anfragen an den Attrappen (page.route) vorbei
    serviceWorkers: serviceWorker ? 'allow' : 'block',
  });
  welt.seite = await welt.kontext.newPage();
  welt.archiv = undefined;
  welt.keycloak = undefined;
  welt.handy = {
    antworten: [],
    anfragen: [],
    fehler: null,
    ersteAufnahme: null,
    kamera: [],
    serviceWorker,
    uploads: [],
  };
  // Über eine Funktion des Kontexts, damit nichts verloren geht, wenn die Seite neu lädt (Anmeldung)
  await welt.kontext.exposeFunction('__handyMelden', (art, daten) => welt.handy[art].push(daten));
  await welt.kontext.addInitScript(mitschreiben);
  if (!serviceWorker) {
    await archivAttrappe(welt);
    await uploadsBeantworten(welt);
  }
}

// Im Browser: welche Kamera die App anfordert und welche Dateien sie im FormData sendet (Chromium gibt den Inhalt der
// Dateien nicht an Playwright heraus, siehe upload.mjs).
function mitschreiben() {
  const medien = navigator.mediaDevices;
  if (medien?.getUserMedia) {
    const anfordern = medien.getUserMedia.bind(medien);
    medien.getUserMedia = (vorgaben) => {
      void window.__handyMelden('kamera', JSON.parse(JSON.stringify(vorgaben)));
      return anfordern(vorgaben);
    };
  }
  const beschreiben = async (datei) => {
    let breite = null;
    let hoehe = null;
    try {
      const bild = await createImageBitmap(datei);
      [breite, hoehe] = [bild.width, bild.height];
      bild.close();
    } catch {
      // kein Bild
    }
    return { name: datei.name, typ: datei.type, groesse: datei.size, breite, hoehe };
  };
  const mitschreibenFormular = (inhalt) => {
    if (inhalt instanceof FormData && inhalt.getAll('dateien').length > 0) {
      void Promise.all([
        Promise.all(inhalt.getAll('dateien').map(beschreiben)),
        Promise.all(inhalt.getAll('arbeitsfassungen').map(beschreiben)),
      ]).then(([originale, arbeitsfassungen]) =>
        window.__handyMelden('uploads', {
          originale,
          arbeitsfassungen,
          zusammenfassen: inhalt.get('zusammenfassen') === 'true',
        }),
      );
    }
  };
  // HttpClient sendet je nach Anfrage über fetch oder XMLHttpRequest
  const senden = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function (inhalt) {
    mitschreibenFormular(inhalt);
    return senden.call(this, inhalt);
  };
  const holen = window.fetch;
  window.fetch = function (eingabe, optionen) {
    mitschreibenFormular(optionen?.body);
    return holen.call(this, eingabe, optionen);
  };
}

/**
 * Beantwortet bzw. leitet die Uploads weiter; jeder Versuch steht in welt.handy.anfragen. Status und Antwort kommen
 * zusammen, erst wenn der Körper gelesen ist: Das Ereignis «response» kommt mit den Headern, der Körper später, und ein
 * Schritt, der auf den Status wartet, darf keinen Eintrag ohne Antwort sehen. Zugeordnet wird über die Anfrage, nicht
 * über den letzten Eintrag.
 */
async function uploadsBeantworten(welt, ziel = welt.seite) {
  await ziel.route(`${basisUrl}/api/v1/dokumente`, async (route) => {
    const anfrage = route.request();
    if (anfrage.method() !== 'POST') {
      return route.fallback();
    }
    const eintrag = { status: null, antwort: null };
    welt.handy.anfragen.push(eintrag);
    try {
      assert.equal(
        await anfrage.headerValue('authorization'),
        `Bearer ${welt.keycloak.accessToken}`,
      );
      const vorgabe = welt.handy.antworten.shift();
      if (vorgabe) {
        const antwortErhalten = anfrage.response();
        await route.fulfill({
          status: vorgabe.status,
          contentType: vorgabe.status >= 400 ? 'application/problem+json' : 'application/json',
          body: JSON.stringify(vorgabe.body),
        });
        const antwort = await antwortErhalten;
        assert.ok(antwort, 'Der Browser hat keine Upload-Antwort erhalten.');
        await antwort.finished();
        eintrag.status = vorgabe.status;
        eintrag.antwort = vorgabe.body;
        return;
      }
      const antwortErhalten = anfrage.response();
      try {
        await anfrageWeiterleiten(route, welt.keycloak.benutzer);
      } catch (fehler) {
        welt.handy.fehler = fehler;
        return route.abort('failed');
      }
      try {
        const antwort = await antwortErhalten;
        assert.ok(antwort, 'Der Browser hat keine Upload-Antwort erhalten.');
        await antwort.finished();
        const koerper = await antwort.json().catch((fehler) => ({ unlesbar: String(fehler) }));
        Object.assign(eintrag, { status: antwort.status(), antwort: koerper });
      } catch (fehler) {
        welt.handy.fehler = fehler;
      }
    } catch (fehler) {
      welt.handy.fehler = fehler;
      return route.abort('failed');
    }
  });
}

After(function () {
  if (this.kamera) {
    rmSync(this.kamera.verzeichnis, { recursive: true, force: true });
  }
});

/** Wartet auf eine Bedingung; scheitert die Weiterleitung an das Archiv, kommt ihr Fehler statt eines Timeouts. */
async function warten(welt, bedingung, beschreibung, ms = 60_000) {
  for (const ende = Date.now() + ms; Date.now() < ende;) {
    if (welt.handy?.fehler) {
      throw welt.handy.fehler;
    }
    if (await bedingung()) {
      return;
    }
    await welt.seite.waitForTimeout(100);
  }
  throw new Error(`Zeitüberschreitung: ${beschreibung}`);
}

const seiten = (welt) => welt.seite.locator('[data-test=seite]');
const knopf = (welt, name) => welt.seite.getByRole('button', { name, exact: true });

Given(/^ein Handy, dessen Rückkamera «(.+)» filmt$/, { timeout: 60_000 }, async function (motiv) {
  await handy(this, { motiv });
});

Given(
  /^ein Handy mit installierter PWA, dessen Rückkamera «(.+)» filmt$/,
  { timeout: 190_000 },
  async function (motiv) {
    await handy(this, { motiv, serviceWorker: true });
    // Fremde Adressen (Keycloak) sofort ablehnen: Hängende Anfragen halten die App «instabil», und der Service Worker
    // registriert sich dann erst nach dem Fallback von 30 s (registerWhenStable:30000), auf dem CI-Runner mit Streuung.
    const origin = new URL(basisUrl).origin;
    await this.kontext.route('**/*', (route) =>
      route.request().url().startsWith(origin) ? route.continue() : route.abort('blockedbyclient'),
    );
    await this.seite.goto(basisUrl);
    // Installiert ist die PWA, wenn der Service Worker alle Dateien der Gruppe «app» vorgeladen hat (ngsw.json), auch
    // den Scanner (Worker) und die Seite «Erfassen»; er lädt sie nacheinander.
    const zustand = () =>
      this.seite.evaluate(async () => {
        const registrierung = await navigator.serviceWorker.getRegistration();
        const manifest = await (await fetch('/ngsw.json')).json();
        const app = manifest.assetGroups.find((gruppe) => gruppe.name === 'app');
        const geladen = new Set();
        for (const name of (await caches.keys()).filter((n) => n.endsWith(':assets:app:cache'))) {
          for (const anfrage of await (await caches.open(name)).keys()) {
            geladen.add(new URL(anfrage.url).pathname);
          }
        }
        return {
          aktiv: !!registrierung?.active,
          zustand: registrierung?.active?.state ?? registrierung?.installing?.state ?? registrierung?.waiting?.state,
          fehlend: app.urls.filter((url) => !geladen.has(url)),
        };
      });
    try {
      await this.seite.waitForFunction(
        async () => {
          const registrierung = await navigator.serviceWorker.getRegistration();
          if (!registrierung?.active) {
            return false;
          }
          const manifest = await (await fetch('/ngsw.json')).json();
          const app = manifest.assetGroups.find((gruppe) => gruppe.name === 'app');
          for (const name of (await caches.keys()).filter((n) => n.endsWith(':assets:app:cache'))) {
            const geladen = (await (await caches.open(name)).keys()).map(
              (anfrage) => new URL(anfrage.url).pathname,
            );
            if (app.urls.every((url) => geladen.includes(url))) {
              return true;
            }
          }
          return false;
        },
        undefined,
        { timeout: 110_000, polling: 500 },
      );
    } catch (fehler) {
      const stand = await zustand().catch((e) => ({ diagnoseFehler: String(e) }));
      throw new Error(`PWA nicht installiert: ${JSON.stringify(stand)}; ${fehler.message}`);
    }
    // Nach dem ersten Laden kann die Seite noch nicht vom aktiven Service Worker kontrolliert sein.
    await this.seite.reload();
    // Auf dem CI-Runner bleibt die Seite nach dem Reload gelegentlich unkontrolliert (Service Worker noch beim
    // Aktivieren); ein weiterer Reload behebt das, statt 110 s ergebnislos zu warten.
    let kontrolliert = false;
    for (let versuch = 0; versuch < 5 && !kontrolliert; versuch += 1) {
      kontrolliert = await this.seite
        .waitForFunction(() => !!navigator.serviceWorker.controller, undefined, { timeout: 15_000, polling: 250 })
        .then(() => true, () => false);
      if (!kontrolliert) {
        await this.seite.reload();
      }
    }
    if (!kontrolliert) {
      throw new Error('PWA nicht kontrolliert: Der Service Worker steuert die Seite auch nach mehreren Reloads nicht');
    }
  },
);

Given(
  /^ein Handy in der Zeitzone «(.+)», dessen Rückkamera «(.+)» filmt$/,
  { timeout: 60_000 },
  async function (zeitzone, motiv) {
    await handy(this, { motiv, zeitzone });
  },
);

Given('ein Handy ohne Kamera', { timeout: 60_000 }, async function () {
  await handy(this, {});
});

Given('die Uhr des Handys lässt sich vorstellen', async function () {
  await this.kontext.clock.install();
  await this.seite.evaluate(() => {
    window.__uploadWartezeiten = [];
    const original = window.setTimeout;
    window.setTimeout = function (callback, verzug, ...argumente) {
      const id = original(callback, verzug, ...argumente);
      // Nur den Timer der Warteschlange erfassen, nicht etwa die Token-Erneuerung.
      if (typeof callback === 'function' && /this\s*\.\s*verarbeiten\s*\(/.test(callback.toString())) {
        window.__uploadWartezeiten.push(verzug);
      }
      return id;
    };
  });
});

Given(
  /^das Archiv antwortet auf (?:den nächsten Upload|die nächsten (\d+) Uploads) mit Status (\d+)$/,
  function (anzahl, status) {
    for (let i = 0; i < Number(anzahl ?? 1); i++) {
      this.handy.antworten.push({
        status: Number(status),
        body: { status: Number(status), title: 'Fehler' },
      });
    }
  },
);

Given(
  /^das Archiv lehnt den nächsten Upload mit Status (\d+) und der Meldung «(.+)» ab$/,
  function (status, detail) {
    this.handy.antworten.push({
      status: Number(status),
      body: { status: Number(status), title: 'Abgelehnt', detail, fehlercode: 'ANFRAGE_UNGUELTIG' },
    });
  },
);

Given('das Archiv meldet den nächsten Upload als Dublette', function () {
  this.handy.antworten.push({
    status: 202,
    body: [
      {
        datei: 'Aufnahme',
        status: 'DUBLETTE',
        vorhandenId: '00000000-0000-0000-0000-000000000001',
      },
    ],
  });
});

Given(
  /^die Uhr des Handys steht auf dem (\d{2})\.(\d{2})\.(\d{4}) um (\d{2}):(\d{2}) Uhr in Zürich$/,
  async function (t, m, j, h, min) {
    // Ortszeit Zürich in UTC umrechnen: Versatz der Zeitzone zum Zeitpunkt selbst (Sommer- oder Winterzeit)
    const alsUtc = Date.UTC(Number(j), Number(m) - 1, Number(t), Number(h), Number(min));
    const teile = Object.fromEntries(
      new Intl.DateTimeFormat('en-US', {
        timeZone: 'Europe/Zurich',
        hourCycle: 'h23',
        year: 'numeric',
        month: 'numeric',
        day: 'numeric',
        hour: 'numeric',
        minute: 'numeric',
      })
        .formatToParts(alsUtc)
        .map(({ type, value }) => [type, Number(value)]),
    );
    const versatz =
      Date.UTC(teile.year, teile.month - 1, teile.day, teile.hour, teile.minute) - alsUtc;
    await this.kontext.clock.install({ time: alsUtc - versatz });
  },
);

When(/^die Uhr des Handys (\d+) Minuten vorrückt$/, async function (minuten) {
  await this.kontext.clock.fastForward(Number(minuten) * 60_000);
});

When('das Handy offline ist', async function () {
  // Laufende Ladevorgänge (Scanner) erst beenden lassen, wie auf dem Handy mit Service Worker
  await this.seite.waitForLoadState('networkidle');
  await this.kontext.setOffline(true);
});

When('ich schalte das Handy nach der PWA-Installation offline', async function () {
  assert.equal(
    await this.seite.evaluate(() => Boolean(navigator.serviceWorker.controller)),
    true,
    'Die PWA wird vor dem Offline-Schalten nicht vom Service Worker kontrolliert',
  );
  await this.kontext.setOffline(true);
  await this.seite.locator('[data-test=offline-hinweis]').waitFor();
});

When('das Handy wieder online ist', { timeout: 60_000 }, async function () {
  const offlineHinweis = this.seite.locator('[data-test=offline-hinweis]');
  await offlineHinweis.waitFor({ state: 'visible' });
  await this.kontext.setOffline(false);
  if (this.handy?.serviceWorker) {
    // Nach dem Offline-Teil übernimmt die Kontext-Attrappe die API-Anfragen des Service Workers.
    await archivAttrappe(this, this.kontext);
    await uploadsBeantworten(this, this.kontext);
  }
  await offlineHinweis.waitFor({ state: 'detached' });
});

When('ich die Seite neu lade', async function () {
  await this.seite.reload();
});

When('ich auf den Link «Ohne Verbindung erfassen» tippe', async function () {
  await this.seite.getByRole('link', { name: 'Ohne Verbindung erfassen', exact: true }).click();
});

When(/^ich (\d+) Seiten? aufnehme$/, { timeout: 60_000 }, async function (anzahl) {
  const ausloeser = knopf(this, 'Seite aufnehmen');
  await ausloeser.waitFor();
  const vorher = await seiten(this).count();
  for (let i = 1; i <= Number(anzahl); i++) {
    this.handy.ersteAufnahme ??= new Date();
    const video = this.seite.locator('video');
    const bildzeit = await video.evaluate((element) => element.currentTime);
    await ausloeser.click();
    await seiten(this)
      .nth(vorher + i - 1)
      .waitFor();
    await this.seite.waitForFunction(
      (start) => {
        const kamera = document.querySelector('video');
        return kamera && kamera.currentTime >= start + 0.2;
      },
      bildzeit,
    );
  }
});

When(/^ich das Foto «(.+)» wähle$/, async function (name) {
  const motiv = MOTIV_DATEI[name];
  assert.ok(motiv, `unbekanntes Testbild ${name}`);
  this.handy.ersteAufnahme ??= new Date();
  await this.seite
    .locator('input[type=file][capture=environment]')
    .setInputFiles({ name, mimeType: 'image/png', buffer: png(motiv, this.kennung) });
});

When('ich ein JPEG mit grossen Metadaten und ein grosses WebP wähle', { timeout: 60_000 }, async function () {
  const eingabe = this.seite.locator('input[type=file][capture=environment]');
  await eingabe.waitFor({ state: 'attached' });
  const groessen = await eingabe.evaluate(async (eingabe) => {
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 1024;
    const kontext = canvas.getContext('2d');
    const raster = kontext.createImageData(1024, 1024);
    for (let i = 0; i < raster.data.length; i += 65_536) {
      crypto.getRandomValues(raster.data.subarray(i, i + 65_536));
    }
    for (let i = 0; i < raster.data.length; i += 4) {
      raster.data[i + 3] = 255;
    }
    kontext.putImageData(raster, 0, 0);
    const erzeugen = (typ, qualitaet) =>
      new Promise((resolve) => canvas.toBlob(resolve, typ, qualitaet));
    const jpeg = await erzeugen('image/jpeg', 0.6);
    const app = new Uint8Array(65_537);
    app.set([0xff, 0xe1, 0xff, 0xff]);
    const jpegMitMetadaten = new Blob(
      [jpeg.slice(0, 2), ...Array.from({ length: 17 }, () => app), jpeg.slice(2)],
      { type: 'image/jpeg' },
    );
    const webp = new Uint8Array(await (await erzeugen('image/webp', 1)).arrayBuffer());
    const ansicht = new DataView(webp.buffer);
    let chunk;
    for (let offset = 12; offset + 8 <= webp.length;) {
      const laenge = ansicht.getUint32(offset + 4, true);
      if (String.fromCharCode(...webp.subarray(offset, offset + 4)) === 'VP8L') {
        chunk = webp.slice(offset, offset + 8 + laenge + laenge % 2);
        break;
      }
      offset += 8 + laenge + laenge % 2;
    }
    if (!chunk || chunk.length <= 1024 * 1024) {
      throw new Error('Das synthetische WebP enthält keinen grossen VP8L-Chunk');
    }
    const riff = new Uint8Array([0x52, 0x49, 0x46, 0x46, 0, 0, 0, 0, 0x57, 0x45, 0x42, 0x50]);
    new DataView(riff.buffer).setUint32(4, 4 + chunk.length, true);
    const webpOhneVp8x = new Blob([riff, chunk], { type: 'image/webp' });
    const dateien = [jpegMitMetadaten, webpOhneVp8x];
    for (const datei of dateien) {
      const bild = await createImageBitmap(datei);
      if (bild.width !== 1024 || bild.height !== 1024) {
        throw new Error('Synthetisches Bild hat unerwartete Abmessungen');
      }
      bild.close();
    }
    const auswahl = new DataTransfer();
    dateien.forEach((datei, i) => auswahl.items.add(new File([datei], i ? 'gross.webp' : 'metadaten.jpg', { type: datei.type })));
    eingabe.files = auswahl.files;
    eingabe.dispatchEvent(new Event('change', { bubbles: true }));
    return dateien.map((datei) => datei.size);
  });
  assert.ok(groessen.every((groesse) => groesse > 1024 * 1024));
  assert.ok(groessen.reduce((summe, groesse) => summe + groesse, 0) < 10 * 1024 * 1024);
});

Then('die beiden gewählten Bilder zugeschnitten sind', { timeout: 60_000 }, async function () {
  for (const nr of [1, 2]) {
    await seiten(this).nth(nr - 1).getByRole('img', { name: `Vorschau Seite ${nr}` }).waitFor({ timeout: 55_000 });
  }
});

When(/^ich die Ecke oben links von Seite (\d+) nach rechts schiebe$/, async function (nr) {
  await knopf(this, `Zuschnitt Seite ${nr} anpassen`).click();
  const ecke = this.seite.getByRole('button', { name: 'Ecke oben links', exact: true });
  await ecke.focus();
  for (let i = 0; i < 4; i++) {
    await ecke.press('Shift+ArrowRight');
  }
  await knopf(this, 'Zuschnitt übernehmen').click();
});

When(/^ich Seite (\d+) verwerfe$/, async function (nr) {
  await knopf(this, `Seite ${nr} verwerfen`).click();
});

When('ich die Erfassung abschliesse', { timeout: 60_000 }, async function () {
  const abschliessen = knopf(this, 'Erfassung abschliessen');
  await warten(this, () => abschliessen.isEnabled(), 'Seiten zugeschnitten', 50_000);
  await abschliessen.click();
});

When(
  'die Wartezeit bis zum nächsten Versuch verstrichen ist',
  { timeout: 60_000 },
  async function () {
    const vorher = this.handy.anfragen.length;
    await warten(
      this,
      () => this.seite.evaluate((verzug) => window.__uploadWartezeiten.includes(verzug), vorher * 30_000),
      `Wiederholungstimer nach Versuch ${vorher}`,
      50_000,
    );
    await this.kontext.clock.fastForward('03:00');
    await warten(this, () => this.handy.anfragen.length > vorher, 'neuer Upload-Versuch');
  },
);

Then('hat die App die Rückkamera geöffnet', async function () {
  await this.seite.locator('video').waitFor();
  const angefordert = this.handy.kamera;
  assert.ok(angefordert.length > 0, 'keine Kamera angefordert');
  assert.deepEqual(
    angefordert.map((vorgaben) => JSON.stringify(vorgaben.video?.facingMode)),
    angefordert.map(() => JSON.stringify({ ideal: 'environment' })),
  );
});

Then(/^zeigt Seite (\d+) «(.+)»$/, { timeout: 60_000 }, async function (nr, hinweis) {
  const seite = seiten(this).nth(Number(nr) - 1);
  await seite.getByText(hinweis, { exact: true }).waitFor({ timeout: 55_000 });
  await seite.getByRole('img', { name: `Vorschau Seite ${nr}` }).waitFor();
});

Then(/^sehe ich (\d+) Seiten?$/, async function (anzahl) {
  await warten(
    this,
    async () => (await seiten(this).count()) === Number(anzahl),
    `${anzahl} Seiten`,
    10_000,
  );
});

Then(
  /^hat das Archiv (keinen|einen|\d+) Upload-Versuche? erhalten$/,
  { timeout: 70_000 },
  async function (anzahl) {
    const erwartet = { keinen: 0, einen: 1 }[anzahl] ?? Number(anzahl);
    try {
      await warten(
        this,
        () => this.handy.anfragen.length >= erwartet,
        `${erwartet} Upload-Versuche`,
        30_000,
      );
      await warten(
        this,
        () => this.handy.anfragen.slice(0, erwartet).every((anfrage) => anfrage.status !== null),
        `Antworten auf ${erwartet} Upload-Versuche`,
        30_000,
      );
    } catch (fehler) {
      const meldung = await this.seite.locator('[data-test=erfassung-meldung]').textContent().catch(() => null);
      throw new Error(
        `${fehler instanceof Error ? fehler.message : String(fehler)}; Upload-Antworten: ${JSON.stringify(
          this.handy.anfragen.map((anfrage) => anfrage.status),
        )}; online: ${await this.seite.evaluate(() => navigator.onLine)}; Meldung: ${meldung ?? 'keine'}`,
        { cause: fehler },
      );
    }
    await darstellungAbwarten(this.seite);
    assert.equal(this.handy.anfragen.length, erwartet);
  },
);

Then(
  /^hat das Archiv eine Erfassung mit (\d+) Seiten? als ein Dokument angelegt$/,
  { timeout: 120_000 },
  async function (anzahl) {
    await warten(
      this,
      () => this.handy.anfragen.some((a) => a.status === 202),
      'Upload angenommen',
      110_000,
    );
    const anfrage = this.handy.anfragen.find((a) => a.status === 202);
    assert.ok(
      Array.isArray(anfrage.antwort) && anfrage.antwort.length > 0,
      JSON.stringify(anfrage.antwort),
    );
    const ids = new Set(anfrage.antwort.map((e) => e.id));
    assert.deepEqual(
      anfrage.antwort.map((e) => e.status),
      anfrage.antwort.map(() => 'NEU'),
    );
    assert.equal(ids.size, 1, 'mehr als ein Dokument');
    // Alle Versuche senden denselben Eintrag; der zuletzt beschriebene ist der angenommene
    await warten(this, () => this.handy.uploads.length > 0, 'Upload beschrieben', 10_000);
    const upload = this.handy.uploads.at(-1);
    assert.equal(upload.originale.length, Number(anzahl));
    assert.equal(upload.arbeitsfassungen.length, Number(anzahl));
    assert.equal(upload.zusammenfassen, true);
    this.handy.upload = upload;
  },
);

Then(
  /^tragen die Originale den Namen «Aufnahme TT.MM.JJJJ HH:MM» der ersten Aufnahme$/,
  function () {
    const zeit = new Intl.DateTimeFormat('de-CH', {
      timeZone: 'Europe/Zurich',
      day: '2-digit',
      month: '2-digit',
      year: 'numeric',
      hour: '2-digit',
      minute: '2-digit',
    });
    const erste = this.handy.ersteAufnahme.getTime();
    // Die erste Aufnahme liegt zwischen dem Tippen und einigen Sekunden danach
    const moeglich = [0, 30_000].map(
      (ms) => `Aufnahme ${zeit.format(erste + ms).replace(',', '')}`,
    );
    for (const original of this.handy.upload.originale) {
      assert.match(original.name, /^Aufnahme \d{2}\.\d{2}\.\d{4} \d{2}:\d{2}$/);
      assert.ok(moeglich.includes(original.name), `${original.name} nicht in ${moeglich}`);
    }
  },
);

Then(/^speichert das Archiv den Dateinamen «(.+)»$/, async function (name) {
  for (const original of this.handy.upload.originale) {
    assert.equal(original.name, name);
  }
  const [{ id }] = this.handy.anfragen.find((a) => a.status === 202).antwort;
  const {
    rollen: [rolle],
    mandant,
  } = this.keycloak.benutzer;
  assert.equal((await direktLesen(rolle, mandant, id)).dateiname, name);
});

Then('sind die Originale die unbearbeiteten Aufnahmen', function () {
  for (const original of this.handy.upload.originale) {
    assert.deepEqual([original.breite, original.hoehe], [BREITE, HOEHE]);
  }
});

Then(
  /^sind die Arbeitsfassungen zugeschnittene JPEG mit (\d+) Pixeln an der langen Kante$/,
  function (kante) {
    assert.equal(Number(kante), LANGE_KANTE);
    this.handy.upload.arbeitsfassungen.forEach((fassung, i) => {
      assert.equal(fassung.typ, 'image/jpeg');
      assert.match(fassung.name, new RegExp(`^Aufnahme .+ Seite ${i + 1}\\.jpg$`));
      assert.equal(Math.max(fassung.breite, fassung.hoehe), LANGE_KANTE);
      // Das Blatt steht hochkant im querformatigen Kamerabild: zugeschnitten ist die Fassung hochkant
      assert.ok(fassung.hoehe > fassung.breite, `${fassung.breite} × ${fassung.hoehe}`);
    });
  },
);

Then(
  /^sehe ich die Erfassung unter «Nicht hochgeladen» mit der Meldung «(.+)»$/,
  { timeout: 60_000 },
  async function (meldung) {
    const eintrag = this.seite.locator('[data-test=fehlerhaft]');
    await eintrag
      .locator('[data-test=meldung]')
      .getByText(meldung, { exact: true })
      .waitFor({ timeout: 55_000 });
    await eintrag.getByRole('button', { name: 'Erneut versuchen', exact: true }).waitFor();
  },
);

Then('sehe ich nichts unter «Nicht hochgeladen»', async function () {
  await warten(
    this,
    async () => (await this.seite.locator('[data-test=fehlerhaft]').count()) === 0,
    'keine fehlerhaften',
    30_000,
  );
});

Then(/^zeigt der Zähler «(.+)»$/, { timeout: 120_000 }, async function (text) {
  const zaehler = this.seite.locator('[data-test=wartet]');
  await warten(
    this,
    async () => (await zaehler.textContent())?.trim() === text,
    `Zähler «${text}»`,
    110_000,
  );
});

Then(/^fragt die App nach den Aufnahmen anderer Benutzer: «(.+)»$/, async function (text) {
  const frage = this.seite.locator('[data-test=fremde-frage]');
  await frage.waitFor({ timeout: 30_000 });
  assert.ok((await frage.innerText()).includes(text), await frage.innerText());
  // Anzahl und Zeitpunkt, aber weder Benutzernamen noch Inhalte
  assert.equal(await frage.locator('img').count(), 0);
  assert.match(await frage.locator('[data-test=fremde-zeitpunkte]').innerText(), /\d{2}\.\d{2}\.\d{4} \d{2}:\d{2}/);
});

Then(/^fragt die App nach Aufnahmen ohne Zuordnung: «(.+)»$/, async function (text) {
  const frage = this.seite.locator('[data-test=unzugeordnet-frage]');
  await frage.waitFor({ timeout: 30_000 });
  assert.ok((await frage.innerText()).includes(text), await frage.innerText());
  assert.equal(await frage.locator('img').count(), 0);
  assert.match(
    await frage.locator('[data-test=unzugeordnet-zeitpunkte]').innerText(),
    /\d{2}\.\d{2}\.\d{4} \d{2}:\d{2}/,
  );
});

Then(
  /^ist die Frage nach Aufnahmen ohne Zuordnung bei 375 und 1280 px in beiden Farbschemata barrierefrei$/,
  { timeout: 120_000 },
  async function () {
    const bildordner = process.env.KBQANEU_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });
    const frage = this.seite.locator('[data-test=unzugeordnet-frage]');
    assert.equal(await frage.getAttribute('aria-live'), 'polite');
    assert.equal(await frage.getAttribute('aria-atomic'), 'true');

    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        return (
          navigation &&
          !navigation.classList.contains('mat-drawer-animating') &&
          (viewport < 960 || navigation.classList.contains('mat-drawer-opened'))
        );
      }, breite);

      for (const [schema, farbschema] of [
        ['hell', 'light'],
        ['dunkel', 'dark'],
      ]) {
        await farbschemaSetzen(this.seite, farbschema);
        const ueberlauf = await this.seite.evaluate(() =>
          [document.documentElement, document.querySelector('mat-sidenav-content')].some(
            (element) => element.scrollWidth > element.clientWidth,
          ),
        );
        const befunde = await axeBefunde(this.seite, null);
        assert.equal(ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
        assert.deepEqual(befunde, [], `${schema}, ${breite}px: ${JSON.stringify(befunde)}`);
        if (bildordner) {
          await this.seite.screenshot({
            path: join(bildordner, `aufnahmen-ohne-zuordnung-${breite}-${schema}.png`),
            fullPage: true,
            animations: 'disabled',
          });
        }
      }

      await this.seite.evaluate(() => {
        if (document.activeElement instanceof HTMLElement) document.activeElement.blur();
      });
      const knoepfe = ['[data-test=unzugeordnet-uebernehmen]', '[data-test=unzugeordnet-ablehnen]'];
      const fokussiert = new Set();
      for (let i = 0; i < 80 && fokussiert.size < knoepfe.length; i++) {
        await this.seite.keyboard.press('Tab');
        for (const selector of knoepfe) {
          if (fokussiert.has(selector)) continue;
          const knopf = this.seite.locator(selector);
          if (await knopf.evaluate((element) => element === document.activeElement)) {
            const fokusSichtbar = await knopf.evaluate((element) => {
              const stil = getComputedStyle(element);
              return element.matches(':focus-visible') && stil.outlineStyle !== 'none'
                && Number.parseFloat(stil.outlineWidth) >= 2;
            });
            assert.equal(fokusSichtbar, true, `${selector}: Tastaturfokus ist nicht sichtbar`);
            fokussiert.add(selector);
          }
        }
      }
      assert.equal(fokussiert.size, knoepfe.length, 'Aktionen sind nicht mit der Tabulatortaste erreichbar');
    }
  },
);
When('ich die Aufnahmen übernehme', { timeout: 60_000 }, async function () {
  await this.seite.locator('[data-test=unzugeordnet-uebernehmen]').click();
  await warten(
    this,
    async () => (await this.seite.locator('[data-test=erfassung-meldung]').textContent()) === 'Die Aufnahmen wurden Ihrem Konto zugeordnet.',
    'Bestätigung der Übernahme',
    50_000,
  );
});

When('ich die Aufnahmen ablehne', async function () {
  await this.seite.locator('[data-test=unzugeordnet-ablehnen]').click();
});

Then('fragt die App nicht nach Aufnahmen anderer Benutzer', async function () {
  await this.seite.locator('[data-test=wartet]').waitFor();
  // Nach «Behalten» oder «Endgültig löschen» verschwindet die Karte erst nach dem nächsten Rendern
  await warten(
    this,
    async () => (await this.seite.locator('[data-test=fremde-frage]').count()) === 0,
    'keine Frage nach Aufnahmen anderer Benutzer',
    15_000,
  );
});

Then(/^sehe ich die Rückfrage «(.+)»$/, async function (text) {
  await this.seite.getByRole('alert').filter({ hasText: text }).waitFor({ timeout: 30_000 });
});

Then(/^liegen (\d+) Erfassung(?:en)? im lokalen Speicher$/, { timeout: 60_000 }, async function (anzahl) {
  const zaehlen = () =>
    this.seite.evaluate(
      () =>
        new Promise((fertig, fehler) => {
          const offen = indexedDB.open('urinet-archiv');
          offen.onerror = () => fehler(offen.error);
          offen.onsuccess = () => {
            const db = offen.result;
            if (!db.objectStoreNames.contains('warteschlange')) {
              db.close();
              fertig(0);
              return;
            }
            const zaehler = db.transaction('warteschlange').objectStore('warteschlange').count();
            zaehler.onsuccess = () => {
              db.close();
              fertig(zaehler.result);
            };
            zaehler.onerror = () => fehler(zaehler.error);
          };
        }),
    );
  await warten(this, async () => (await zaehlen()) === Number(anzahl), `${anzahl} Erfassungen im Speicher`, 30_000);
});

async function warteschlangenInhalt(seite) {
  return seite.evaluate(async () => {
    const eintraege = await new Promise((resolve, reject) => {
      const offen = indexedDB.open('urinet-archiv');
      offen.onerror = () => reject(offen.error);
      offen.onsuccess = () => {
        const db = offen.result;
        const anfrage = db.transaction('warteschlange').objectStore('warteschlange').getAll();
        anfrage.onerror = () => { db.close(); reject(anfrage.error); };
        anfrage.onsuccess = () => { db.close(); resolve(anfrage.result); };
      };
    });
    const hash = async (blob) => {
      if (!(blob instanceof Blob) || blob.size === 0) throw new Error('Aufnahme-Blob fehlt');
      return Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256', await blob.arrayBuffer())));
    };
    return Promise.all(eintraege.map(async (e) => ({
      id: e.id, benutzer: e.benutzer, mandant: e.mandant, zustand: e.zustand,
      seiten: await Promise.all(e.seiten.map(async (s) => ({
        original: await hash(s.original), arbeitsfassung: await hash(s.arbeitsfassung),
      }))),
    })));
  });
}

Then(/^enthält der lokale Speicher (\d+) wartende und (\d+) fehlerhafte eigene Aufnahmen sowie (\d+) fremde Aufnahmen$/, async function (wartend, fehlerhaft, fremd) {
  const inhalt = await warteschlangenInhalt(this.seite);
  const benutzer = this.keycloak.benutzer;
  const eigene = inhalt.filter((e) => e.benutzer === benutzer.id && e.mandant === benutzer.mandant);
  const andere = inhalt.filter((e) => e.benutzer !== benutzer.id || e.mandant !== benutzer.mandant);
  assert.equal(eigene.filter((e) => e.zustand === 'wartet').length, Number(wartend));
  assert.equal(eigene.filter((e) => e.zustand === 'fehlerhaft').length, Number(fehlerhaft));
  assert.equal(andere.length, Number(fremd));
  assert.ok(inhalt.every((e) => e.seiten.length > 0));
  this.gemerkteAufnahmen = { eigene, andere };
});

Then('sind die gemerkten eigenen und fremden Aufnahmen mit ihren Blobs unverändert', async function () {
  const inhalt = await warteschlangenInhalt(this.seite);
  assert.deepEqual(inhalt, [...this.gemerkteAufnahmen.eigene, ...this.gemerkteAufnahmen.andere]);
});

Then('sind die gemerkten eigenen Aufnahmen samt Blobs gelöscht und die fremden unverändert', async function () {
  const inhalt = await warteschlangenInhalt(this.seite);
  assert.deepEqual(inhalt, this.gemerkteAufnahmen.andere);
});
