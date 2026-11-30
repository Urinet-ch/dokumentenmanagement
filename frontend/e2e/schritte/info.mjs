// Info-Symbol mit Tooltip (frontend/src/app/gemeinsam/info.ts, docs/oberflaeche/README.md Baustein «Info»): Schritte
// für Szenarien, die einen Hilfetext prüfen. Der Text steht immer im DOM, sichtbar wird er erst mit dem Info-Symbol:
// zuerst öffnen, dann prüfen.
import { Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';

const symbol = (seite, zu) => seite.getByRole('button', { name: `Hinweis zu «${zu}»`, exact: true });
const hinweis = (seite, text) => seite.getByRole('tooltip').filter({ hasText: text });

When(/^ich das Info-Symbol zu «(.+)» mit der Tastatur ansteuere$/, async function (zu) {
  await symbol(this.seite, zu).focus();
});

// Tippen ohne Mauszeiger: nur der Klick, kein Überfahren davor. Wer tippt, hat das Symbol vor sich: zuerst hinscrollen.
When(/^ich das Info-Symbol zu «(.+)» antippe$/, async function (zu) {
  await symbol(this.seite, zu).scrollIntoViewIfNeeded();
  await symbol(this.seite, zu).dispatchEvent('click');
});

When(/^ich das Info-Symbol zu «(.+)» mit der Maus überfahre$/, async function (zu) {
  await symbol(this.seite, zu).hover();
});

When('ich den Info-Hinweis mit Escape schliesse', async function () {
  await this.seite.keyboard.press('Escape');
});

When('ich neben den Info-Hinweis tippe', async function () {
  await this.seite.locator('h1').first().click();
});

Then(/^zeigt das Info-Symbol den Hinweis «(.+)»$/, async function (text) {
  const blase = hinweis(this.seite, text);
  await blase.waitFor();
  assert.equal((await blase.innerText()).trim(), text);
  // ganz im Fenster, damit er auch bei 375 px lesbar ist
  const feld = await blase.boundingBox();
  const fenster = this.seite.viewportSize();
  assert.ok(feld.x >= 0 && feld.x + feld.width <= fenster.width, `Hinweis ragt seitlich hinaus: ${JSON.stringify(feld)}`);
  assert.ok(feld.y >= 0 && feld.y + feld.height <= fenster.height, `Hinweis ragt oben oder unten hinaus: ${JSON.stringify(feld)}`);
});

Then(/^ist der Info-Hinweis «(.+)» verborgen$/, async function (text) {
  // im DOM (für aria-describedby), aber nicht sichtbar
  const blase = this.seite.locator('[role=tooltip]').filter({ hasText: text });
  await blase.first().waitFor({ state: 'attached' });
  assert.equal(await blase.count(), 1);
  await blase.waitFor({ state: 'hidden' });
});

Then(/^beschreibt der Info-Hinweis «(.+)» das Feld «(.+)»$/, async function (text, feld) {
  const eingabe = this.seite.getByLabel(feld, { exact: true }).and(this.seite.locator('input, select, textarea'));
  const ids = ((await eingabe.getAttribute('aria-describedby')) ?? '').split(/\s+/).filter(Boolean);
  const texte = await Promise.all(ids.map((id) => this.seite.locator(`[id="${id}"]`).textContent()));
  assert.ok(
    texte.some((inhalt) => (inhalt ?? '').trim() === text),
    `Feld «${feld}» ist nicht mit «${text}» beschrieben, sondern mit ${JSON.stringify(texte)}`,
  );
});

// Pflichthinweise, Rückfragen und Hinweise zum Rechtsstatus bleiben sichtbar und stehen in keinem Tooltip
Then(/^steht «(.+)» sichtbar auf der Seite und in keinem Tooltip$/, async function (text) {
  await this.seite.getByText(text, { exact: true }).first().waitFor();
  assert.equal(await this.seite.locator('[role=tooltip]').filter({ hasText: text }).count(), 0);
});
