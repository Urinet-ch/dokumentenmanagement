import { Given, Then, When } from '@cucumber/cucumber';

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
  seiten: 1,
  dokumente: 0,
};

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
              : { stapel, seiten: [{ nummer: 1, typ: 'INHALT' }], dokumente: [], meldungen: [] };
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
});

Then('ist die Erfassungsseite sichtbar', async function () {
  await this.seite.getByRole('heading', { name: 'Dokumente erfassen', level: 1 }).waitFor();
});
