import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { join } from 'node:path';
import { axeBefunde, darstellungAbwarten } from './gemeinsam.mjs';
import { perTabErreichen } from './barrierefreiheit-ergaenzung.mjs';

const PERSON = {
  id: 'probe', etag: 'a'.repeat(64), benutzername: 'a.beispiel', vorname: 'Alex', nachname: 'Beispiel',
  rollen: ['MITARBEITER'], status: 'AKTIV',
  rollenkonflikt: false, totp: true, google: false, voruebergehendGesperrt: false,
  letzteAktion: { zeit: '2026-11-22T20:00:00Z', aktion: 'ANMELDUNG' },
};
const ROLLE = {
  code: 'mitarbeiter', beschreibung: 'Mitarbeiterin oder Mitarbeiter',
  rechte: [
    { aktion: 'A1', bezeichnung: 'Dokumente erfassen', ergebnis: 'ERLAUBT', fussnoten: [] },
    { aktion: 'A2', bezeichnung: 'Dokumente lesen', ergebnis: 'NUR_EIGENE',
      fussnoten: [{ zeichen: '1', text: 'Nur eigene Dokumente' }] },
    { aktion: 'A7', bezeichnung: 'Bestätigen', ergebnis: 'VERBOTEN', fussnoten: [] },
    { aktion: 'A21', bezeichnung: 'Benutzer ansehen', ergebnis: 'VERBOTEN', fussnoten: [] },
  ],
};

const ROLLE_INHABER = {
  code: 'inhaber', beschreibung: 'Inhaberin oder Inhaber',
  rechte: [
    { aktion: 'A1', bezeichnung: 'Dokumente erfassen', ergebnis: 'ERLAUBT', fussnoten: [] },
    { aktion: 'A2', bezeichnung: 'Dokumente lesen', ergebnis: 'ERLAUBT', fussnoten: [] },
    { aktion: 'A21', bezeichnung: 'Benutzer ansehen', ergebnis: 'ERLAUBT', fussnoten: [] },
  ],
};
// Aktion -> [Methode, Pfad]; der Pfad der Aktionen am synthetischen Benutzer
const AKTIONSPFADE = {
  sperren: ['POST', '/api/v1/benutzer/probe/sperren'],
  rolle: ['PUT', '/api/v1/benutzer/probe/rolle'],
  loeschen: ['POST', '/api/v1/benutzer/probe/loeschen'],
  profil: ['PATCH', '/api/v1/benutzer/probe'],
  zugang: ['POST', '/api/v1/benutzer/probe/zugang-zuruecksetzen'],
};

Given('die Benutzerverwaltung liefert synthetische Daten', async function () {
  this.benutzerAnfragen = [];
  this.benutzerListenAbfragen = [];
  this.benutzerEinladungen = [];
  this.benutzerAktionen = [];
  this.benutzerPerson = PERSON;
  this.benutzerRollen = [ROLLE];
  this.benutzerVerlangt = {};
  await this.seite.route(
    (url) => url.pathname === '/api/v1/steuer/jahresfreigaben',
    (route) => route.request().method() === 'GET'
      ? route.fulfill({ json: [] })
      : route.fallback(),
  );
  await this.seite.route((url) => url.pathname === '/api/v1/rollen'
    || url.pathname === '/api/v1/benutzer' || url.pathname.startsWith('/api/v1/benutzer/'), async (route) => {
    const url = new URL(route.request().url());
    this.benutzerAnfragen.push(url.pathname);
    let antwort;
    const aktion = Object.entries(AKTIONSPFADE).find(([, [methode, pfad]]) =>
      route.request().method() === methode && url.pathname === pfad)?.[0];
    if (aktion) {
      const eintrag = { aktion, body: route.request().postDataJSON(), ifMatch: route.request().headers()['if-match'] };
      const verlangt = this.benutzerVerlangt[aktion];
      if (verlangt?.fehler) {
        this.benutzerAktionen.push({ ...eintrag, status: 503 });
        return route.fulfill({ status: 503, json: { fehlercode: verlangt.fehler } });
      }
      if (verlangt === 'step-up' && !this.benutzerAktionen.some((alt) => alt.aktion === aktion)) {
        this.benutzerAktionen.push({ ...eintrag, status: 401 });
        return route.fulfill({ status: 401, json: { fehlercode: 'STEP_UP_NOETIG' } });
      }
      if (verlangt === 'bestaetigung') {
        this.benutzerAktionen.push({ ...eintrag, status: 409 });
        return route.fulfill({ status: 409, json: { fehlercode: 'BESTAETIGUNG_NOETIG',
          auswirkung: [{ schluessel: 'sperren', text: 'Alle Sitzungen der Person werden beendet.' }] } });
      }
      this.benutzerAktionen.push({ ...eintrag, status: 204 });
      return route.fulfill({ status: 204 });
    } else if (url.pathname === '/api/v1/benutzer/probe/loeschvorschau') {
      antwort = { dokumente: 3, protokolleintraege: 7 };
    } else if (url.pathname === '/api/v1/benutzer' && route.request().method() === 'POST') {
      this.benutzerEinladungen.push(route.request().postDataJSON());
      antwort = { id: 'synthetische-einladung' };
    } else if (url.pathname === '/api/v1/benutzer') {
      this.benutzerListenAbfragen.push(url.search);
      antwort = [this.benutzerPerson];
    }
    else if (url.pathname === '/api/v1/benutzer/probe') antwort = this.benutzerPerson;
    else if (url.pathname === '/api/v1/benutzer/probe/rechte') antwort = ROLLE;
    else if (url.pathname === '/api/v1/rollen') antwort = this.benutzerRollen;
    else if (url.pathname === '/api/v1/benutzer/antraege') {
      antwort = [{ id: 'antrag', art: 'INHABER_ROLLE', ziel: 'probe', beantragtVon: 'andere',
        beantragtAm: '2026-11-22T20:00:00Z', gueltigBis: '2026-11-25T20:00:00Z' }];
    } else {
      return route.fulfill({ status: 404 });
    }
    return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(antwort) });
  });
});

Given('der synthetische Benutzer hat {int} Passkeys', function (anzahl) {
  this.benutzerPerson = { ...this.benutzerPerson, passkey: anzahl > 0, passkeyAnzahl: anzahl };
});

Given('die Benutzerliste lädt verzögert und schlägt fehl', async function () {
  let freigeben;
  const warten = new Promise((resolve) => { freigeben = resolve; });
  this.benutzerListenLadezustand = { anfragen: 0, freigeben };
  await this.seite.route(
    (url) => url.pathname === '/api/v1/benutzer',
    async (route) => {
      if (route.request().method() !== 'GET') return route.continue();
      this.benutzerListenLadezustand.anfragen++;
      if (this.benutzerListenLadezustand.anfragen === 1) {
        await warten;
        return route.fulfill({
          status: 503,
          contentType: 'application/problem+json',
          body: JSON.stringify({ fehlercode: 'INTERNER_FEHLER' }),
        });
      }
      return route.fulfill({ json: [PERSON] });
    },
  );
});

When('ich die Benutzerliste bei laufender Anfrage öffne', async function () {
  const oeffnen = this.seite.getByRole('button', { name: 'Menü öffnen', exact: true });
  if (await oeffnen.isVisible()) await oeffnen.click();
  await this.seite
    .getByRole('navigation', { name: 'Hauptnavigation' })
    .getByRole('link', { name: /^Benutzer(?:\s|,|$)/ })
    .click();
});

Given('der synthetische Benutzer hat eine offene Einladung', function () {
  this.benutzerPerson = { ...this.benutzerPerson, status: 'EINGELADEN', einladungOffenSeit: '2026-11-22T20:00:00Z' };
});

Given('der synthetische Benutzer hat eine gespeicherte Ablaufgrenze «{word}»', function (status) {
  const einladungGueltigBis = status === 'abgelaufen' ? '2000-01-01T00:00:00Z' : '2099-01-01T00:00:00Z';
  this.benutzerPerson = {
    ...this.benutzerPerson,
    status: 'EINGELADEN',
    einladungOffenSeit: '2026-11-22T20:00:00Z',
    einladungGueltigBis,
  };
});

Given('die Benutzerverwaltung antwortet beim Zurücksetzen des Zugangs mit dem Fehler «IDENTITAETSDIENST_NICHT_ERREICHBAR»', function () {
  this.benutzerVerlangt.zugang = { fehler: 'IDENTITAETSDIENST_NICHT_ERREICHBAR' };
});

Given('die synthetischen Rollen enthalten zusätzlich «inhaber»', function () {
  this.benutzerRollen = [ROLLE, ROLLE_INHABER];
});

Given('der synthetische Benutzer ist deaktiviert', function () {
  this.benutzerPerson = { ...PERSON, status: 'DEAKTIVIERT' };
});

Given(/^die Benutzerverwaltung verlangt vor «(sperren|rolle|loeschen|profil|zugang)» ein Step-up$/, async function (aktion) {
  this.benutzerVerlangt[aktion] = 'step-up';
  await speicherAufzeichnen(this);
});

Given('die Benutzerverwaltung verlangt vor «sperren» eine Bestätigung', function () {
  this.benutzerVerlangt.sperren = 'bestaetigung';
});

// Zeichnet jede Schreibung in den Browser-Speicher auf, auch über die Weiterleitung zu Keycloak hinweg
async function speicherAufzeichnen(welt) {
  welt.speicherSchreibungen = [];
  await welt.seite.exposeFunction('archivSpeicherSchreibt', (schluessel, wert) => {
    welt.speicherSchreibungen.push({ schluessel, wert });
  });
  await welt.seite.addInitScript(() => {
    const original = Storage.prototype.setItem;
    Storage.prototype.setItem = function (schluessel, wert) {
      window.archivSpeicherSchreibt?.(String(schluessel), String(wert));
      return original.call(this, schluessel, wert);
    };
  });
}

When('ich die Rolle auf «inhaber» ändere', async function () {
  await this.seite.getByRole('button', { name: 'Rolle ändern', exact: true }).click();
  await this.seite.locator('#neue-rolle').selectOption('inhaber');
  await this.seite.getByRole('button', { name: 'Rollenänderung bestätigen' }).click();
});

When('ich den Löschdialog öffne', async function () {
  await this.seite.getByRole('button', { name: 'Benutzer löschen', exact: true }).click();
  await this.seite.getByRole('dialog').waitFor();
});

When('ich im Löschdialog den Benutzer «a.beispiel» mit dem Grund «Sicherheit» bestätige', async function () {
  const dialog = this.seite.getByRole('dialog');
  await dialog.locator('#loeschen-grund').selectOption({ label: 'Sicherheit' });
  await dialog.locator('#loeschen-bestaetigung').fill('a.beispiel');
  await dialog.getByRole('button', { name: 'Löschen', exact: true }).click();
});

When('ich den Vornamen auf «Neuername» ändere und speichere', async function () {
  await this.seite.locator('#profil-vorname').fill('Neuername');
  await this.seite.getByRole('button', { name: 'Änderungen speichern' }).click();
});

When('ich das Profil, den Rollendialog und den Löschdialog prüfe', async function () {
  await this.seite.getByRole('heading', { name: 'Benutzerangaben ändern' }).waitFor();
  await pruefen(this, 'profil');
  const rollenKnopf = this.seite.getByRole('button', { name: 'Rolle ändern', exact: true });
  await rollenKnopf.click();
  const rollenDialog = this.seite.getByRole('dialog');
  await rollenDialog.getByText('Rollenänderung bestätigen').waitFor();
  await this.seite.locator('#neue-rolle').selectOption('inhaber');
  await rollenDialog.getByRole('heading', { name: 'Neue Rechte' }).waitFor();
  await pruefen(this, 'rollendialog');
  await rollenDialog.getByRole('button', { name: 'Abbrechen' }).click();
  await rollenDialog.waitFor({ state: 'detached' });
  assert.equal(await rollenKnopf.evaluate((element) => document.activeElement === element), true);

  const loeschenKnopf = this.seite.getByRole('button', { name: 'Benutzer löschen', exact: true });
  await loeschenKnopf.click();
  const loeschDialog = this.seite.getByRole('dialog');
  await loeschDialog.getByText('Dokumente mit Bezug zum Benutzer').waitFor();
  await pruefen(this, 'loeschdialog');
  await loeschDialog.getByRole('button', { name: 'Abbrechen' }).click();
  await loeschDialog.waitFor({ state: 'detached' });
  assert.equal(await loeschenKnopf.evaluate((element) => document.activeElement === element), true);
});

Then('sind Profil, Rollendialog und Löschdialog ohne Überlauf und Sichtbefund bedienbar', async function () {
  assert.deepEqual(this.benutzerAktionen, []);
});

Then(/^wird die Aktion «(sperren|rolle)» nach Step-up genau einmal ausgeführt$/, async function (aktion) {
  await this.seite.getByText('Die Benutzerangaben wurden aktualisiert.', { exact: false }).waitFor();
  const eigene = this.benutzerAktionen.filter((eintrag) => eintrag.aktion === aktion);
  assert.deepEqual(eigene.map((eintrag) => eintrag.status), [401, 204]);
  assert.deepEqual(eigene[1].body, eigene[0].body);
  assert.equal(eigene[1].ifMatch, eigene[0].ifMatch);
  if (aktion === 'rolle') assert.equal(eigene[1].ifMatch, `"${'a'.repeat(64)}"`);
  assert.equal(this.keycloak.pkce.length, 2);
  assert.ok(this.keycloak.pkce.every(Boolean));
  await pruefen(this, `stepup-${aktion}`);
});

Then('öffnet sich der Löschdialog nach dem Step-up erneut ohne gespeicherte Eingaben', async function () {
  const dialog = this.seite.getByRole('dialog');
  await dialog.waitFor();
  await this.seite.getByText('Aus Datenschutzgründen wurden Ihre Eingaben nicht gespeichert', { exact: false }).waitFor();
  assert.equal(await dialog.locator('#loeschen-bestaetigung').inputValue(), '');
  assert.equal(await dialog.locator('#loeschen-grund').inputValue(), '');
  assert.deepEqual(this.benutzerAktionen.map((eintrag) => eintrag.status), [401]);
  await pruefen(this, 'stepup-loeschen');
});

Then('wurde der Benutzer nach dem Step-up genau einmal gelöscht', async function () {
  await this.seite.waitForURL((url) => url.pathname === '/verwaltung/benutzer');
  assert.deepEqual(this.benutzerAktionen.map((eintrag) => [eintrag.aktion, eintrag.status]),
    [['loeschen', 401], ['loeschen', 204]]);
  assert.deepEqual(this.benutzerAktionen[1].body, { grund: 'SICHERHEIT' });
});

Then('zeigt das Profil nach dem Step-up den Hinweis zur erneuten Eingabe', async function () {
  await this.seite.getByText('Aus Datenschutzgründen wurden Ihre Eingaben nicht gespeichert', { exact: false }).waitFor();
  assert.equal(await this.seite.locator('#profil-vorname').inputValue(), 'Alex');
  assert.deepEqual(this.benutzerAktionen.map((eintrag) => eintrag.status), [401]);
  await pruefen(this, 'stepup-profil');
});

Then('wurde die Profiländerung nach dem Step-up genau einmal ausgeführt', async function () {
  await this.seite.getByText('Die Benutzerangaben wurden aktualisiert.', { exact: false }).waitFor();
  assert.deepEqual(this.benutzerAktionen.map((eintrag) => [eintrag.aktion, eintrag.status]),
    [['profil', 401], ['profil', 204]]);
  assert.deepEqual(this.benutzerAktionen[1].body, { vorname: 'Neuername' });
});

Then('liegt nichts Persönliches im Browser-Speicher', async function () {
  const persoenlich = ['Beispiel', 'beispiel', 'Alex', 'example.invalid', 'Neuername', 'MITARBEITER', 'Sicherheit'];
  assert.ok(this.speicherSchreibungen.length > 0);
  for (const { schluessel, wert } of this.speicherSchreibungen) {
    for (const text of persoenlich) {
      assert.ok(!wert.includes(text), `${schluessel} enthält «${text}»`);
    }
  }
  const fortsetzung = this.speicherSchreibungen.filter(({ schluessel }) => schluessel === 'archiv.benutzer.fortsetzung');
  assert.equal(fortsetzung.length, 1);
  const erlaubt = ['id', 'benutzer', 'mandant', 'aktion', 'ziel', 'etag', 'grund', 'rolle', 'erstellt'];
  assert.ok(Object.keys(JSON.parse(fortsetzung[0].wert)).every((schluessel) => erlaubt.includes(schluessel)));
  const uebrig = await this.seite.evaluate(() => [localStorage, sessionStorage]
    .map((speicher) => speicher.getItem('archiv.benutzer.fortsetzung')));
  assert.deepEqual(uebrig, [null, null]);
});

Then('zeigt die Benutzerverwaltung die Bestätigungsnotwendigkeit und sendet nichts erneut', async function () {
  await this.seite.getByText('Diese Aktion verlangt eine ausdrückliche Bestätigung', { exact: false }).waitFor();
  await this.seite.getByText('Alle Sitzungen der Person werden beendet.', { exact: false }).first().waitFor();
  assert.deepEqual(this.benutzerAktionen.map((eintrag) => eintrag.status), [409]);
  await pruefen(this, 'bestaetigung-noetig');
});

When('ich sende eine synthetische Benutzereinladung', async function () {
    for (const [feld, wert] of Object.entries({
      benutzername: 'probe.einladung',
      email: 'probe@example.invalid',
      vorname: 'Synthetisch',
      nachname: 'Probe',
    })) {
      await this.seite.getByLabel(feld === 'email' ? 'E-Mail-Adresse' : feld[0].toUpperCase() + feld.slice(1))
        .fill(wert);
    }
    await this.seite.locator('#einladung-rolle').selectOption('mitarbeiter');
    await pruefen(this, 'einladung-ausgefuellt');
    await this.seite.getByRole('button', { name: 'Einladung senden' }).click();
});

When('ich öffne den Dialog zum Sperren', async function () {
    await this.seite.getByRole('button', { name: 'Benutzer sperren', exact: true }).click();
});

When('ich den Dialog zum Sperren mit der Tastatur öffne', async function () {
    this.benutzerStatusAusloeser = this.seite.getByRole('button', { name: 'Benutzer sperren', exact: true });
    await this.benutzerStatusAusloeser.focus();
    await this.seite.keyboard.press('Enter');
    await this.seite.getByRole('dialog').waitFor();
});

When('ich den Statusdialog mit Escape schliesse', async function () {
    await this.seite.keyboard.press('Escape');
    await this.seite.getByRole('dialog').waitFor({ state: 'detached' });
});

Then('kehrt der Fokus zum Statusdialog-Auslöser zurück und es wurde nichts gesendet', async function () {
    assert.equal(await this.benutzerStatusAusloeser.evaluate((element) => element === document.activeElement), true);
    assert.deepEqual(this.benutzerAktionen, []);
});

When('ich die Sperrung bestätige', async function () {
    this.benutzerSperrAntwort = this.seite.waitForResponse((antwort) =>
      antwort.request().method() === AKTIONSPFADE.sperren[0]
      && new URL(antwort.url()).pathname === AKTIONSPFADE.sperren[1]);
    await this.seite.locator('#status-grund').selectOption({ index: 1 });
    await this.seite.getByRole('dialog').getByRole('button', { name: 'Bestätigen', exact: true }).click();
});

Then('wird die Einladung bestätigt, ohne Passwort oder Link anzuzeigen', async function () {
    await this.seite.getByText('Die Person erhält eine Einladung per E-Mail und richtet ihr Passwort und die Zwei-Faktor-Anmeldung selbst ein.', { exact: true }).waitFor();
    const status = this.seite.locator('app-benutzer-einladen').getByRole('status');
    await status.waitFor();
    assert.ok((await status.innerText()).trim(), 'Einladungsstatus wird nicht angekündigt');
    assert.equal(this.benutzerEinladungen.length, 1);
    assert.equal(this.benutzerEinladungen[0].email, 'probe@example.invalid');
    const formular = this.seite.locator('app-benutzer-einladen');
    assert.equal(await formular.locator('input[type="password"], a[href]').count(), 0);
    await pruefen(this, 'einladung');
});

Then('zeigt der Sperrdialog die Auswirkung und wartet auf die Bestätigung', async function () {
    const dialog = this.seite.getByRole('dialog');
    await dialog.getByText('Die Anmeldung wird gesperrt und die Sitzungen werden beendet.', { exact: false }).waitFor();
    await dialog.getByLabel('Grund').waitFor();
    assert.equal(this.benutzerAktionen.length, 0);
    await pruefen(this, 'sperren-dialog');
});

Then('wird die Sperrung erst nach der Bestätigung einmal gesendet', async function () {
    const antwort = await this.benutzerSperrAntwort;
    assert.equal(antwort.status(), 204, 'Die Sperrung wurde nicht erfolgreich beantwortet');
    assert.deepEqual(this.benutzerAktionen.map(({ aktion, body }) => ({ aktion, body })),
      [{ aktion: 'sperren', body: { grund: 'SICHERHEIT' } }]);
});

async function pruefen(welt, name) {
  await darstellungAbwarten(welt.seite);
  const ueberlauf = await welt.seite.evaluate(() =>
    [document.documentElement, document.querySelector('mat-sidenav-content')]
      .filter(Boolean).some((element) => element.scrollWidth > element.clientWidth),
  );
  assert.equal(ueberlauf, false, `${name}: horizontaler Überlauf`);
  assert.deepEqual(await axeBefunde(welt.seite), [], `${name}: Sichtbefund`);
  if (process.env.BENUTZER_BILDER) {
    const ablauf = welt.seite.locator('[data-test=einladung-ablauf]');
    const ablaufSichtbar = await ablauf.count() > 0;
    if (ablaufSichtbar) {
      await ablauf.first().scrollIntoViewIfNeeded();
    } else {
      await welt.seite.locator('h1').first().scrollIntoViewIfNeeded();
    }
    const groesse = welt.seite.viewportSize().width;
    const schema = await welt.seite.evaluate(() => matchMedia('(prefers-color-scheme: dark)').matches ? 'dunkel' : 'hell');
    await welt.seite.screenshot({
      path: join(process.env.BENUTZER_BILDER, `${name}-${groesse}-${schema}.png`),
      fullPage: !ablaufSichtbar,
    });
  }
}

Then('zeigt die Benutzerverwaltung Liste, Anträge und Rollen ohne Überlauf und Sichtbefund', async function () {
  await this.seite.getByRole('link', { name: 'Alex Beispiel' }).waitFor();
  await this.seite.getByText('Für diesen Mandanten sind keine Treuhänder oder aktiven Jahresfreigaben aufgeführt.').waitFor();
  await this.seite.getByText('Rolle Inhaber vergeben').waitFor();
  await this.seite.getByText('25.11.2026 21:00').waitFor();
  await this.seite.locator('app-benutzer-liste summary').click();
  await this.seite.getByText('Nur eigene Dokumente').waitFor();
  for (const gruppe of ['Dokumente und Wissen lesen', 'Erfassen und verarbeiten', 'Prüfen und bestätigen', 'Verwalten']) {
    await this.seite.getByRole('table', { name: gruppe }).waitFor();
  }
  await this.seite.getByLabel('Benutzer suchen').focus();
  await this.seite.keyboard.press('Tab');
  assert.equal(await this.seite.evaluate(() => document.activeElement?.textContent?.trim()), 'Suchen');
  await pruefen(this, 'liste');
});

When('ich den synthetischen Benutzer öffne', async function () {
  await this.seite.getByRole('link', { name: 'Alex Beispiel' }).click();
});

Then('zeigt die {word} die offene Einladung mit unbekanntem Ablauf ohne Überlauf und Sichtbefund', async function (seite) {
  const liste = seite === 'Liste';
  assert.ok(liste || seite === 'Detailseite');
  const bereich = this.seite.locator(liste ? 'app-benutzer-liste' : 'app-benutzer-detail');
  await bereich.waitFor();
  await bereich.getByText('Letzter Einladungsversand', { exact: false }).first().waitFor();
  await this.seite.getByText('22.11.2026 21:00', { exact: false }).first().waitFor();
  const ablauf = bereich.locator('[data-test=einladung-ablauf]');
  assert.equal(await ablauf.count(), 1);
  assert.equal((await ablauf.textContent()).trim(), 'Ablauf nicht bekannt');
  await pruefen(this, liste ? 'einladung-liste' : 'einladung-detail');
});

Then('zeigt die {word} die offene Einladung mit Ablauf «{word}» ohne Überlauf und Sichtbefund', async function (seite, status) {
  const liste = seite === 'Liste';
  assert.ok(liste || seite === 'Detailseite');
  const bereich = this.seite.locator(liste ? 'app-benutzer-liste' : 'app-benutzer-detail');
  await bereich.waitFor();
  const ablauf = bereich.locator('[data-test=einladung-ablauf]');
  const erwartet = status === 'abgelaufen' ? 'Abgelaufen' : 'Nicht abgelaufen';
  assert.equal((await ablauf.textContent()).trim(), erwartet);
  const grenze = status === 'abgelaufen' ? '2000-01-01T00:00:00Z' : '2099-01-01T00:00:00Z';
  assert.equal(await bereich.locator('time').getAttribute('datetime'), grenze);
  await pruefen(this, `${liste ? 'einladung-liste' : 'einladung-detail'}-${status}`);
});

Then('zeigt das Benutzerdetail Status, Rechte und Token-Hinweis ohne Überlauf und Sichtbefund', async function () {
  await this.seite.getByRole('heading', { name: 'Alex Beispiel' }).waitFor();
  await this.seite.getByText('Nur eigene Dokumente').waitFor();
  await this.seite.getByText('22.11.2026 21:00', { exact: false }).waitFor();
  await this.seite.getByText('API-Tokens und Webseiten-Schlüssel bleiben beim Sperren oder Deaktivieren gültig.').waitFor();
  await this.seite.getByRole('link', { name: 'API-Tokens verwalten' }).waitFor();
  await pruefen(this, 'detail');
});

Then('zeigt die Rechte-Übersicht Gruppentabellen mit Spalten, Ergebnissen und Fussnoten ohne Überlauf und Sichtbefund', async function () {
  const tabellen = this.seite.locator('app-benutzer-rechte table');
  await tabellen.first().waitFor();
  const struktur = await tabellen.evaluateAll((elemente) => elemente.map((tabelle) => ({
    caption: tabelle.querySelector('caption')?.textContent?.trim(),
    spalten: [...tabelle.querySelectorAll('thead th')].map((kopf) => ({
      text: kopf.textContent?.trim(),
      scope: kopf.getAttribute('scope'),
    })),
    zeilen: [...tabelle.querySelectorAll('tbody tr')].map((zeile) => ({
      recht: zeile.querySelector('th[scope="row"]')?.textContent?.trim(),
      ergebnis: zeile.querySelector('td')?.textContent?.trim(),
      hinweis: zeile.querySelectorAll('td')[1]?.textContent?.trim(),
    })),
  })));
  assert.ok(struktur.length > 0);
  for (const tabelle of struktur) {
    assert.ok(tabelle.caption);
    assert.deepEqual(tabelle.spalten.map(({ text }) => text), ['Recht', 'Ergebnis', 'Hinweis']);
    assert.deepEqual(tabelle.spalten.map(({ scope }) => scope), ['col', 'col', 'col']);
    assert.ok(tabelle.zeilen.every(({ recht }) => recht));
  }
  const zeile = struktur.flatMap(({ zeilen }) => zeilen).find(({ recht }) => recht === 'Dokumente lesen');
  assert.equal(zeile?.ergebnis, 'Nur eigene');
  assert.equal(zeile?.hinweis, '1 Nur eigene Dokumente');
  await pruefen(this, 'rechte-uebersicht');
});

Then('fehlt der Menüpunkt Benutzer und es wurde kein Benutzer abgefragt', async function () {
  const oeffnen = this.seite.getByRole('button', { name: 'Menü öffnen', exact: true });
  if (await oeffnen.isVisible()) await oeffnen.click();
  const navigation = this.seite.getByRole('navigation', { name: 'Hauptnavigation' });
  assert.equal(await navigation.getByRole('link', { name: 'Benutzer', exact: true }).count(), 0);
  assert.deepEqual(this.benutzerAnfragen, []);
});

Then(
  'sind Laden, Fehler und Wiederholen der Benutzerliste zugänglich',
  { timeout: 60_000 },
  async function () {
    const laden = this.seite.getByRole('progressbar', { name: 'Benutzer werden geladen …' });
    await laden.waitFor();
    await pruefen(this, 'benutzer-laden');
    this.benutzerListenLadezustand.freigeben();
    const fehler = this.seite.locator('app-benutzer-liste').getByRole('alert');
    await fehler.waitFor();
    assert.equal(await this.seite.getByRole('link', { name: 'Alex Beispiel' }).count(), 0);
    assert.ok((await fehler.innerText()).trim());
    await pruefen(this, 'benutzer-fehler');
    const erneut = fehler.getByRole('button', { name: 'Erneut versuchen', exact: true });
    await perTabErreichen(this.seite, erneut);
    await this.seite.keyboard.press('Enter');
    await this.seite.getByRole('link', { name: 'Alex Beispiel' }).waitFor();
    assert.equal(this.benutzerListenLadezustand.anfragen, 3);
    await pruefen(this, 'benutzer-wiederholung');
  },
);

const GERAETEDATEN = /webauthn|credential|schlüsselkennung|userlabel|authenticator-id/i;

Then('zeigt die Benutzerliste «Passkey eingerichtet: Ja, 2 Passkeys» ohne Überlauf und Sichtbefund', async function () {
  const eintrag = this.seite.locator('[data-test=benutzer-liste] li').first();
  await eintrag.getByText('Ja, 2 Passkeys', { exact: true }).waitFor();
  assert.match((await eintrag.textContent()).replace(/\s+/g, ' '), /Passkey eingerichtet:\s*Ja, 2 Passkeys/);
  assert.doesNotMatch(await this.seite.locator('app-benutzer-liste').textContent(), GERAETEDATEN);
  await pruefen(this, 'liste-passkey');
});

When('ich die Benutzerliste nach «Mit Passkey» filtere', async function () {
  const [antwort] = await Promise.all([
    this.seite.waitForResponse((antwort) => {
      const url = new URL(antwort.url());
      return antwort.request().method() === 'GET'
        && url.pathname === '/api/v1/benutzer'
        && url.searchParams.get('passkey') === 'ja';
    }, { timeout: 5000 }),
    this.seite.locator('#benutzer-passkey-filter').selectOption({ label: 'Mit Passkey' }),
  ]);
  assert.equal(antwort.status(), 200, 'Die gefilterte Benutzerliste wurde nicht erfolgreich geladen');
});

Then('wurde die Benutzerliste mit dem Filter «ja» abgefragt', async function () {
  const gefiltert = () => this.benutzerListenAbfragen.some((suche) => new URLSearchParams(suche).get('passkey') === 'ja');
  assert.ok(gefiltert(), this.benutzerListenAbfragen.join(' | '));
  await this.seite.locator('[data-test=benutzer-liste] li').first().waitFor();
});

Then('zeigt das Benutzerdetail «Passkey eingerichtet» «Ja, 2 Passkeys» ohne Gerätedaten, Überlauf und Sichtbefund', async function () {
  await this.seite.getByRole('heading', { name: 'Alex Beispiel' }).waitFor();
  const wert = this.seite.locator('[data-test=passkey]');
  assert.equal((await wert.textContent()).trim(), 'Ja, 2 Passkeys');
  await this.seite.getByText('Passkey eingerichtet', { exact: true }).waitFor();
  assert.doesNotMatch(await this.seite.locator('app-benutzer-detail').textContent(), GERAETEDATEN);
  await pruefen(this, 'detail-passkey');
});

When('ich öffne den Dialog zum Zugang zurücksetzen', async function () {
  await this.seite.getByRole('button', { name: 'Zugang zurücksetzen', exact: true }).click();
  await this.seite.getByRole('dialog').waitFor();
});

Then('erklärt der Dialog das Entfernen aller bisherigen Anmeldemittel ohne Überlauf und Sichtbefund', async function () {
  const dialog = this.seite.getByRole('dialog');
  await dialog.getByText('Passwörter, Zwei-Faktor-Geräte, Passkeys', { exact: false }).waitFor();
  await dialog.getByText('angemeldete Sitzungen', { exact: false }).waitFor();
  assert.equal(await dialog.locator('input[name=passkeys]').count(), 0);
  assert.doesNotMatch(await dialog.textContent(), GERAETEDATEN);
  assert.deepEqual(this.benutzerAktionen, []);
  await pruefen(this, 'zugang-dialog');
});

When('ich bestätige das vollständige Zurücksetzen', async function () {
  await this.seite.getByRole('dialog').getByRole('button', { name: 'Bestätigen', exact: true }).click();
});

Then('wird der Zugang genau einmal vollständig zurückgesetzt', async function () {
  await this.seite.getByRole('dialog').waitFor({ state: 'detached' });
  // Der Dialog schliesst vor der Anfrage: erst die Erfolgsmeldung belegt, dass sie beantwortet ist.
  await this.seite.getByText('Die Benutzerangaben wurden aktualisiert.', { exact: false }).waitFor();
  assert.deepEqual(this.benutzerAktionen.map(({ aktion, body, status }) => ({ aktion, body, status })),
    [{ aktion: 'zugang', body: {}, status: 204 }]);
});

Then('wird der Zugang nach Step-up genau einmal vollständig zurückgesetzt', async function () {
  await this.seite.getByText('Die Benutzerangaben wurden aktualisiert.', { exact: false }).waitFor();
  const eigene = this.benutzerAktionen.filter((eintrag) => eintrag.aktion === 'zugang');
  assert.deepEqual(eigene.map((eintrag) => eintrag.status), [401, 204]);
  assert.deepEqual(eigene[0].body, {});
  assert.deepEqual(eigene[1].body, {});
  assert.deepEqual(eigene.map((eintrag) => eintrag.ifMatch), Array(2).fill(`"${'a'.repeat(64)}"`));
  assert.equal(this.keycloak.pkce.length, 2);
  await pruefen(this, 'stepup-zugang');
});

Then('zeigt das Benutzerdetail die Fehlermeldung des Identitätsdienstes ohne Überlauf und Sichtbefund', async function () {
  await this.seite.getByRole('alert').getByText('Der Identitätsdienst ist nicht erreichbar.', { exact: false }).waitFor();
  assert.deepEqual(this.benutzerAktionen.map((eintrag) => eintrag.status), [503]);
  assert.equal(await this.seite.getByRole('button', { name: 'Zugang zurücksetzen', exact: true }).isEnabled(), true);
  await pruefen(this, 'zugang-fehler');
});
