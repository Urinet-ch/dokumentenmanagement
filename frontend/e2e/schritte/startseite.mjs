import { After, Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { axeBefunde } from './gemeinsam.mjs';
import { archivAttrappe, STARTSEITE_ELEMENTE as ELEMENTE } from '../hilfen/archiv-attrappe.mjs';
import { basisUrl, keycloakAttrappe } from '../hilfen/keycloak-attrappe.mjs';
import { sucheAttrappe } from '../hilfen/suche-attrappe.mjs';

Given('die persönliche Startseiten-API ist bereit', async function () {
  await keycloakAttrappe(this);
  await archivAttrappe(this);
  this.startseiteApi = {
    version: 0,
    mutationen: 0,
    dto: {
      angepasst: false,
      geaendertAm: null,
      elemente: [],
      katalog: ELEMENTE.map((id) => ({ id, eingefuehrt: 'Bestand' })),
    },
  };
  await startseiteApiAnbinden(this);
});

async function startseiteApiAnbinden(welt) {
  const { seite, startseiteApi, keycloak } = welt;
  await seite.route('**/api/v1/ich/startseite', async (route) => {
    const request = route.request();
    const etag = `"${startseiteApi.version}"`;
    const antwort = (status, body, aktuellesEtag = etag) =>
      route.fulfill({
        status,
        headers: { 'cache-control': 'no-store', etag: aktuellesEtag },
        ...(body === undefined
          ? {}
          : { contentType: 'application/json', body: JSON.stringify(body) }),
      });

    if (request.method() === 'GET') {
      if (startseiteApi.getFehler) {
        return antwort(startseiteApi.getFehler, { fehlercode: 'INTERNER_FEHLER' });
      }
      if (startseiteApi.getWarten) {
        await new Promise((resolve) => {
          startseiteApi.getFreigeben = resolve;
        });
      }
      return antwort(200, startseiteApi.dto);
    }
    if (request.method() === 'PUT' || request.method() === 'DELETE') {
      startseiteApi.mutationen++;
    }
    if (!request.headers()['if-match']) {
      return antwort(428, { fehlercode: 'VERSION_FEHLT' });
    }
    if (request.headers()['if-match'] !== etag) {
      return antwort(412, { fehlercode: 'VERSION_KONFLIKT' });
    }

    if (request.method() === 'PUT') {
      if (startseiteApi.konflikt) {
        startseiteApi.konflikt = false;
        startseiteApi.version++;
        startseiteApi.dto = {
          ...startseiteApi.dto,
          angepasst: true,
          elemente: [{ id: 'chat', zustand: 'FAVORIT', position: 1 }],
        };
        return antwort(412, { fehlercode: 'VERSION_KONFLIKT' });
      }
      if (startseiteApi.putFehler) {
        startseiteApi.putFehler = false;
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
        startseiteApi.rechtEntziehen &&
        elemente.some((element) => element.id === 'verwaltung-benutzer')
      ) {
        startseiteApi.rechtEntziehen = false;
        keycloak.benutzer.rollen = ['mitarbeiter', 'offline_access'];
        return antwort(403, { fehlercode: 'NICHT_ERLAUBT' });
      }
      startseiteApi.version++;
      startseiteApi.dto = {
        ...startseiteApi.dto,
        angepasst: true,
        geaendertAm: '2026-12-01T12:00:00Z',
        elemente,
      };
      return antwort(200, startseiteApi.dto, `"${startseiteApi.version}"`);
    }

    if (request.method() === 'DELETE') {
      if (startseiteApi.deleteFehler) {
        startseiteApi.deleteFehler = false;
        return antwort(500, { fehlercode: 'INTERNER_FEHLER' });
      }
      startseiteApi.version = 0;
      startseiteApi.dto = {
        ...startseiteApi.dto,
        angepasst: false,
        geaendertAm: null,
        elemente: [],
      };
      return antwort(204, undefined, `"${startseiteApi.version}"`);
    }
    return antwort(405, { fehlercode: 'ANFRAGE_UNGUELTIG' });
  });
}

After(async function () {
  this.startseiteApi?.getFreigeben?.();
  await this.zweitgeraet?.kontext.close();
});

Given('die Startseiten-API verzögert eine gespeicherte Anpassung', function () {
  this.startseiteApi.getWarten = true;
  this.startseiteApi.version = 1;
  this.startseiteApi.dto = {
    ...this.startseiteApi.dto,
    angepasst: true,
    geaendertAm: '2026-12-01T12:00:00Z',
    elemente: [{ id: 'kontakte', zustand: 'FAVORIT', position: 1 }],
  };
});

Then('zeigt die Startseite beim Laden nur den Platzhalter', async function () {
  await this.seite.getByText('Startseite wird geladen …', { exact: true }).waitFor();
  assert.equal(await this.seite.locator('app-start a.karte').count(), 0);
});

Then('erscheint nach der Zeitgrenze das Standardlayout ohne späteren Sprung', async function () {
  await this.seite.getByText(/Das Laden dauert länger als erwartet/).waitFor();
  const favoriten = this.seite.locator('#startseite-favoriten').locator('..');
  assert.deepEqual(await favoriten.locator('li b').allInnerTexts(), [
    'Eingangskorb',
    'Erfassen',
    'Suche',
  ]);
  const antwort = this.seite.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/ich/startseite' &&
      response.request().method() === 'GET',
  );
  this.startseiteApi.getWarten = false;
  this.startseiteApi.getFreigeben();
  assert.equal((await antwort).status(), 200);
  assert.deepEqual(await favoriten.locator('li b').allInnerTexts(), [
    'Eingangskorb',
    'Erfassen',
    'Suche',
  ]);
  await this.seite
    .getByRole('button', { name: 'Startseite anpassen', exact: true })
    .first()
    .click();
  await favoriten
    .locator('li b')
    .filter({ hasText: /^Kontakte$/ })
    .waitFor();
});

Given('derselbe Benutzer ist auch in einem zweiten Browser-Kontext angemeldet', async function () {
  const kontext = await this.browser.newContext({ locale: 'de-CH', serviceWorkers: 'block' });
  const seite = await kontext.newPage();
  const geraet = { kontext, seite, startseiteApi: this.startseiteApi };
  this.zweitgeraet = geraet;
  const keycloak = await keycloakAttrappe(geraet);
  keycloak.benutzer = this.keycloak.benutzer;
  await archivAttrappe(geraet);
  await startseiteApiAnbinden(geraet);
  await seite.goto(basisUrl);
  await seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
  await seite.getByRole('link', { name: /^Mein Konto/ }).waitFor();
  await seite.getByRole('button', { name: 'Startseite anpassen', exact: true }).first().click();
  await seite.getByRole('button', { name: 'Chat als Favorit', exact: true }).click();
});

When('der zweite Browser versucht seinen veralteten Entwurf zu speichern', async function () {
  const seite = this.zweitgeraet.seite;
  const antwort = seite.waitForResponse(
    (response) =>
      new URL(response.url()).pathname === '/api/v1/ich/startseite' &&
      response.request().method() === 'PUT',
  );
  await seite.getByRole('button', { name: 'Speichern', exact: true }).first().click();
  assert.equal((await antwort).status(), 412);
});

Then('meldet der zweite Browser den Konflikt und zeigt den neuen Stand', async function () {
  const seite = this.zweitgeraet.seite;
  await seite
    .getByRole('alert')
    .getByText(/auf einem anderen Gerät geändert/)
    .waitFor();
  assert.equal(
    await seite.getByRole('button', { name: 'Kontakte als Favorit' }).getAttribute('aria-pressed'),
    'true',
  );
  assert.equal(
    await seite.getByRole('button', { name: 'Chat als Favorit' }).getAttribute('aria-pressed'),
    'false',
  );
});

When(
  'der zweite Browser neu geladen und derselbe Benutzer erneut angemeldet wird',
  async function () {
    const seite = this.zweitgeraet.seite;
    await seite.reload();
    await seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
    await seite.getByRole('link', { name: /^Mein Konto/ }).waitFor();
  },
);

Then('zeigt der zweite Browser den gespeicherten Favoriten «Kontakte»', async function () {
  const favoriten = this.zweitgeraet.seite.locator('#startseite-favoriten').locator('..');
  await favoriten
    .locator('li b')
    .filter({ hasText: /^Kontakte$/ })
    .waitFor();
});
Given('die Startseiten-API kann den Stand nicht laden', function () {
  this.startseiteApi.getFehler = 500;
});

Given('die Startseiten-API antwortet beim Laden mit HTTP 404', function () {
  this.startseiteApi.getFehler = 404;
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

Given('das nächste Zurücksetzen der Startseite schlägt fehl', function () {
  this.startseiteApi.deleteFehler = true;
});

Given('ein synthetisches Dokument wartet im Eingangskorb', function () {
  this.archiv.eintraege.push({ id: '00000000-0000-4000-8000-000000000001' });
});

Given('die Suche liefert synthetische Suchtreffer', async function () {
  await sucheAttrappe(this, { nurDokumentliste: true });
});

When('das Gerät geht offline', async function () {
  await this.kontext.setOffline(true);
});

When('ich die Ansicht auf Handybreite ändere', async function () {
  await this.seite.setViewportSize({ width: 375, height: 900 });
  await this.seite.getByRole('button', { name: 'Menü öffnen', exact: true }).waitFor();
});

When('ich die direkte Adresse der Suche neu öffne und mich erneut anmelde', async function () {
  await this.seite.goto(`${basisUrl}/suche`);
  await this.seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
  await this.seite.getByRole('link', { name: /^Mein Konto/ }).waitFor();
});

Then('hat die Suche ihre Treffer geladen', async function () {
  await this.seite.locator('[data-test=anzahl]').waitFor();
});

Then('nennt die Rückfrage die Startseite nicht', async function () {
  const frage = await this.seite.locator('[data-test=konto-entfernen-frage]').innerText();
  assert.doesNotMatch(frage, /Startseite/i);
});

When('ich die Startseite neu öffne und mich erneut anmelde', async function () {
  await this.seite.goto(basisUrl);
  await this.seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
  await this.seite.getByRole('link', { name: /^Mein Konto/ }).waitFor();
});

Then('ist «Kontakte» weiterhin als Favorit gespeichert', async function () {
  const favoriten = this.seite.locator('#startseite-favoriten').locator('..');
  await favoriten
    .locator('li b')
    .filter({ hasText: /^Kontakte$/ })
    .waitFor();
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
  await favoriten.locator('h3#startseite-favoriten').waitFor();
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
  await this.seite.locator('app-start .abschnitt, app-start .leer').first().waitFor();
  await this.seite
    .getByRole('button', { name: 'Startseite anpassen', exact: true })
    .first()
    .click();
  await this.seite.locator('app-startseite-bearbeiten').waitFor();
});

When(
  /^ich «(Suche nach unten|Kontakte nach oben|Suche ausblenden|Speichern|Abbrechen|Suche einblenden|Auf Standard zurücksetzen)» wähle$/,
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
  const vorher = await favorit.getAttribute('aria-pressed');
  assert.ok(vorher === 'true' || vorher === 'false');
  this.adresseVorFavorit = this.seite.url();
  await favorit.focus();
  await favorit.press('Enter');
  const erwartet = vorher === 'true' ? 'false' : 'true';
  await this.seite.waitForFunction(
    ({ name, zustand }) =>
      [...document.querySelectorAll('button[data-aktion="favorit"]')].some(
        (knopf) =>
          knopf.getAttribute('aria-label') === name &&
          knopf.getAttribute('aria-pressed') === zustand,
      ),
    { name: `${element} als Favorit`, zustand: erwartet },
    { timeout: 5000 },
  );
  assert.equal(await favorit.evaluate((knopf) => document.activeElement === knopf), true);
  assert.equal(this.seite.url(), this.adresseVorFavorit);
});

Then(
  /^ist «(.+)» im Bearbeitungsmodus eine Karte ohne Link und der Favorit-Knopf ist nicht gedrückt$/,
  async function (element) {
    const knopf = this.seite.getByRole('button', { name: `${element} als Favorit`, exact: true });
    const karte = knopf.locator(
      'xpath=ancestor::article[contains(concat(" ", normalize-space(@class), " "), " karte ")]',
    );
    assert.equal(await knopf.count(), 1);
    assert.equal(await karte.count(), 1);
    assert.equal(await karte.locator('a').count(), 0);
    assert.equal(await knopf.getAttribute('aria-pressed'), 'false');
    const adresse = this.seite.url();
    await karte.locator('.text').click();
    assert.equal(this.seite.url(), adresse);
  },
);

Then(
  /^ist der Favorit-Knopf für «(.+)» gedrückt und die Adresse unverändert$/,
  async function (element) {
    const knopf = this.seite.getByRole('button', { name: `${element} als Favorit`, exact: true });
    await this.seite.waitForFunction(
      (name) =>
        [...document.querySelectorAll('button[aria-label]')].some(
          (elemente) =>
            elemente.getAttribute('aria-label') === name &&
            elemente.getAttribute('aria-pressed') === 'true',
        ),
      `${element} als Favorit`,
    );
    assert.equal(await knopf.getAttribute('aria-pressed'), 'true');
    assert.equal(this.seite.url(), this.adresseVorFavorit);
  },
);

Then('haben die Kachelaktionen nur Icons mit zugänglichem Namen und Tooltip', async function () {
  const knoepfe = this.seite.locator('app-startseite-bearbeiten .kachel-aktionen > button');
  const anzahl = await knoepfe.count();
  assert.ok(anzahl > 0);
  for (let index = 0; index < anzahl; index++) {
    const knopf = knoepfe.nth(index);
    const name = await knopf.getAttribute('aria-label');
    assert.ok(name);
    assert.equal((await knopf.textContent()).trim(), '');
    assert.equal(await knopf.getAttribute('title'), name);
    assert.equal(await knopf.locator('app-symbol').count(), 1);
    assert.equal(await this.seite.getByRole('button', { name, exact: true }).count(), 1);
  }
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

Then('ist der Entwurf ohne Speicheranfrage verworfen', async function () {
  await this.seite.locator('app-startseite-bearbeiten').waitFor({ state: 'hidden' });
  assert.equal(this.startseiteApi.mutationen, 0);
  assert.equal(this.startseiteApi.version, 0);
  assert.equal(
    await this.seite.locator('#startseite-favoriten').locator('..').getByText('Kontakte').count(),
    0,
  );
});

Then(
  /^zeigt die Startseite die Standardfavoriten «(.+)» und alle übrigen Menüpunkte in Katalogreihenfolge$/,
  async function (favoriten) {
    const section = this.seite.locator('#startseite-favoriten').locator('..');
    await section.locator('li b').first().waitFor();
    assert.deepEqual(await section.locator('li b').allInnerTexts(), favoriten.split(', '));
    const favoritPfade = await section
      .locator('a.karte')
      .evaluateAll((links) => links.map((link) => link.getAttribute('href')));
    const navigation = await this.seite
      .getByRole('navigation', { name: 'Hauptnavigation' })
      .locator('a.link')
      .evaluateAll((links) => links.map((link) => link.getAttribute('href')));
    const gruppen = await this.seite
      .locator('app-start section[aria-labelledby^="abschnitt-"] a.karte')
      .evaluateAll((links) => links.map((link) => link.getAttribute('href')));
    assert.deepEqual(
      gruppen,
      navigation.filter((pfad) => pfad !== '/' && !favoritPfade.includes(pfad)),
    );
  },
);

Then('bietet der Seitenkopf die Anpassung an', async function () {
  const knopf = this.seite
    .locator('app-start .seitenkopf')
    .getByRole('button', { name: 'Startseite anpassen', exact: true });
  assert.equal(await knopf.isEnabled(), true);
});

Then(
  'entfällt der Favoritenabschnitt und die Archivgruppe zeigt «Eingangskorb, Erfassen, Suche» in Katalogreihenfolge',
  async function () {
    await this.seite.locator('app-startseite-bearbeiten').waitFor({ state: 'detached' });
    await this.seite.waitForFunction(() => {
      if (document.querySelector('#startseite-favoriten')) return false;
      const archiv = document.querySelector('section[aria-labelledby="abschnitt-archiv"]');
      const namen = [...(archiv?.querySelectorAll('li b') ?? [])]
        .slice(0, 3)
        .map((element) => element.textContent?.trim());
      return namen.join(', ') === 'Eingangskorb, Erfassen, Suche';
    });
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

Then(
  /^erscheint «(.+)» nur im Favoritenabschnitt, nicht in der Gruppe «(.+)»$/,
  async function (element, gruppe) {
    const favoriten = this.seite.locator('section[aria-labelledby="startseite-favoriten"]');
    const favorit = favoriten.getByText(element, { exact: true });
    await favorit.waitFor();
    assert.equal(await favorit.count(), 1);
    const gruppenTitel = { Archiv: 'archiv', Bestand: 'bestand', Verwaltung: 'verwaltung' };
    const abschnitt = this.seite.locator(
      `section[aria-labelledby="abschnitt-${gruppenTitel[gruppe]}"]`,
    );
    assert.ok(!(await abschnitt.locator('a.karte b').allInnerTexts()).includes(element));
  },
);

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
  assert.equal(await this.seite.locator('#startseite-favoriten').count(), 0);
  assert.equal(
    await this.seite
      .locator('section[aria-labelledby="abschnitt-bestand"]')
      .locator('a.karte')
      .filter({ hasText: /^Kontakte/ })
      .count(),
    1,
  );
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
  'ist die Startseite bei 360, 375 und 1280 Pixeln in hell und dunkel ohne Sichtbefund',
  async function () {
    for (const breite of [360, 375, 1280]) {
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
        assert.deepEqual(
          await axeBefunde(this.seite),
          [],
          `Sichtbefunde bei ${breite}px, ${farbschema}`,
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
