// Suche und Dokumentansicht der PWA (Aufgabe 4.6) gegen die Attrappe aus hilfen/suche-attrappe.mjs; mit weitergeleiteten
// Anfragen (hilfen/echtes-backend.mjs, Aufgabe 4.10) dieselben Schritte gegen das Archiv im Testmodus.
import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { join } from 'node:path';
import { axeBefunde } from './gemeinsam.mjs';
import { perTabErreichen, tabBisErreichen } from './barrierefreiheit-ergaenzung.mjs';
import { DOKUMENTE, S3_PFAD, sucheAttrappe } from '../hilfen/suche-attrappe.mjs';
import { platzhalterPruefen } from '../hilfen/platzhalter.mjs';
import { journalWarten } from '../hilfen/journal-warten.mjs';

const FELDER = {
  Suchbegriff: 'q',
  Dokumentart: 'art',
  'Belegdatum von': 'datumVon',
  'Belegdatum bis': 'datumBis',
  'Betrag von (CHF)': 'betragVon',
  'Betrag bis (CHF)': 'betragBis',
  Richtung: 'richtung',
  Status: 'status',
  Tags: 'tags',
  Geschäftsjahr: 'geschaeftsjahr',
  Belegnummer: 'belegnummer',
};

const langesDarstellungsDokument = DOKUMENTE.find((d) => d.id.endsWith('0006'));
assert.ok(langesDarstellungsDokument, 'synthetischer Darstellungstreffer fehlt');

const dokumentId = (welt, titel) => {
  const echt = welt.echteDokumente?.get(titel);
  if (echt) {
    return echt;
  }
  // Ohne Titel nennt das Szenario den Dateinamen (Platzhalter, Req 14.9)
  const d = DOKUMENTE.find((x) => x.titel === titel || (!x.titel && x.dateiname === titel));
  assert.ok(d, `kein synthetisches Dokument «${titel}»`);
  return d.id;
};

async function sucheBereit(welt) {
  const suchen = welt.seite.locator('form.suche button[type=submit]');
  await suchen.waitFor({ state: 'visible' });
  await welt.seite.waitForFunction(() => {
    const button = document.querySelector('form.suche button[type=submit]');
    return button instanceof HTMLButtonElement && !button.disabled;
  });
}

// Treffer-Link eines Dokuments: Hat das Szenario es im echten Archiv angelegt, über seine ID (wie karten() in
// eingangskorb.mjs), damit ein weiterer Lauf gegen dasselbe Archiv nicht gleichnamige Treffer früherer Läufe trifft.
const trefferLink = (welt, name, sonst) => {
  const id = welt.echteDokumente?.get(name);
  return id ? welt.seite.locator(`[data-test=treffer] a.titel[href="/dokument/${id}"]`) : sonst;
};

/** Seltene Filter stehen unter «Weitere Filter» (Entscheid Fabian 29.11.2026): bei Bedarf aufklappen. */
export async function weitereFilterOeffnen(seite) {
  const schalter = seite.locator('#filterleiste').getByRole('button', { name: /^Weitere Filter/ });
  if ((await schalter.getAttribute('aria-expanded')) !== 'true') {
    await schalter.click();
  }
  await seite.locator('#weitere-filter').waitFor();
}

export async function filterOeffnen(seite) {
  const schalter = seite.locator('.filter-schalter');
  if ((await schalter.getAttribute('aria-expanded')) !== 'true') {
    await schalter.click();
  }
}

/** Parameter der Suchanfragen: an die Attrappe oder, weitergeleitet, die beantworteten an das echte Archiv. */
export const suchanfragen = (welt) =>
  welt.suche?.anfragen ??
  welt.weiterleitung.anfragen
    .filter((a) => a.methode === 'GET' && a.pfad === '/api/v1/dokumente' && a.status !== undefined)
    .map((a) => a.query);

export async function suchantwortAbwarten(welt, erwarteteParameter = {}) {
  const antwort = await welt.seite.waitForResponse((response) => {
    const url = new URL(response.url());
    return (
      response.request().method() === 'GET' &&
      url.pathname === '/api/v1/dokumente' &&
      Object.entries(erwarteteParameter).every(([parameter, werte]) =>
        werte.every((wert) => url.searchParams.getAll(parameter).includes(wert)),
      )
    );
  });
  assert.equal(antwort.status(), 200, 'Die Suche wurde nicht erfolgreich beantwortet');
  const ergebnis = await antwort.json();
  await suchergebnisSichtbar(
    welt,
    ergebnis.treffer.map((treffer) => treffer.id),
  );
}

async function suchergebnisSichtbar(welt, erwarteteIds) {
  await welt.seite.waitForFunction((ids) => {
    const bereich = document.querySelector('section.treffer');
    if (bereich?.getAttribute('aria-busy') !== 'false') return false;
    const sichtbar = Array.from(bereich.querySelectorAll('[data-test=treffer] a.titel')).map(
      (link) => new URL(link.href).pathname.split('/').at(-1),
    );
    return ids.length === 0
      ? Boolean(bereich.querySelector('[data-test=keine-treffer]'))
      : sichtbar.length === ids.length && sichtbar.every((id, index) => id === ids[index]);
  }, erwarteteIds);
}

export async function letzteAnfrage(welt, anzahl) {
  const journal = welt.suche ?? welt.weiterleitung;
  await journalWarten(
    journal.ereignisse,
    () => suchanfragen(welt).length >= anzahl || journal.fehler,
    'Suchanfrage',
  );
  if (journal.fehler) throw journal.fehler;
  return suchanfragen(welt).at(-1);
}

Given('das Archiv liefert synthetische Suchtreffer', async function () {
  await sucheAttrappe(this);
});

Given(/^das Browserfenster ist (\d+) Pixel breit$/, async function (breite) {
  await this.seite.setViewportSize({ width: Number(breite), height: 800 });
});

When('ich die Suche über das Menü öffne', async function () {
  const menue = this.seite.getByRole('button', { name: 'Menü öffnen' });
  if (await menue.isVisible()) {
    await menue.click();
  }
  await this.seite
    .getByRole('navigation', { name: 'Hauptnavigation' })
    .getByRole('link', { name: 'Suche' })
    .click();
  await this.seite.getByRole('heading', { name: 'Suche', level: 1 }).waitFor();
  await this.seite.locator('[data-test=anzahl]').waitFor();
  await sucheBereit(this);
});

When('ich die Suche über das Menü mit der Tastatur öffne', async function () {
  const link = this.seite
    .getByRole('navigation', { name: 'Hauptnavigation' })
    .getByRole('link', { name: 'Suche', exact: true });
  await perTabErreichen(this.seite, link);
  await this.seite.keyboard.press('Enter');
  await this.seite.getByRole('heading', { name: 'Suche', level: 1 }).waitFor();
  await this.seite.locator('[data-test=anzahl]').waitFor();
  await sucheBereit(this);
});

When(/^ich nach «(.+)» suche$/, async function (begriff) {
  await sucheBereit(this);
  const suchbegriff = this.echteTitel?.get(begriff) ?? begriff;
  const feld = this.seite.getByRole('searchbox', { name: 'Suchbegriff' });
  await feld.fill(suchbegriff);
  const antwort = suchantwortAbwarten(this, { q: [suchbegriff] });
  await feld.press('Enter');
  await antwort;
});

When(/^ich nach «(.+)» mit der Tastatur suche$/, async function (begriff) {
  await sucheBereit(this);
  const suchbegriff = this.echteTitel?.get(begriff) ?? begriff;
  const feld = this.seite.getByRole('searchbox', { name: 'Suchbegriff' });
  await perTabErreichen(this.seite, feld, '.suchfeld');
  await this.seite.keyboard.type(suchbegriff);
  const antwort = suchantwortAbwarten(this, { q: [suchbegriff] });
  await this.seite.keyboard.press('Enter');
  await antwort;
});

When(/^ich nach «(.+)» suche und das Archiv mit HTTP 429 antwortet$/, async function (begriff) {
  await sucheBereit(this);
  this.suche.vor429 = this.suche.anfragen.length;
  this.suche.retryAfterNaechsteSuche = 3;
  const feld = this.seite.getByRole('searchbox', { name: 'Suchbegriff' });
  await feld.fill(begriff);
  const antwort = this.seite.waitForResponse((response) => {
    const url = new URL(response.url());
    return (
      response.request().method() === 'GET' &&
      url.pathname === '/api/v1/dokumente' &&
      url.searchParams.get('q') === begriff &&
      response.status() === 429
    );
  });
  await feld.press('Enter');
  await antwort;
  await this.seite.locator('[data-test="429-meldung"]').waitFor();
});

Then('behält die Suche den Begriff und wartet vor dem Wiederholen', async function () {
  assert.equal(
    await this.seite.getByRole('searchbox', { name: 'Suchbegriff' }).inputValue(),
    'Miete',
  );
  assert.equal(
    await this.seite.locator('[data-test="429-meldung"]').innerText(),
    'Zu viele Anfragen. Bitte warten Sie, bevor Sie erneut versuchen.',
  );
  assert.match(
    await this.seite.locator('[data-test="429-countdown"]').innerText(),
    /^Noch \d+ Sekunden?\.$/,
  );
  assert.equal(
    await this.seite.locator('[data-test="429-countdown"]').getAttribute('aria-hidden'),
    'true',
  );
  assert.equal(await this.seite.locator('[data-test=wiederholen]').isDisabled(), true);
  assert.equal(this.suche.anfragen.length, this.suche.vor429 + 1);
});

When('ich nach Ablauf der Wartezeit die Suche wiederhole', async function () {
  const erneut = this.seite.locator('[data-test=wiederholen]');
  await this.seite.waitForFunction(() => {
    const button = document.querySelector('[data-test=wiederholen]');
    return button instanceof HTMLButtonElement && !button.disabled;
  });
  const antwort = this.seite.waitForResponse((response) => {
    const url = new URL(response.url());
    return (
      response.request().method() === 'GET' &&
      url.pathname === '/api/v1/dokumente' &&
      url.searchParams.get('q') === 'Miete' &&
      response.status() === 200
    );
  });
  await erneut.click();
  const antwortWert = await antwort;
  assert.equal(
    antwortWert.status(),
    200,
    'Die Suche wurde beim Wiederholen nicht erfolgreich beantwortet',
  );
  const ergebnis = await antwortWert.json();
  await suchergebnisSichtbar(
    this,
    ergebnis.treffer.map((treffer) => treffer.id),
  );
});

Then('wird die Suchanfrage genau einmal wiederholt', function () {
  assert.equal(this.suche.anfragen.length, this.suche.vor429 + 2);
  assert.equal(this.suche.anfragen.at(-1)?.get('q'), 'Miete');
});

When('ich die Filter setze und suche:', async function (tabelle) {
  await sucheBereit(this);
  await filterOeffnen(this.seite);
  const vorher = this.suche.anfragen.length;
  for (const { filter, wert } of tabelle.hashes()) {
    const feld = this.seite.locator(`#filterleiste [name=${FELDER[filter]}]`);
    if (!(await feld.isVisible())) {
      await weitereFilterOeffnen(this.seite);
    }
    if ((await feld.evaluate((e) => e.tagName)) === 'SELECT') {
      await feld.selectOption({ label: wert });
    } else {
      await feld.fill(wert);
    }
  }
  const antwort = suchantwortAbwarten(this);
  await this.seite
    .locator('#filterleiste')
    .getByRole('button', { name: 'Suchen', exact: true })
    .click();
  await antwort;
  await letzteAnfrage(this, vorher + 1);
});

When(/^ich den Treffer «(.+)» öffne$/, async function (titel) {
  await trefferLink(
    this,
    titel,
    this.seite.locator('[data-test=treffer]').getByRole('link', { name: titel }),
  ).click();
});

When(/^ich den Treffer «(.+)» mit der Tastatur öffne$/, async function (titel) {
  const link = trefferLink(
    this,
    titel,
    this.seite.locator('[data-test=treffer]').getByRole('link', { name: titel }),
  );
  await perTabErreichen(this.seite, link);
  await this.seite.keyboard.press('Enter');
  await this.seite.waitForURL((url) => url.pathname.startsWith('/dokument/'));
});

When(/^ich den Knopf «(.+)» mit der Tastatur wähle$/, async function (name) {
  const knopf = this.seite.getByRole('button', { name, exact: true });
  await perTabErreichen(this.seite, knopf);
  await this.seite.keyboard.press('Enter');
});

When(/^ich das Feld «(.+)» mit der Tastatur auf «(.+)» setze$/, async function (name, wert) {
  const feld = this.seite.getByRole('textbox', { name, exact: true });
  await tabBisErreichen(this.seite, feld);
  await this.seite.keyboard.press('ControlOrMeta+A');
  await this.seite.keyboard.type(wert);
});

When('ich das Metadatenformular mit der Tastatur speichere', async function () {
  const speichern = this.seite
    .locator('[data-test=bearbeiten-formular]')
    .getByRole('button', { name: 'Änderungen speichern', exact: true });
  await tabBisErreichen(this.seite, speichern);
  await this.seite.keyboard.press('Enter');
});

Then('fokussiert das Metadatenformular den Fehler', async function () {
  const fehler = this.seite.locator('[data-test=bearbeiten-formular] [data-test=formular-fehler]');
  await fehler.waitFor({ state: 'visible' });
  await this.seite.waitForFunction(
    (element) => document.activeElement === element,
    await fehler.elementHandle(),
  );
});

When(/^ich den Link «(.+)» wähle$/, async function (link) {
  await this.seite.getByRole('link', { name: link }).click();
});

Then('hat die PWA die Suche mit diesen Parametern angefragt:', function (tabelle) {
  const p = suchanfragen(this).at(-1);
  assert.ok(p, 'keine Suchanfrage');
  for (const { parameter, wert } of tabelle.hashes()) {
    const werte = wert.split('|').map((einzelner) => this.echteTitel?.get(einzelner) ?? einzelner);
    assert.deepEqual(p.getAll(parameter), werte, `${parameter} in ${p}`);
  }
});

Then(/^die echte Suche findet «(.+)»$/, async function (titel) {
  const echterTitel = this.echteTitel?.get(titel) ?? titel;
  const anfrage = this.weiterleitung.anfragen.findLast(
    ({ methode, pfad }) => methode === 'GET' && pfad === '/api/v1/dokumente',
  );
  assert.ok(anfrage, 'keine echte Suchanfrage');
  assert.equal(anfrage.status, 200);
  assert.equal(anfrage.antwort?.gesamt, 1);
  assert.ok(anfrage.antwort.treffer.some(({ titel: gefunden }) => gefunden === echterTitel));
  await this.seite
    .locator('[data-test=treffer] a.titel', { hasText: echterTitel })
    .waitFor({ state: 'visible' });
});

Then(/^sendet die PWA keinen Parameter «(.+)»$/, function (liste) {
  const p = suchanfragen(this).at(-1);
  for (const name of liste.split(', ')) {
    assert.equal(p.has(name), false, `${name} in ${p}`);
  }
});

Then(/^sehe ich genau die Treffer «(.*)»$/, async function (liste) {
  const titel = this.seite.locator('[data-test=treffer] a.titel');
  const erwartet = liste ? liste.split(', ') : [];
  await this.seite.waitForFunction(
    (n) => document.querySelectorAll('[data-test=treffer]').length === n,
    erwartet.length,
  );
  assert.deepEqual(await titel.allInnerTexts(), erwartet);
});

Then(/^hebt der Treffer «(.+)» genau «(.+)» hervor$/, async function (titel, begriff) {
  const eintrag = this.seite
    .locator('[data-test=treffer]')
    .filter({ has: this.seite.getByRole('link', { name: titel }) });
  assert.deepEqual(await eintrag.locator('[data-test=auszug] mark').allInnerTexts(), [begriff]);
});

Then(
  /^zeigt der Treffer «(.+)» die Belegnummer «(.+)» und den Betrag «(.+)»$/,
  async function (titel, nummer, betrag) {
    const eintrag = this.seite
      .locator('[data-test=treffer]')
      .filter({ has: this.seite.getByRole('link', { name: titel }) });
    assert.equal(await eintrag.locator('[data-test=belegnummer]').innerText(), nummer);
    assert.ok((await eintrag.innerText()).includes(betrag), await eintrag.innerText());
  },
);

Then('zeigt der lange synthetische Treffer den Betrag und alle zehn Tags', async function () {
  const eintrag = this.seite.locator('[data-test=treffer]').first();
  const werte = await eintrag.evaluate((element, tags) => {
    const angezeigteTags = [...element.querySelectorAll('.tags li')].map((tag) =>
      tag.textContent.trim(),
    );
    return {
      partner: element
        .querySelector('.angaben')
        ?.textContent.includes(
          'Synthetische Darstellungsgesellschaft mit einem aussergewöhnlich langen Namen',
        ),
      betrag: element.querySelector('.betrag')?.textContent.trim() === "CHF 9'999'999'999.99",
      tagAnzahl: angezeigteTags.length,
      alleTags:
        angezeigteTags.every((tag) => tags.includes(tag)) &&
        new Set(angezeigteTags).size === tags.length,
    };
  }, langesDarstellungsDokument.tags);
  assert.deepEqual(werte, { partner: true, betrag: true, tagAnzahl: 10, alleTags: true });
});

const schalterWeitere = (seite) =>
  seite.locator('#filterleiste').getByRole('button', { name: /^Weitere Filter/ });

When('ich die weiteren Filter aufklappe', async function () {
  await filterOeffnen(this.seite);
  await weitereFilterOeffnen(this.seite);
});

Then(/^zeigt die Filterleiste «(.+)»$/, async function (liste) {
  await filterOeffnen(this.seite);
  for (const name of liste.split(', ')) {
    assert.ok(
      await this.seite.locator(`#filterleiste [name=${FELDER[name]}]`).isVisible(),
      `${name} nicht sichtbar`,
    );
  }
});

Then(/^sind die weiteren Filter «(.+)» eingeklappt$/, async function (liste) {
  await filterOeffnen(this.seite);
  assert.equal(await schalterWeitere(this.seite).getAttribute('aria-expanded'), 'false');
  for (const name of liste.split(', ')) {
    const feld = this.seite.locator(`#weitere-filter [name=${FELDER[name]}]`);
    assert.equal(await feld.count(), 1, `${name} fehlt unter «Weitere Filter»`);
    assert.equal(await feld.isVisible(), false, `${name} ist sichtbar`);
  }
});

// Ohne etwas aufzuklappen: Filterleiste und «Weitere Filter» müssen von selbst offen sein (Review #792, auch auf 375 px)
Then(
  /^bleiben die weiteren Filter offen mit «(.+)» und dem Wert «(.+)» unter «(.+)»$/,
  async function (text, wert, name) {
    // erst nach dem Rendern: der Schalter trägt aria-expanded erst mit seinen Bindungen
    const leiste = this.seite.locator('.filter-schalter[aria-expanded]');
    await leiste.waitFor();
    await this.seite.locator('[data-test=anzahl]').waitFor();
    assert.equal(await leiste.getAttribute('aria-expanded'), 'true');
    assert.equal(await leiste.isDisabled(), true);
    assert.ok(await this.seite.locator('#filterleiste').isVisible());
    const schalter = schalterWeitere(this.seite);
    assert.equal((await schalter.innerText()).replace(/\s*[▲▼]\s*$/, '').trim(), text);
    assert.equal(await schalter.getAttribute('aria-expanded'), 'true');
    assert.equal(await schalter.isDisabled(), true);
    const feld = this.seite.locator(`#weitere-filter [name=${FELDER[name]}]`);
    assert.ok(await feld.isVisible(), `${name} nicht sichtbar`);
    assert.equal(await feld.inputValue(), wert);
  },
);

When(/^ich den Filter «(.+)» leere$/, async function (name) {
  const feld = this.seite.locator(`#weitere-filter [name=${FELDER[name]}]`);
  await feld.focus();
  await feld.fill('');
});

Then(/^bleiben die Filter offen und der Fokus auf «(.+)»$/, async function (name) {
  const feld = this.seite.locator(`#weitere-filter [name=${FELDER[name]}]`);
  assert.ok(await this.seite.locator('#filterleiste').isVisible());
  assert.ok(await feld.isVisible());
  assert.ok(await feld.evaluate((element) => document.activeElement === element));
});

Then('ist die Filterleiste eingeklappt', async function () {
  assert.equal(await this.seite.locator('.filter-schalter').getAttribute('aria-expanded'), 'false');
  assert.equal(await this.seite.locator('#filterleiste').isVisible(), false);
});

Then('lässt sich die Seite nicht waagrecht scrollen', async function () {
  const breiten = await this.seite.evaluate(() => ({
    inhalt: document.documentElement.scrollWidth,
    fenster: document.documentElement.clientWidth,
  }));
  assert.ok(breiten.inhalt <= breiten.fenster, JSON.stringify(breiten));
});

Then('ist der Partnerfilter zugänglich und ohne Sichtbefund bedienbar', async function () {
  const knopf = this.seite
    .getByRole('button', { name: /Nach Partner filtern.*Nur Dokumente von/ })
    .first();
  await knopf.waitFor();
  const befunde = await axeBefunde(this.seite);
  assert.deepEqual(befunde, []);
  if (process.env.SUCHE_BILDER) {
    const breite = this.seite.viewportSize().width;
    const schema = await this.seite.evaluate(() =>
      matchMedia('(prefers-color-scheme: dark)').matches ? 'dunkel' : 'hell',
    );
    await this.seite.screenshot({
      path: join(process.env.SUCHE_BILDER, `suche-${breite}-${schema}.png`),
      fullPage: true,
    });
  }
  await knopf.click();
  await filterOeffnen(this.seite);
  await this.seite.locator('[data-test=partnerfilter]').waitFor();
});

Then(/^sehe ich die Dokumentansicht von «(.+)»$/, async function (titel) {
  await this.seite.waitForURL((url) => url.pathname === `/dokument/${dokumentId(this, titel)}`);
  await this.seite.getByRole('heading', { name: titel, level: 1 }).waitFor();
});

Then(/^zeigt die Dokumentansicht «(.+)» mit «(.+)»$/, async function (angabe, wert) {
  const dt = this.seite.locator('dt', { hasText: angabe }).first();
  assert.equal(await dt.locator('xpath=following-sibling::dd[1]').innerText(), wert);
});

Then(/^hat die PWA die PDF\/A-Adresse von «(.+)» als JSON angefragt$/, async function (titel) {
  await this.seite.locator('[data-test=download]').waitFor();
  assert.deepEqual(this.suche.downloads, [
    {
      id: dokumentId(this, titel),
      variante: 'pdfa',
      ansicht: 'vorschau',
      accept: 'application/json',
    },
  ]);
  assert.equal(this.suche.abgelehnt, 0, 'Anfrage ohne Token');
});

Then('zeigt die PDF-Vorschau als sicheren Link', async function () {
  const link = this.seite.locator('a[data-test=pdf-laden]');
  const adresse = await link.getAttribute('href');
  assert.ok(adresse && adresse.includes(S3_PFAD));
  assert.ok(['http:', 'https:'].includes(new URL(adresse).protocol));
  assert.equal(await link.getAttribute('target'), '_blank');
  assert.equal(await link.getAttribute('rel'), 'noopener noreferrer');
});

// Der Knopf holt beim Klick eine eigene Adresse mit ansicht=download (attachment) und öffnet sie in einem neuen Tab;
// die Vorschau-Adresse (ansicht=vorschau, inline) bleibt der Vorschau vorbehalten.
Then(/^öffnet «(.+)» die vorsignierte Download-Adresse in einem neuen Tab$/, async function (name) {
  await this.seite.evaluate(() => {
    window.__geoeffnet = [];
    window.open = (...args) => (window.__geoeffnet.push(args), null);
  });
  await this.seite.getByRole('button', { name, exact: true }).click();
  await this.seite.waitForFunction(() => window.__geoeffnet.length > 0);
  const [adresse, ziel, merkmale] = await this.seite.evaluate(() => window.__geoeffnet[0]);
  assert.ok(adresse.includes(S3_PFAD));
  assert.equal(ziel, '_blank');
  assert.equal(merkmale, 'noopener,noreferrer');
  const abrufe = this.suche.downloads.map((d) => d.ansicht);
  assert.deepEqual(abrufe, ['vorschau', 'download']);
});

Then(/^steht «(.+)» weder in der Adresse noch im Browser-Speicher$/, async function (begriff) {
  assert.ok(!this.seite.url().includes(begriff), this.seite.url());
  const gespeichert = await this.seite.evaluate(() =>
    JSON.stringify({ ...localStorage, ...sessionStorage }),
  );
  assert.ok(!gespeichert.includes(begriff), gespeichert);
});

Then(/^steht im Suchfeld «(.+)»$/, async function (begriff) {
  assert.equal(
    await this.seite.getByRole('searchbox', { name: 'Suchbegriff' }).inputValue(),
    begriff,
  );
});

Then(
  /^zeigt der Treffer «(.+)» den Dateinamen als Platzhalter statt eines Titels$/,
  async function (name) {
    const link = trefferLink(
      this,
      name,
      this.seite.locator('[data-test=treffer] a.titel', {
        has: this.seite.locator(`[title="${name}"]`),
      }),
    );
    await platzhalterPruefen(link, name);
    await link
      .and(this.seite.getByRole('link', { name: `Ohne Titel, Dateiname ${name}`, exact: true }))
      .waitFor();
  },
);

Then(
  /^zeigt die Dokumentansicht den Dateinamen «(.+)» als Platzhalter und in der Zeile «Dateiname»$/,
  async function (name) {
    await platzhalterPruefen(this.seite.locator('h1'), name);
    const zeile = this.seite.locator('dd[data-test=dateiname]');
    assert.equal(
      await this.seite
        .locator('dt', { hasText: 'Dateiname' })
        .locator('xpath=following-sibling::dd[1]')
        .getAttribute('data-test'),
      'dateiname',
    );
    assert.equal(await zeile.locator('bdi').textContent(), name);
    assert.equal(await zeile.locator('bdi *').count(), 0, 'der Dateiname erscheint als Markup');
  },
);
