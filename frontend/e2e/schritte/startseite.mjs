import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import axe from 'axe-core';
import { archivAttrappe, STARTSEITE_ELEMENTE as ELEMENTE } from '../hilfen/archiv-attrappe.mjs';
import { keycloakAttrappe } from '../hilfen/keycloak-attrappe.mjs';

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

    if (request.method() === 'GET') {
      if (this.startseiteApi.getFehler) return antwort(500, { fehlercode: 'INTERNER_FEHLER' });
      return antwort(200, this.startseiteApi.dto);
    }
    if (!request.headers()['if-match']) {
      return antwort(428, { fehlercode: 'VERSION_FEHLT' });
    }
    if (request.headers()['if-match'] !== etag) {
      return antwort(412, { fehlercode: 'VERSION_KONFLIKT' });
    }

    if (request.method() === 'PUT') {
      if (this.startseiteApi.konflikt) {
        this.startseiteApi.konflikt = false;
        this.startseiteApi.version++;
        this.startseiteApi.dto = {
          ...this.startseiteApi.dto,
          angepasst: true,
          elemente: [{ id: 'chat', zustand: 'FAVORIT', position: 1 }],
        };
        return antwort(412, { fehlercode: 'VERSION_KONFLIKT' });
      }
      if (this.startseiteApi.putFehler) {
        this.startseiteApi.putFehler = false;
        return antwort(500, { fehlercode: 'INTERNER_FEHLER' });
      }
      let body;
      try {
        body = request.postDataJSON();
      } catch (fehler) {
        if (!(fehler instanceof SyntaxError)) throw fehler;
        return antwort(400, { fehlercode: 'ANFRAGE_UNGUELTIG' });
      }
      const elemente = body?.elemente;
      const ids = new Set();
      const positionen = [];
      if (
        !Array.isArray(elemente) ||
        elemente.length > ELEMENTE.length ||
        elemente.some((element) => {
          if (!element || !ELEMENTE.includes(element.id) || ids.has(element.id)) return true;
          ids.add(element.id);
          if (element.zustand === 'FAVORIT') {
            if (!Number.isInteger(element.position) || element.position < 1) return true;
            positionen.push(element.position);
            return false;
          }
          return element.zustand !== 'AUSGEBLENDET' || element.position != null;
        }) ||
        positionen.sort((a, b) => a - b).some((position, index) => position !== index + 1)
      ) {
        return antwort(400, { fehlercode: 'ANFRAGE_UNGUELTIG' });
      }
      if (
        this.startseiteApi.rechtEntziehen &&
        elemente.some((element) => element.id === 'verwaltung-benutzer')
      ) {
        this.startseiteApi.rechtEntziehen = false;
        this.keycloak.benutzer.rollen = ['mitarbeiter', 'offline_access'];
        return antwort(403, { fehlercode: 'NICHT_ERLAUBT' });
      }
      this.startseiteApi.version++;
      this.startseiteApi.dto = {
        ...this.startseiteApi.dto,
        angepasst: true,
        geaendertAm: '2026-12-01T12:00:00Z',
        elemente,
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

Given('die Startseiten-API kann den Stand nicht laden', function () {
  this.startseiteApi.getFehler = true;
});

Given('die Startseite wird auf einem anderen Gerät geändert', function () {
  this.startseiteApi.konflikt = true;
});

Given('die Startseiten-API entzieht beim Speichern das Recht auf «Benutzer»', function () {
  this.startseiteApi.rechtEntziehen = true;
});

Given('das nächste Speichern der Startseite schlägt fehl', function () {
  this.startseiteApi.putFehler = true;
});

Given('ein synthetisches Dokument wartet im Eingangskorb', function () {
  this.archiv.eintraege.push({ id: '00000000-0000-4000-8000-000000000001' });
});

When('das Gerät geht offline', async function () {
  await this.kontext.setOffline(true);
});

When('ich blende den Eingangskorb aus', async function () {
  await this.seite.getByRole('button', { name: 'Eingangskorb ausblenden', exact: true }).click();
});

When('ich gehe im Browser zurück und lehne das Verwerfen ab', async function () {
  const abfrage = this.seite.waitForEvent('dialog');
  const navigation = this.seite.goBack();
  await (await abfrage).dismiss();
  await navigation;
});

When('ich gehe im Browser zurück und bestätige das Verwerfen', async function () {
  const abfrage = this.seite.waitForEvent('dialog');
  const navigation = this.seite.goBack();
  await (await abfrage).accept();
  await navigation;
});

Then('ist die Anpassung mit Offline-Begründung gesperrt', async function () {
  const knopf = this.seite
    .getByRole('button', { name: 'Startseite anpassen', exact: true })
    .first();
  await knopf.waitFor();
  assert.equal(await knopf.isDisabled(), true);
  assert.equal(await knopf.getAttribute('aria-describedby'), 'startseite-offline');
  await this.seite.getByText('Ohne Verbindung können Sie die Startseite nur ansehen.').waitFor();
});

Then('zeigt die Startseite den Ladefehler und sperrt die Anpassung', async function () {
  await this.seite
    .getByRole('alert')
    .getByText(/persönliche Startseite konnte nicht geladen/)
    .waitFor();
  assert.equal(
    await this.seite
      .getByRole('button', { name: 'Startseite anpassen', exact: true })
      .first()
      .isDisabled(),
    true,
  );
  await this.seite
    .locator('app-start a.karte')
    .filter({ hasText: /^Suche/ })
    .waitFor();
});

Then('ist der neu geladene Stand im Bearbeitungsmodus sichtbar', async function () {
  await this.seite
    .getByRole('alert')
    .getByText(/auf einem anderen Gerät geändert/)
    .waitFor();
  assert.equal(
    await this.seite.getByRole('button', { name: 'Chat als Favorit' }).getAttribute('aria-pressed'),
    'true',
  );
  assert.equal(
    await this.seite
      .getByRole('button', { name: 'Kontakte als Favorit' })
      .getAttribute('aria-pressed'),
    'false',
  );
});

Then('bleiben die Änderungen mit Fehlermeldung im Bearbeitungsmodus', async function () {
  await this.seite
    .getByRole('alert')
    .getByText(/Bitte versuchen Sie es erneut/)
    .waitFor();
  assert.equal(
    await this.seite
      .getByRole('button', { name: 'Kontakte als Favorit' })
      .getAttribute('aria-pressed'),
    'true',
  );
});

Then('sind Favoriten und Gruppen als Überschriften und Listen ausgezeichnet', async function () {
  const favoriten = this.seite.locator('section[aria-labelledby="startseite-favoriten"]');
  assert.equal(await favoriten.locator('h3#startseite-favoriten').count(), 1);
  assert.ok((await favoriten.locator('ul > li').count()) > 0);
  assert.ok(
    (await this.seite.locator('app-start section[aria-labelledby^="abschnitt-"] h3').count()) > 0,
  );
  assert.ok(
    (await this.seite.locator('app-start section[aria-labelledby^="abschnitt-"] ul > li').count()) >
      0,
  );
});

Then('zeigt der Favorit Eingangskorb die Anzahl und Hervorhebung', async function () {
  const karte = this.seite
    .locator('app-start #startseite-favoriten')
    .locator('..')
    .locator('a.karte')
    .filter({ hasText: /^Eingangskorb/ });
  await karte.getByText('1 Dokument wartet').waitFor();
  assert.equal(await karte.evaluate((element) => element.classList.contains('hervor')), true);
});

Then('bleibt der Eingangskorb-Zähler in der Seitenleiste sichtbar', async function () {
  assert.equal(
    await this.seite
      .locator('app-start a.karte')
      .filter({ hasText: /^Eingangskorb/ })
      .count(),
    0,
  );
  await this.seite
    .locator('[data-test="eingangskorb-zaehler"]')
    .getByText('1', { exact: true })
    .waitFor();
});

When('ich öffne die Startseitenanpassung von Mein Konto', async function () {
  await this.seite
    .locator('app-konto-seite')
    .getByRole('link', { name: 'Startseite anpassen' })
    .click();
});

Then('ist der Bearbeitungsmodus geöffnet', async function () {
  await this.seite
    .locator('app-startseite-bearbeiten')
    .getByRole('heading', { name: 'Startseite anpassen' })
    .waitFor();
});

Then('ist der Bearbeitungsmodus geschlossen', async function () {
  await this.seite.locator('app-startseite-bearbeiten').waitFor({ state: 'hidden' });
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
    const knopf = this.seite.getByRole('button', { name, exact: true }).first();
    if (name.endsWith('nach unten') || name.endsWith('nach oben')) {
      await knopf.focus();
      await knopf.press('Enter');
      await knopf.evaluate((element) => {
        if (document.activeElement !== element) throw new Error('Fokus nach Sortieren verloren');
      });
    } else {
      await knopf.click();
    }
  },
);

When('ich bestätige «Auf Standard zurücksetzen» im Dialog', async function () {
  const name = 'Auf Standard zurücksetzen';
  const dialog = this.seite.getByRole('dialog');
  await dialog.getByRole('button', { name, exact: true }).click();
  await dialog.waitFor({ state: 'hidden' });
});

When(/^ich «(.+) als Favorit» per Tastatur wähle$/, async function (element) {
  const favorit = this.seite.getByRole('button', { name: `${element} als Favorit`, exact: true });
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

Then(
  'entfällt der Favoritenabschnitt und die Archivgruppe zeigt «Eingangskorb, Erfassen, Suche» in Katalogreihenfolge',
  async function () {
    assert.equal(await this.seite.locator('#startseite-favoriten').count(), 0);
    const archiv = this.seite.locator('section[aria-labelledby="abschnitt-archiv"]');
    const namen = await archiv.locator('li b').allInnerTexts();
    assert.deepEqual(namen.slice(0, 3), ['Eingangskorb', 'Erfassen', 'Suche']);
  },
);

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

Then('werden die Rechte aktualisiert und der Startseitenfehler angezeigt', async function () {
  await this.seite
    .getByRole('alert')
    .getByText('Ihre Rechte haben sich geändert. Die Startseite wurde neu geladen.')
    .waitFor();
  assert.ok(this.keycloak.erneuerungen > 0, 'Access-Token wurde nach HTTP 403 nicht erneuert');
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
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        return (
          navigation &&
          !navigation.classList.contains('mat-drawer-animating') &&
          (viewport < 960 || navigation.classList.contains('mat-drawer-opened'))
        );
      }, breite);
      for (const farbschema of ['light', 'dark']) {
        await this.seite.emulateMedia({ colorScheme: farbschema });
        const ueberlauf = await this.seite.evaluate(
          () => document.documentElement.scrollWidth > window.innerWidth,
        );
        assert.equal(ueberlauf, false, `horizontaler Überlauf bei ${breite}px, ${farbschema}`);
        if (await this.seite.locator('app-startseite-bearbeiten').count()) {
          const zuKlein = await this.seite
            .locator('app-startseite-bearbeiten button')
            .evaluateAll((buttons) =>
              buttons
                .filter((button) => {
                  const { width, height } = button.getBoundingClientRect();
                  return width < 44 || height < 44;
                })
                .map((button) => button.getAttribute('aria-label') ?? button.textContent.trim()),
            );
          assert.deepEqual(zuKlein, [], `Zu kleine Bedienflächen bei ${breite}px, ${farbschema}`);
          const ueberlappungen = await this.seite
            .locator('app-startseite-bearbeiten .funktion')
            .evaluateAll((karten) =>
              karten
                .filter((karte) => {
                  const text = karte.querySelector('.text').getBoundingClientRect();
                  const aktionen = karte.querySelector('.kachel-aktionen').getBoundingClientRect();
                  return (
                    text.bottom > aktionen.top &&
                    text.top < aktionen.bottom &&
                    text.right > aktionen.left &&
                    text.left < aktionen.right
                  );
                })
                .map((karte) => karte.querySelector('b').textContent.trim()),
            );
          assert.deepEqual(
            ueberlappungen,
            [],
            `Überlappende Kacheln bei ${breite}px, ${farbschema}`,
          );
        }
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
        if (process.env.STARTSEITE_BILDER) {
          const modus = (await this.seite.locator('app-startseite-bearbeiten').count())
            ? 'bearbeiten'
            : 'ansicht';
          await this.seite.screenshot({
            path: `${process.env.STARTSEITE_BILDER}/${modus}-${breite}-${farbschema}.png`,
            fullPage: true,
            animations: 'disabled',
          });
        }
      }
    }
  },
);
