// Upload-Seite gegen das echte Backend (Aufgabe 2.4): Die Anfragen der PWA an POST /api/v1/dokumente leitet
// Playwright mit weiterleiten() aus hilfen/echtes-backend.mjs an das Archiv im Testmodus weiter und tauscht dabei das
// Token der Keycloak-Attrappe gegen ein echtes Token desselben Testbenutzers. Die Dateien sind synthetisch, keine
// echten Belege.
import { After, Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { mkdir } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { axeBefunde, farbschemaSetzen, mobilesMenue } from './gemeinsam.mjs';
import {
  direktHochladen,
  echteDokumente,
  inhalt,
  statusSetzen,
  weiterleiten,
} from '../hilfen/echtes-backend.mjs';

const MIME = {
  pdf: 'application/pdf',
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  heic: 'image/heic',
  tif: 'image/tiff',
  tiff: 'image/tiff',
  txt: 'text/plain',
};

function zustand(welt) {
  welt.upload ??= { inhalte: new Map() };
  return welt.upload;
}

/** Dateien mit dem Inhalt aus dem Szenario oder nach Endung; dieselbe Datei behält im Szenario ihren Inhalt. */
function dateien(welt, liste) {
  const { inhalte } = zustand(welt);
  return liste.split(', ').map((name) => {
    if (!inhalte.has(name)) {
      inhalte.set(name, inhalt(name));
    }
    return {
      name,
      mimeType: MIME[name.split('.').pop().toLowerCase()] ?? 'application/octet-stream',
      buffer: inhalte.get(name),
    };
  });
}

/** Leitet Uploads, Suche und Statusabfragen der Upload-Fortschrittsanzeige an das Archiv weiter. */
async function uploadsWeiterleiten(welt) {
  if (welt.weiterleitung) {
    return;
  }
  welt.apiAntworten = [];
  welt.seite.on('response', (antwort) => {
    const pfad = new URL(antwort.url()).pathname;
    if (pfad.startsWith('/api/')) {
      welt.apiAntworten.push({ pfad, status: antwort.status() });
    }
  });
  await welt.seite.addInitScript(formularMitschreiben);
  await welt.seite.evaluate(formularMitschreiben);
  await weiterleiten(welt, {
    passt: (anfrage) => {
      const methode = anfrage.method();
      const pfad = new URL(anfrage.url()).pathname;
      return (methode === 'POST' && pfad === '/api/v1/dokumente')
        || (methode === 'POST' && /^\/api\/v1\/dokumente\/[0-9a-f-]+\/bestaetigen$/i.test(pfad))
        || (methode === 'GET' && (pfad === '/api/v1/dokumente'
          || pfad === '/api/v1/eingangskorb'
          || pfad === '/api/v1/dokumentarten'
          || pfad.startsWith('/api/v1/steuer/uebersicht')
          || pfad === '/api/v1/dubletten/beziehungen'
          || /^\/api\/v1\/dokumente\/[0-9a-f-]+(?:\/datei)?$/i.test(pfad)));
    },
    merken: async (anfrage) => anfrage.method() === 'POST'
      ? (await welt.seite.evaluate(() => window.__archivUploads?.shift())) ?? { namen: [], zusammenfassen: false }
      : {},
  });
}

// Chromium gibt den Inhalt von Dateien aus dem Dateisystem nicht an Playwright heraus (postDataBuffer bleibt leer);
// darum hält die Seite selbst fest, welche Felder die PWA im FormData an XMLHttpRequest.send übergibt.
function formularMitschreiben() {
  if (window.__archivUploads) {
    return;
  }
  window.__archivUploads = [];
  const mitschreiben = (inhalt) => {
    if (inhalt instanceof FormData) {
      window.__archivUploads.push({
        namen: inhalt.getAll('dateien').map((datei) => datei.name),
        zusammenfassen: inhalt.get('zusammenfassen') === 'true',
      });
    }
  };
  const senden = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function (inhalt) {
    mitschreiben(inhalt);
    return senden.call(this, inhalt);
  };
  const holen = window.fetch;
  window.fetch = function (eingabe, optionen) {
    mitschreiben(optionen?.body);
    return holen.call(this, eingabe, optionen);
  };
}

/** Wartet auf das Ergebnis der Upload-Seite; scheitert die Weiterleitung, kommt ihr Fehler statt eines Timeouts. */
async function ergebnisAbwarten(welt) {
  const ueberschrift = welt.seite.getByRole('heading', { name: 'Ergebnis je Datei' });
  try {
    await ueberschrift.waitFor({ state: 'visible', timeout: 120_000 });
  } catch (fehler) {
    if (welt.weiterleitung?.fehler) {
      throw welt.weiterleitung.fehler;
    }
    throw fehler;
  }
  return ueberschrift;
}

After(function () {
  if (this.upload?.verzeichnis) {
    rmSync(this.upload.verzeichnis, { recursive: true, force: true });
  }
});

Given('die API meldet die Sitzung als abgelaufen', async function () {
  await uploadsWeiterleiten(this);
  this.weiterleitung.sitzungAbgelaufen = true;
});

Given(/^die Datei «(.+)» ist (ein Text|leer|abgeschnitten|grösser als 50 MB)$/, function (name, art) {
  zustand(this).inhalte.set(name, inhalt(name, art));
});

Given(/^«(.+)» im Mandanten «(.+)» hat die Datei «(.+)» schon hochgeladen$/, async function (rolle, mandant, name) {
  const [ergebnis] = await direktHochladen(rolle, mandant, dateien(this, name));
  assert.equal(ergebnis.status, 'NEU', JSON.stringify(ergebnis));
  echteDokumente(this).set(name, ergebnis.id);
});

When(/^ich die Dateien «(.+)» auswähle$/, async function (liste) {
  await uploadsWeiterleiten(this);
  // Playwright nimmt Puffer nur bis 50 MB an; darum gehen die Dateien über ein temporäres Verzeichnis. Chromium liest
  // sie erst beim Senden, das Verzeichnis bleibt darum bis zum Ende des Szenarios (After).
  const upload = zustand(this);
  upload.verzeichnis ??= mkdtempSync(join(tmpdir(), 'archiv-e2e-'));
  const pfade = dateien(this, liste).map((datei) => {
    const pfad = join(upload.verzeichnis, datei.name);
    writeFileSync(pfad, datei.buffer);
    return pfad;
  });
  await this.seite.locator('input[type=file]').setInputFiles(pfade);
});

When(/^ich die Dateien «(.+)» in die Ablage ziehe$/, async function (liste) {
  await uploadsWeiterleiten(this);
  const daten = dateien(this, liste).map((d) => ({ name: d.name, typ: d.mimeType, inhalt: d.buffer.toString('base64') }));
  const uebertragung = await this.seite.evaluateHandle((liste) => {
    const dt = new DataTransfer();
    for (const d of liste) {
      const bytes = Uint8Array.from(atob(d.inhalt), (zeichen) => zeichen.charCodeAt(0));
      dt.items.add(new File([bytes], d.name, { type: d.typ }));
    }
    return dt;
  }, daten);
  const ablage = this.seite.locator('[data-test=ablage]');
  await ablage.dispatchEvent('dragover', { dataTransfer: uebertragung });
  await ablage.dispatchEvent('drop', { dataTransfer: uebertragung });
});

When(/^ich «(.+)» nach (oben|unten) verschiebe$/, async function (datei, richtung) {
  await this.seite.getByRole('button', { name: `«${datei}» nach ${richtung}`, exact: true }).click();
});

When('ich «als ein Dokument» wähle', async function () {
  await this.seite.getByRole('checkbox', { name: /Als ein Dokument zusammenfassen/ }).check();
});

When('ich hochlade', async function () {
  await this.seite.getByRole('button', { name: 'Hochladen', exact: true }).click();
});

When('ich hochlade und der erste Versuch wird begrenzt', async function () {
  const datei = [...zustand(this).inhalte.keys()].at(-1);
  assert.ok(datei, 'keine ausgewählte Testdatei');
  const rateLimit = { versuche: 0 };
  this.upload.rateLimit = rateLimit;
  await this.seite.route('**/api/v1/dokumente', async (route) => {
    if (route.request().method() !== 'POST') {
      return route.fallback();
    }
    rateLimit.versuche++;
    if (rateLimit.versuche === 1) {
      return route.fulfill({
        status: 429,
        headers: { 'content-type': 'application/problem+json', 'retry-after': '3' },
        body: JSON.stringify({ status: 429, fehlercode: 'ZU_VIELE_ANFRAGEN' }),
      });
    }
    return route.fulfill({
      status: 202,
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify([{ datei, status: 'NEU', id: randomUUID() }]),
    });
  });
  await this.seite.getByRole('button', { name: 'Hochladen', exact: true }).click();
  await this.seite.getByRole('alert').waitFor();
});

Then('bleibt die Datei erhalten und der Upload wartet', async function () {
  assert.deepEqual(await this.seite.locator('.datei-name').allInnerTexts(), [...zustand(this).inhalte.keys()]);
  assert.equal(await this.seite.locator('[data-test="429-meldung"]').innerText(), 'Zu viele Anfragen. Bitte warten Sie, bevor Sie erneut versuchen.');
  assert.match(await this.seite.locator('[data-test="429-countdown"]').innerText(), /^Noch \d+ Sekunden?\.$/);
  assert.equal(await this.seite.locator('[data-test="429-countdown"]').getAttribute('aria-hidden'), 'true');
  assert.equal(await this.seite.getByRole('button', { name: 'Erneut hochladen', exact: true }).isDisabled(), true);
  assert.equal(this.upload.rateLimit.versuche, 1);
});

When('ich nach der Wartezeit erneut hochlade', async function () {
  const erneut = this.seite.getByRole('button', { name: 'Erneut hochladen', exact: true });
  await this.seite.waitForFunction(() => {
    const button = [...document.querySelectorAll('app-upload button')].find((e) => e.textContent?.trim() === 'Erneut hochladen');
    return button instanceof HTMLButtonElement && !button.disabled;
  });
  await erneut.click();
});

Then('endet der zweite Upload erfolgreich', async function () {
  await ergebnisAbwarten(this);
  assert.equal(this.upload.rateLimit.versuche, 2);
  assert.equal(await this.seite.locator('[data-test=ergebnis]').count(), 1);
});

Then(/^sehe ich die Dateien «(.+)» in dieser Reihenfolge$/, async function (liste) {
  const erwartet = liste.split(', ');
  try {
    await this.seite.waitForFunction(
      (namen) => {
        const sichtbar = Array.from(document.querySelectorAll('.datei-name'), (element) => element.innerText);
        return sichtbar.length === namen.length && sichtbar.every((name, index) => name === namen[index]);
      },
      erwartet,
      { timeout: 2000 },
    );
  } catch (fehler) {
    throw new Error('Die Dateien erschienen nicht rechtzeitig in der erwarteten Reihenfolge.', { cause: fehler });
  }
  assert.deepEqual(await this.seite.locator('.datei-name').allInnerTexts(), erwartet);
});

Then(/^hat das Archiv einen Upload mit «(.+)» (mit|ohne) «zusammenfassen» erhalten$/, { timeout: 150_000 }, async function (liste, art) {
  await ergebnisAbwarten(this);
  const anfragen = this.weiterleitung.anfragen
    .filter(({ methode, pfad }) => methode === 'POST' && pfad === '/api/v1/dokumente')
    .map(({ namen, zusammenfassen }) => ({ namen, zusammenfassen }));
  assert.deepEqual(anfragen.at(-1), { namen: liste.split(', '), zusammenfassen: art === 'mit' });
});

Then(/^hat das Archiv daraus (ein Dokument|je Datei ein Dokument) angelegt$/, async function (art) {
  await ergebnisAbwarten(this);
  const uploads = this.weiterleitung.anfragen
    .filter(({ methode, pfad }) => methode === 'POST' && pfad === '/api/v1/dokumente');
  const { status, antwort } = uploads.at(-1) ?? {};
  assert.ok(status !== undefined && antwort, 'kein Upload beantwortet');
  assert.equal(status, 202, JSON.stringify(antwort));
  assert.ok(antwort.every((e) => e.status === 'NEU' && e.id), JSON.stringify(antwort));
  const ids = new Set(antwort.map((e) => e.id));
  assert.equal(ids.size, art === 'ein Dokument' ? 1 : antwort.length, JSON.stringify(antwort));
});

Then('sehe ich je Datei das Ergebnis:', { timeout: 150_000 }, async function (tabelle) {
  const ueberschrift = await ergebnisAbwarten(this);
  assert.equal(await ueberschrift.evaluate((e) => e === document.activeElement), true, 'Fokus nicht auf dem Ergebnis');
  for (const zeile of tabelle.hashes()) {
    const eintrag = this.seite.locator('li.datei', { has: this.seite.getByText(zeile.datei, { exact: true }) });
    assert.equal(await eintrag.getAttribute('data-ausgang'), zeile.ausgang, zeile.datei);
    const text = await eintrag.locator('[data-test=ergebnis]').innerText();
    assert.ok(text.includes(zeile.meldung), `${zeile.datei}: «${text}» enthält nicht «${zeile.meldung}»`);
  }
});

Then(/^führt «(.+)» zum vorhandenen Dokument$/, async function (datei) {
  const eintrag = this.seite.locator('li.datei', { has: this.seite.getByText(datei, { exact: true }) });
  assert.equal(await eintrag.getByRole('link').getAttribute('href'), `/dokument/${echteDokumente(this).get(datei)}`);
});

Then(/^bietet «(.+)» keinen Link$/, async function (datei) {
  const eintrag = this.seite.locator('li.datei', { has: this.seite.getByText(datei, { exact: true }) });
  assert.equal(await eintrag.getByRole('link').count(), 0);
});

When(/^das Archiv übernimmt «(.+)» in den Eingangskorb$/, async function (datei) {
  const upload = this.weiterleitung.anfragen.findLast(
    ({ methode, pfad }) => methode === 'POST' && pfad === '/api/v1/dokumente',
  );
  assert.ok(upload?.antwort, 'Upload-Antwort fehlt');
  const dokument = upload.antwort.find((ergebnis) => ergebnis.datei === datei);
  assert.ok(dokument?.id, `Keine Dokument-ID für «${datei}»`);
  const mandant = this.keycloak?.benutzer?.mandant;
  assert.ok(mandant, 'Mandant der aktuellen Testanmeldung fehlt');
  await statusSetzen(mandant, dokument.id, 'EINGANGSKORB');
});

When(
  /^das Archiv übernimmt «(.+)» als Eingangskorb-Dokument «(.+)» mit synthetischem Vorschlag$/,
  async function (datei, titel) {
    await eingangskorbVorschlag(this, datei, titel, 'QUITTUNG', true);
  },
);

When(
  /^das Archiv übernimmt «(.+)» als Eingangskorb-Dokument «(.+)» mit synthetischem Vorschlag «(QUITTUNG|VERTRAG)» ohne PDF\/A$/,
  async function (datei, titel, art) {
    await eingangskorbVorschlag(this, datei, titel, art, false);
  },
);

async function eingangskorbVorschlag(welt, datei, titel, art, pdfa) {
  const upload = welt.weiterleitung.anfragen.findLast(
    ({ methode, pfad }) => methode === 'POST' && pfad === '/api/v1/dokumente',
  );
  assert.ok(upload?.antwort, 'Upload-Antwort fehlt');
  const dokument = upload.antwort.find((ergebnis) => ergebnis.datei === datei);
  assert.ok(dokument?.id, `Keine Dokument-ID für «${datei}»`);
  const echterTitel = `${titel}-${randomUUID()}`;
  const mandant = welt.keycloak?.benutzer?.mandant;
  assert.ok(mandant, 'Mandant der aktuellen Testanmeldung fehlt');
  await statusSetzen(mandant, dokument.id, 'EINGANGSKORB', echterTitel, { art, pdfa, vorschlag: true });
  echteDokumente(welt).set(titel, dokument.id);
  welt.echteTitel ??= new Map();
  welt.echteTitel.set(titel, echterTitel);
}

When('ich die PWA neu lade', async function () {
  await this.seite.reload();
});

When('ich mich nach dem Neuladen anmelde', async function () {
  await this.seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
  await this.seite.locator('[data-test=benutzer]').waitFor();
});

Then(/^sehe ich den Upload-Fortschritt für «(.+)» als «(.+)»$/, async function (datei, status) {
  const eintrag = this.seite.locator('.upload-fortschritt li').filter({
    has: this.seite.locator('.upload-datei', { hasText: datei }),
  });
  try {
    await eintrag.getByText(status, { exact: true }).waitFor({ timeout: 5_000 });
  } catch (fehler) {
    const zustand = await this.seite.evaluate(() => ({
      eingeloggt: !!document.querySelector('[data-test=benutzer]'),
      panel: !!document.querySelector('.upload-fortschritt'),
      zeilen: document.querySelectorAll('.upload-fortschritt li').length,
      sichtbareStatus: [...document.querySelectorAll('.upload-fortschritt .upload-status')].map(
        (element) => element.textContent?.trim(),
      ),
      gespeicherteStatus: Object.keys(sessionStorage)
        .filter((schluessel) => schluessel.startsWith('archiv.upload-fortschritt.'))
        .map((schluessel) => {
          try {
            return JSON.parse(sessionStorage.getItem(schluessel) ?? '[]').map(
              (eintrag) => eintrag.status,
            );
          } catch {
            return 'ungueltig';
          }
        }),
    }));
    const anmeldung = {
      tokenErneuerungen: this.keycloak?.erneuerungen,
      tokenAnzahl: this.keycloak?.tokens.length,
      apiPfade: this.apiAnfragen?.map((url) => new URL(url).pathname),
      apiAntworten: this.apiAntworten,
    };
    const abfragen = this.weiterleitung.anfragen
      .filter(
        ({ methode, pfad }) =>
          methode === 'GET' && /^\/api\/v1\/dokumente\/[0-9a-f-]+$/i.test(pfad),
      )
      .map(({ pfad, status: httpStatus, antwort }) => ({
        id: pfad.split('/').pop(),
        httpStatus,
        dokumentStatus: antwort?.status,
      }));
    throw new Error(
      `Upload-Fortschritt «${status}» fehlt: ${JSON.stringify({ zustand, anmeldung, abfragen })}`,
      { cause: fehler },
    );
  }
  if (status === 'Im Eingangskorb') {
    const schliessen = eintrag.getByRole('button', {
      name: `Schliessen: «${datei}» aus dem Upload-Fortschritt entfernen`, exact: true,
    });
    const box = await schliessen.boundingBox();
    assert.ok(box && box.width >= 44 && box.height >= 44, 'Touch-Ziel zum Schliessen ist kleiner als 44 px');
  }
});

Then('passt die Fortschrittsanzeige bei 375 px ohne horizontales Scrollen', async function () {
  await this.seite.setViewportSize({ width: 375, height: 812 });
  const menue = await mobilesMenue(this.seite, 375);
  if ((await menue.getAttribute('aria-expanded')) === 'true') {
    await menue.click();
  }
  await this.seite.waitForFunction(() => {
    const navigation = document.querySelector('mat-sidenav');
    const inhalt = document.querySelector('mat-sidenav-content');
    return navigation && inhalt && !navigation.classList.contains('mat-drawer-animating')
      && !navigation.classList.contains('mat-drawer-opened')
      && getComputedStyle(inhalt).marginLeft === '0px';
  });
  const ueberlauf = await this.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')].some(
      (element) => element.scrollWidth > element.clientWidth,
    ),
  );
  assert.equal(ueberlauf, false, 'Upload-Fortschritt verursacht horizontales Scrollen');
});

Then(
  /^ist die Upload-Fortschrittsanzeige bei 375 und 1280 px in beiden Farbschemata barrierefrei$/,
  { timeout: 120_000 },
  async function () {
    const bildordner = process.env.KBQANEU_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });
    const status = this.seite.locator('.upload-fortschritt .upload-status').first();
    assert.equal(await status.getAttribute('role'), 'status');
    assert.equal(await status.getAttribute('aria-live'), 'polite');

    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      const menue = await mobilesMenue(this.seite, breite);
      await this.seite.locator('mat-sidenav-content').evaluate((inhalt) => {
        inhalt.scrollTop = 0;
      });
      if (menue && (await menue.getAttribute('aria-expanded')) === 'true') {
        await menue.click();
      }
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        return (
          navigation &&
          !navigation.classList.contains('mat-drawer-animating') &&
          (viewport < 960
            ? !navigation.classList.contains('mat-drawer-opened')
            : navigation.classList.contains('mat-drawer-opened'))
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
            path: join(bildordner, `upload-fortschritt-${breite}-${schema}.png`),
            fullPage: true,
            animations: 'disabled',
          });
        }
      }
    }
  },
);
