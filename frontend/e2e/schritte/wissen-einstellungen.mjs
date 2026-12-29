import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { join } from 'node:path';
import { axeBefunde } from './gemeinsam.mjs';
import { perTabErreichen } from './barrierefreiheit-ergaenzung.mjs';

const PFAD = '/api/v1/wissensbasis/einstellungen';
const WERTE = { budgetTokens: 600000, lintBudgetTokens: 100000, lintZeitplan: '0 0 4 ? * SUN',
  monatsbudgetTokens: 1000000 };

Given('die Wissenseinstellungen liefern synthetische Daten', async function () {
  this.wissenAnfragen = [];
  await this.seite.route((url) => url.pathname === PFAD, async (route) => {
    const anfrage = route.request();
    if (anfrage.method() === 'GET') {
      return route.fulfill({ status: 200, headers: { ETag: '"7"' },
        contentType: 'application/json', body: JSON.stringify(WERTE) });
    }
    this.wissenAnfragen.push({ headers: anfrage.headers(), url: anfrage.url(), body: anfrage.postDataJSON() });
    const bestaetigt = new URL(anfrage.url()).searchParams.get('bestaetigt') === 'true';
    const antwort = bestaetigt
      ? { fehlercode: 'STEP_UP_NOETIG' }
      : { fehlercode: 'BESTAETIGUNG_NOETIG', auswirkung: [{ text: 'Das Budget wird erhöht.' }] };
    return route.fulfill({ status: bestaetigt ? 401 : 409, headers: { ETag: '"7"' },
      contentType: 'application/problem+json', body: JSON.stringify(antwort) });
  });
});

Given('die Wissenseinstellungen laden verzögert und schlagen fehl', async function () {
  let freigeben;
  const warten = new Promise((resolve) => { freigeben = resolve; });
  this.wissenLadezustand = { anfragen: 0, freigeben };
  await this.seite.route((url) => url.pathname === PFAD, async (route) => {
    if (route.request().method() !== 'GET') return route.fulfill({ status: 405 });
    this.wissenLadezustand.anfragen++;
    if (this.wissenLadezustand.anfragen === 1) {
      await warten;
      return route.fulfill({
        status: 503,
        contentType: 'application/problem+json',
        body: JSON.stringify({ fehlercode: 'INTERNER_FEHLER' }),
      });
    }
    return route.fulfill({ status: 200, headers: { ETag: '"7"' },
      contentType: 'application/json', body: JSON.stringify(WERTE) });
  });
});

Then('sind die Wissenseinstellungen ohne Überlauf und Sichtbefund sichtbar', async function () {
  await this.seite.getByRole('heading', { name: 'Wissensbasis: Einstellungen und Export' }).waitFor();
  await this.seite.getByLabel('Monatliches Tokenbudget').waitFor();
  const ueberlauf = await this.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean).some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false);
  assert.deepEqual(await axeBefunde(this.seite), []);
  if (process.env.WISSEN_BILDER) {
    const breite = this.seite.viewportSize().width;
    const schema = await this.seite.evaluate(() => matchMedia('(prefers-color-scheme: dark)').matches ? 'dunkel' : 'hell');
    await this.seite.screenshot({ path: join(process.env.WISSEN_BILDER, `wissen-${breite}-${schema}.png`), fullPage: true });
  }
});

Then('sehe ich den Cloud-Modell-Hinweis vor dem OKF-Export', async function () {
  const bereich = this.seite.getByRole('region', { name: 'Wissensbasis exportieren' });
  const hinweis = bereich.getByText(/^Cloud-Modelle dürfen nur Quellen der Stufe NORMAL ohne Personendaten sehen/);
  const exportknopf = bereich.getByRole('button', { name: 'OKF-Export anfordern' });
  await hinweis.scrollIntoViewIfNeeded();
  await exportknopf.waitFor();
  const stehtVorExport = await hinweis.evaluate((element) => {
    const button = [...(element.closest('section')?.querySelectorAll('button') ?? [])]
      .find((kandidat) => kandidat.textContent?.trim() === 'OKF-Export anfordern');
    return button !== undefined
      && Boolean(element.compareDocumentPosition(button) & Node.DOCUMENT_POSITION_FOLLOWING);
  });
  assert.equal(stehtVorExport, true);
});

When('ich ein erhöhtes Wissensbudget mit der Tastatur bestätige', async function () {
  const budget = this.seite.getByLabel('Monatliches Tokenbudget');
  await perTabErreichen(this.seite, budget);
  await this.seite.keyboard.press('ControlOrMeta+A');
  await this.seite.keyboard.type('2500000');
  const speichern = this.seite.getByRole('button', { name: 'Einstellungen speichern' });
  await perTabErreichen(this.seite, speichern);
  await this.seite.keyboard.press('Enter');
  await this.seite.getByText('Das Budget wird erhöht.').waitFor();
  const bestaetigen = this.seite.getByRole('button', { name: 'Änderung bestätigen' });
  await perTabErreichen(this.seite, bestaetigen);
  await this.seite.keyboard.press('Enter');
});

Then('sind Laden, Fehler und Wiederholen der Wissenseinstellungen zugänglich', { timeout: 60_000 }, async function () {
  const laden = this.seite.getByRole('status').filter({ hasText: 'Einstellungen werden geladen' });
  await laden.waitFor();
  assert.ok((await laden.innerText()).trim());
  assert.deepEqual(await axeBefunde(this.seite), []);
  this.wissenLadezustand.freigeben();
  const fehler = this.seite.getByRole('alert');
  await fehler.waitFor();
  assert.ok((await fehler.innerText()).trim());
  assert.deepEqual(await axeBefunde(this.seite), []);
  const erneut = this.seite.getByRole('button', { name: 'Erneut versuchen', exact: true });
  await perTabErreichen(this.seite, erneut);
  await this.seite.keyboard.press('Enter');
  await this.seite.getByRole('heading', { name: 'Wissensbasis: Einstellungen und Export' }).waitFor();
  await fehler.waitFor({ state: 'hidden' });
  assert.equal(this.wissenLadezustand.anfragen, 2);
});

Then('wird vor dem Speichern eine erneute Anmeldung verlangt', async function () {
  await this.seite.getByRole('button', { name: 'Erneut anmelden' }).waitFor();
  assert.equal(this.wissenAnfragen.length, 2);
  assert.equal(this.wissenAnfragen[0].headers['if-match'], '"7"');
  assert.equal(this.wissenAnfragen[1].headers['if-match'], '"7"');
  assert.equal(this.wissenAnfragen[1].body.monatsbudgetTokens, 2500000);
  assert.equal(new URL(this.wissenAnfragen[1].url).searchParams.get('bestaetigt'), 'true');
});
