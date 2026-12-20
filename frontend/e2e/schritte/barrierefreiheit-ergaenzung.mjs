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
                    { nummer: 1, typ: 'INHALT', knappLeer: true, dokumentId: stapelDokument, seiteImDokument: 1 },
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
  await this.seite.locator('[data-test=stapel-meldungen]').getByText(/Seite 2/).waitFor();
  await this.seite.locator('.dokumente').getByRole('link').waitFor();
});

Then('ist die Erfassungsseite sichtbar', async function () {
  await this.seite.getByRole('heading', { name: 'Dokumente erfassen', level: 1 }).waitFor();
});

Then('ist die aktuelle Ansicht ohne Überlauf und axe-Befund', async function () {
  await ohneUeberlaufUndAxe(this, 'ansicht', '');
});

Then('ist die Anmelderückkehr in allen vier Ansichten ohne Überlauf und axe-Befund', { timeout: 120_000 }, async function () {
  await this.seite.getByRole('alert').waitFor();
  for (const breite of [375, 1280]) {
    await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
    for (const schema of ['light', 'dark']) {
      await farbschemaSetzen(this.seite, schema);
      const ueberlauf = await this.seite.evaluate(() =>
        [document.documentElement, document.querySelector('mat-sidenav-content')]
          .filter(Boolean).some((element) => element.scrollWidth > element.clientWidth),
      );
      assert.equal(ueberlauf, false, `${breite}px, ${schema}: horizontaler Überlauf`);
      assert.deepEqual(await axeBefunde(this.seite, null), [], `${breite}px, ${schema}`);
    }
  }
});
