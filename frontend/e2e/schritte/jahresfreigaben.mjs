import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';
import { axeBefunde, darstellungAbwarten } from './gemeinsam.mjs';

const origin = new URL(basisUrl).origin;
const TREUHAENDER = {
  urinet: [
    {
      id: 'treuhaender-urinet',
      vorname: 'Aline',
      nachname: 'UriNet',
      rollen: ['TREUHAENDER'],
      status: 'AKTIV',
    },
    {
      id: 'einladung-urinet',
      vorname: 'Beni',
      nachname: 'UriNet',
      rollen: ['TREUHAENDER'],
      status: 'EINGELADEN',
    },
  ],
  'vhf-gsk': [
    {
      id: 'treuhaender-vhf',
      vorname: 'Vera',
      nachname: 'VHF',
      rollen: ['TREUHAENDER'],
      status: 'AKTIV',
    },
    {
      id: 'einladung-vhf',
      vorname: 'Willi',
      nachname: 'VHF',
      rollen: ['TREUHAENDER'],
      status: 'EINGELADEN',
    },
  ],
};

Given('die Jahresfreigaben liefern mandantengebundene synthetische Daten', async function () {
  this.jahresfreigabe = { geleseneMandanten: [], aenderungen: [], rueckfrage: null };
  await this.seite.route(
    (url) =>
      url.origin === origin &&
      (url.pathname === '/api/v1/benutzer' ||
        url.pathname === '/api/v1/steuer/jahresfreigaben' ||
        /^\/api\/v1\/steuer\/jahresfreigaben\/\d{1,4}\/[^/]+\/widerrufen$/.test(url.pathname)),
    async (route) => {
      const anfrage = route.request();
      const url = new URL(anfrage.url());
      if (anfrage.method() === 'GET' && url.pathname === '/api/v1/benutzer') {
        const token = anfrage.headers().authorization?.replace(/^Bearer /, '');
        assert.ok(token, 'Benutzerabfrage ohne Anmeldungstoken');
        const payload = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString('utf8'));
        const mandant = payload.mandant;
        assert.ok(TREUHAENDER[mandant], `unerwarteter Testmandant: ${mandant}`);
        this.jahresfreigabe.geleseneMandanten.push({
          mandant,
          mandantParameter: url.searchParams.has('mandant'),
        });
        return route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify(TREUHAENDER[mandant]),
        });
      }
      if (
        anfrage.method() === 'POST' &&
        (url.pathname === '/api/v1/steuer/jahresfreigaben' ||
          /^\/api\/v1\/steuer\/jahresfreigaben\/\d{1,4}\/[^/]+\/widerrufen$/.test(url.pathname))
      ) {
        const token = anfrage.headers().authorization?.replace(/^Bearer /, '');
        assert.ok(token, 'Jahresfreigabe ohne Anmeldungstoken');
        const payload = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString('utf8'));
        this.jahresfreigabe.aenderungen.push({
          mandant: payload.mandant,
          methode: anfrage.method(),
          pfad: url.pathname,
          koerper: anfrage.postDataJSON(),
        });
        return route.fulfill({ status: 204 });
      }
      return route.fallback();
    },
  );
});

Then('ist die Jahresfreigabekarte nur für Inhaber des Tokenmandanten sichtbar', async function () {
  const { rollen, mandant } = this.keycloak.benutzer;
  if (rollen.includes('inhaber')) {
    const karte = this.seite.getByRole('region', { name: 'Freigaben für den Treuhänder' });
    await karte.waitFor();
    const eigenePerson = mandant === 'urinet' ? 'Aline UriNet' : 'Vera VHF';
    const fremdePerson = mandant === 'urinet' ? 'Vera VHF' : 'Aline UriNet';
    await karte.getByText(eigenePerson, { exact: true }).waitFor();
    assert.equal(await karte.getByText(fremdePerson, { exact: true }).count(), 0);
    assert.ok(this.jahresfreigabe.geleseneMandanten.length > 0);
    assert.ok(
      this.jahresfreigabe.geleseneMandanten.every(
        (eintrag) => eintrag.mandant === mandant && !eintrag.mandantParameter,
      ),
    );
    const einladung = karte
      .getByRole('listitem')
      .filter({ hasText: mandant === 'urinet' ? 'Beni UriNet' : 'Willi VHF' });
    await einladung.getByText('Die Freigabe ist nach der ersten Anmeldung möglich.').waitFor();
    assert.equal(await einladung.getByRole('button').count(), 0);
  } else {
    await this.seite.waitForURL((url) => url.pathname === '/nicht-gefunden');
    assert.equal(
      await this.seite.getByRole('heading', { name: 'Freigaben für den Treuhänder' }).count(),
      0,
    );
    assert.deepEqual(this.jahresfreigabe.geleseneMandanten, []);
  }
});

When('ich die Jahresfreigabe für 2025 mit der Tastatur erteile', async function () {
  const feld = this.seite.getByLabel('Steuerjahr', { exact: true });
  // Erst zählen, wenn die Karte geladen ist: Liste und Karte rufen beim Öffnen je einmal die Benutzer ab
  await feld.waitFor();
  this.jahresfreigabe.abrufeVorSchreiben = this.jahresfreigabe.geleseneMandanten.length;
  await feld.focus();
  await feld.fill('2025');
  await feld.press('Tab');
  const knopf = this.seite.getByRole('button', { name: 'Jahresfreigabe erteilen', exact: true });
  assert.equal(await knopf.evaluate((element) => document.activeElement === element), true);
  this.seite.once('dialog', async (dialog) => {
    this.jahresfreigabe.rueckfrage = dialog.message();
    await dialog.accept();
  });
  const antwort = this.seite.waitForResponse(
    (response) =>
      response.request().method() === 'POST' &&
      new URL(response.url()).pathname === '/api/v1/steuer/jahresfreigaben',
  );
  await this.seite.keyboard.press('Enter');
  assert.equal((await antwort).status(), 204);
  await this.seite
    .getByRole('status')
    .filter({
      hasText: 'Jahresfreigabe für «Aline UriNet», Steuerjahr 2025: erteilt.',
    })
    .waitFor();
});

Then(
  'wird die Jahresfreigabe nach Bestätigung einmalig und mandantengebunden gespeichert',
  async function () {
    assert.match(this.jahresfreigabe.rueckfrage, /Aline UriNet.*Steuerjahr 2025/s);
    assert.match(this.jahresfreigabe.rueckfrage, /keine Schreibrechte/);
    assert.deepEqual(this.jahresfreigabe.aenderungen, [
      {
        mandant: 'urinet',
        methode: 'POST',
        pfad: '/api/v1/steuer/jahresfreigaben',
        koerper: { jahr: 2025, treuhaenderId: 'treuhaender-urinet' },
      },
    ]);
    await this.seite
      .locator('[data-test=jahresfreigaben]')
      .getByText('Aline UriNet', { exact: true })
      .waitFor();
    assert.equal(
      this.jahresfreigabe.geleseneMandanten.length,
      this.jahresfreigabe.abrufeVorSchreiben + 1,
    );
    assert.ok(
      this.jahresfreigabe.geleseneMandanten.every(
        (eintrag) => eintrag.mandant === 'urinet' && !eintrag.mandantParameter,
      ),
    );
  },
);

Then('ist die Jahresfreigabekarte bei 320 Pixeln ohne Überlauf und axe-Befund', async function () {
  await darstellungAbwarten(this.seite);
  const ueberlauf = await this.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean)
      .some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false, 'horizontaler Überlauf bei 320 Pixeln');
  assert.deepEqual(await axeBefunde(this.seite), []);
  assert.ok(await this.seite.getByLabel('Steuerjahr').getAttribute('aria-describedby'));
});
