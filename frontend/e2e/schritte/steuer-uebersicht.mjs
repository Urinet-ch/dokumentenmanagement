import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';
import { ohneUeberlaufUndAxe } from './mein-konto.mjs';

const origin = new URL(basisUrl).origin;
const pfad = '/api/v1/steuer/uebersicht/';
const werte = [
  { markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
    kategorieCode: 'TEST', kategorieName: 'Testkategorie', betrag: '12.34', waehrung: 'CHF',
    kategorieSumme: '16.00', jahresSumme: '16.00' },
  { markierungId: 'm2', dokumentId: 'd2', version: 3, datum: '2026-01-04', partner: 'Partner B',
    kategorieCode: 'TEST', kategorieName: 'Testkategorie', betrag: '3.66', waehrung: 'CHF',
    kategorieSumme: '16.00', jahresSumme: '16.00' },
];

Given('die Steuerübersicht enthält zwei synthetische Werte', async function () {
  this.archiv.steuerAktiv = true;
  this.steuerAenderungen = [];
  await this.seite.route((url) => url.origin === origin && url.pathname.startsWith(pfad)
      && url.pathname !== `${pfad}verfuegbar`, async (route) => {
    const anfrage = route.request();
    if (anfrage.method() === 'GET') {
      return route.fulfill({ status: 200, contentType: 'application/json',
        body: JSON.stringify({ zeilen: werte, summen: [werte[0]], seite: 0, weitere: false }) });
    }
    if (anfrage.method() === 'PATCH' && new URL(anfrage.url()).pathname.endsWith('/mehrfach')) {
      this.steuerAenderungen.push(anfrage.postDataJSON());
      return route.fulfill({ status: 412, contentType: 'application/problem+json',
        body: JSON.stringify({ fehlercode: 'VERSION_KONFLIKT' }) });
    }
    return route.fallback();
  });
});

Then('zeigt die Steuerübersicht beide Werte, Summen und Quellen', async function () {
  await this.seite.getByText('Partner A', { exact: true }).waitFor();
  assert.equal(await this.seite.locator('tbody tr').count(), 2);
  const text = await this.seite.locator('app-steuer-uebersicht').innerText();
  for (const wert of ['Partner A', 'Partner B', '03.01.2026', '04.01.2026', 'CHF 12.34',
    'CHF 3.66', 'CHF 16.00']) assert.ok(text.includes(wert), `Fehlt: ${wert}`);
  assert.deepEqual(await this.seite.locator('tbody a').evaluateAll((links) =>
    links.map((link) => new URL(link.href).pathname)), ['/dokument/d1', '/dokument/d2']);
});

Then('ist die Steuerübersicht ohne Überlauf und axe-Befund', async function () {
  await ohneUeberlaufUndAxe(this, 'steuer', process.env.STEUER_BILDER);
});

When('ich beide Steuerwerte gemeinsam ändere', async function () {
  await this.seite.getByText('Partner A', { exact: true }).waitFor();
  await this.seite.locator('tbody input[type=checkbox]').nth(0).check();
  await this.seite.locator('tbody input[type=checkbox]').nth(1).check();
  await this.seite.getByLabel('Neuer Kategoriecode (optional)').fill('NEU');
  await this.seite.getByLabel('Begründung der gemeinsamen Änderung', { exact: true }).fill('Korrektur');
  await this.seite.getByRole('button', { name: 'Auswahl ändern', exact: true }).click();
});

Then('übermittelt die PWA beide Versionen und zeigt den Versionskonflikt', async function () {
  await this.seite.getByRole('alert').getByText(/Die Auswahl konnte nicht geändert werden/).waitFor();
  assert.deepEqual(this.steuerAenderungen, [{
    markierungen: [{ dokumentId: 'd1', markierungId: 'm1', etag: '"2"' },
      { dokumentId: 'd2', markierungId: 'm2', etag: '"3"' }],
    steuerjahr: null, kategorieCode: 'NEU', begruendung: 'Korrektur',
  }]);
  assert.equal(await this.seite.locator('tbody input[type=checkbox]:checked').count(), 2);
});
