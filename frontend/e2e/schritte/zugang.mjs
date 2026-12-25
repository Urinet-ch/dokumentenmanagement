import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { join } from 'node:path';
import { axeBefunde } from './gemeinsam.mjs';

const PFAD = '/api/v1/verwaltung/zugang';

Given('die Zugangseinstellung liefert synthetische Daten', async function () {
  this.zugang = {
    stand: { nurTailnet: false, ausnahmeWebseiten: true },
    etag: '"1"',
    aenderungen: [],
  };
  await this.seite.route(
    (url) => url.pathname === PFAD,
    async (route) => {
      const anfrage = route.request();
      if (anfrage.method() === 'GET') {
        return route.fulfill({
          status: 200,
          headers: { ETag: this.zugang.etag },
          contentType: 'application/json',
          body: JSON.stringify(this.zugang.stand),
        });
      }
      if (anfrage.method() === 'PUT') {
        if (anfrage.headers()['if-match'] !== this.zugang.etag) {
          return route.fulfill({
            status: 412,
            contentType: 'application/problem+json',
            body: JSON.stringify({ fehlercode: 'VERSION_KONFLIKT' }),
          });
        }
        const aenderung = anfrage.postDataJSON();
        this.zugang.aenderungen.push(aenderung);
        this.zugang.stand = {
          nurTailnet: aenderung.nurTailnet,
          ausnahmeWebseiten: aenderung.ausnahmeWebseiten,
        };
        this.zugang.etag = '"2"';
        return route.fulfill({
          status: 200,
          headers: { ETag: this.zugang.etag },
          contentType: 'application/json',
          body: JSON.stringify(this.zugang.stand),
        });
      }
      return route.fulfill({ status: 405 });
    },
  );
});

When('ich die Zugangsbeschränkung einschalte', async function () {
  await this.seite.getByRole('checkbox', { name: 'Nur über das Tailnet erreichbar' }).check();
});

When('ich die Änderungen speichern möchte', async function () {
  await this.seite.getByRole('button', { name: 'Änderungen speichern' }).click();
});

Then('ist die Zugangsseite ohne Überlauf oder axe-Befund', async function () {
  await this.seite.getByRole('heading', { name: 'Zugang' }).waitFor();
  const ueberlauf = await this.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean)
      .some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false);
  assert.deepEqual(await axeBefunde(this.seite), []);
  if (process.env.ZUGANG_BILDER) {
    const breite = this.seite.viewportSize().width;
    const schema = await this.seite.evaluate(() =>
      matchMedia('(prefers-color-scheme: dark)').matches ? 'dunkel' : 'hell',
    );
    await this.seite.screenshot({
      path: join(process.env.ZUGANG_BILDER, `zugang-${breite}-${schema}.png`),
      fullPage: true,
    });
  }
});

Then('nennt die Zugangsbestätigung die Folgen und Webseiten-Ausnahme', async function () {
  const dialog = this.seite.getByRole('dialog');
  await dialog
    .getByText('Wenn Sie «Nur über das Tailnet erreichbar» einschalten', { exact: false })
    .waitFor();
  await dialog
    .getByText('Die Webseiten-Schnittstelle bleibt ausserhalb des Tailnets erreichbar.', {
      exact: true,
    })
    .waitFor();
  await dialog.getByRole('button', { name: 'Abbrechen' }).click();
  assert.equal(this.zugang.aenderungen.length, 0);

  await this.seite.getByRole('button', { name: 'Änderungen speichern' }).click();
  const zweiteBestaetigung = this.seite.getByRole('dialog');
  await zweiteBestaetigung.getByRole('button', { name: 'Bestätigen und speichern' }).click();
  await this.seite.getByText('Die Zugangseinstellung wurde gespeichert.').waitFor();
  assert.deepEqual(this.zugang.aenderungen, [
    { nurTailnet: true, ausnahmeWebseiten: true, bestaetigt: true },
  ]);
});

Then('nennt Impressum und Hilfe DB-IP und CC BY 4.0', async function () {
  await this.seite.getByRole('link', { name: 'Impressum' }).click();
  await this.seite.getByRole('heading', { name: 'Impressum' }).waitFor();
  await this.seite
    .getByText('Die Länderliste basiert auf «IP to Country Lite» von DB-IP.', { exact: false })
    .waitFor();
  await this.seite.getByRole('link', { name: 'DB-IP (öffnet in neuem Tab)' }).waitFor();
  await this.seite.getByRole('link', { name: 'CC BY 4.0 (öffnet in neuem Tab)' }).waitFor();
  await this.seite.getByRole('button', { name: 'Hilfe' }).click();
  await this.seite
    .getByRole('dialog', { name: 'Hilfe' })
    .getByRole('link', { name: 'Ganze Anleitung öffnen' })
    .click();
  const namennung = this.seite.getByText(
    'Die Länderliste basiert auf «IP to Country Lite» von DB-IP und steht unter CC BY 4.0.',
    { exact: false },
  );
  await namennung.waitFor();
  await namennung.getByRole('link', { name: 'Impressum' }).waitFor();
  assert.equal(await namennung.locator('a[href^="http"]').count(), 0);
});
