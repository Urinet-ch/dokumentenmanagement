import { Given, Then } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { join } from 'node:path';
import { axeBefunde } from './gemeinsam.mjs';

const PFAD = '/api/v1/einstellungen/mail-absender';

Given('der E-Mail-Eingang liefert synthetische Daten', async function () {
  this.mailAdressen = ['erlaubt@example.invalid'];
  this.mailAnfragen = 0;
  await this.seite.route((url) => url.pathname === PFAD, async (route) => {
    this.mailAnfragen++;
    const anfrage = route.request();
    if (anfrage.method() === 'POST') {
      this.mailAdressen.push(anfrage.postDataJSON().adresse);
      return route.fulfill({ status: 204 });
    }
    if (anfrage.method() === 'DELETE') {
      this.mailAdressen = this.mailAdressen.filter((adresse) => adresse !== anfrage.postDataJSON().adresse);
      return route.fulfill({ status: 204 });
    }
    return route.fulfill({ json: { mandant: 'urinet', sammeladresse: null, adressen: this.mailAdressen } });
  });
});

Then('ist die Absenderliste für die Geschäftsstelle nicht erreichbar', async function () {
  await this.seite.waitForURL((url) => url.pathname === '/nicht-gefunden');
  assert.equal(await this.seite.getByRole('button', { name: 'E-Mail-Eingang' }).count(), 0);
  assert.equal(this.mailAnfragen, 0);
});

Then('ist die Absenderliste für die Geschäftsstelle nicht erreichbar und das Archiv lehnt ihre Anfrage ab',
  { timeout: 120_000 }, async function () {
    await this.seite.waitForURL((url) => url.pathname === '/nicht-gefunden');
    assert.equal(await this.seite.getByRole('button', { name: 'E-Mail-Eingang' }).count(), 0);
    const status = await this.seite.evaluate(async ({ pfad, token }) => {
      const antwort = await fetch(pfad, { headers: { authorization: `Bearer ${token}` } });
      return antwort.status;
    }, { pfad: PFAD, token: this.keycloak.accessToken });
    assert.equal(status, 403);
    if (this.weiterleitung.fehler) throw this.weiterleitung.fehler;
  });

Then('ist die Absenderliste bedienbar und ohne Überlauf oder axe-Befund', { timeout: 120_000 }, async function () {
  await this.seite.getByRole('heading', { name: 'E-Mail-Eingang' }).waitFor();
  await this.seite.getByText('Nicht eingerichtet').waitFor();
  const ueberlauf = await this.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean).some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false);
  assert.deepEqual(await axeBefunde(this.seite), []);
  if (process.env.MAIL_ABSENDER_BILDER) {
    const breite = this.seite.viewportSize().width;
    const schema = await this.seite.evaluate(() => matchMedia('(prefers-color-scheme: dark)').matches ? 'dunkel' : 'hell');
    await this.seite.screenshot({ path: join(process.env.MAIL_ABSENDER_BILDER, `mail-${breite}-${schema}.png`),
      fullPage: true });
  }
  await this.seite.getByLabel('Absenderadresse').fill('neu@example.invalid');
  await this.seite.getByRole('button', { name: 'Absender hinzufügen' }).click();
  await this.seite.getByText('neu@example.invalid').waitFor();
  await this.seite.getByRole('button', { name: 'Entfernen: neu@example.invalid' }).click();
  await this.seite.getByRole('button', { name: 'Ja, entfernen' }).click();
  await this.seite.getByText('neu@example.invalid').waitFor({ state: 'hidden' });
});
