import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { dokumentAus } from '../hilfen/archiv-attrappe.mjs';
import { ohneUeberlaufUndAxe } from './mein-konto.mjs';

Given('im Eingangskorb liegt ein Scan mit zwei markierten Seiten', async function () {
  this.archiv.eintraege = [{
    ...dokumentAus({ titel: 'Scan Muster', art: 'LIEFERANTENRECHNUNG', datum: '2026-11-02', betrag: '1234.5' }, 0),
    quelle: 'SCAN',
    seiten: 2,
    seitenvermerke: [
      { seite: 1, grund: 'AUFLOESUNG', wert: 150 },
      { seite: 2, grund: 'WENIG_ZEICHEN', wert: 2 },
    ],
  }];
  await this.seite.route((url) => /^\/api\/v1\/dokumente\/[^/]+\/vorschau$/.test(url.pathname), (route) => {
    const nummer = new URL(route.request().url()).searchParams.get('seite');
    assert.ok(nummer === '1' || nummer === '2');
    return route.fulfill({
      status: 200,
      contentType: 'image/svg+xml',
      body: `<svg xmlns="http://www.w3.org/2000/svg" width="300" height="420">
        <rect width="300" height="420" fill="white"/>
        <text x="24" y="42" font-size="18">Testseite ${nummer}</text>
        <path d="M24 70h252 M24 90h200 M24 110h230" stroke="black"/>
      </svg>`,
    });
  });
});

When('ich den Eingangskorb über das Menü öffne', async function () {
  const oeffnen = this.seite.getByRole('button', { name: 'Menü öffnen', exact: true });
  const mobil = await oeffnen.isVisible();
  if (mobil) await oeffnen.click();
  await this.seite.getByRole('navigation', { name: 'Hauptnavigation' })
    .getByRole('link', { name: /^Eingangskorb(?:\s*,|$)/ }).click();
  if (mobil) await oeffnen.waitFor({ state: 'visible' });
});

Then('zeigt die Scanqualität die erste Seite und ihren Grund', async function () {
  const bereich = this.seite.locator('[data-test=scanqualitaet]');
  await bereich.getByText('Geringe Auflösung.').waitFor();
  await bereich.getByRole('img', { name: 'Vorschau der markierten Seite 1' }).waitFor();
  await this.seite.waitForFunction(() => document.querySelector('[data-test=scanqualitaet] img')?.naturalWidth === 300);
  assert.equal(await bereich.getByRole('button', { name: 'Seite 1' }).getAttribute('aria-pressed'), 'true');
});

When('ich die zweite markierte Seite wähle', async function () {
  await this.seite.locator('[data-test=scanqualitaet]').getByRole('button', { name: 'Seite 2' }).click();
});

Then('zeigt die Scanqualität die zweite Seite und ihren Grund', async function () {
  const bereich = this.seite.locator('[data-test=scanqualitaet]');
  await bereich.getByText('Wenige erkannte Zeichen auf einer nicht leeren Seite.').waitFor();
  await bereich.getByRole('img', { name: 'Vorschau der markierten Seite 2' }).waitFor();
  await this.seite.waitForFunction(() => document.querySelector('[data-test=scanqualitaet] img')?.naturalWidth === 300);
  assert.equal(await bereich.getByRole('button', { name: 'Seite 2' }).getAttribute('aria-pressed'), 'true');
});

Then('ist der Eingangskorb mit Scanqualität ohne Überlauf und Sichtbefund', async function () {
  await ohneUeberlaufUndAxe(this, 'scanqualitaet', process.env.SCANQUALITAET_BILDER);
});
