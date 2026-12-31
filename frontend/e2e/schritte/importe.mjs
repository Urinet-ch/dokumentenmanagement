// Import-Oberfläche (Aufgabe 4.4) gegen eine Attrappe der Import-Schnittstelle: Im Testmodus läuft kein Worker, die
// Vorschau käme nie an. Die Attrappe antwortet wie ImportResource (Statusfolge, Zähler, Filter, Kandidaten) und hält
// fest, was die PWA sendet. Alle Daten sind synthetisch.
import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { EventEmitter } from 'node:events';
import { axeBefunde } from './gemeinsam.mjs';
import { perTabErreichen } from './barrierefreiheit-ergaenzung.mjs';
import { journalWarten } from '../hilfen/journal-warten.mjs';

const PFAD = '/api/v1/importe';
const KANDIDATEN = { 'Muster Garage AG': randomUUID(), 'Muster Garage GmbH': randomUUID() };
const GEAENDERT = randomUUID();
const UNVERAENDERT = randomUUID();
// Profil «21.CRM» der Attrappe: Kopfzeile → Feld
const PROFIL = { Organisation: 'organisation', Vorname: 'vorname', Name: 'name', PLZ: 'plz', Ort: 'ort', 'E-Mail': 'email' };

const kontakte = {
  [KANDIDATEN['Muster Garage AG']]: { typ: 'ORGANISATION', name: 'Muster Garage AG', plz: '6460', ort: 'Altdorf' },
  [KANDIDATEN['Muster Garage GmbH']]: { typ: 'ORGANISATION', name: 'Muster Garage GmbH', plz: '6460', ort: 'Altdorf' },
  [GEAENDERT]: { typ: 'PERSON', name: 'Beispiel', vorname: 'Berta', plz: '6004', ort: 'Luzern', crmId: '1002' },
  [UNVERAENDERT]: { typ: 'PERSON', name: 'Probe', vorname: 'Paul', plz: '6370', ort: 'Stans', crmId: '1004' },
};

const ZEILEN = [
  { nr: 1, ergebnis: 'NEU', werte: ['Beispiel Verein', 'Anna', 'Muster', '6000', 'Luzern', 'anna@beispiel.invalid'] },
  { nr: 2, ergebnis: 'GEAENDERT', kontaktId: GEAENDERT, werte: ['', 'Berta', 'Beispiel', '6004', 'Luzern', ''] },
  { nr: 3, ergebnis: 'DUBLETTE', kandidaten: Object.values(KANDIDATEN), werte: ['Muster Garage', '', '', '6460', 'Altdorf', ''] },
  { nr: 4, ergebnis: 'UNVERAENDERT', kontaktId: UNVERAENDERT, werte: ['', 'Paul', 'Probe', '6370', 'Stans', ''] },
];

function attrappe(welt) {
  assert.ok(welt.importe, 'die Import-Schnittstelle ist keine Attrappe');
  return welt.importe;
}

function zeileMitFeldern(zeile, felder) {
  const werte = Object.fromEntries(Object.entries(felder).map(([feld, position]) => [feld, zeile.werte[position] ?? '']));
  return { meldung: null, kontaktId: null, kandidaten: [], ...zeile, felder: werte };
}

function antwort(route, status, inhalt) {
  return route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(inhalt) });
}

/** Ein GET des Laufs nach der Übernahme schliesst sie ab, wie der Auftrag UEBERNEHMEN im Worker. */
function laufFortschreiben(imp) {
  const lauf = imp.lauf;
  if (lauf.status === 'VORSCHAU_AUSSTEHEND') {
    if (imp.abfragen++ > 0) {
      Object.assign(lauf, { status: 'VORSCHAU', neu: 1, geaendert: 1, unveraendert: 1, dubletten: 1 });
    }
  } else if (lauf.status === 'VORSCHAU' && lauf.uebernommenVon) {
    Object.assign(lauf, {
      status: 'UEBERNOMMEN',
      uebernommen: new Date().toISOString(),
      angelegt: 1,
      aktualisiert: 2,
      ausgelassen: 0,
      gekennzeichnet: lauf.vollexport ? 3 : 0,
    });
  }
}

async function bedienen(welt, route) {
  const imp = attrappe(welt);
  const anfrage = route.request();
  const url = new URL(anfrage.url());
  const methode = anfrage.method();
  imp.anfragen.push({ methode, pfad: url.pathname, query: Object.fromEntries(url.searchParams) });
  assert.equal(await anfrage.headerValue('authorization'), `Bearer ${welt.keycloak.accessToken}`);

  if (methode === 'GET' && url.pathname === PFAD) {
    return antwort(route, 200, { eintraege: imp.lauf ? [imp.lauf] : [], gesamt: imp.lauf ? 1 : 0, seite: 0, groesse: 20 });
  }
  if (methode === 'POST' && url.pathname === `${PFAD}/crm`) {
    const formular = (await welt.seite.evaluate(() => window.__archivImporte?.shift())) ?? null;
    imp.uploads.push({ formular, art: url.searchParams.get('art'), vollexport: url.searchParams.get('vollexport') });
    imp.spalten = imp.kopfzeile.map((name, position) => ({ position, name }));
    imp.lauf = {
      id: randomUUID(),
      art: url.searchParams.get('art'),
      vollexport: url.searchParams.get('vollexport') === 'true',
      dateiname: formular?.name ?? null,
      sha256: '0'.repeat(64),
      zeichensatz: 'UTF-8',
      trennzeichen: ';',
      zeilen: ZEILEN.length,
      fehler: 0,
      uebersprungen: 0,
      status: imp.zuordnungBekannt ? 'VORSCHAU_AUSSTEHEND' : 'ZUORDNUNG_NOETIG',
      erstellt: new Date().toISOString(),
    };
    if (imp.zuordnungBekannt) {
      imp.felder = imp.vorschlag;
      return antwort(route, 202, { lauf: imp.lauf });
    }
    return antwort(route, 200, {
      lauf: imp.lauf,
      spalten: imp.spalten,
      vorschlagZuordnung: { profil: '21.CRM', felder: imp.vorschlag },
    });
  }
  if (methode === 'PUT' && url.pathname === `${PFAD}/crm/zuordnung`) {
    const inhalt = anfrage.postDataJSON();
    imp.zuordnungen.push({ ...inhalt, art: url.searchParams.get('art') });
    imp.ereignisse.emit('aenderung');
    imp.felder = inhalt.profil ? { ...imp.vorschlag, ...inhalt.felder } : inhalt.felder;
    imp.lauf.status = 'VORSCHAU_AUSSTEHEND';
    return antwort(route, 200, imp.lauf);
  }
  const id = imp.lauf?.id;
  if (methode === 'GET' && url.pathname === `${PFAD}/${id}`) {
    laufFortschreiben(imp);
    const lauf = imp.lauf;
    const ergebnis = url.searchParams.get('ergebnis');
    const mitVorschau = lauf.status === 'VORSCHAU' || lauf.status === 'UEBERNOMMEN';
    const zeilen = (mitVorschau ? ZEILEN : ZEILEN.map((z) => ({ nr: z.nr, werte: z.werte, ergebnis: null })))
      .filter((zeile) => !ergebnis || zeile.ergebnis === ergebnis)
      .map((zeile) => zeileMitFeldern(zeile, mitVorschau ? imp.felder : {}));
    const gezeigt = new Set(zeilen.flatMap((z) => [z.kontaktId, ...z.kandidaten]).filter(Boolean));
    return antwort(route, 200, {
      lauf,
      eintraege: zeilen,
      gesamt: zeilen.length,
      seite: 0,
      groesse: 50,
      kontakte: Object.fromEntries(Object.entries(kontakte).filter(([kontakt]) => gezeigt.has(kontakt))),
      ...(lauf.status === 'ZUORDNUNG_NOETIG'
        ? { spalten: imp.spalten, vorschlagZuordnung: { profil: '21.CRM', felder: imp.vorschlag } }
        : {}),
    });
  }
  if (methode === 'POST' && url.pathname === `${PFAD}/${id}/uebernehmen`) {
    imp.uebernahmen.push(anfrage.postDataJSON());
    imp.ereignisse.emit('aenderung');
    imp.lauf.uebernommenVon = welt.keycloak.benutzer.id;
    return antwort(route, 202, imp.lauf);
  }
  return antwort(route, 404, {
    status: 404,
    fehlercode: 'NICHT_GEFUNDEN',
    title: 'Nicht gefunden',
    detail: 'Den Eintrag gibt es nicht, oder er ist für Sie nicht sichtbar. Bitte prüfen Sie den Link.',
  });
}

// Chromium gibt den Inhalt einer Datei nicht an Playwright heraus (postDataBuffer bleibt leer); darum hält die Seite
// selbst fest, welche Felder die PWA im FormData an XMLHttpRequest.send bzw. fetch übergibt (wie upload.mjs).
function formularMitschreiben() {
  if (window.__archivImporte) {
    return;
  }
  window.__archivImporte = [];
  const mitschreiben = (inhalt) => {
    if (inhalt instanceof FormData && inhalt.has('datei')) {
      const datei = inhalt.get('datei');
      window.__archivImporte.push({ felder: [...inhalt.keys()], name: datei.name, groesse: datei.size });
    }
  };
  const senden = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.send = function (inhalt) {
    mitschreiben(inhalt);
    return senden.call(this, inhalt);
  };
  const holen = window.fetch;
  window.fetch = function (eingabe, optionen) {
    mitschreiben(optionen?.body);
    return holen.call(this, eingabe, optionen);
  };
}

Given(/^ein Bildschirm mit (\d+) Pixel Breite$/, async function (breite) {
  await this.seite.setViewportSize({ width: Number(breite), height: 800 });
});

Given('die Importliste lädt verzögert und schlägt fehl', async function () {
  let freigeben;
  const warten = new Promise((resolve) => { freigeben = resolve; });
  this.importLadezustand = { anfragen: 0, freigeben };
  await this.seite.route((url) => url.pathname === PFAD, async (route) => {
    if (route.request().method() !== 'GET') return route.continue();
    this.importLadezustand.anfragen++;
    if (this.importLadezustand.anfragen === 1) {
      await warten;
      return route.fulfill({
        status: 503,
        contentType: 'application/problem+json',
        body: JSON.stringify({ fehlercode: 'INTERNER_FEHLER' }),
      });
    }
    return route.fulfill({ json: { eintraege: [], gesamt: 0, seite: 0, groesse: 20 } });
  });
});

Then('sind Laden und Fehler der Importliste ohne Überlauf und axe-Befund sichtbar', async function () {
  const laden = this.seite.getByRole('status').filter({ hasText: 'Wird geladen' });
  await laden.waitFor({ timeout: 5000 });
  await pruefeImportAnsicht(this);
  this.importLadezustand.freigeben();
  const fehler = this.seite.getByRole('alert');
  await fehler.waitFor({ timeout: 5000 });
  assert.ok((await fehler.innerText()).trim());
  assert.equal(this.importLadezustand.anfragen, 1);
  await pruefeImportAnsicht(this);
});

async function pruefeImportAnsicht(welt) {
  const ueberlauf = await welt.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean).some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false, 'Importliste hat horizontalen Überlauf');
  assert.ok(await pruefeInnereImportbereiche(welt.seite), 'Keine Importansicht gefunden');
  assert.deepEqual(await axeBefunde(welt.seite), []);
}

async function pruefeInnereImportbereiche(seite) {
  const bereiche = await seite.evaluate(() => {
    const ansicht = document.querySelector('app-importe, app-import-lauf');
    if (!ansicht) return null;
    return [...ansicht.querySelectorAll('.seitenkopf, section.karte, .vorschau, .spalten, .zaehler')]
      .filter((element) => {
        const stil = getComputedStyle(element);
        const rect = element.getBoundingClientRect();
        return stil.display !== 'none' && rect.width > 0;
      })
      .map((element) => {
        const rect = element.getBoundingClientRect();
        return {
          name: `${element.tagName.toLowerCase()}.${[...element.classList].join('.')}`,
          links: rect.left,
          rechts: rect.right,
          breite: innerWidth,
          scroll: element.scrollWidth,
          sichtbar: element.clientWidth,
        };
      });
  });
  // Den Schritt «ragt nichts über den Bildschirm hinaus» nutzen auch Seiten ohne Importansicht.
  if (bereiche === null) return false;
  assert.ok(bereiche.length > 0, 'Keine sichtbaren Importbereiche gefunden');
  for (const bereich of bereiche) {
    assert.ok(
      bereich.links >= -1 && bereich.rechts <= bereich.breite + 1 && bereich.scroll <= bereich.sichtbar,
      `Importbereich hat horizontalen Überlauf: ${JSON.stringify(bereich)}`,
    );
  }
  return true;
}

Given(/^die Import-Schnittstelle ist eine Attrappe (ohne|mit) bekannter? Zuordnung$/, async function (art) {
  this.importe = {
    zuordnungBekannt: art === 'mit',
    kopfzeile: [],
    vorschlag: {},
    felder: {},
    abfragen: 0,
    lauf: null,
    anfragen: [],
    uploads: [],
    zuordnungen: [],
    uebernahmen: [],
    ereignisse: new EventEmitter(),
  };
  await this.seite.addInitScript(formularMitschreiben);
  await this.seite.route(
    (url) => url.pathname === PFAD || url.pathname.startsWith(`${PFAD}/`),
    (route) =>
      bedienen(this, route).catch((fehler) => {
        this.importe.fehler = fehler;
        this.importe.ereignisse.emit('aenderung');
        return route.abort('failed');
      }),
  );
});

async function hochladen(welt, name, kopfzeile, vollexport, mitTastatur = false) {
  const imp = attrappe(welt);
  imp.kopfzeile = kopfzeile.split(';');
  imp.vorschlag = Object.fromEntries(
    imp.kopfzeile.flatMap((spalte, position) => (PROFIL[spalte] ? [[PROFIL[spalte], position]] : [])),
  );
  const inhalt = [kopfzeile, ...ZEILEN.map((zeile) => zeile.werte.join(';'))].join('\r\n') + '\r\n';
  const seite = welt.seite;
  const checkbox = seite.getByRole('checkbox', { name: 'Vollexport (alle Kontakte aus 21.CRM)' });
  await seite.getByRole('heading', { name: 'CSV-Import aus 21.CRM' }).waitFor();
  if (mitTastatur) {
    const art = seite.locator('[data-test=art]');
    await perTabErreichen(seite, art);
    await seite.keyboard.press('Tab');
    assert.equal(
      await checkbox.evaluate((element) => element === document.activeElement || element.contains(document.activeElement)),
      true,
      'Vollexport-Checkbox folgt nicht auf die Importart in der Tastaturreihenfolge',
    );
    if (vollexport !== await checkbox.isChecked()) await seite.keyboard.press('Space');
    assert.equal(await checkbox.isChecked(), vollexport);
  } else {
    await seite.locator('[data-test=art]').selectOption('kontakt');
  }
  if (mitTastatur) {
    const dateiwahl = seite.getByRole('button', { name: 'CSV-Datei wählen', exact: true });
    const dateidialog = seite.waitForEvent('filechooser');
    await perTabErreichen(seite, dateiwahl);
    await seite.keyboard.press('Enter');
    await (await dateidialog).setFiles({ name, mimeType: 'text/csv', buffer: Buffer.from(inhalt, 'utf8') });
    const hochladen = seite.getByRole('button', { name: 'Hochladen', exact: true });
    await perTabErreichen(seite, hochladen);
    await seite.keyboard.press('Enter');
  } else {
    await checkbox.setChecked(vollexport);
    await seite.locator('input[type=file]').setInputFiles({ name, mimeType: 'text/csv', buffer: Buffer.from(inhalt, 'utf8') });
    await seite.getByRole('button', { name: 'Hochladen', exact: true }).click();
  }
  await seite.waitForURL((url) => url.pathname.startsWith('/importe/'));
}

When(
  /^ich die Kontakt-Datei «(.+)» mit der Kopfzeile «(.+)» (als Vollexport )?hochlade$/,
  async function (name, kopfzeile, vollexport) {
    await hochladen(this, name, kopfzeile, !!vollexport);
  },
);

When(
  /^ich die Kontakt-Datei «(.+)» mit der Kopfzeile «(.+)» (als Vollexport )?mit der Tastatur hochlade$/,
  async function (name, kopfzeile, vollexport) {
    await hochladen(this, name, kopfzeile, !!vollexport, true);
  },
);

When(/^ich eine Kontakt-Datei «(.+)» über 5 MiB wähle$/, async function (name) {
  await this.seite.getByRole('heading', { name: 'CSV-Import aus 21.CRM' }).waitFor();
  const buffer = Buffer.alloc(5 * 1024 * 1024 + 1, 'a');
  await this.seite.locator('input[type=file]').setInputFiles({ name, mimeType: 'text/csv', buffer });
});

function spaltenAuswahl(welt, spalte) {
  return welt.seite.locator('[data-test=zuordnung] li').filter({ hasText: `«${spalte}»` }).locator('select');
}

When(/^ich die Spalte «(.+)» dem Feld «(.+)» zuordne$/, async function (spalte, feld) {
  await spaltenAuswahl(this, spalte).selectOption({ label: feld });
});

When(/^ich für Zeile (\d+) «(.+)» wähle$/, async function (nr, text) {
  const auswahl = this.seite.getByRole('combobox', { name: `Entscheid für Zeile ${nr}`, exact: true });
  await auswahl.waitFor({ timeout: 15_000 });
  const optionen = await auswahl.locator('option').evaluateAll((elemente) =>
    elemente.map((e) => ({ wert: e.value, text: e.textContent.trim() })),
  );
  const option = optionen.find((o) => o.text.startsWith(text));
  assert.ok(option, `keine Option «${text}» in ${JSON.stringify(optionen.map((o) => o.text))}`);
  await auswahl.selectOption(option.wert);
});

When(/^ich den Filter «(.+)» wähle$/, async function (filter) {
  const knopf = this.seite.getByRole('group', { name: 'Zeilen filtern' }).getByRole('button', { name: filter });
  await knopf.click();
  await this.seite.waitForFunction(
    (anzahl) => document.querySelectorAll('[data-test=zeile]').length === anzahl,
    ZEILEN.filter((z) => z.ergebnis === 'DUBLETTE').length,
  );
  assert.equal(await knopf.getAttribute('aria-pressed'), 'true');
});

Then(
  /^hat das Archiv die Datei «(.+)» als Multipart-Feld «(.+)» mit «art=(.+)» und «vollexport=(.+)» erhalten$/,
  function (name, feld, art, vollexport) {
    const { uploads, fehler } = attrappe(this);
    assert.ifError(fehler);
    assert.equal(uploads.length, 1);
    const [upload] = uploads;
    assert.deepEqual(upload.formular?.felder, [feld]);
    assert.equal(upload.formular.name, name);
    assert.equal(upload.art, art);
    assert.equal(upload.vollexport, vollexport);
  },
);

Then(/^sehe ich den Zuordnungsdialog mit «(.+)» ausgewählt$/, async function (profil) {
  await this.seite.getByRole('heading', { name: 'Spalten zuordnen' }).waitFor();
  assert.ok(await this.seite.getByRole('checkbox', { name: profil }).isChecked());
});

Then(/^ist die Spalte «(.+)» dem Feld «(.+)» zugeordnet$/, async function (spalte, feld) {
  const auswahl = spaltenAuswahl(this, spalte);
  const gewaehlt = await auswahl.evaluate((e) => e.selectedOptions[0]?.textContent.trim());
  assert.equal(gewaehlt, feld);
});

Then(/^ist «(.+)» nicht mehr ausgewählt$/, async function (name) {
  assert.equal(await this.seite.getByRole('checkbox', { name }).isChecked(), false);
});

Then(/^hat das Archiv die Zuordnung ohne Profil mit den Feldern «(.+)» erhalten$/, async function (liste) {
  const imp = attrappe(this);
  await journalWarten(imp.ereignisse, () => imp.zuordnungen.length > 0 || imp.fehler, 'Import-Zuordnung');
  assert.ifError(imp.fehler);
  assert.equal(imp.zuordnungen.length, 1);
  const [zuordnung] = imp.zuordnungen;
  assert.equal(zuordnung.laufId, imp.lauf.id);
  assert.equal(zuordnung.art, 'kontakt');
  assert.ok(!zuordnung.profil, `Profil gesendet: ${zuordnung.profil}`);
  const erwartet = liste.split(', ');
  assert.deepEqual(Object.keys(zuordnung.felder).sort(), [...erwartet].sort());
  for (const feld of erwartet) {
    assert.equal(zuordnung.felder[feld], imp.vorschlag[feld], feld);
  }
});

Then(/^sehe ich die Vorschau mit «(.+)»$/, async function (erwartet) {
  const gruppe = this.seite.getByRole('group', { name: 'Zeilen filtern' });
  await gruppe.waitFor({ timeout: 15_000 });
  const chips = await gruppe
    .getByRole('button')
    .evaluateAll((knoepfe) => knoepfe.map((k) => k.textContent.replace(/\s+/g, ' ').trim()));
  assert.deepEqual(chips, erwartet.split(', '));
});

Then(/^hat das Archiv die Zeilen mit dem Ergebnis «(.+)» abgefragt$/, function (ergebnis) {
  const imp = attrappe(this);
  const abfragen = imp.anfragen.filter((a) => a.methode === 'GET' && a.pfad === `${PFAD}/${imp.lauf.id}`);
  assert.equal(abfragen.at(-1).query.ergebnis, ergebnis);
});

Then(/^sehe ich nur die Zeile (\d+) mit den möglichen Kontakten (.+)$/, async function (nr, liste) {
  const zeilen = this.seite.locator('[data-test=zeile]');
  assert.equal(await zeilen.count(), 1);
  assert.ok((await zeilen.first().innerText()).includes(`Zeile ${nr}`));
  const kandidaten = await zeilen.first().locator('.kandidaten li').allInnerTexts();
  const namen = liste.split(', ');
  assert.equal(kandidaten.length, namen.length);
  namen.forEach((name, i) => assert.ok(kandidaten[i].startsWith(name), `${kandidaten[i]} statt ${name}`));
});

Then('hat das Archiv keine Übernahme erhalten', function () {
  assert.deepEqual(attrappe(this).uebernahmen, []);
});

Then('hat das Archiv keinen Upload erhalten', function () {
  const imp = attrappe(this);
  assert.equal(imp.anfragen.filter((a) => a.methode === 'POST').length, 0);
});

Then(/^hat das Archiv die Übernahme mit dem Entscheid «(\d+)» → «(.+)» erhalten$/, async function (nr, kontakt) {
  const imp = attrappe(this);
  await journalWarten(imp.ereignisse, () => imp.uebernahmen.length > 0 || imp.fehler, 'Import-Übernahme');
  assert.ifError(imp.fehler);
  assert.deepEqual(imp.uebernahmen, [{ dublettenEntscheide: { [nr]: `ZUSAMMENFUEHREN:${KANDIDATEN[kontakt]}` } }]);
});

Then(/^sehe ich die Bilanz «(.+)»$/, async function (erwartet) {
  const bilanz = this.seite.locator('[data-test=bilanz]');
  await bilanz.waitFor({ timeout: 15_000 });
  const posten = (await bilanz.locator('li').allInnerTexts()).map((t) => t.replace(/\s+/g, ' ').trim());
  assert.deepEqual(posten, erwartet.split(/, (?=\d)/));
});

Then(/^zeigt die Liste der Importe «(.+)» mit «(.+)»$/, async function (name, status) {
  const lauf = this.seite.locator('[data-test=lauf]').filter({ hasText: name });
  await lauf.waitFor();
  assert.equal((await lauf.locator('.marke').innerText()).trim(), status);
});

Then(/^sehe ich einen Fehler mit «(.+)»$/, async function (text) {
  const fehler = this.seite.getByRole('alert');
  await fehler.waitFor();
  assert.ok((await fehler.innerText()).includes(text), await fehler.innerText());
});

Then(/^ist der Knopf «(.+)» gesperrt$/, async function (name) {
  assert.ok(await this.seite.getByRole('button', { name, exact: true }).isDisabled());
});

Then('ragt nichts über den Bildschirm hinaus', async function () {
  await this.seite.locator('mat-sidenav-content').waitFor();
  const bereiche = await this.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .map((element) => ({
        name: element.matches('html') ? 'Seite' : 'mat-sidenav-content',
        scroll: element.scrollWidth,
        sichtbar: element.clientWidth,
      })),
  );
  for (const bereich of bereiche) {
    assert.ok(
      bereich.scroll <= bereich.sichtbar,
      `${bereich.name} hat horizontalen Überlauf: ${bereich.scroll} px > ${bereich.sichtbar} px`,
    );
  }
  await pruefeInnereImportbereiche(this.seite);
});

Then('hat die PWA die Import-Schnittstelle nicht aufgerufen', async function () {
  await this.seite.waitForLoadState('networkidle');
  assert.equal(await this.seite.getByRole('heading', { name: 'CSV-Import aus 21.CRM' }).count(), 0);
  assert.deepEqual(attrappe(this).anfragen, []);
});
