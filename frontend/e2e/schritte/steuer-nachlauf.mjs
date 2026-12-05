import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import axe from 'axe-core';
import { sucheAttrappe } from '../hilfen/suche-attrappe.mjs';

const ID = '0b6f1d3e-0000-4000-8000-000000000001';

Given('das Archiv liefert einen unvollständigen Steuer-Nachlauf', async function () {
  this.archiv.steuerAktiv = true;
  await sucheAttrappe(this);
  const zustand = { korrigiert: false, bestaetigt: false, korrektur: null };
  this.steuerNachlauf = zustand;
  this.seite.on('response', (antwort) => {
    if (antwort.url().includes('/api/v1/')) {
      (zustand.antworten ??= []).push(`${new URL(antwort.url()).pathname}: ${antwort.status()}`);
    }
  });
  await this.seite.route('**/api/v1/**', async (route) => {
    const anfrage = route.request();
    const pfad = new URL(anfrage.url()).pathname;
    const antwort = (status, body) => route.fulfill({ status, json: body });
    if (pfad === '/api/v1/steuer/uebersicht/verfuegbar') {
      return antwort(200, { aktiv: true });
    }
    if (pfad === `/api/v1/steuer-nachlaeufe/dokumente/${ID}/vorschlaege`) {
      return antwort(200, [{ auftragId: 42, vorschlaege: [{
        position: 0, vorschlag: { steuerjahr: '2026', betrag: 12.35, bittePruefen: true },
        ...(zustand.korrigiert ? { markierungId: 'm1' } : {}),
      }] }]);
    }
    if (pfad === `/api/v1/dokumente/${ID}/steuer-markierungen`) {
      return antwort(200, zustand.korrigiert ? [{
        id: 'm1', version: zustand.bestaetigt ? 2 : 1, steuerjahr: 2026,
        kategorieCode: 'AUFWAND', betrag: 12.35, waehrung: 'CHF',
        status: zustand.bestaetigt ? 'BESTAETIGT' : 'VORGESCHLAGEN',
      }] : []);
    }
    if (pfad === `/api/v1/steuer-nachlaeufe/dokumente/${ID}/vorschlaege/42/0/korrigieren`) {
      zustand.korrektur = anfrage.postDataJSON();
      zustand.korrigiert = true;
      return antwort(201, { markierungId: 'm1' });
    }
    if (pfad === `/api/v1/dokumente/${ID}/steuer-markierungen/m1/bestaetigen`) {
      assert.equal(await anfrage.headerValue('if-match'), '"1"');
      zustand.bestaetigt = true;
      return antwort(200, { id: 'm1', version: 2, status: 'BESTAETIGT' });
    }
    return route.fallback();
  });
});

Then('ist der Nachlaufvorschlag bei 375 und 1280 px in beiden Farbschemata sichtbar und barrierefrei',
  { timeout: 120_000 }, async function () {
    const vorschlag = this.seite.locator('[data-test=steuer-unvollstaendig]');
    try {
      await vorschlag.waitFor({ timeout: 10_000 });
    } catch (fehler) {
      throw new Error(`Nachlaufvorschlag fehlt: ${await this.seite.locator('body').innerText()}; `
        + `${JSON.stringify(this.steuerNachlauf.antworten)}`, { cause: fehler });
    }
    assert.match(await vorschlag.innerText(), /Kategorie fehlt/);
    await this.seite.addScriptTag({ content: axe.source });
    const bildordner = process.env.EINGANGSKORB_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        return navigation && !navigation.classList.contains('mat-drawer-animating') &&
          (viewport < 960 || navigation.classList.contains('mat-drawer-opened'));
      }, breite);
      await this.seite.waitForTimeout(500);
      for (const [schema, farbschema] of [['hell', 'light'], ['dunkel', 'dark']]) {
        await this.seite.emulateMedia({ colorScheme: farbschema });
        const ergebnis = await this.seite.evaluate(async () => ({
          ueberlauf: document.documentElement.scrollWidth > document.documentElement.clientWidth,
          befunde: (await window.axe.run(document)).violations.map(({ id, nodes }) => ({
            id, targets: nodes.map((node) => node.target),
          })),
        }));
        assert.equal(ergebnis.ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
        assert.deepEqual(ergebnis.befunde, [], `${schema}, ${breite}px: ${JSON.stringify(ergebnis.befunde)}`);
        if (bildordner) {
          await this.seite.screenshot({
            path: join(bildordner, `steuer-nachlauf-${breite}-${schema}.png`), fullPage: true,
          });
        }
      }
    }
  });

When('ich den Nachlaufvorschlag mit einer Begründung korrigiere', async function () {
  const vorschlag = this.seite.locator('[data-test=steuer-unvollstaendig]');
  await vorschlag.getByLabel('Kategoriecode').fill('AUFWAND');
  await vorschlag.getByLabel('Währung').fill('CHF');
  await vorschlag.getByLabel('Begründung').fill('Synthetische Prüfung');
  await vorschlag.getByRole('button', { name: 'Korrektur als Vorschlag speichern' }).click();
});

Then('bleibt die Korrektur ein Vorschlag, bis ich sie ausdrücklich bestätige', async function () {
  const markierung = this.seite.locator('[data-test=steuer-markierung]');
  await markierung.waitFor();
  assert.match(await markierung.innerText(), /VORGESCHLAGEN/);
  assert.equal(this.steuerNachlauf.bestaetigt, false);
  assert.equal(this.steuerNachlauf.korrektur.begruendung, 'Synthetische Prüfung');
  await markierung.getByRole('button', { name: 'Markierung bestätigen', exact: true }).click();
  await this.seite.getByText('BESTAETIGT', { exact: false }).waitFor();
  assert.equal(this.steuerNachlauf.bestaetigt, true);
});
