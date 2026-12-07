import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import axe from 'axe-core';
import { archivAttrappe } from '../hilfen/archiv-attrappe.mjs';
import { keycloakAttrappe } from '../hilfen/keycloak-attrappe.mjs';

const ELEMENTE = [
  'eingangskorb',
  'erfassen',
  'suche',
  'chat',
  'trennblaetter',
  'stapel',
  'kontakte',
  'wissen',
  'wissen-entwuerfe',
  'importe',
  'steuer',
  'vollstaendigkeit',
  'jahresexport',
  'verwaltung-einstellungen',
  'verwaltung-benutzer',
  'verwaltung-dokumentarten',
  'verwaltung-protokoll',
  'chat-auswertung',
  'verwaltung-api-tokens',
  'quellen',
];

Given('die Mandanten «urinet» und «vhf-gsk» sind angelegt', function () {});

Given('die persönliche Startseiten-API ist bereit', async function () {
  await keycloakAttrappe(this);
  await archivAttrappe(this);
  this.startseiteApi = {
    version: 0,
    dto: {
      angepasst: false,
      geaendertAm: null,
      elemente: [],
      katalog: ELEMENTE.map((id) => ({ id, eingefuehrt: 'Bestand' })),
    },
  };
  await this.seite.route('**/api/v1/ich/startseite', async (route) => {
    const request = route.request();
    const etag = `"${this.startseiteApi.version}"`;
    const antwort = (status, body, aktuellesEtag = etag) =>
      route.fulfill({
        status,
        headers: { 'cache-control': 'no-store', etag: aktuellesEtag },
        ...(body === undefined
          ? {}
          : { contentType: 'application/json', body: JSON.stringify(body) }),
      });

    if (request.method() === 'GET') return antwort(200, this.startseiteApi.dto);
    if (request.headers()['if-match'] !== etag) {
      return antwort(412, { fehlercode: 'VERSION_KONFLIKT' });
    }

    if (request.method() === 'PUT') {
      this.startseiteApi.version++;
      this.startseiteApi.dto = {
        ...this.startseiteApi.dto,
        angepasst: true,
        geaendertAm: '2026-12-01T12:00:00Z',
        elemente: request.postDataJSON().elemente,
      };
      return antwort(200, this.startseiteApi.dto, `"${this.startseiteApi.version}"`);
    }

    if (request.method() === 'DELETE') {
      this.startseiteApi.version = 0;
      this.startseiteApi.dto = {
        ...this.startseiteApi.dto,
        angepasst: false,
        geaendertAm: null,
        elemente: [],
      };
      return antwort(204, undefined, `"${this.startseiteApi.version}"`);
    }
    return antwort(405, { fehlercode: 'ANFRAGE_UNGUELTIG' });
  });
});

Given('die persönliche Startseiten-API startet mit allen Elementen ausgeblendet', function () {
  this.startseiteApi.dto = {
    ...this.startseiteApi.dto,
    angepasst: true,
    geaendertAm: '2026-12-01T12:00:00Z',
    elemente: ELEMENTE.map((id) => ({ id, zustand: 'AUSGEBLENDET', position: null })),
  };
});

Given('die persönliche Startseiten-API meldet «Kontakte» als neu', async function () {
  this.startseiteApi.dto = {
    ...this.startseiteApi.dto,
    angepasst: true,
    geaendertAm: '2026-12-05T00:00:00Z',
    katalog: this.startseiteApi.dto.katalog.map((eintrag) =>
      eintrag.id === 'kontakte' ? { ...eintrag, eingefuehrt: '2026-12-06T00:00:00Z' } : eintrag,
    ),
  };
  await this.seite.clock.install({ time: new Date('2026-12-07T12:00:00Z') });
});

When('ich die Startseite anpasse', async function () {
  await this.seite
    .getByRole('button', { name: 'Startseite anpassen', exact: true })
    .first()
    .click();
});

When(
  /^ich «(Suche nach unten|Kontakte nach oben|Suche ausblenden|Speichern|Suche einblenden|Auf Standard zurücksetzen)» wähle$/,
  async function (name) {
    await this.seite.getByRole('button', { name, exact: true }).first().click();
  },
);

When('ich bestätige «Auf Standard zurücksetzen» im Dialog', async function () {
  const name = 'Auf Standard zurücksetzen';
  const dialog = this.seite.getByRole('dialog');
  await dialog.getByRole('button', { name, exact: true }).click();
  await dialog.waitFor({ state: 'hidden' });
});

When('ich «Kontakte als Favorit» per Tastatur wähle', async function () {
  const favorit = this.seite.getByRole('button', { name: 'Kontakte als Favorit', exact: true });
  await favorit.focus();
  await favorit.press('Enter');
});

Then(
  'sind die Favoriten in der Reihenfolge «{word}, {word}, {word}»',
  async function (erstes, zweites, drittes) {
    const section = this.seite.locator('#startseite-favoriten').locator('..');
    assert.deepEqual(await section.locator('li b').allInnerTexts(), [erstes, zweites, drittes]);
  },
);

Then(
  'sind die Favoriten in der Reihenfolge «{word}, {word}, {word}, {word}»',
  async function (erstes, zweites, drittes, viertes) {
    const section = this.seite.locator('#startseite-favoriten').locator('..');
    assert.deepEqual(await section.locator('li b').allInnerTexts(), [
      erstes,
      zweites,
      drittes,
      viertes,
    ]);
  },
);

Then('wird die Favoritenreihenfolge angekündigt', async function () {
  await this.seite
    .locator('app-startseite-bearbeiten [role="status"]')
    .getByText('Kontakte ist Favorit 2 von 4.')
    .waitFor();
});

Then('ist die Startseite gespeichert', async function () {
  await this.seite.getByRole('status').getByText('Startseite gespeichert.').waitFor();
});

Then('wird «Suche» nicht mehr auf der Startseite angezeigt', async function () {
  assert.equal(
    await this.seite
      .locator('app-start a.karte')
      .filter({ hasText: /^Suche/ })
      .count(),
    0,
  );
});

Then('wird «Suche» auf der Startseite angezeigt', async function () {
  await this.seite
    .locator('app-start a.karte')
    .filter({ hasText: /^Suche/ })
    .waitFor();
});

Then('bietet die Seitenleiste «Suche» weiterhin an', async function () {
  await this.seite
    .getByRole('navigation', { name: 'Hauptnavigation' })
    .getByRole('link', { name: 'Suche', exact: true })
    .waitFor();
});

Then('zeigt die Startseite den Leerzustand für ausgeblendete Elemente', async function () {
  const leerzustand = this.seite.getByText('Alle Elemente sind ausgeblendet.', { exact: false });
  await leerzustand.waitFor();
  await leerzustand
    .locator('..')
    .getByRole('button', { name: 'Startseite anpassen', exact: true })
    .waitFor();
});

Then('zeigt «Kontakte» die Pille «Neu»', async function () {
  const kachel = this.seite.locator('app-start a.karte').filter({ hasText: /^Kontakte/ });
  await kachel.getByText('Neu', { exact: true }).waitFor();
});

Then('zeigt die Startseite «Suche» wieder als Favorit', async function () {
  assert.equal(this.startseiteApi.dto.angepasst, false);
  const section = this.seite.locator('#startseite-favoriten').locator('..');
  await section
    .locator('li b')
    .filter({ hasText: /^Suche$/ })
    .waitFor();
});

Then(
  'ist die Startseite bei 375 und 1280 Pixeln in hell und dunkel ohne axe-Befund',
  async function () {
    await this.seite.evaluate(axe.source);
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: 900 });
      for (const farbschema of ['light', 'dark']) {
        await this.seite.emulateMedia({ colorScheme: farbschema });
        const ueberlauf = await this.seite.evaluate(
          () => document.documentElement.scrollWidth > window.innerWidth,
        );
        assert.equal(ueberlauf, false, `horizontaler Überlauf bei ${breite}px, ${farbschema}`);
        const befunde = await this.seite.evaluate(() =>
          window.axe.run(document, {
            runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
          }),
        );
        assert.deepEqual(
          befunde.violations.map(({ id }) => id),
          [],
          `axe-Befunde bei ${breite}px, ${farbschema}`,
        );
      }
    }
  },
);
