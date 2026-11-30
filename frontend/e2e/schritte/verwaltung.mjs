import { After, Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { backend, echtesToken } from '../hilfen/echtes-backend.mjs';

const ETAG = '"konfig-7"';
const ART = {
  code: 'RECHNUNG',
  name: 'Rechnung',
  gruppen: ['finanz'],
  pflichtfelder: ['belegdatum'],
  zusatzSchema: { type: 'object', properties: {}, additionalProperties: false },
  vertraulichkeit: 'NORMAL',
  aufbewahrungJahre: 10,
  aufbewahrungAb: 'GESCHAEFTSJAHR',
  gesetzlichePflicht: true,
  aktiv: true,
  selbstAusgestellt: false,
  belegnummerMuster: [],
  kiVorschlag: false,
  kiFelder: [],
  reihenfolge: 1,
};
const REGELN = [
  {
    code: 'test_regel',
    art: 'RECHNUNG',
    typ: 'EINDEUTIG',
    parameter: { felder: ['titel'] },
    schwere: 'WARNUNG',
    meldung: 'Titel muss eindeutig sein.',
    aktiv: true,
  },
];

const ETAG_NACH_SCHREIBEN = '"konfig-8"';

// Auswahlfelder über ihre Rolle: getByLabel findet ein <select> im umschliessenden <label> nicht zuverlässig.
function json(route, status, body, etag) {
  return route.fulfill({
    status,
    contentType: 'application/json',
    headers: { ETag: etag },
    body: JSON.stringify(body),
  });
}

Given('die Verwaltungsseite liefert synthetische Konfigurationsdaten', async function () {
  // Wie das Backend: Jede Liste liefert den aktuellen Stand als ETag, ein Schreibaufruf erhöht ihn.
  const verwaltung = { aenderungen: [], etag: ETAG };
  this.verwaltung = verwaltung;
  await this.seite.route('**/api/v1/**', async (route) => {
    const anfrage = route.request();
    const url = new URL(anfrage.url());
    const methode = anfrage.method();
    if (methode === 'GET' && url.pathname === '/api/v1/dokumentarten') {
      return json(route, 200, [ART], verwaltung.etag);
    }
    if (methode === 'GET' && url.pathname === '/api/v1/klassifikationen') {
      return json(route, 200, [], verwaltung.etag);
    }
    if (
      methode === 'GET' &&
      /^\/api\/v1\/dokumentarten\/[^/]+\/klassifikationen$/.test(url.pathname)
    ) {
      return json(route, 200, [], verwaltung.etag);
    }
    if (methode === 'GET' && url.pathname === '/api/v1/regeln') {
      return json(route, 200, REGELN, verwaltung.etag);
    }
    if (methode === 'GET' && url.pathname === '/api/v1/konfiguration/versionen') {
      return json(
        route,
        200,
        [
          {
            version: 7,
            zeit: '2026-11-19T08:00:00Z',
            wer: 'Inhaber',
            quelle: 'APP',
            sha256: 'a'.repeat(64),
          },
        ],
        verwaltung.etag,
      );
    }
    if (methode === 'POST' && ['/api/v1/regeln', '/api/v1/dokumentarten'].includes(url.pathname)) {
      const body = anfrage.postDataJSON();
      verwaltung.aenderungen.push({
        pfad: url.pathname,
        ifMatch: await anfrage.headerValue('if-match'),
        body,
      });
      verwaltung.etag = ETAG_NACH_SCHREIBEN;
      return json(
        route,
        201,
        {
          ...body,
          betroffeneDokumente: url.pathname === '/api/v1/regeln' ? 2 : undefined,
        },
        ETAG_NACH_SCHREIBEN,
      );
    }
    return route.fallback();
  });
});

// Die Seite zeigt einen Bereich (Segment «Konfigurationsbereiche»); die anderen stehen mit `hidden` im DOM. Jeder Schritt
// wählt seinen Bereich zuerst und wartet, bis er sichtbar ist: So prüft er, was der Benutzer sieht.
const BEREICHE = {
  Dokumentarten: 'dokumentarten',
  Klassifikationen: 'klassifikationen',
  Regeln: 'regeln',
  Versionen: 'versionen',
  Konfigurationsdatei: 'konfigurationsdatei',
};

async function bereich(seite, name, id = BEREICHE[name]) {
  const knopf = seite
    .getByRole('group', { name: 'Konfigurationsbereiche', exact: true })
    .getByRole('button', { name, exact: true });
  await knopf.click();
  // Die Anzeige folgt dem Klick nicht im selben Takt (Change Detection ohne Zone): auf den gedrückten Knopf warten
  await knopf.and(seite.locator('[aria-pressed=true]')).waitFor();
  const karte = seite.locator(`#${id}`);
  await karte.waitFor();
  return karte;
}

When(/^ich in der Verwaltung den Bereich «(.+)» wähle$/, async function (name) {
  assert.ok(BEREICHE[name], `unbekannter Bereich «${name}»`);
  await bereich(this.seite, name);
});

Then(/^zeigt die Verwaltung nur den Bereich «(.+)»$/, async function (name) {
  const gruppe = this.seite.getByRole('group', { name: 'Konfigurationsbereiche', exact: true });
  const gewaehlt = await gruppe.getByRole('button', { pressed: true }).allTextContents();
  assert.deepEqual(gewaehlt.map((text) => text.trim()), [name]);
  assert.deepEqual((await gruppe.getByRole('button').allTextContents()).map((text) => text.trim()), Object.keys(BEREICHE));
  const sichtbar = [];
  for (const id of Object.values(BEREICHE)) {
    const karte = this.seite.locator(`#${id}`);
    assert.equal(await karte.count(), 1, `Bereich #${id} fehlt im DOM`);
    if (await karte.isVisible()) {
      sichtbar.push(id);
    }
  }
  assert.deepEqual(sichtbar, [BEREICHE[name]]);
});

// «Weitere» im Formular der Dokumentart (Entscheid Fabian 29.11.2026)
const weitereArt = (seite) => seite.locator('#dokumentarten [data-test=art-weitere]');

When(/^ich die Dokumentart «(.+)» zum Bearbeiten wähle$/, async function (name) {
  const karte = await bereich(this.seite, 'Dokumentarten');
  await karte.locator('aside').getByRole('button', { name: new RegExp(`^${name}`) }).click();
  await weitereArt(this.seite).waitFor({ state: 'attached' });
});

Then('sind die weiteren Angaben der Dokumentart eingeklappt', async function () {
  assert.equal(await weitereArt(this.seite).evaluate((d) => d.open), false);
  assert.equal(await this.seite.locator('#dokumentarten').getByLabel('Belegnummer-Muster').isVisible(), false);
  // Aufbewahrung und gesetzliche Pflicht bleiben sichtbar
  await this.seite.locator('#dokumentarten').getByLabel('Aufbewahrung ab').waitFor();
  await this.seite.locator('#dokumentarten').getByLabel('Gesetzliche Aufbewahrungspflicht').waitFor();
});

When(/^ich unter «Weitere» das Belegnummer-Muster «(.+)» eingebe$/, async function (muster) {
  await weitereArt(this.seite).locator('summary').click();
  await this.seite.locator('#dokumentarten').getByLabel('Belegnummer-Muster').fill(muster);
});

When('ich das Belegnummer-Muster leere', async function () {
  const feld = this.seite.locator('#dokumentarten').getByLabel('Belegnummer-Muster');
  await feld.focus();
  await feld.fill('');
});

Then('bleiben die weiteren Angaben und der Fokus auf dem Belegnummer-Muster', async function () {
  const feld = this.seite.locator('#dokumentarten').getByLabel('Belegnummer-Muster');
  assert.ok(await weitereArt(this.seite).evaluate((details) => details.open));
  assert.ok(await feld.isVisible());
  assert.ok(await feld.evaluate((element) => document.activeElement === element));
});

Then('lassen sich die weiteren Angaben der Dokumentart nicht einklappen', async function () {
  await weitereArt(this.seite).locator('summary').click();
  assert.equal(await weitereArt(this.seite).evaluate((d) => d.open), true);
  assert.ok(await this.seite.locator('#dokumentarten').getByLabel('Belegnummer-Muster').isVisible());
});

Given('die Verwaltungsseite wird auf 375 px geprüft', async function () {
  await this.seite.setViewportSize({ width: 375, height: 812 });
});

async function klassifikationsAnfrage(mandant, methode, pfad, body) {
  const authorization = `Bearer ${await echtesToken('inhaber', mandant)}`;
  const stand = await fetch(`${backend().api}/api/v1/klassifikationen`, {
    headers: { authorization },
  });
  assert.equal(stand.status, 200);
  const etag = stand.headers.get('etag');
  assert.ok(etag);
  return fetch(`${backend().api}/api/v1/klassifikationen${pfad}`, {
    method: methode,
    headers: {
      authorization,
      'if-match': etag,
      ...(body ? { 'content-type': 'application/json' } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
}

Given(
  'beide Mandanten haben je eine synthetische Klassifikation',
  { timeout: 60_000 },
  async function () {
    this.isolationsKlassifikationen = [];
    for (const mandant of ['urinet', 'vhf-gsk']) {
      const code = `probe_${randomUUID().replaceAll('-', '')}`;
      const antwort = await klassifikationsAnfrage(mandant, 'POST', '', {
        code,
        name: `Probe ${code}`,
        werte: [],
        mehrfach: false,
        kiVorschlag: false,
        suchfilter: false,
        oeffentlichFilter: false,
      });
      assert.equal(antwort.status, 201, await antwort.text());
      this.isolationsKlassifikationen.push({ mandant, code });
    }
  },
);

After({ timeout: 60_000 }, async function () {
  for (const { mandant, code } of this.isolationsKlassifikationen ?? []) {
    const antwort = await klassifikationsAnfrage(mandant, 'DELETE', `/${code}`);
    assert.equal(antwort.status, 204, await antwort.text());
  }
});

Then(
  /^zeigt die Verwaltung die eigene Art «(.+)» und nicht die fremde Art «(.+)»$/,
  async function (eigene, fremde) {
    const liste = (await bereich(this.seite, 'Dokumentarten', 'dokumentarten')).locator('aside');
    await liste.locator('code', { hasText: eigene }).waitFor();
    const codes = await liste.locator('code').allTextContents();
    assert.ok(codes.includes(eigene));
    assert.ok(!codes.includes(fremde), `fremde Art «${fremde}» sichtbar`);
  },
);

Then(
  'zeigt die Verwaltung die eigene und nicht die fremde synthetische Klassifikation',
  async function () {
    const mandant = this.keycloak.benutzer.mandant;
    const eigene = this.isolationsKlassifikationen.find((eintrag) => eintrag.mandant === mandant);
    const fremde = this.isolationsKlassifikationen.find((eintrag) => eintrag.mandant !== mandant);
    assert.ok(eigene && fremde);
    const karte = await bereich(this.seite, 'Klassifikationen', 'klassifikationen');
    await karte.locator('aside code', { hasText: eigene.code }).waitFor();
    const codes = await karte.locator('aside code').allTextContents();
    assert.ok(codes.includes(eigene.code));
    assert.ok(!codes.includes(fremde.code));
  },
);

Then(
  /^zeigt die Verwaltung nur Konfigurationsversionen des Mandanten «(.+)» statt «(.+)»$/,
  { timeout: 60_000 },
  async function (mandant, anderer) {
    async function versionen(code) {
      const antwort = await fetch(`${backend().api}/api/v1/konfiguration/versionen`, {
        headers: { authorization: `Bearer ${await echtesToken('inhaber', code)}` },
      });
      assert.equal(antwort.status, 200);
      return (await antwort.json()).map((version) => version.sha256);
    }
    const eigene = await versionen(mandant);
    const fremde = await versionen(anderer);
    assert.ok(eigene.length > 0 && fremde.length > 0);
    const eigeneUnterschiedliche = eigene.filter((hash) => !fremde.includes(hash));
    const fremdeUnterschiedliche = fremde.filter((hash) => !eigene.includes(hash));
    assert.ok(eigeneUnterschiedliche.length > 0 && fremdeUnterschiedliche.length > 0);
    const angezeigte = (await bereich(this.seite, 'Versionen', 'versionen')).locator('tbody code');
    await angezeigte.first().waitFor();
    const angezeigt = await angezeigte.allTextContents();
    assert.deepEqual(angezeigt, eigene);
    assert.ok(fremdeUnterschiedliche.every((hash) => !angezeigt.includes(hash)));
  },
);

Then(
  /^ist die Urinet-Regel «(.+)» in der Verwaltung «(sichtbar|nicht sichtbar)»$/,
  async function (code, sicht) {
    const karte = await bereich(this.seite, 'Regeln', 'regeln');
    const codes = await karte.locator('aside ul button span:first-child').allTextContents();
    assert.equal(codes.includes(code), sicht === 'sichtbar');
  },
);

When(/^ich die neue Regel «(.+)» mit der Meldung «(.+)» anlege$/, async function (code, meldung) {
  const regeln = await bereich(this.seite, 'Regeln', 'regeln');
  await regeln.getByRole('button', { name: 'Neue Regel', exact: true }).click();
  await regeln.getByLabel('Code', { exact: true }).fill(code);
  await regeln
    .getByRole('combobox', { name: 'Dokumentart (leer = alle)', exact: true })
    .selectOption('RECHNUNG');
  await regeln.getByRole('combobox', { name: 'Regeltyp', exact: true }).selectOption('EINDEUTIG');
  await regeln.getByLabel('Parameter (JSON)').fill('{"felder":["titel"]}');
  await regeln.getByLabel('Meldung', { exact: true }).fill(meldung);
  await regeln.getByRole('button', { name: 'Änderungen speichern', exact: true }).click();
});

When(
  /^ich die Dokumentart «(.+)» mit dem Auswahlfeld «(.+)» anlege$/,
  async function (code, feldcode) {
    const dokumentarten = await bereich(this.seite, 'Dokumentarten', 'dokumentarten');
    await dokumentarten.getByRole('button', { name: 'Neue Dokumentart', exact: true }).click();
    await dokumentarten.getByLabel('Code', { exact: true }).fill(code);
    await dokumentarten.getByLabel('Name', { exact: true }).fill('Testart');
    await dokumentarten.getByRole('button', { name: 'Zusatzfeld hinzufügen', exact: true }).click();
    const feld = dokumentarten.locator('.feld-editor');
    await feld.getByLabel('Feldcode', { exact: true }).fill(feldcode);
    await feld.getByLabel('Name', { exact: true }).fill('Priorität');
    await feld.getByRole('combobox', { name: 'Typ', exact: true }).selectOption('auswahl');
    await feld.getByLabel('Pflicht', { exact: true }).check();
    await feld.getByRole('button', { name: 'Wert hinzufügen', exact: true }).click();
    await feld.getByLabel('Wert', { exact: true }).fill('hoch');
    await feld.getByLabel('Anzeigetext', { exact: true }).fill('Hoch');
    await dokumentarten.getByRole('button', { name: 'Änderungen speichern', exact: true }).click();
  },
);

/** Wartet, bis die Seite die Änderung gesendet und die Erfolgsmeldung gezeigt hat (Speichern läuft asynchron). */
async function gespeichert(welt) {
  await welt.seite.getByRole('status').filter({ hasText: 'gespeichert' }).first().waitFor();
  assert.equal(welt.verwaltung.aenderungen.length, 1);
  // Nach dem Speichern lädt die Seite die Versionen mit dem neuen Stand; das ist kein Konflikt.
  await welt.seite.waitForLoadState('networkidle');
  assert.equal(await welt.seite.getByRole('alert').count(), 0);
}

Then('wurde die Regel mit dem aktuellen ETag gespeichert', async function () {
  await gespeichert(this);
  const [aenderung] = this.verwaltung.aenderungen;
  assert.equal(aenderung.pfad, '/api/v1/regeln');
  assert.equal(aenderung.ifMatch, ETAG);
  assert.deepEqual(aenderung.body.parameter, { felder: ['titel'] });
});

Then('wurde die Dokumentart mit dem aktuellen ETag gespeichert', async function () {
  await gespeichert(this);
  const [aenderung] = this.verwaltung.aenderungen;
  assert.equal(aenderung.pfad, '/api/v1/dokumentarten');
  assert.equal(aenderung.ifMatch, ETAG);
});

Then('zeigt die Verwaltungsseite zwei betroffene Dokumente', async function () {
  // Die Erfolgsmeldung nennt zuerst «Regel gespeichert.», danach die Anzahl
  await this.seite
    .getByRole('status')
    .filter({ hasText: '2 bestätigte Dokumente mit Regelverstössen' })
    .waitFor();
});

Then(
  'enthält das gesendete Zusatz-Schema die Werte und Beschriftungen des Feld-Editors',
  function () {
    const aenderung = this.verwaltung.aenderungen[0];
    assert.deepEqual(aenderung.body.zusatzSchema, {
      type: 'object',
      properties: {
        prioritaet: {
          title: 'Priorität',
          type: 'string',
          enum: ['hoch'],
          'x-labels': { hoch: 'Hoch' },
        },
      },
    });
  },
);

// Die Pflicht des Feld-Editors gilt erst beim Bestätigen (`pflichtfelder`), nicht schon beim Erfassen (`required`).
Then(
  'führt die gesendete Dokumentart das Zusatzfeld «{word}» als Pflichtfeld',
  function (feldcode) {
    const aenderung = this.verwaltung.aenderungen[0];
    assert.ok(
      aenderung.body.pflichtfelder.includes(`zusatz.${feldcode}`),
      JSON.stringify(aenderung.body.pflichtfelder),
    );
    // Das Backend lehnt `zusatz.*` ohne die Gruppe `frei` ab; die Seite setzt sie selbst.
    assert.ok(aenderung.body.gruppen.includes('frei'), JSON.stringify(aenderung.body.gruppen));
    assert.equal(aenderung.body.zusatzSchema.required, undefined);
  },
);

Then('scrollt die Verwaltungsseite nicht horizontal', async function () {
  const breite = await this.seite.evaluate(() => ({
    inhalt: document.documentElement.scrollWidth,
    fenster: document.documentElement.clientWidth,
  }));
  assert.ok(breite.inhalt <= breite.fenster, JSON.stringify(breite));
});
