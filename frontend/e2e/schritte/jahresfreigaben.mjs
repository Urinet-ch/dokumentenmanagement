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
const MITARBEITER = {
  id: 'frueher-treu',
  vorname: 'Alex',
  nachname: 'Beispiel',
  rollen: ['MITARBEITER'],
  status: 'AKTIV',
};

Given('die Jahresfreigaben liefern mandantengebundene synthetische Daten', async function () {
  this.jahresfreigabe = {
    geleseneMandanten: [],
    freigabenGelesen: [],
    aenderungen: [],
    aktive: { urinet: [], 'vhf-gsk': [] },
    rueckfrage: null,
  };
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
          body: JSON.stringify([...TREUHAENDER[mandant], MITARBEITER]),
        });
      }
      if (anfrage.method() === 'GET' && url.pathname === '/api/v1/steuer/jahresfreigaben') {
        const token = anfrage.headers().authorization?.replace(/^Bearer /, '');
        assert.ok(token, 'Jahresfreigabeliste ohne Anmeldungstoken');
        const payload = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString('utf8'));
        const mandant = payload.mandant;
        assert.ok(this.jahresfreigabe.aktive[mandant], `unerwarteter Testmandant: ${mandant}`);
        this.jahresfreigabe.freigabenGelesen.push({
          mandant,
          mandantParameter: url.searchParams.has('mandant'),
        });
        return route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify(this.jahresfreigabe.aktive[mandant]),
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
        if (url.pathname === '/api/v1/steuer/jahresfreigaben') {
          const freigabe = anfrage.postDataJSON();
          this.jahresfreigabe.aktive[payload.mandant].push({
            treuhaenderId: freigabe.treuhaenderId,
            jahr: freigabe.jahr,
            freigegebenAm: '2026-01-10T10:00:00Z',
          });
        } else {
          const widerruf = /^\/api\/v1\/steuer\/jahresfreigaben\/(\d{1,4})\/([^/]+)\/widerrufen$/.exec(
            url.pathname,
          );
          this.jahresfreigabe.aktive[payload.mandant] = this.jahresfreigabe.aktive[
            payload.mandant
          ].filter(
            (freigabe) =>
              freigabe.jahr !== Number(widerruf[1]) || freigabe.treuhaenderId !== widerruf[2],
          );
        }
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
    const eigeneId = mandant === 'urinet' ? 'treuhaender-urinet' : 'treuhaender-vhf';
    const fremdePerson = mandant === 'urinet' ? 'Vera VHF' : 'Aline UriNet';
    const fremdeId = mandant === 'urinet' ? 'treuhaender-vhf' : 'treuhaender-urinet';
    await karte
      .getByRole('heading', { name: `${eigenePerson} (ID: ${eigeneId})`, exact: true })
      .waitFor();
    assert.equal(
      await karte
        .getByRole('heading', { name: `${fremdePerson} (ID: ${fremdeId})`, exact: true })
        .count(),
      0,
    );
    assert.ok(this.jahresfreigabe.geleseneMandanten.length > 0);
    assert.ok(
      this.jahresfreigabe.geleseneMandanten.every(
        (eintrag) => eintrag.mandant === mandant && !eintrag.mandantParameter,
      ),
    );
    assert.ok(this.jahresfreigabe.freigabenGelesen.length > 0);
    assert.ok(
      this.jahresfreigabe.freigabenGelesen.every(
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
    assert.deepEqual(this.jahresfreigabe.freigabenGelesen, []);
  }
});

When('ich die Jahresfreigabe für 2025 mit der Tastatur erteile', async function () {
  const feld = this.seite.getByLabel('Steuerjahr', { exact: true });
  // Erst zählen, wenn die Karte geladen ist: Liste und Karte rufen beim Öffnen je einmal die Benutzer ab
  await feld.waitFor();
  this.jahresfreigabe.abrufeVorSchreiben = this.jahresfreigabe.geleseneMandanten.length;
  this.jahresfreigabe.freigabenVorSchreiben = this.jahresfreigabe.freigabenGelesen.length;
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
      .getByRole('heading', { name: 'Aline UriNet (ID: treuhaender-urinet)', exact: true })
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
    assert.ok(
      this.jahresfreigabe.freigabenGelesen.some(
        (eintrag) => eintrag.mandant === 'urinet' && !eintrag.mandantParameter,
      ),
    );
    assert.equal(
      this.jahresfreigabe.freigabenGelesen.length,
      this.jahresfreigabe.freigabenVorSchreiben + 1,
    );
  },
);

Given('eine aktive Jahresfreigabe gehört einer Person ohne Treuhänderrolle', function () {
  this.jahresfreigabe.aktive.urinet = [
    { treuhaenderId: MITARBEITER.id, jahr: 2025, freigegebenAm: '2026-01-10T10:00:00Z' },
  ];
});

Then('zeigt die Karte das freigegebene Jahr samt Zeitpunkt für diese Person', async function () {
  const karte = this.seite.getByRole('region', { name: 'Freigaben für den Treuhänder' });
  const person = karte.getByRole('listitem').filter({
    hasText: 'Alex Beispiel (ID: frueher-treu)',
  });
  await person.getByText('Steuerjahr 2025', { exact: true }).waitFor();
  await person.getByText('Freigegeben am 10.01.2026 11:00', { exact: false }).waitFor();
  await person
    .getByText(
      'Nur ein aktiver Benutzer mit der eindeutigen Rolle «Treuhänder» kann neue Freigaben erhalten. Bestehende Freigaben bleiben sichtbar und können widerrufen werden.',
      { exact: true },
    )
    .waitFor();
});

When('ich die Freigabe für Steuerjahr 2025 mit der Tastatur widerrufe', async function () {
  const knopf = this.seite.getByRole('button', {
    name: 'Jahresfreigabe für Steuerjahr 2025 widerrufen; Zielperson: Nicht mehr zugeordnete Person (ID: frueher-treu)',
    exact: true,
  });
  await this.seite.evaluate(() => document.activeElement?.blur());
  for (let versuch = 0; versuch < 80; versuch++) {
    await this.seite.keyboard.press('Tab');
    if (await knopf.evaluate((element) => document.activeElement === element)) break;
    if (versuch === 79) assert.fail('Widerruf ist mit Tab nicht erreichbar');
  }
  assert.equal(await knopf.evaluate((element) => element.matches(':focus-visible')), true);
  this.jahresfreigabe.freigabenVorWiderruf = this.jahresfreigabe.freigabenGelesen.length;
  this.seite.once('dialog', async (dialog) => {
    this.jahresfreigabe.rueckfrage = dialog.message();
    await dialog.accept();
  });
  const antwort = this.seite.waitForResponse(
    (response) =>
      response.request().method() === 'POST' &&
      /\/api\/v1\/steuer\/jahresfreigaben\/2025\/[^/]+\/widerrufen$/.test(
        new URL(response.url()).pathname,
      ),
  );
  await this.seite.keyboard.press('Enter');
  assert.equal((await antwort).status(), 204);
});

Then('wird die Freigabe für Steuerjahr 2025 nach dem Widerruf nicht mehr angezeigt', async function () {
  assert.match(this.jahresfreigabe.rueckfrage, /Alex Beispiel.*Steuerjahr 2025/s);
  const karte = this.seite.getByRole('region', { name: 'Freigaben für den Treuhänder' });
  await karte.getByText('Jahresfreigabe für «Alex Beispiel», Steuerjahr 2025: widerrufen.').waitFor();
  assert.equal(await karte.getByText('Steuerjahr 2025', { exact: true }).count(), 0);
  assert.equal(
    this.jahresfreigabe.freigabenGelesen.length,
    this.jahresfreigabe.freigabenVorWiderruf + 1,
  );
  assert.ok(
    this.jahresfreigabe.aenderungen.some(
      (eintrag) =>
        eintrag.mandant === 'urinet' &&
        eintrag.pfad === `/api/v1/steuer/jahresfreigaben/2025/${MITARBEITER.id}/widerrufen`,
    ),
  );
});

Then('ist die Jahresfreigabekarte bei 320 Pixeln ohne Überlauf und axe-Befund', async function () {
  await darstellungAbwarten(this.seite);
  const ueberlauf = await this.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean)
      .some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false, 'horizontaler Überlauf bei 320 Pixeln');
  assert.deepEqual(await axeBefunde(this.seite), []);
  assert.ok(await this.seite.getByRole('spinbutton', { name: 'Steuerjahr', exact: true }).getAttribute('aria-describedby'));
});
