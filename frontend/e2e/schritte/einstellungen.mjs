import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { join } from 'node:path';
import { axeBefunde } from './gemeinsam.mjs';
import { perTabErreichen } from './barrierefreiheit-ergaenzung.mjs';

const PFAD = '/api/v1/mandant/einstellungen';
const KATALOG = [{
  gruppe: 'CHAT', schluessel: 'chat.aufbewahrungMonate', name: 'Chat-Aufbewahrung',
  beschreibung: 'Aufbewahrung der Chatnachrichten', typ: 'GANZZAHL', aktuellerWert: 12, standard: 12,
  minimum: 1, maximum: 60, einheit: 'Monate', wirksamAb: 'Beim nächsten Aufräumlauf',
}, {
  gruppe: 'BRANDING', schluessel: 'branding.name', name: 'Name', beschreibung: 'Name des Archivs',
  typ: 'TEXT', aktuellerWert: 'Beispielarchiv', standard: 'Archiv', wirksamAb: 'Nach dem Speichern',
}, {
  gruppe: 'KENNUNGEN', schluessel: 'kennungen.ibans', name: 'IBANs', beschreibung: 'Eigene Kontoverbindungen',
  typ: 'IBANS', aktuellerWert: [], standard: [], wirksamAb: 'Bei der nächsten Erfassung',
}, {
  gruppe: 'ERSTKLASSIFIZIERUNG', schluessel: 'erstklassifizierung.modus', name: 'Erstklassifizierung',
  beschreibung: 'Legt fest, ob die Klassifizierung online oder lokal zuerst erfolgt.',
  typ: 'AUSWAHL', aktuellerWert: 'lokal-zuerst', standard: 'online', optionen: ['online', 'lokal-zuerst'],
}];

Given('die Einstellungen liefern synthetische Daten', async function () {
  this.einstellungenAnfragen = [];
  const warten = new Promise((resolve) => { this.einstellungenFreigeben = resolve; });
  await this.seite.route((url) => url.pathname === PFAD || url.pathname === `${PFAD}/vorschau`
    || url.pathname === '/api/v1/konfiguration/versionen', async (route) => {
    const anfrage = route.request();
    const url = new URL(anfrage.url());
    if (url.pathname === '/api/v1/konfiguration/versionen') {
      return route.fulfill({ json: [] });
    }
    if (anfrage.method() === 'GET') {
      return route.fulfill({ json: { version: 3, katalog: KATALOG }, headers: { ETag: '"3"' } });
    }
    if (url.pathname.endsWith('/vorschau')) {
      return route.fulfill({ json: { version: 3, auswirkungen: [
        { schluessel: 'chat.aufbewahrungMonate', text: 'Ältere Nachrichten werden gelöscht.' },
      ] } });
    }
    this.einstellungenAnfragen.push({ body: anfrage.postDataJSON(), headers: anfrage.headers(),
      bestaetigt: url.searchParams.get('bestaetigt') });
    if (this.einstellungenAnfragen.length === 1) {
      await warten;
      return route.fulfill({ status: 401, json: { fehlercode: 'STEP_UP_NOETIG' } });
    }
    return route.fulfill({ json: { version: 4, geaendert: true, auswirkungen: [] } });
  });
});

Then('sind die Einstellungen ohne Überlauf und Sichtbefund sichtbar', async function () {
  await this.seite.getByRole('heading', { name: 'Chat-Aufbewahrung' }).waitFor();
  const modus = this.seite.getByRole('combobox', { name: 'Neuer Wert: Erstklassifizierung' });
  assert.equal(await modus.inputValue(), 'lokal-zuerst');
  assert.deepEqual((await modus.locator('option').allTextContents()).map((text) => text.trim()),
    ['Online', 'Lokal zuerst']);
  await modus.scrollIntoViewIfNeeded();
  const ueberlauf = await this.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean).some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false);
  assert.deepEqual(await axeBefunde(this.seite), []);
  if (process.env.EINSTELLUNGEN_BILDER) {
    const breite = this.seite.viewportSize().width;
    const schema = await this.seite.evaluate(() => matchMedia('(prefers-color-scheme: dark)').matches ? 'dunkel' : 'hell');
    await this.seite.screenshot({ path: join(process.env.EINSTELLUNGEN_BILDER, `einstellungen-${breite}-${schema}.png`),
      fullPage: true });
  }
});

Then('Beschreibung und Verlauf der Einstellungen sind über ihre Bedienelemente erreichbar', async function () {
  const eingabe = this.seite.getByLabel('Neuer Wert: Chat-Aufbewahrung');
  const info = this.seite.getByRole('button', { name: 'Hinweis zu «Chat-Aufbewahrung»' });
  const beschreibung = this.seite.locator('[id="hilfe-chat.aufbewahrungMonate"]');
  const ueberschrift = this.seite.getByRole('heading', { name: 'Chat-Aufbewahrung', exact: true });
  assert.equal(await ueberschrift.locator('app-info').count(), 0);
  assert.equal(await ueberschrift.locator('xpath=following-sibling::app-info').count(), 1);
  await beschreibung.waitFor({ state: 'hidden', timeout: 5000 });
  await info.focus();
  await beschreibung.waitFor({ state: 'visible', timeout: 5000 });
  assert.equal(await beschreibung.textContent(), 'Aufbewahrung der Chatnachrichten');
  assert.match(await eingabe.getAttribute('aria-describedby'), /hilfe-chat\.aufbewahrungMonate/);
  await this.seite.keyboard.press('Escape');
  await beschreibung.waitFor({ state: 'hidden', timeout: 5000 });
  await eingabe.fill('6');
  await this.seite.getByRole('button', { name: 'Verlauf der Einstellungen' }).click();
  await this.seite.getByRole('heading', { name: 'Verlauf der Einstellungen' }).waitFor();
  assert.equal(await eingabe.isVisible(), false);
  await this.seite.getByRole('button', { name: 'Einstellungen', exact: true }).click();
  assert.equal(await eingabe.inputValue(), '6');
});

When('ich die Chat-Aufbewahrung prüfe und bestätige', async function () {
  await this.seite.getByLabel('Neuer Wert: Chat-Aufbewahrung').fill('6');
  await this.seite.getByRole('button', { name: 'Änderungen prüfen' }).click();
  await this.seite.getByText('Ältere Nachrichten werden gelöscht.').waitFor();
  await this.seite.getByRole('button', { name: 'Änderungen speichern' }).click();
  await this.seite.getByRole('dialog').getByText('Ältere Nachrichten werden gelöscht.').waitFor();
  await perTabErreichen(this.seite, this.seite.getByRole('button', { name: 'Bestätigen und speichern' }));
  await this.seite.keyboard.press('Enter');
  await this.seite.getByRole('status').filter({ hasText: 'Änderungen werden gespeichert' }).waitFor();
  const speichern = this.seite.getByRole('button', { name: 'Änderungen speichern' });
  assert.equal(await speichern.evaluate((element) => document.activeElement === element), true);
  assert.equal(await speichern.getAttribute('aria-disabled'), 'true');
  assert.deepEqual(await axeBefunde(this.seite), []);
  await this.seite.keyboard.press('Enter');
  // Auch eine verzögert ausgelöste zweite Anfrage muss auffallen.
  await this.seite.waitForTimeout(500);
  assert.equal(this.einstellungenAnfragen.length, 1);
  this.einstellungenFreigeben();
});

Then('wird die Änderung nach Step-up genau einmal wiederholt', async function () {
  await this.seite.getByText('Die Einstellungen wurden gespeichert.').waitFor();
  assert.equal(this.einstellungenAnfragen.length, 2);
  for (const anfrage of this.einstellungenAnfragen) {
    assert.deepEqual(anfrage.body, { chat: { aufbewahrungMonate: 6 } });
    assert.equal(anfrage.headers['if-match'], '"3"');
    assert.equal(anfrage.bestaetigt, 'chat.aufbewahrungMonate');
  }
  assert.equal(this.keycloak.pkce.length, 2);
  assert.ok(this.keycloak.pkce.every(Boolean));
});
