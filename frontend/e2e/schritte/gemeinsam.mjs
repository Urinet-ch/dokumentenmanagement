import { After, AfterAll, Before, Then, When } from '@cucumber/cucumber';
import { chromium } from 'playwright';
import assert from 'node:assert/strict';
import axe from 'axe-core';
import { archivAttrappe } from '../hilfen/archiv-attrappe.mjs';
import {
  kiTextDarstellungBeobachten,
  kiTextDarstellungPruefen,
} from '../hilfen/ki-text-darstellung.mjs';
import { handyDarstellungPruefen } from '../hilfen/handy-darstellung.mjs';

const basisUrl = process.env.ARCHIV_URL ?? 'http://localhost:8080';
const browser = new Map();
const gepruefteAnsichten = new Set();

async function ansichtsSchluessel(seite) {
  return seite.evaluate(() => {
    const url = new URL(location.href);
    const abfrage = [...url.searchParams.keys()].sort().join(',');
    const seiteElement = document.querySelector('main');
    const ueberschriften = [...(seiteElement?.querySelectorAll('h1, h2, h3') ?? [])]
      .map((element) => `${element.tagName}:${element.textContent.trim().length}`)
      .join(',');
    const testElemente = [...(seiteElement?.querySelectorAll('[data-test]') ?? [])]
      .map((element) => element.getAttribute('data-test'))
      .sort()
      .join(',');
    const bedienzahl =
      seiteElement?.querySelectorAll('button, a, input, select, textarea, [role="button"]')
        .length ?? 0;
    return `${url.pathname}?${abfrage}${url.hash}|${ueberschriften}|${testElemente}|${bedienzahl}`;
  });
}
const WCAG_21_A_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

export async function axeBefunde(seite, tags = WCAG_21_A_AA) {
  // null: alle axe-Regeln (auch best-practice), wie die früheren Einzelprüfungen ohne runOnly
  const regelTags = tags;
  if (!(await seite.evaluate(() => typeof window.axe !== 'undefined'))) {
    await seite.evaluate(axe.source);
  }
  const befunde = await seite.evaluate(async (runTags) => {
    const ergebnis = await window.axe.run(
      document,
      runTags ? { runOnly: { type: 'tag', values: runTags } } : {},
    );
    return ergebnis.violations.map(({ id, impact, nodes }) => ({
      id,
      impact,
      nodes: nodes.map(({ target, html, failureSummary }) => ({ target, html, failureSummary })),
    }));
  }, regelTags);
  return befunde;
}

export async function darstellungAbwarten(seite) {
  await seite.evaluate(async () => {
    const zweiBilder = () =>
      new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)));
    await document.fonts.ready;
    // Dialoge beginnen ihre Einblendung erst im nächsten Bild: zuerst Bilder abwarten, dann nach Animationen suchen,
    // und wiederholen, bis keine mehr läuft. Sonst misst axe den Kontrast halb eingeblendeter Texte.
    for (let runde = 0; runde < 20; runde++) {
      await zweiBilder();
      const animationen = document
        .getAnimations({ subtree: true })
        .filter(
          (animation) =>
            animation.playState === 'running' &&
            animation.effect?.getComputedTiming().iterations !== Infinity,
        );
      if (animationen.length === 0) return;
      await Promise.allSettled(animationen.map((animation) => animation.finished));
    }
  });
}

export async function farbschemaSetzen(seite, farbschema) {
  await seite.evaluate((wert) => {
    document.documentElement.dataset.farbschema = wert;
  }, farbschema === 'light' ? 'hell' : 'dunkel');
  await darstellungAbwarten(seite);
}

export async function mobilesMenue(seite, breite) {
  if (breite >= 960) return null;
  const menue = seite.locator('button[aria-controls="hauptnavigation"]');
  await menue.waitFor();
  return menue;
}

Before(async function ({ pickle }) {
  // Der Standard (chromium-headless-shell) hat keinen PDF-Viewer und lädt ein <object type=application/pdf> nie; Szenarien
  // mit @pdf-viewer laufen im neuen Headless-Modus des vollen Chromium, der PDFs wie ein Browser einbettet.
  const mitPdfViewer = pickle.tags.some((tag) => tag.name === '@pdf-viewer');
  if (!browser.has(mitPdfViewer)) {
    browser.set(mitPdfViewer, await chromium.launch(mitPdfViewer ? { channel: 'chromium' } : {}));
  }
  this.browser = browser.get(mitPdfViewer);
  this.standardBrowser = this.browser;
  // Service Worker aus: Seine Anfragen liefen an den Attrappen (page.route) vorbei
  this.kontext = await this.browser.newContext({ locale: 'de-CH', serviceWorkers: 'block' });
  this.seite = await this.kontext.newPage();
  // Eingangskorb und Zähler (Aufgabe 3.6): Das Archiv, das die PWA ausliefert, hat keine Datenbank; ohne Attrappe
  // lehnte es das Token der Keycloak-Attrappe ab, und die PWA beendete nach dem Anmelden die Sitzung.
  await archivAttrappe(this);
});

When('ich die Textdarstellung beobachte', async function () {
  await kiTextDarstellungBeobachten(this);
});

Then('bleibt die Darstellung auf Text beschränkt', async function () {
  await kiTextDarstellungPruefen(this, this.kiTextZiel);
});

After(async function ({ pickle, result }) {
  if (
    result?.status === 'PASSED' &&
    this.seite &&
    new URL(this.seite.url()).origin === new URL(basisUrl).origin
  ) {
    const schluessel = await ansichtsSchluessel(this.seite);
    const erzwungen = pickle?.tags?.some((tag) => tag.name === '@responsive');
    if (erzwungen || !gepruefteAnsichten.has(schluessel)) {
      await handyDarstellungPruefen(this.seite);
      gepruefteAnsichten.add(schluessel);
    }
  }
  await this.kontext?.close();
  if (this.browser !== this.standardBrowser) {
    await this.browser?.close();
  }
});

AfterAll(async function () {
  await Promise.all([...browser.values()].map((instanz) => instanz.close()));
});

When('ich die Startseite öffne', async function () {
  await this.seite.goto(basisUrl);
});

Then(/^sehe ich den Titel «(.+)»$/, async function (titel) {
  await this.seite.getByText(titel, { exact: true }).first().waitFor();
  assert.equal(await this.seite.title(), titel);
});

Then(/^liefert das Archiv «(.+)» mit Status (\d+)$/, async function (pfad, status) {
  const antwort = await this.seite.request.get(basisUrl + pfad);
  assert.equal(antwort.status(), Number(status));
});

Then(/^liefert der Deep Link «(.+)» die Startseite$/, async function (pfad) {
  const antwort = await this.seite.request.get(basisUrl + pfad);
  assert.equal(antwort.status(), 200);
  assert.match(antwort.headers()['content-type'] ?? '', /text\/html/);
  assert.match(await antwort.text(), /<app-root/);
});

Then('hat die aktuelle Seite keine kritischen oder schweren axe-Befunde', async function () {
  const befunde = await axeBefunde(this.seite);
  const schwere = befunde
    .filter(({ impact }) => impact === 'critical' || impact === 'serious')
    .map(({ id, impact, nodes }) => ({ id, impact, nodes: nodes.map(({ target }) => target) }));
  const rest = befunde
    .filter(({ impact }) => impact !== 'critical' && impact !== 'serious')
    .map(({ id, impact, nodes }) => ({ id, impact, nodes: nodes.map(({ target }) => target) }));
  if (rest.length) {
    console.info(`[KA11Y] ${new URL(this.seite.url()).pathname}: ${JSON.stringify(rest)}`);
  }
  assert.deepEqual(
    schwere,
    [],
    `Schwere axe-Befunde auf ${new URL(this.seite.url()).pathname}: ${JSON.stringify(schwere)}`,
  );
});
