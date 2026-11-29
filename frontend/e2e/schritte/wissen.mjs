import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { join } from 'node:path';
import axe from 'axe-core';
import { DOKUMENTE, sucheAttrappe } from '../hilfen/suche-attrappe.mjs';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';

const dokument = DOKUMENTE[0];
const markierungsQuelle = {
  dokumentId: dokument.id,
  titel: dokument.titel,
  art: dokument.art,
  markiertAm: '2026-11-23T09:00:00Z',
  ingestStatus: 'IN_ARBEIT',
};
const zeile = {
  id: 'seite-1', pfad: 'konzepte/probe', typ: 'Konzept', titel: 'Synthetische Wissensseite',
  beschreibung: 'Synthetische Beschreibung', status: 'AKTIV', quellePruefen: true,
};

Given('eine synthetische Wissensquelle für die Markierung ist verfügbar', async function () {
  await sucheAttrappe(this);
  this.markierungsAnfragen = [];
  this.markierungsQuelle = null;
  const origin = new URL(basisUrl).origin;
  await this.seite.route((url) =>
    url.origin === origin &&
    (url.pathname === '/api/v1/wissen/quellen' ||
      url.pathname === `/api/v1/dokumente/${dokument.id}/wissensquelle`), async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    if (!(await request.headerValue('authorization'))?.startsWith('Bearer ')) {
      await route.fulfill({ status: 401, json: { fehlercode: 'NICHT_ANGEMELDET' } });
      return;
    }
    this.markierungsAnfragen.push({ methode: request.method(), pfad: url.pathname });
    if (url.pathname === '/api/v1/wissen/quellen') {
      await route.fulfill({ status: 200, json: this.markierungsQuelle ? [this.markierungsQuelle] : [] });
    } else if (request.method() === 'POST') {
      this.markierungsQuelle = markierungsQuelle;
      await route.fulfill({
        status: 202,
        json: { entwurfId: 'synthetischer-entwurf', status: 'IN_ARBEIT' },
      });
    } else if (request.method() === 'DELETE') {
      this.markierungsQuelle = null;
      await route.fulfill({ status: 204 });
    } else {
      await route.fulfill({ status: 405 });
    }
  });
});

// Die Aktion steht im Menü «Weitere» neben «Metadaten bearbeiten» (Entscheid Fabian 29.11.2026, Spec 04, 20.1)
export async function weitereOeffnen(seite) {
  const weitere = seite.locator('[data-test=weitere]');
  if ((await weitere.getAttribute('aria-expanded')) !== 'true') {
    await weitere.click();
  }
  await seite.locator('#dokument-weitere').waitFor();
}

When('ich die Wissensquelle markiere', async function () {
  await weitereOeffnen(this.seite);
  await this.seite.getByRole('button', { name: 'Als Wissensquelle verwenden', exact: true }).click();
});

Then('steht die Aktion «Als Wissensquelle verwenden» im Menü «Weitere» neben «Metadaten bearbeiten»', async function () {
  const kopf = this.seite.locator('.kopf-aktionen');
  await kopf.getByRole('button', { name: 'Metadaten bearbeiten', exact: true }).waitFor();
  const weitere = kopf.getByRole('button', { name: /^Weitere/ });
  assert.equal(await weitere.getAttribute('aria-expanded'), 'false');
  // zugeklappt: im DOM, aber nicht sichtbar
  const aktion = this.seite.locator('#dokument-weitere [data-test=wissensquelle-markieren]');
  assert.equal(await aktion.count(), 1);
  assert.equal(await aktion.isVisible(), false);
  assert.equal(
    await kopf.evaluate((k) => k.querySelector('[data-test=bearbeiten]')?.nextElementSibling?.classList.contains('weitere-menue')),
    true,
    '«Weitere» steht nicht neben «Metadaten bearbeiten»',
  );
  await weitere.click();
  await this.seite.getByRole('button', { name: 'Als Wissensquelle verwenden', exact: true }).waitFor();
  const liste = await this.seite.locator('#dokument-weitere').boundingBox();
  const fenster = this.seite.viewportSize();
  assert.ok(liste.x >= 0 && liste.x + liste.width <= fenster.width, `Menü ragt aus dem Fenster: ${JSON.stringify(liste)}`);
  await this.seite.keyboard.press('Escape');
  await aktion.waitFor({ state: 'hidden' });
  assert.equal(await weitere.getAttribute('aria-expanded'), 'false');
  // Escape gibt den Fokus an «Weitere» zurück
  assert.equal(await weitere.evaluate((knopf) => knopf === document.activeElement), true);
});

Then('ist das Dokument als Wissensquelle gekennzeichnet', async function () {
  await this.seite.locator('[data-test=wissensquelle-kennzeichen]').waitFor();
  assert.deepEqual(this.markierungsAnfragen.filter((anfrage) => anfrage.methode === 'POST'), [
    { methode: 'POST', pfad: `/api/v1/dokumente/${dokument.id}/wissensquelle` },
  ]);
  await pruefenAnsichten(this.seite, false);
});

Then('zeigt die Wissensquellenliste Titel, Art, Markierungsdatum und Ingest-Status', async function () {
  const liste = this.seite.locator('[data-test=wissen-quellen]');
  await liste.getByRole('heading', { name: 'Wissensquellen' }).waitFor();
  const zeile = liste.getByRole('row').filter({ hasText: dokument.titel });
  await zeile.getByText(dokument.art, { exact: true }).waitFor();
  await zeile.getByText('23.11.2026 10:00', { exact: true }).waitFor();
  await zeile.getByText('In Arbeit', { exact: true }).waitFor();
  await liste.getByRole('button', {
    name: `Wissensquelle entfernen: «${dokument.titel}»`,
  }).waitFor();
  await this.seite.addScriptTag({ content: axe.source });
  await pruefenAnsichten(this.seite);
});

When('ich die Markierung in der Wissensquellenliste entferne', async function () {
  await this.seite.getByRole('button', {
    name: `Wissensquelle entfernen: «${dokument.titel}»`,
  }).click();
});

Then('zeigt die Wissensquellenliste den Leerzustand nach der Entfernung', async function () {
  const liste = this.seite.locator('[data-test=wissen-quellen]');
  await liste.getByText('Noch keine Wissensquellen markiert.').waitFor();
  assert.deepEqual(this.markierungsAnfragen.filter((anfrage) => anfrage.methode === 'DELETE'), [
    { methode: 'DELETE', pfad: `/api/v1/dokumente/${dokument.id}/wissensquelle` },
  ]);
});

Given('synthetische Wissensseiten sind für die Oberfläche verfügbar', async function () {
  await sucheAttrappe(this);
  this.webseitenfreigabe = { freigegeben: false, freigabefaehig: true, hoechsteZugriffsstufe: 'oeffentlich' };
  this.webseitenAnfragen = [];
  this.webseitenRevision = 0;
  await this.seite.route((url) => url.pathname.startsWith('/api/v1/wissensseiten')
    || url.pathname === '/api/v1/wissensbasis/log', async (route) => {
    const url = new URL(route.request().url());
    let antwort;
    if (url.pathname === '/api/v1/wissensbasis/log') {
      antwort = { eintraege: [{ id: 1, text: 'Synthetischer Logeintrag', seiten: [] }] };
    } else if (url.pathname.endsWith('/webseitenfreigabe')) {
      if (route.request().method() === 'POST') {
        this.webseitenAnfragen.push({
          etag: await route.request().headerValue('if-match'),
          daten: route.request().postDataJSON(),
        });
        this.webseitenfreigabe.freigegeben = route.request().postDataJSON().freigeben;
        this.webseitenRevision++;
        await route.fulfill({ status: 204 });
        return;
      }
      await route.fulfill({ status: 200, headers: { etag: `"1-${this.webseitenRevision}"` }, json: this.webseitenfreigabe });
      return;
    } else if (url.pathname.endsWith('/eingehend')) {
      antwort = [{ id: 'seite-0', pfad: 'konzepte/verweis', typ: 'Konzept', titel: 'Synthetische Verweisseite' }];
    } else if (url.pathname.endsWith('/versionen')) {
      antwort = { versionen: [{ nummer: 1, zeit: '2026-01-01T10:00:00Z' }] };
    } else if (url.searchParams.has('pfad')) {
      antwort = {
        ...zeile, version: 1, freigegebenAm: '2026-01-01T10:00:00Z',
        inhaltHtml: '<h2>Aussagen</h2><ul><li>Synthetischer Eintrag</li></ul>'
          + '<p>Belegte Aussage. <a href="/wissen/ueberblick">Überblick</a><sup class="footnote-ref">'
          + '<a href="#fn-q1" data-footnote-ref>1</a></sup></p>',
        quellen: [{ schluessel: 'q1', dokumentId: dokument.id, seiteVon: 2, dokumentTitel: dokument.titel }],
      };
    } else if (url.searchParams.has('modus')) {
      antwort = { treffer: [zeile], degradiert: true };
    } else {
      antwort = { gesamt: 1, gruppen: [{ typ: 'Konzept', seiten: [zeile] }] };
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(antwort) });
  });
});

When('ich die Wissensoberfläche auf 375 Pixeln öffne', async function () {
  await this.seite.setViewportSize({ width: 375, height: 812 });
  await this.seite.getByRole('button', { name: 'Menü öffnen' }).click();
  await this.seite.getByRole('navigation', { name: 'Hauptnavigation' })
    .getByRole('link', { name: 'Wissen', exact: true }).click();
  await this.seite.getByRole('heading', { name: 'Wissen', exact: true }).waitFor();
  await this.seite.addScriptTag({ content: axe.source });
});

async function pruefen(seite) {
  await pruefenUeberlauf(seite);
  const ergebnis = await seite.evaluate(() => window.axe.run(document, {
    runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
  }));
  assert.deepEqual(ergebnis.violations.map(({ id, nodes }) => ({ id, targets: nodes.map((n) => n.target) })), []);
}

async function pruefenUeberlauf(seite) {
  const breite = await seite.evaluate(() => ({
    inhalt: document.documentElement.scrollWidth,
    fenster: document.documentElement.clientWidth,
  }));
  assert.ok(breite.inhalt <= breite.fenster, `Horizontaler Überlauf: ${JSON.stringify(breite)}`);
}

async function pruefenAnsichten(seite, axePruefen = true, bildname = null) {
  for (const farbschema of ['light', 'dark']) {
    for (const breite of [375, 1280]) {
      await seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      await seite.emulateMedia({ colorScheme: farbschema });
      if (!(await seite.getByRole('dialog').count())) {
        if (breite === 375) {
          await seite.getByRole('button', { name: 'Menü öffnen', exact: true }).waitFor();
        } else {
          await seite.getByRole('button', { name: 'Menü öffnen', exact: true }).waitFor({ state: 'detached' });
        }
      }
      await seite.waitForTimeout(400);
      if (axePruefen) {
        await pruefen(seite);
      } else {
        await pruefenUeberlauf(seite);
      }
      if (bildname && process.env.WISSEN_BILDER) {
        await seite.screenshot({ path: join(process.env.WISSEN_BILDER, `${bildname}-${breite}-${farbschema}.png`),
          fullPage: true });
      }
    }
  }
}

Then('ist die Webseitenfreigabe auf Handy und Desktop zugänglich und nur nach Bestätigung veränderbar', { timeout: 90000 },
  async function () {
    const seite = this.seite;
    await seite.getByRole('link', { name: zeile.titel }).click();
    await seite.getByRole('heading', { name: 'Webseitenfreigabe' }).waitFor();
    await seite.getByText('Nicht für die Webseite freigegeben', { exact: true }).waitFor();
    await seite.getByText('Öffentlich', { exact: true }).waitFor();
    await pruefenAnsichten(seite, true, 'webseitenfreigabe');
    await seite.getByRole('button', { name: 'Für die Webseite freigeben', exact: true }).click();
    const dialog = seite.getByRole('dialog');
    await dialog.getByText('Soll diese Wissensseite für die Webseite freigegeben werden?').waitFor();
    assert.equal(this.webseitenAnfragen.length, 0);
    await pruefenAnsichten(seite, true, 'webseitenfreigabe-dialog');
    await dialog.getByRole('button', { name: 'Für die Webseite freigeben' }).click();
    await seite.getByText('Für die Webseite freigegeben', { exact: true }).waitFor();
    assert.deepEqual(this.webseitenAnfragen, [{ etag: '"1-0"', daten: { freigeben: true } }]);
    await seite.getByRole('button', { name: 'Webseitenfreigabe entziehen' }).click();
    await seite.getByRole('dialog').getByRole('button', { name: 'Webseitenfreigabe entziehen' }).click();
    await seite.getByText('Nicht für die Webseite freigegeben', { exact: true }).waitFor();
    assert.deepEqual(this.webseitenAnfragen[1], { etag: '"1-1"', daten: { freigeben: false } });
  });

Then('stehen Wissensseiten mit Titel, Typ und Beschreibung über den Dokumenttreffern und öffnen ihre Seite',
  async function () {
    const wissen = this.seite.locator('[data-test=wissen]');
    await wissen.getByRole('link', { name: zeile.titel }).waitFor();
    await this.seite.locator('[data-test=treffer]').first().waitFor();
    await wissen.getByText(zeile.typ, { exact: true }).waitFor();
    await wissen.getByText(zeile.beschreibung, { exact: true }).waitFor();
    const wissensBereich = await wissen.boundingBox();
    const dokumentBereich = await this.seite.locator('[aria-labelledby=treffer-titel]').boundingBox();
    assert.ok(wissensBereich.y + wissensBereich.height <= dokumentBereich.y);
    await this.seite.addScriptTag({ content: axe.source });
    await pruefen(this.seite);
    const link = wissen.getByRole('link', { name: zeile.titel });
    assert.equal(await link.getAttribute('href'), `/wissen/${zeile.pfad}`);
    await link.click();
    await this.seite.getByRole('heading', { name: zeile.titel }).waitFor();
  });

Then('sind Index, Seite, Quellen und Log ohne horizontales Scrollen und ohne axe-Befund bedienbar', async function () {
  const seite = this.seite;
  await seite.getByText('Quelle prüfen', { exact: true }).waitFor();
  for (const feld of ['Suchbegriff', 'Seitentyp', 'Schlagwort']) await seite.getByLabel(feld).waitFor();
  await pruefen(seite);
  await seite.getByRole('link', { name: zeile.titel }).click();
  await seite.getByRole('heading', { name: zeile.titel }).waitFor();
  await seite.getByRole('heading', { name: 'Aussagen' }).waitFor();
  assert.equal(await seite.locator('article').getByRole('link', { name: 'Überblick' }).getAttribute('href'),
    '/wissen/ueberblick');
  await seite.getByRole('link', { name: 'Synthetische Verweisseite' }).waitFor();
  await seite.getByRole('button', { name: 'Version 1' }).waitFor();
  await pruefen(seite);
  const fussnote = seite.locator('article').getByRole('link', { name: `[1] ${dokument.titel} · Seite 2` });
  assert.equal(await fussnote.getAttribute('href'), `/dokument/${dokument.id}?seite=2`);
  await fussnote.click();
  await seite.getByRole('heading', { name: dokument.titel }).waitFor();
  await seite.getByRole('heading', { name: 'In der Wissensbasis verwendet' }).waitFor();
  await pruefen(seite);
  await seite.getByRole('link', { name: zeile.titel }).click();
  await seite.getByRole('link', { name: 'Zurück zum Wissen' }).click();
  await seite.getByRole('link', { name: 'Änderungslog' }).click();
  await seite.getByText('Synthetischer Logeintrag').waitFor();
  await pruefen(seite);
});
