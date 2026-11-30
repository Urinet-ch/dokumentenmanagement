import { Given, Then } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';
import { ohneUeberlaufUndAxe } from './mein-konto.mjs';

const origin = new URL(basisUrl).origin;
const schluessel = 'a'.repeat(64);

Given('die Vollständigkeits-Schnittstelle ist eine Attrappe', async function () {
  this.vollstaendigkeit = { grund: null, anfragen: [] };
  await this.seite.route((url) => url.origin === origin && url.pathname.startsWith('/api/v1/vollstaendigkeit'),
    async (route) => {
      const anfrage = route.request();
      const url = new URL(anfrage.url());
      this.vollstaendigkeit.anfragen.push(anfrage.method());
      if (!(await anfrage.headerValue('authorization'))?.startsWith('Bearer ')) {
        return route.fulfill({ status: 401 });
      }
      if (anfrage.method() === 'GET') {
        return route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({
            geschaeftsjahr: Number(url.searchParams.get('geschaeftsjahr')),
            bestand: { quellenOffen: 1, eingangskorbSichtbar: 0, eingangskorbVollstaendigEinsehbar: true,
              stapelAngehalten: 0 },
            vollstaendig: false,
            nichtVollstaendigGeprueft: false,
            kategorien: [{ regel: 'probe', art: 'TEST', luecken: [
              { schluessel, wert: '2003-02', begruendung: this.vollstaendigkeit.grund },
            ] }],
          }),
        });
      }
      if (anfrage.method() === 'PUT') {
        const text = anfrage.postDataJSON().text;
        this.vollstaendigkeit.grund = { text, benutzer: 'test', zeit: '2026-01-01T00:00:00Z' };
        return route.fulfill({ status: 204 });
      }
      if (anfrage.method() === 'DELETE') {
        this.vollstaendigkeit.grund = null;
        return route.fulfill({ status: 204 });
      }
      return route.fallback();
    });
});

Then('sehe ich die synthetische Lücke und kann sie begründen und zurückziehen', async function () {
  await this.seite.getByText('2003-02', { exact: true }).waitFor();
  await this.seite.getByRole('button', { name: 'Begründen', exact: true }).click();
  await this.seite.getByLabel('Begründung', { exact: true }).fill('Synthetischer Grund');
  await this.seite.getByRole('button', { name: 'Begründung speichern', exact: true }).click();
  await this.seite.getByText('Synthetischer Grund', { exact: true }).waitFor();
  await this.seite.getByRole('button', { name: 'Begründung zurückziehen', exact: true }).click();
  await this.seite.getByRole('button', { name: 'Ja, zurückziehen', exact: true }).click();
  await this.seite.getByRole('button', { name: 'Begründen', exact: true }).waitFor();
  assert.deepEqual(this.vollstaendigkeit.anfragen.filter((m) => m !== 'GET'), ['PUT', 'DELETE']);
});

Then('ist die Seite «Vollständigkeit» ohne Überlauf und axe-Befund', async function () {
  await ohneUeberlaufUndAxe(this, 'vollstaendigkeit', process.env.VOLLSTAENDIGKEIT_BILDER);
});

Then('zeigt der Jahresexport die Berichtsdateien ohne Überlauf und axe-Befund', async function () {
  await this.seite.getByText('Inhalt des ZIP', { exact: true }).click();
  await this.seite.getByText('vollstaendigkeit.json und vollstaendigkeit.pdf', { exact: true }).waitFor();
  await ohneUeberlaufUndAxe(this, 'jahresexport', process.env.VOLLSTAENDIGKEIT_BILDER);
});

Then('kann ich die synthetische Lücke nur lesen', async function () {
  await this.seite.getByText('2003-02', { exact: true }).waitFor();
  assert.equal(await this.seite.getByRole('button', { name: 'Begründen', exact: true }).count(), 0);
});

Then('hat die PWA den Vollständigkeitsbericht nicht abgerufen', function () {
  assert.deepEqual(this.vollstaendigkeit.anfragen, []);
});
