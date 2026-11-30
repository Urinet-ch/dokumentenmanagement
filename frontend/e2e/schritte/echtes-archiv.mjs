// Vorbereitung im Archiv im Testmodus (Aufgabe 4.10): Die PWA spricht über weitergeleitete Anfragen mit dem echten
// Archiv (hilfen/echtes-backend.mjs); Dokumente kommen direkt über die API, den Status setzt die Testhilfe von
// BrowserBackendTest (im Testmodus läuft kein Worker). Alles synthetisch, keine echten Belege.
import { After, Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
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

const OHNE_NAMEN = 'ohne Namen';

Given('die PWA spricht mit dem Archiv im Testmodus', async function () {
  await weiterleiten(this);
});

// Eine gescheiterte Weiterleitung bricht die Anfrage nur ab (hilfen/echtes-backend.mjs); ihre Ursache soll im Ergebnis
// stehen statt eines blossen Timeouts eines späteren Schritts.
After(function () {
  if (this.weiterleitung?.fehler) {
    throw this.weiterleitung.fehler;
  }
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
    assert.ok(nie.id && nie.token, 'ungenutztes Test-Token unvollständig');
    assert.ok(genutzt.id && genutzt.token, 'genutztes Test-Token unvollständig');
    assert.equal(
      await apiTokenVerwenden(genutzt.token),
      202,
      'Test-Token konnte nicht verwendet werden',
    );
    this.apiTokens = { nie, genutzt };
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

Then('ist das Token-Aktionsmenü mit Tastatur und ohne axe-Befund zugänglich', async function () {
  const { default: axe } = await import('axe-core');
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
  await this.seite.addScriptTag({ content: axe.source });
  const befunde = await this.seite.evaluate(async () => (await window.axe.run(document, {
    runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
  })).violations.map(({ id }) => id));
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
