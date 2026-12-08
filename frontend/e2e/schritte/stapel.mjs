import { Given, Then } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';
import { ohneUeberlaufUndAxe } from './mein-konto.mjs';

const origin = new URL(basisUrl).origin;

Given('die Stapel-Schnittstelle ist eine Attrappe', async function () {
  this.stapelAnfragen = [];
  await this.seite.route(
    (url) => url.origin === origin && url.pathname === '/api/v1/stapel',
    async (route) => {
      const anfrage = route.request();
      this.stapelAnfragen.push(`${anfrage.method()} /api/v1/stapel`);
      if (!(await anfrage.headerValue('authorization'))?.startsWith('Bearer ')) {
        return route.fulfill({
          status: 401,
          contentType: 'application/problem+json',
          body: '{"fehlercode":"NICHT_ANGEMELDET"}',
        });
      }
      return route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: '[]',
      });
    },
  );
});

Then('zeigt die Stapel-Seite den leeren Zustand', async function () {
  await this.seite.getByRole('heading', { name: 'Stapel', level: 1 }).waitFor();
  await this.seite
    .locator('section.liste')
    .getByText('Es sind keine Stapel vorhanden.', { exact: true })
    .waitFor();
  assert.equal(
    await this.seite.getByText('Es sind keine Stapel vorhanden.', { exact: true }).count(),
    1,
  );
  assert.deepEqual(this.stapelAnfragen, ['GET /api/v1/stapel']);
});

Then('ist die Seite «Stapel» ohne Überlauf und Sichtbefund', async function () {
  await ohneUeberlaufUndAxe(this, 'stapel', process.env.STAPEL_BILDER ?? '');
});
