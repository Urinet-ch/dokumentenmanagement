// Vorbereitung im Archiv im Testmodus (Aufgabe 4.10): Die PWA spricht über weitergeleitete Anfragen mit dem echten
// Archiv (hilfen/echtes-backend.mjs); Dokumente kommen direkt über die API, den Status setzt die Testhilfe von
// BrowserBackendTest (im Testmodus läuft kein Worker). Alles synthetisch, keine echten Belege.
import { After, Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { axeBefunde } from './gemeinsam.mjs';
import {
  apiTokenAnlegen,
  apiTokenVerwenden,
  backend,
  direktHochladen,
  direktLesen,
  echteDokumente,
  echtesToken,
  inhalt,
  statusSetzen,
  weiterleiten,
} from '../hilfen/echtes-backend.mjs';
import { perTabErreichen } from './barrierefreiheit-ergaenzung.mjs';
import { journalWarten } from '../hilfen/journal-warten.mjs';

const OHNE_NAMEN = 'ohne Namen';
const EINGANGSKORB_TITEL = 'Rechnung Bürobedarf';

Given('die PWA spricht mit dem Archiv im Testmodus', async function () {
  await weiterleiten(this);
});

Given(/^im echten Archiv gibt es das Eingangskorb-Dokument «([^»]+)»$/, async function (titel) {
  await eingangskorbDokumentAnlegen(this, titel);
});

Given(
  /^im echten Archiv gibt es das korrekt vorgeschlagene Eingangskorb-Dokument «([^»]+)»$/,
  async function (titel) {
    await eingangskorbDokumentAnlegen(this, titel, { vorschlag: true });
  },
);

Given(
  /^im echten Archiv gibt es das Eingangskorb-Dokument «([^»]+)» mit (\d+) Seiten$/,
  async function (titel, seiten) {
    await eingangskorbDokumentAnlegen(this, titel, { seiten: Number(seiten) });
  },
);

async function eingangskorbDokumentAnlegen(welt, titel, optionen = {}) {
  const dateiname = `e2e-partner-${randomUUID()}.pdf`;
  const [ergebnis] = await direktHochladen('inhaber', 'urinet', [
    { name: dateiname, mimeType: 'application/pdf', buffer: inhalt(dateiname) },
  ]);
  assert.equal(ergebnis.status, 'NEU', JSON.stringify(ergebnis));
  await statusSetzen('urinet', ergebnis.id, 'EINGANGSKORB', titel, optionen);
  echteDokumente(welt).set(titel, ergebnis.id);
}

When(
  /^ich beim Eintrag «([^»]+)» den Partner «([^»]+)» vom Typ «(ORGANISATION|PERSON)» neu anlege und prüfe$/,
  async function (titel, name, typ) {
    const id = echteDokumente(this).get(titel);
    assert.ok(id, `kein echtes Dokument «${titel}» angelegt`);
    const eindeutigerName = `${name} ${randomUUID()}`;
    const karte = this.seite.locator(`[data-test=eintrag][aria-labelledby="titel-${id}"]`);
    await karte.locator('[data-test=partner-neu-oeffnen]').click();
    await karte.locator('[data-test=partner-neu-name]').fill(eindeutigerName);
    await karte.locator('[data-test=partner-neu-typ]').selectOption(typ);
    const antwort = this.seite.waitForResponse((response) => {
      const url = new URL(response.url());
      return response.request().method() === 'GET' && url.pathname === '/api/v1/kontakte';
    });
    await karte.locator('[data-test=partner-neu-pruefen]').click();
    assert.equal((await antwort).status(), 200);
    await karte.getByText('Keine ähnlichen Kontakte gefunden.', { exact: true }).waitFor();
    this.partnerNeuName = eindeutigerName;
  },
);

async function weiterleitungWarten(welt, methode, pfad) {
  const finden = () => welt.weiterleitung.anfragen.find(
    (eintrag) => eintrag.methode === methode && eintrag.pfad === pfad && eintrag.status !== undefined,
  );
  await journalWarten(welt.weiterleitung.ereignisse, () => finden() || welt.weiterleitung.fehler, `${methode} ${pfad} im echten Archiv`, 30_000);
  weiterleitungPruefen(welt);
  return finden();
}

function weiterleitungPruefen(welt) {
  if (welt.weiterleitung?.fehler) {
    throw welt.weiterleitung.fehler;
  }
}

async function bestaetigungWarten(welt, dokumentId) {
  const bestaetigung = await weiterleitungWarten(
    welt,
    'POST',
    `/api/v1/dokumente/${dokumentId}/bestaetigen`,
  );
  assert.equal(bestaetigung.status, 202, JSON.stringify(bestaetigung.antwort));
  return bestaetigung;
}

Then(
  'ist der echte Partner im Kartenentwurf gewählt, aber noch nicht am Dokument gespeichert',
  async function () {
    const dokumentId = echteDokumente(this).get(EINGANGSKORB_TITEL);
    assert.ok(dokumentId, 'kein echtes Eingangskorb-Dokument');
    const kontakt = await weiterleitungWarten(this, 'POST', '/api/v1/kontakte');
    assert.equal(kontakt.status, 201, JSON.stringify(kontakt.antwort));
    assert.equal(kontakt.antwort.name, this.partnerNeuName);
    assert.ok(kontakt.antwort.id, 'Kontaktantwort enthält keine ID');
    this.partnerNeuId = kontakt.antwort.id;
    await this.seite
      .locator(
        `[data-test=eintrag][aria-labelledby="titel-${dokumentId}"] [data-test=partner-gewaehlt]`,
      )
      .waitFor();
    const dokument = await direktLesen('inhaber', 'urinet', dokumentId);
    assert.equal(dokument.status, 'EINGANGSKORB');
    assert.equal(dokument.partnerId ?? null, null);
  },
);

Then(
  'hat das echte Dokument den neu angelegten Partner erst beim Bestätigen gespeichert',
  async function () {
    const dokumentId = echteDokumente(this).get(EINGANGSKORB_TITEL);
    assert.ok(dokumentId, 'kein echtes Eingangskorb-Dokument');
    const bestaetigung = await bestaetigungWarten(this, dokumentId);
    assert.equal(bestaetigung.body.partnerId, this.partnerNeuId);
    const dokument = await direktLesen('inhaber', 'urinet', dokumentId);
    assert.equal(dokument.partnerId, this.partnerNeuId);
    assert.equal(dokument.status, 'ARCHIVIERUNG');
  },
);

Then(
  /^ist das echte Dokument «([^»]+)» im Archiv im Status «([^»]+)»$/,
  async function (titel, status) {
    const dokumentId = echteDokumente(this).get(titel);
    assert.ok(dokumentId, `kein echtes Dokument «${titel}» angelegt`);
    await bestaetigungWarten(this, dokumentId);
    const mandant = this.keycloak?.benutzer?.mandant;
    assert.ok(mandant, 'Mandant der aktuellen Testanmeldung fehlt');
    const dokument = await direktLesen('inhaber', mandant, dokumentId);
    assert.equal(dokument.status, status);
  },
);

// Eine gescheiterte Weiterleitung bricht die Anfrage nur ab (hilfen/echtes-backend.mjs); ihre Ursache soll im Ergebnis
// stehen statt eines blossen Timeouts eines späteren Schritts.
After(function () {
  weiterleitungPruefen(this);
});

Given(
  /^«(.+)» im Mandanten «(.+)» hat eine Datei ohne Namen hochgeladen$/,
  async function (rolle, mandant) {
    const datei = { name: null, mimeType: 'application/pdf', buffer: inhalt('ohne.pdf') };
    const [ergebnis] = await direktHochladen(rolle, mandant, [datei]);
    assert.equal(ergebnis.status, 'NEU', JSON.stringify(ergebnis));
    assert.equal((await direktLesen(rolle, mandant, ergebnis.id)).dateiname ?? null, null);
    echteDokumente(this).set(OHNE_NAMEN, ergebnis.id);
  },
);

Given(
  /^im Mandanten «(.+)» gibt es ein nie genutztes und ein einmal genutztes API-Token$/,
  async function (mandant) {
    const kennung = randomUUID();
    const nie = await apiTokenAnlegen(
      'inhaber',
      mandant,
      `E2E nie genutzt ${kennung}`,
      'generator',
    );
    const genutzt = await apiTokenAnlegen('inhaber', mandant, `E2E genutzt ${kennung}`, 'import');
    const dritter = await apiTokenAnlegen('inhaber', mandant, `E2E dritter ${kennung}`, 'generator');
    assert.ok(nie.id && nie.token, 'ungenutztes Test-Token unvollständig');
    assert.ok(genutzt.id && genutzt.token, 'genutztes Test-Token unvollständig');
    assert.ok(dritter.id && dritter.token, 'drittes Test-Token unvollständig');
    assert.equal(
      await apiTokenVerwenden(genutzt.token),
      202,
      'Test-Token konnte nicht verwendet werden',
    );
    this.apiTokens = { nie, genutzt, dritter };
  },
);

Given(
  /^das Dokument «(.+)» liegt im Mandanten «(.+)» ohne Titel und Vorschlag im Status «(EINGANGSKORB|FEHLER)»$/,
  async function (name, mandant, status) {
    const id = echteDokumente(this).get(name);
    assert.ok(id, `kein Dokument «${name}» angelegt`);
    await statusSetzen(mandant, id, status);
  },
);

// Alle Arten der Testmandanten verlangen den Titel; für die Meldung nach einem erfolgreichen Bestätigen ohne Titel
// legt das Szenario über die API eine synthetische Art ohne Pflichtfelder an (vorhanden aus einem früheren Szenario: 409).
Given(
  /^im Mandanten «(.+)» gibt es die Art «(.+)» ohne Pflichtfelder$/,
  async function (mandant, name) {
    const autorisierung = {
      authorization: `Bearer ${await echtesToken('inhaber', mandant)}`,
    };
    const aktuelleArten = await fetch(`${backend().api}/api/v1/dokumentarten`, {
      headers: autorisierung,
    });
    assert.equal(
      aktuelleArten.status,
      200,
      `Dokumentarten laden: ${aktuelleArten.status} ${await aktuelleArten.text()}`,
    );
    const ifMatch = aktuelleArten.headers.get('etag');
    assert.ok(ifMatch, 'Dokumentarten-Antwort enthält keinen ETag');
    const antwort = await fetch(`${backend().api}/api/v1/dokumentarten`, {
      method: 'POST',
      headers: {
        ...autorisierung,
        'content-type': 'application/json',
        'if-match': ifMatch,
      },
      body: JSON.stringify({
        code: name.toUpperCase().replace(/[^A-Z0-9]+/g, '_'),
        name,
        gruppen: [],
        pflichtfelder: [],
        zusatzSchema: { type: 'object', properties: {}, additionalProperties: false },
        vertraulichkeit: 'NORMAL',
        gesetzlichePflicht: false,
        aktiv: true,
      }),
    });
    assert.ok(
      [201, 409].includes(antwort.status),
      `Art anlegen: ${antwort.status} ${await antwort.text()}`,
    );
  },
);

Then(/^steht «(.+)» im Archiv im Status «(.+)» ohne Titel$/, async function (name, status) {
  const {
    rollen: [rolle],
    mandant,
  } = this.keycloak.benutzer;
  const dokument = await direktLesen(rolle, mandant, echteDokumente(this).get(name));
  assert.equal(dokument.status, status);
  assert.equal(dokument.titel ?? null, null, dokument.titel);
  assert.equal(dokument.dateiname, name);
});

Then('sehe ich das nie genutzte API-Token vor dem genutzten', async function () {
  const zeilen = this.seite.locator('[data-test=token]');
  await zeilen.first().waitFor();
  assert.ok((await zeilen.count()) >= 3, 'Die Tokenliste enthält weniger als drei synthetische Tokens');
  const namen = await zeilen.locator('bdi').allTextContents();
  const positionNie = namen.indexOf(this.apiTokens.nie.name);
  const positionGenutzt = namen.indexOf(this.apiTokens.genutzt.name);
  assert.ok(positionNie >= 0, 'ungenutztes Test-Token fehlt');
  assert.ok(positionGenutzt >= 0, 'genutztes Test-Token fehlt');
  assert.ok(positionNie < positionGenutzt, 'ungenutztes Token steht nicht vor dem genutzten');
  const ungenutzt = zeilen.filter({ hasText: this.apiTokens.nie.name });
  assert.ok((await ungenutzt.innerText()).includes('Nie genutzt'));
  assert.ok((await ungenutzt.innerText()).includes('Aktiv'));
});

Then('scrollt die Tokenliste innerhalb ihres Rahmens, ohne dass die Seite seitlich scrollt', async function () {
  await this.seite.locator('.tabelle-rahmen').waitFor();
  await this.seite.locator('mat-sidenav-content').waitFor();
  const masse = await this.seite.evaluate(() => {
    const rahmen = document.querySelector('.tabelle-rahmen');
    const bereiche = [document.documentElement, document.querySelector('mat-sidenav-content')]
      .map((element) => ({
        name: element.matches('html') ? 'Seite' : 'mat-sidenav-content',
        scroll: element.scrollWidth,
        sichtbar: element.clientWidth,
      }));
    const tabelle = {
      scroll: rahmen.scrollWidth,
      sichtbar: rahmen.clientWidth,
      links: rahmen.scrollLeft,
    };
    rahmen.scrollLeft = rahmen.scrollWidth;
    tabelle.scrollt = rahmen.scrollLeft > tabelle.links;
    rahmen.scrollLeft = 0;
    return { bereiche, tabelle };
  });
  for (const bereich of masse.bereiche) {
    assert.ok(
      bereich.scroll <= bereich.sichtbar,
      `${bereich.name} hat horizontalen Überlauf: ${bereich.scroll} px > ${bereich.sichtbar} px`,
    );
  }
  assert.ok(
    masse.tabelle.scroll > masse.tabelle.sichtbar,
    'Die Token-Tabelle ist nicht innerhalb ihres Rahmens scrollbar',
  );
  assert.equal(masse.tabelle.scrollt, true, 'Der Tabellenrahmen lässt sich nicht horizontal scrollen');
});

Then('ist das Token-Aktionsmenü mit Tastatur und ohne Sichtbefund zugänglich', async function () {
  const { join } = await import('node:path');
  const zeile = this.seite.locator('[data-test=token]').filter({ hasText: this.apiTokens.nie.name });
  const knopf = zeile.getByRole('button', { name: `Aktionen für «${this.apiTokens.nie.name}»` });
  await knopf.focus();
  await this.seite.keyboard.press('Enter');
  await this.seite.getByRole('menuitem', { name: 'Ablaufdatum ändern' }).waitFor();
  const widerrufen = this.seite.getByRole('menuitem', { name: 'Token widerrufen' });
  assert.ok(await widerrufen.evaluate((element) => {
    const probe = document.createElement('span');
    probe.style.color = 'var(--gefahr)';
    element.append(probe);
    const farbe = getComputedStyle(probe).color;
    probe.remove();
    return getComputedStyle(element.querySelector('.mat-mdc-menu-item-text')).color === farbe;
  }), 'Widerruf ist nicht in Gefahrfarbe');
  const befunde = await axeBefunde(this.seite);
  assert.deepEqual(befunde, []);
  if (process.env.API_TOKEN_BILDER) {
    const breite = this.seite.viewportSize().width;
    const schema = await this.seite.evaluate(() => matchMedia('(prefers-color-scheme: dark)').matches ? 'dunkel' : 'hell');
    await this.seite.screenshot({ path: join(process.env.API_TOKEN_BILDER, `api-tokens-${breite}-${schema}.png`), fullPage: true });
  }
  await this.seite.keyboard.press('Escape');
  assert.equal(await knopf.evaluate((element) => document.activeElement === element), true);
  await this.seite.keyboard.press('Enter');
  await this.seite.getByRole('menuitem', { name: 'Ablaufdatum ändern' }).click();
  const eingabe = zeile.getByLabel('Gültig bis einschliesslich');
  await eingabe.waitFor();
  await this.seite.waitForFunction(() => document.activeElement?.matches('input[type=date]'));
  assert.equal(await eingabe.evaluate((element) => document.activeElement === element), true);
});

When('ich die Aktionen des genutzten API-Tokens öffne', async function () {
  const zeile = this.seite
    .locator('[data-test=token]')
    .filter({ hasText: this.apiTokens.genutzt.name });
  await zeile.getByRole('button', { name: `Aktionen für «${this.apiTokens.genutzt.name}»` }).click();
});

When('ich das genutzte API-Token mit Bestätigung widerrufe', async function () {
  const zeile = this.seite
    .locator('[data-test=token]')
    .filter({ hasText: this.apiTokens.genutzt.name });
  await this.seite.getByRole('menuitem', { name: 'Token widerrufen', exact: true }).click();
  await zeile.getByRole('button', { name: 'Widerruf bestätigen', exact: true }).click();
  await this.seite
    .getByRole('status')
    .filter({ hasText: 'Das API-Token wurde widerrufen.' })
    .waitFor();
});

When('ich die Aktionen des nie genutzten API-Tokens öffne', async function () {
  const zeile = this.seite
    .locator('[data-test=token]')
    .filter({ hasText: this.apiTokens.nie.name });
  await zeile.getByRole('button', { name: `Aktionen für «${this.apiTokens.nie.name}»` }).click();
});

When('ich dem nie genutzten API-Token ein Ablaufdatum gebe', async function () {
  const zeile = this.seite
    .locator('[data-test=token]')
    .filter({ hasText: this.apiTokens.nie.name });
  await this.seite.getByRole('menuitem', { name: 'Ablaufdatum ändern', exact: true }).click();
  const eingabe = zeile.getByLabel('Gültig bis einschliesslich');
  const heute = await eingabe.getAttribute('min');
  assert.ok(heute, 'Datumsfeld hat kein frühestes Datum');
  this.apiTokenAblauf = heute;
  await eingabe.fill(heute);
  await zeile.getByRole('button', { name: 'Ablaufdatum speichern', exact: true }).click();
  await this.seite
    .getByRole('status')
    .filter({ hasText: 'Das Ablaufdatum wurde gespeichert.' })
    .waitFor();
});

Then('sehe ich das Ablaufdatum des API-Tokens und es ist gespeichert', async function () {
  const zeile = this.seite
    .locator('[data-test=token]')
    .filter({ hasText: this.apiTokens.nie.name });
  await zeile.waitFor();
  assert.ok((await zeile.innerText()).includes('Läuft ab am'));
  await zeile.getByRole('button', { name: `Aktionen für «${this.apiTokens.nie.name}»` }).click();
  await this.seite.getByRole('menuitem', { name: 'Ablaufdatum ändern', exact: true }).click();
  const eingabe = zeile.getByLabel('Gültig bis einschliesslich');
  const gespeichert = await eingabe.inputValue();
  assert.equal(gespeichert, this.apiTokenAblauf, 'Ablaufdatum wurde nicht zurückgeladen');
});

Then('das API-Token ist widerrufen und erhält bei Verwendung HTTP 401', async function () {
  const zeile = this.seite
    .locator('[data-test=token]')
    .filter({ hasText: this.apiTokens.genutzt.name });
  await zeile.waitFor();
  assert.ok((await zeile.innerText()).includes('Widerrufen'));
  assert.equal(await apiTokenVerwenden(this.apiTokens.genutzt.token), 401);
});

Then('hat die PWA die API-Tokens nicht abgerufen', async function () {
  const abrufe = (this.apiAnfragen ?? []).filter(
    (url) => new URL(url).pathname === '/api/v1/api-tokens',
  );
  assert.deepEqual(abrufe, []);
  assert.equal(await this.seite.getByRole('button', { name: /^Aktionen für «/ }).count(), 0);
  assert.equal(await this.seite.getByRole('menuitem', { name: /Token widerrufen|Ablaufdatum ändern/ }).count(), 0);
});

Given('die API-Token-Liste lädt verzögert und schlägt fehl', async function () {
  let freigeben;
  const warten = new Promise((resolve) => { freigeben = resolve; });
  this.apiTokenLadezustand = { anfragen: 0, freigeben };
  await this.seite.route((url) => url.pathname === '/api/v1/api-tokens', async (route) => {
    if (route.request().method() !== 'GET') return route.continue();
    this.apiTokenLadezustand.anfragen++;
    if (this.apiTokenLadezustand.anfragen === 1) {
      await warten;
      return route.fulfill({
        status: 503,
        contentType: 'application/problem+json',
        body: JSON.stringify({ fehlercode: 'INTERNER_FEHLER' }),
      });
    }
    return route.fulfill({ json: [] });
  });
});

Then('sind Laden, Fehler und Wiederholen der API-Token-Liste zugänglich', async function () {
  const laden = this.seite.getByRole('status').filter({ hasText: 'API-Tokens werden geladen' });
  await laden.waitFor();
  await pruefeTokenAnsicht(this);
  this.apiTokenLadezustand.freigeben();
  const fehler = this.seite.getByRole('alert');
  await fehler.waitFor();
  assert.ok((await fehler.innerText()).trim());
  await pruefeTokenAnsicht(this);
  const erneut = this.seite.getByRole('button', { name: 'Neu laden', exact: true });
  await perTabErreichen(this.seite, erneut);
  await this.seite.keyboard.press('Enter');
  const leer = this.seite
    .locator('p[aria-hidden="true"]')
    .filter({ hasText: /^Es gibt keine API-Tokens\.$/ });
  await leer.waitFor({ state: 'visible' });
  assert.equal(await leer.count(), 1);
  assert.equal(this.apiTokenLadezustand.anfragen, 2);
});

async function pruefeTokenAnsicht(welt) {
  const ueberlauf = await welt.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean).some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false, 'API-Token-Ansicht hat horizontalen Überlauf');
  assert.deepEqual(await axeBefunde(welt.seite), []);
}

When('ich ein Lese-Token mit der Tastatur zur Ausstellung vorbereite', async function () {
  this.leseTokenName = `E2E Lesen ${randomUUID()}`;
  const ausloeser = this.seite.getByRole('button', { name: 'API-Token ausstellen', exact: true });
  await perTabErreichen(this.seite, ausloeser);
  await this.seite.keyboard.press('Enter');
  const name = this.seite.getByLabel('Name', { exact: true });
  await perTabErreichen(this.seite, name);
  await this.seite.keyboard.type(this.leseTokenName);
  const ablauf = this.seite.getByLabel('Gültig bis einschliesslich');
  await ablauf.fill(await ablauf.getAttribute('min'));
});

Then('ist die Ausstellung bis zur ausdrücklichen Bestätigung gesperrt', async function () {
  assert.equal(await this.seite.getByRole('button', { name: 'Lese-Token ausstellen', exact: true }).isDisabled(), true);
  const umfang = await this.seite.locator('.ausstellung').innerText();
  assert.ok(umfang.includes('alle Dokumente') && umfang.includes('PERSONAL') && umfang.includes('Eingangskorb'));
});

When('ich den Umfang des Lese-Tokens mit der Tastatur bestätige und es ausstelle', async function () {
  const umfang = this.seite.getByLabel('Umfang und Ablaufdatum ausdrücklich bestätigen');
  await perTabErreichen(this.seite, umfang);
  await this.seite.keyboard.press('Space');
  const ausstellen = this.seite.getByRole('button', { name: 'Lese-Token ausstellen', exact: true });
  await perTabErreichen(this.seite, ausstellen);
  await this.seite.keyboard.press('Enter');
  await this.seite.locator('[data-test=geheimnis]').waitFor();
});

Then('bleibt das Geheimnis nach zweimal Enter angezeigt und ist vollständig kopierbar ohne Überlauf oder axe-Befund', async function () {
  const geheimnis = this.seite.locator('[data-test=geheimnis]');
  const wert = await geheimnis.textContent();
  assert.ok(wert?.startsWith('ua_'));
  const hinweis = this.seite.locator('.geheimnis-karte p[tabindex="-1"]');
  assert.equal(await hinweis.evaluate((element) => element === document.activeElement), true);
  for (let i = 0; i < 2; i++) {
    await this.seite.keyboard.press('Enter');
    assert.equal(await geheimnis.textContent() === wert, true, 'Enter hat das Geheimnis geschlossen');
  }
  await this.seite.locator('mat-sidenav-content').waitFor();
  const masse = await this.seite.evaluate(() => {
    const element = document.querySelector('[data-test=geheimnis]');
    const karte = element.closest('.geheimnis-karte');
    const inhalt = document.querySelector('mat-sidenav-content');
    const elementRechteck = element.getBoundingClientRect();
    const karteRechteck = karte.getBoundingClientRect();
    return {
      seite: document.documentElement.scrollWidth <= document.documentElement.clientWidth,
      appInhalt: inhalt.scrollWidth <= inhalt.clientWidth,
      geheimnis: element.scrollWidth <= element.clientWidth
        && elementRechteck.left >= 0
        && elementRechteck.right <= window.innerWidth
        && karteRechteck.left >= 0
        && karteRechteck.right <= window.innerWidth,
      bereiche: {
        viewport: window.innerWidth,
        geheimnis: [elementRechteck.left, elementRechteck.right, element.scrollWidth, element.clientWidth],
        karte: [karteRechteck.left, karteRechteck.right],
      },
    };
  });
  assert.equal(masse.seite, true, 'Die Seite hat horizontalen Überlauf');
  assert.equal(masse.appInhalt, true, 'Der App-Inhalt hat horizontalen Überlauf');
  assert.equal(masse.geheimnis, true, `Geheimnis ist horizontal abgeschnitten: ${JSON.stringify(masse.bereiche)}`);
  assert.deepEqual(await axeBefunde(this.seite), []);
  await this.kontext.grantPermissions(['clipboard-read', 'clipboard-write'], {
    origin: new URL(this.seite.url()).origin,
  });
  await geheimnis.selectText();
  await this.seite.keyboard.press('ControlOrMeta+C');
  const kopiert = await this.seite.evaluate(() => navigator.clipboard.readText());
  assert.equal(kopiert === wert, true, 'Das Geheimnis wurde nicht vollständig kopiert');
});

When('ich ein Generator-Token zur Ausstellung vorbereite', async function () {
  this.leseTokenName = `E2E Generator ${randomUUID()}`;
  await this.seite.getByRole('button', { name: 'API-Token ausstellen', exact: true }).click();
  await this.seite.getByRole('radio', { name: 'Generator-Token', exact: true }).check();
  await this.seite.getByLabel('Name', { exact: true }).fill(this.leseTokenName);
});

Then('ist die Generator-Ausstellung bis zur ausdrücklichen Bestätigung gesperrt', async function () {
  assert.equal(await this.seite.getByRole('button', { name: 'Generator-Token ausstellen', exact: true }).isDisabled(), true);
  const umfang = await this.seite.locator('.ausstellung').innerText();
  assert.ok(umfang.includes('Dokumente einliefern') && umfang.includes('fünf Jahre'));
});

When('ich den Umfang des Generator-Tokens bestätige und es ohne Ablaufdatum ausstelle', async function () {
  await this.seite.getByLabel('Umfang «Dokumente einliefern» ausdrücklich bestätigen').check();
  await this.seite.getByRole('button', { name: 'Generator-Token ausstellen', exact: true }).click();
  await this.seite.locator('[data-test=geheimnis]').waitFor();
});

async function einmalAngezeigtUndWiderrufen() {
  const geheimnis = await this.seite.locator('[data-test=geheimnis]').textContent();
  assert.ok(geheimnis?.startsWith('ua_'));
  await this.seite.getByRole('button', { name: 'Geheimnis schliessen' }).click();
  await this.seite.locator('[data-test=geheimnis]').waitFor({ state: 'detached' });
  const zeile = this.seite.locator('[data-test=token]').filter({ hasText: this.leseTokenName });
  await zeile.waitFor();
  assert.ok(!(await this.seite.locator('body').innerText()).includes(geheimnis));
  await zeile.getByRole('button', { name: `Aktionen für «${this.leseTokenName}»` }).click();
  await this.seite.getByRole('menuitem', { name: 'Token widerrufen', exact: true }).click();
  await zeile.getByRole('button', { name: 'Widerruf bestätigen', exact: true }).click();
  await this.seite.getByRole('status').filter({ hasText: 'Das API-Token wurde widerrufen.' }).waitFor();
}

Then('wird das Lese-Token nur einmal angezeigt und anschliessend widerrufen', einmalAngezeigtUndWiderrufen);
Then('wird das Generator-Token nur einmal angezeigt und anschliessend widerrufen', einmalAngezeigtUndWiderrufen);
