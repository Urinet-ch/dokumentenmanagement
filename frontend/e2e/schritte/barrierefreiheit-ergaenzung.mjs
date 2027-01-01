import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { axeBefunde, farbschemaSetzen } from './gemeinsam.mjs';
import { ohneUeberlaufUndAxe } from './mein-konto.mjs';

const kontakt = {
  id: '00000000-0000-4000-8000-000000000001',
  typ: 'ORGANISATION',
  name: 'Synthetische Beispiel AG',
  ort: 'Beispielort',
  quelle: 'MANUELL',
  aktiv: true,
  version: 1,
  zusammengefuehrtAus: [],
};
const stapel = {
  id: '00000000-0000-4000-8000-000000000002',
  status: 'ANGEHALTEN',
  profil: 'STANDARD',
  empfangen: '2026-01-01T10:00:00Z',
  sha256: 'a'.repeat(64),
  seiten: 2,
  dokumente: 1,
};
const stapelDokument = '00000000-0000-4000-8000-000000000003';

Given('ein synthetischer Kontakt und ein synthetischer Stapel sind verfügbar', async function () {
  await this.seite.route(
    (url) =>
      [
        '/api/v1/kontakte/liste',
        `/api/v1/kontakte/${kontakt.id}`,
        '/api/v1/dokumente',
        '/api/v1/stapel',
        `/api/v1/stapel/${stapel.id}`,
        `/api/v1/stapel/${stapel.id}/seiten/1/vorschau`,
      ].includes(url.pathname),
    async (route) => {
      const pfad = new URL(route.request().url()).pathname;
      if (pfad.endsWith('/vorschau')) {
        return route.fulfill({
          contentType: 'image/png',
          body: Buffer.from(
            'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=',
            'base64',
          ),
        });
      }
      const antwort = pfad.endsWith('/kontakte/liste')
        ? { eintraege: [kontakt], gesamt: 1, seite: 0, groesse: 20 }
        : pfad.endsWith(`/kontakte/${kontakt.id}`)
          ? kontakt
          : pfad.endsWith('/dokumente')
            ? { treffer: [], gesamt: 0, seite: 0, groesse: 20 }
            : pfad.endsWith('/stapel')
              ? [stapel]
              : {
                  stapel,
                  seiten: [
                    {
                      nummer: 1,
                      typ: 'INHALT',
                      knappLeer: true,
                      dokumentId: stapelDokument,
                      seiteImDokument: 1,
                    },
                    { nummer: 2, typ: 'LEER' },
                  ],
                  dokumente: [{ id: stapelDokument, von: 1, bis: 1 }],
                  meldungen: [
                    { code: 'SEITE_KNAPP_LEER', seite: 1 },
                    { code: 'SEITENINHALT_MIT_CODE', seite: 2 },
                  ],
                };
      return route.fulfill({ json: antwort });
    },
  );
});

Then('zeigt die Kontaktliste den synthetischen Kontakt', async function () {
  await this.seite
    .getByRole('link', { name: /Synthetische Beispiel AG/ })
    .first()
    .waitFor();
});

When('ich den synthetischen Kontakt öffne', async function () {
  await this.seite
    .getByRole('link', { name: /Synthetische Beispiel AG/ })
    .first()
    .click();
});

Then('zeigt das Kontaktdetail die synthetischen Stammdaten', async function () {
  await this.seite.getByRole('heading', { name: kontakt.name }).waitFor();
  await this.seite.getByText(kontakt.ort, { exact: true }).waitFor();
});

When('ich den synthetischen Stapel öffne', async function () {
  await this.seite.locator('[data-test=stapel-eintrag]').click();
});

Then('zeigt das Stapeldetail das synthetische Protokoll', async function () {
  await this.seite.locator('[data-test=protokoll-herunterladen]').waitFor();
  await this.seite
    .locator('[data-test=stapel-meldungen]')
    .getByText(/Seite 2/)
    .waitFor();
  await this.seite.locator('.dokumente').getByRole('link').waitFor();
});

Then('ist die Erfassungsseite sichtbar', async function () {
  await this.seite.getByRole('heading', { name: 'Dokumente erfassen', level: 1 }).waitFor();
});

Then('ist die aktuelle Ansicht ohne Überlauf und axe-Befund', async function () {
  await ohneUeberlaufUndAxe(this, 'ansicht', '');
});

Then('sehe ich das Impressum', async function () {
  await this.seite.getByRole('heading', { name: 'Impressum', level: 1, exact: true }).waitFor();
});

Then('lässt sich der erste Link des sichtbaren Seiteninhalts mit Tab erreichen', async function () {
  const link = this.seite.locator('main a').first();
  await link.waitFor();
  await perTabErreichen(this.seite, link);
});

Then(/^ist das Farbschema der aktuellen Ansicht «(hell|dunkel)»$/, async function (schema) {
  await farbschemaSetzen(this.seite, schema === 'hell' ? 'light' : 'dark');
});

export async function perTabErreichen(seite, ziel) {
  await seite.evaluate(() => document.activeElement.blur());
  for (let i = 0; i < 80; i++) {
    await seite.keyboard.press('Tab');
    const fokus = await tastaturFokus(ziel);
    if (fokus) {
      assert.deepEqual(fokus, { sichtbar: true, imBild: true });
      return;
    }
  }
  assert.fail('Bedienelement ist mit Tab nicht erreichbar');
}

export async function tabBisErreichen(seite, ziel) {
  for (let i = 0; i < 80; i++) {
    await seite.keyboard.press('Tab');
    const fokus = await tastaturFokus(ziel);
    if (fokus) {
      assert.deepEqual(fokus, { sichtbar: true, imBild: true });
      return;
    }
  }
  assert.fail('Bedienelement ist in der Tab-Reihenfolge nicht erreichbar');
}

async function tastaturFokus(ziel) {
  return ziel.evaluate((element) => {
    if (element !== document.activeElement) return null;
    const rect = element.getBoundingClientRect();
    const hatSichtbarenUmriss = (zielElement) => {
      for (
        let rahmen = zielElement;
        rahmen && rahmen !== document.body;
        rahmen = rahmen.parentElement
      ) {
        if (rahmen !== zielElement && !rahmen.matches(':focus-within')) continue;
        const stil = getComputedStyle(rahmen);
        if (stil.outlineStyle !== 'none' && parseFloat(stil.outlineWidth) > 0) return true;
      }
      return false;
    };
    return {
      sichtbar: element.matches(':focus-visible') && hatSichtbarenUmriss(element),
      imBild: rect.bottom > 0 && rect.top < innerHeight && rect.right > 0 && rect.left < innerWidth,
    };
  });
}

Then('lässt sich die Dateiauswahl mit sichtbarem Tastaturfokus bedienen', async function () {
  const auswahl = this.seite.getByRole('button', { name: 'Dateien auswählen', exact: true });
  // Playwright schaltet das Abfangen des Dateidialogs erst nach dem Anmelden des Listeners ein, ohne darauf zu warten.
  // Kam Enter direkt danach, öffnete der Browser bei langsamer CPU den Dialog noch ungefangen, und waitForEvent wartete
  // bis zum Schritt-Timeout (CI-Läufe 52006232058, 52016888750, 52028751621; lokal mit 6-facher CPU-Drosselung
  // nachgestellt). Der Listener steht darum vor der Tab-Schleife, deren Aufrufe ihm Zeit geben.
  const dateiwahl = this.seite.waitForEvent('filechooser', { timeout: 20_000 }).catch(async () => {
    const fokus = await this.seite.evaluate(
      () => document.activeElement?.outerHTML.slice(0, 120) ?? 'kein Fokus',
    );
    throw new Error(`Enter auf «Dateien auswählen» öffnete keinen Dateidialog; Fokus: ${fokus}`);
  });
  dateiwahl.catch(() => {}); // scheitert schon die Tab-Schleife, bleibt die Ablehnung nicht unbehandelt
  await perTabErreichen(this.seite, auswahl);
  await this.seite.keyboard.press('Enter');
  await (
    await dateiwahl
  ).setFiles({
    name: 'beispiel.txt',
    mimeType: 'text/plain',
    buffer: Buffer.from('synthetisch'),
  });
  await this.seite.getByText('beispiel.txt', { exact: true }).waitFor();
  const entfernen = this.seite.getByRole('button', {
    name: '«beispiel.txt» entfernen',
    exact: true,
  });
  await perTabErreichen(this.seite, entfernen);
  await this.seite.keyboard.press('Enter');
  await this.seite.getByText('Noch keine Dateien ausgewählt.', { exact: true }).waitFor();
});

Then('sind die Einladungsfelder und ihre Fehler mit der Tastatur zugänglich', async function () {
  const formular = this.seite.locator('app-benutzer-einladen');
  const senden = formular.getByRole('button', { name: 'Einladung senden', exact: true });
  await perTabErreichen(this.seite, senden);
  await this.seite.keyboard.press('Enter');
  await formular.locator('#einladung-benutzername[aria-invalid=true]').waitFor();
  for (const name of ['Benutzername', 'E-Mail-Adresse', 'Vorname', 'Nachname', 'Rolle']) {
    const feld = formular.getByLabel(name, { exact: true });
    await feld.waitFor();
    assert.equal(await feld.getAttribute('aria-invalid'), 'true', name);
    const beschreibung = await feld.getAttribute('aria-describedby');
    assert.ok(beschreibung, `${name}: Fehlerbeschreibung fehlt`);
    const fehler = formular.locator(`#${beschreibung}`);
    assert.ok(await fehler.isVisible(), name);
    assert.ok((await fehler.innerText()).trim(), name);
    await perTabErreichen(this.seite, feld);
  }
  assert.deepEqual(this.benutzerEinladungen, []);
});

Then('lässt sich der Verwaltungsbereich mit sichtbarem Tastaturfokus wechseln', async function () {
  const bereiche = this.seite.getByRole('group', { name: 'Konfigurationsbereiche', exact: true });
  const regeln = bereiche.getByRole('button', { name: 'Regeln', exact: true });
  await perTabErreichen(this.seite, regeln);
  await this.seite.keyboard.press('Enter');
  await regeln.and(this.seite.locator('[aria-pressed=true]')).waitFor();
  await this.seite.locator('#regeln').waitFor();
  const neu = this.seite
    .locator('#regeln')
    .getByRole('button', { name: 'Neue Regel', exact: true });
  await perTabErreichen(this.seite, neu);
  await this.seite.keyboard.press('Enter');
  const parameter = this.seite.getByLabel('Parameter (JSON)', { exact: true });
  await parameter.waitFor();
  await perTabErreichen(this.seite, parameter);
});

Then('ist der Hilfe-Dialog ohne Überlauf und axe-Befund', async function () {
  const dialog = this.seite.getByRole('dialog', { name: 'Hilfe', exact: true });
  await this.seite.locator('mat-sidenav').evaluateAll(async (elemente) => {
    await Promise.all(
      elemente
        .flatMap((element) => element.getAnimations({ subtree: true }))
        .map((animation) => animation.finished),
    );
  });
  const masse = await dialog.evaluate((element) => {
    const r = element.getBoundingClientRect();
    return {
      links: r.left,
      rechts: r.right,
      breite: innerWidth,
      inhalt: element.scrollWidth,
      rahmen: element.clientWidth,
    };
  });
  assert.ok(
    masse.links >= 0 && masse.rechts <= masse.breite && masse.inhalt <= masse.rahmen,
    `Hilfe-Dialog hat waagrechten Überlauf: ${JSON.stringify(masse)}`,
  );
  await ohneUeberlaufUndAxe(this, 'hilfe-dialog', '');
});

Given('der Wissensindex lädt verzögert und schlägt fehl', async function () {
  this.wissenAntwort = {};
  const warten = new Promise((resolve) => {
    this.wissenAntwort.freigeben = resolve;
  });
  let anfragen = 0;
  await this.seite.route(
    (url) => url.pathname === '/api/v1/wissensseiten',
    async (route) => {
      anfragen++;
      if (anfragen === 1) {
        await warten;
        return route.fulfill({ status: 503, json: { fehlercode: 'INTERNER_FEHLER' } });
      }
      return route.fulfill({ json: { gesamt: 0, gruppen: [] } });
    },
  );
});

Then(
  'sind Lade- und Fehlerzustand des Wissensindex zugänglich',
  { timeout: 60_000 },
  async function () {
    const index = this.seite.locator('app-wissen-index');
    const laden = index.getByRole('status').filter({ hasText: 'Wissen wird geladen …' });
    await laden.waitFor();
    assert.ok((await laden.innerText()).trim(), 'Ladestatus ohne Text');
    await ohneUeberlaufUndAxe(this, 'wissen-laden', '');
    this.wissenAntwort.freigeben();
    const fehler = index.getByRole('alert');
    await fehler.waitFor();
    assert.ok((await fehler.innerText()).trim(), 'Fehlermeldung ohne Text');
    await ohneUeberlaufUndAxe(this, 'wissen-fehler', '');
    const erneut = index.getByRole('button', { name: 'Erneut versuchen', exact: true });
    await perTabErreichen(this.seite, erneut);
    await this.seite.keyboard.press('Enter');
    await fehler.waitFor({ state: 'hidden' });
    await index.getByText('Keine Seiten gefunden.', { exact: true }).waitFor();
  },
);

Then('ist die Rückfrage mit Escape und Fokus bedienbar', async function () {
  const dialog = this.seite.getByRole('dialog');
  await dialog.waitFor();
  await this.seite.waitForFunction(() =>
    document.querySelector('[role=dialog]')?.contains(document.activeElement),
  );
  await ohneUeberlaufUndAxe(this, 'startseite-dialog', '');
  for (let i = 0; i < 8; i++) {
    await this.seite.keyboard.press('Tab');
    assert.equal(
      await dialog.evaluate((element) => element.contains(document.activeElement)),
      true,
    );
  }
  await this.seite.keyboard.press('Escape');
  await dialog.waitFor({ state: 'hidden' });
  const ausloeser = this.seite
    .getByRole('button', { name: 'Auf Standard zurücksetzen', exact: true })
    .first();
  await this.seite.waitForFunction(
    (element) => document.activeElement === element,
    await ausloeser.elementHandle(),
  );
  assert.equal(this.startseiteApi.mutationen, 0);
});

Then(
  'ist die Anmelderückkehr in allen vier Ansichten ohne Überlauf und axe-Befund',
  { timeout: 120_000 },
  async function () {
    await this.seite.getByRole('alert').waitFor();
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      for (const schema of ['light', 'dark']) {
        await farbschemaSetzen(this.seite, schema);
        const ueberlauf = await this.seite.evaluate(() =>
          [document.documentElement, document.querySelector('mat-sidenav-content')]
            .filter(Boolean)
            .some((element) => element.scrollWidth > element.clientWidth),
        );
        assert.equal(ueberlauf, false, `${breite}px, ${schema}: horizontaler Überlauf`);
        assert.deepEqual(await axeBefunde(this.seite, null), [], `${breite}px, ${schema}`);
      }
    }
  },
);
