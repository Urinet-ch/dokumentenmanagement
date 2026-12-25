import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { axeBefunde, farbschemaSetzen } from './gemeinsam.mjs';
import {
  archivieren,
  backend,
  direktLesen,
  echteDokumente,
  echtesToken,
  statusSetzen,
  steuerMarkierungAnlegen,
} from '../hilfen/echtes-backend.mjs';

const MANDANT = 'fabian-aschwanden';
const ALIAS = 'Privater Beleg ohne KI';

function dokumentId(welt, dateiname) {
  const id = echteDokumente(welt).get(dateiname);
  assert.ok(id, `Kein echtes Dokument für «${dateiname}»`);
  return id;
}

function karte(welt, dateiname) {
  return welt.seite.locator(
    `[data-test=eintrag][aria-labelledby="titel-${dokumentId(welt, dateiname)}"]`,
  );
}

Given('der private Seed ist ohne KI-Freigabe', async function () {
  const token = await echtesToken('inhaber', MANDANT);
  const antwort = await fetch(`${backend().api}/api/v1/konfiguration/ki-texte`, {
    headers: { authorization: `Bearer ${token}` },
  });
  assert.equal(antwort.status, 200);
  assert.equal((await antwort.json()).kiFreigegeben, false);
});

When(
  /^das Archiv die hochgeladene Datei «([^»]+)» im privaten Eingangskorb bereitstellt$/,
  async function (dateiname) {
    const upload = this.weiterleitung.anfragen.findLast(
      ({ methode, pfad, status }) =>
        methode === 'POST' && pfad === '/api/v1/dokumente' && status === 202,
    );
    assert.ok(upload?.antwort, 'Kein erfolgreicher Upload im echten Archiv');
    const dokument = upload.antwort.find((ergebnis) => ergebnis.datei === dateiname);
    assert.ok(dokument?.id, `Keine Dokument-ID für «${dateiname}»`);
    await statusSetzen(MANDANT, dokument.id, 'EINGANGSKORB');
    echteDokumente(this).set(dateiname, dokument.id);
  },
);

Then(
  /^zeigt der private Eingangskorb für «([^»]+)» keine KI-Fehler und weist eine KI-Neuanforderung ohne Freigabe ab$/,
  async function (dateiname) {
    const eintrag = karte(this, dateiname);
    await eintrag.waitFor({ state: 'visible' });
    assert.equal(await eintrag.locator('[data-test=steuer-vorschlaege]').count(), 0);
    assert.equal(await eintrag.locator('[data-test=bitte-pruefen]').count(), 0);
    assert.equal(await eintrag.getByRole('alert').count(), 0);
    assert.equal(await eintrag.getByRole('progressbar').count(), 0);
    assert.equal(await eintrag.locator('[aria-busy="true"]').count(), 0);
    const text = await eintrag.innerText();
    assert.doesNotMatch(text, /KI-Vorschlag unvollständig|Ausfall|Fehler/i);
    const knoepfe = await eintrag.getByRole('button').allInnerTexts();
    assert.ok(knoepfe.includes('Angaben ändern'), JSON.stringify(knoepfe));
    assert.ok(knoepfe.includes('KI-Vorschlag neu anfordern'), JSON.stringify(knoepfe));
    const id = dokumentId(this, dateiname);
    const antwortAbwarten = this.seite.waitForResponse(
      (antwort) =>
        antwort.url().endsWith(`/api/v1/dokumente/${id}/ki-vorschlag`) &&
        antwort.request().method() === 'POST',
    );
    await eintrag.getByRole('button', { name: 'KI-Vorschlag neu anfordern', exact: true }).click();
    const antwort = await antwortAbwarten;
    assert.equal(antwort.status(), 409);
    assert.equal((await antwort.json()).fehlercode, 'KI_NICHT_FREIGEGEBEN');
    const formular = eintrag.getByRole('button', { name: 'Angaben ändern', exact: true });
    await formular.click();
    assert.equal(await eintrag.getByLabel(/^Art/).inputValue(), '');
    assert.equal(await eintrag.getByLabel(/^Titel/).inputValue(), '');
  },
);

When(
  /^ich den privaten Beleg «([^»]+)» als Lohnausweis manuell erfasse$/,
  async function (dateiname) {
    const eintrag = karte(this, dateiname);
    await eintrag.getByLabel(/^Art/).selectOption({ label: 'Lohnausweis' });
    const titel = `${ALIAS} ${randomUUID()}`;
    const titelFeld = eintrag.getByLabel(/^Titel/);
    const datumFeld = eintrag.getByLabel(/^Belegdatum/);
    await titelFeld.fill(titel);
    await datumFeld.fill('2026-03-10');
    this.echteTitel ??= new Map();
    this.echteTitel.set(ALIAS, titel);

    const id = dokumentId(this, dateiname);
    const bestaetigung = this.seite.waitForResponse((antwort) => {
      const url = new URL(antwort.url());
      return antwort.request().method() === 'POST'
        && url.pathname === `/api/v1/dokumente/${id}/bestaetigen`;
    });
    await eintrag.getByRole('button', { name: 'Bestätigen', exact: true }).click();
    const antwort = await bestaetigung;
    assert.equal(antwort.status(), 202, await antwort.text());
    const dokument = await direktLesen('inhaber', MANDANT, id);
    assert.equal(dokument.status, 'ARCHIVIERUNG');
    assert.equal(dokument.art, 'LOHNAUSWEIS');
    assert.equal(dokument.titel, titel);
    assert.equal(dokument.datum, '2026-03-10');
    assert.equal(dokument.vorschlag ?? null, null);
    this.echteDokumente.set(ALIAS, id);
  },
);

When(
  /^ich die synthetische Archivierung von «([^»]+)» abschliesse$/,
  async function (dateiname) {
    const id = dokumentId(this, dateiname);
    await archivieren(MANDANT, id);
    const dokument = await direktLesen('inhaber', MANDANT, id);
    assert.equal(dokument.status, 'ARCHIVIERT');
    assert.equal(dokument.vorschlag ?? null, null);
    await steuerMarkierungAnlegen(MANDANT, id);
    this.echteDokumente.set(ALIAS, id);
  },
);

Then(
  /^ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund$/,
  { timeout: 120_000 },
  async function () {
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        return navigation && !navigation.classList.contains('mat-drawer-animating')
          && (viewport < 960
            ? !navigation.classList.contains('mat-drawer-opened')
            : navigation.classList.contains('mat-drawer-opened'));
      }, breite);
      for (const farbschema of ['light', 'dark']) {
        await farbschemaSetzen(this.seite, farbschema);
        const ueberlauf = await this.seite.evaluate(() =>
          [document.documentElement, document.querySelector('mat-sidenav-content')].some(
            (element) => element.scrollWidth > element.clientWidth,
          ),
        );
        const elemente = ueberlauf
          ? await this.seite.evaluate(() =>
            [...document.querySelectorAll('body *')]
              .filter((element) => {
                if (!element.clientWidth) return false;
                const rechteKante = element.getBoundingClientRect().right;
                return element.scrollWidth > element.clientWidth || rechteKante > window.innerWidth + 1;
              })
              .slice(0, 20)
              .map((element) => ({
                tag: element.tagName.toLowerCase(),
                id: element.id,
                klasse: typeof element.className === 'string' ? element.className : '',
                test: element.getAttribute('data-test'),
                client: element.clientWidth,
                scroll: element.scrollWidth,
                rechts: Math.round(element.getBoundingClientRect().right),
              })),
          )
          : [];
        assert.equal(
          ueberlauf,
          false,
          `${breite}px, ${farbschema}: waagrechter Bildlauf ${JSON.stringify(elemente)}`,
        );
        assert.deepEqual(await axeBefunde(this.seite, null), [], `${breite}px, ${farbschema}`);
      }
    }
    await this.seite.setViewportSize({ width: 375, height: 812 });
    await this.seite.waitForFunction(() => {
      const navigation = document.querySelector('mat-sidenav');
      return navigation && navigation.classList.contains('mat-drawer-over')
        && !navigation.classList.contains('mat-drawer-animating')
        && !navigation.classList.contains('mat-drawer-opened');
    });
  },
);

Then(
  /^zeigt die echte Steuerübersicht für «([^»]+)» den bestätigten Betrag und den Beleglink$/,
  async function (dateiname) {
    const id = dokumentId(this, dateiname);
    const jahr = this.seite.getByLabel('Steuerjahr', { exact: true });
    await jahr.fill('2026');
    await this.seite.getByRole('button', { name: 'Anzeigen', exact: true }).click();
    const link = this.seite.locator(`a[href="/dokument/${id}"]`);
    await link.waitFor({ state: 'visible' });
    const zeile = link.locator('xpath=ancestor::tr');
    const text = await zeile.innerText();
    assert.ok(text.includes('CHF 123.45'), text);
    assert.ok(text.includes('Bestätigt'), text);
    assert.equal(await this.seite.getByRole('heading', { name: 'Steuerübersicht', level: 1 }).count(), 1);
    assert.equal(await link.getAttribute('href'), `/dokument/${id}`);
  },
);
