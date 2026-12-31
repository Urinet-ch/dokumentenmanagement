import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { basisUrl, benutzer, keycloakAttrappe } from '../hilfen/keycloak-attrappe.mjs';
import { archivAttrappe } from '../hilfen/archiv-attrappe.mjs';
import { moduleLaden } from '../hilfen/module-im-browser.mjs';

Given(/^das Branding heisst «(.+)» und hat ein Logo$/, async function (name) {
  const logo = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=';
  await this.seite.route('**/api/v1/branding**', (route) => route.fulfill({
    contentType: 'application/json',
    body: JSON.stringify({ name, logoUrl: logo, primaerfarbe: '#eeb111', sprache: 'de-CH' }),
  }));
  this.brandingLogo = logo;
});

Given('der Browser bevorzugt reduzierte Bewegung', async function () {
  await this.seite.emulateMedia({ reducedMotion: 'reduce' });
});

async function einfuehrungsSchritte(seite, rolle, name) {
  const pfade = {
    'texte.de-CH': 'gemeinsam/texte.de-CH.ts',
    navigation: 'gemeinsam/navigation.ts',
    rechte: 'gemeinsam/anmeldung/rechte.ts',
    'einfuehrung-schritte': 'hilfe/einfuehrung-schritte.ts',
  };
  const quelltexte = Object.fromEntries(await Promise.all(Object.entries(pfade).map(async ([name, pfad]) => [
    name,
    await readFile(new URL(`../../src/app/${pfad}`, import.meta.url), 'utf8'),
  ])));
  await moduleLaden(seite, 'einfuehrungStart', quelltexte);
  return seite.evaluate(({ rolle, name }) => {
    const m = globalThis.einfuehrungStart;
    return m['einfuehrung-schritte'].einfuehrungSchritte((aktion) => m.rechte.darf(rolle, aktion), name, rolle);
  }, { rolle, name });
}

Then(/^zeigt die Einführung den Namen «(.+)» und das Logo aus dem Branding$/, async function (name) {
  const karte = this.seite.locator('app-start .einfuehrung');
  await karte.getByRole('heading', { name: `Willkommen im ${name}` }).waitFor();
  assert.equal(await karte.locator('img').getAttribute('src'), this.brandingLogo);
});

Given(/^ein bekannter Benutzer «(.+)» im Mandanten «(.+)» ist angemeldet$/, async function (rolle, mandant) {
  const kc = await keycloakAttrappe(this);
  kc.benutzer = benutzer(rolle, mandant);
  const k = createHash('sha256').update(`${mandant}:${kc.benutzer.id}`).digest('hex');
  const startseiteGeladen = this.seite.waitForResponse(
    (antwort) => new URL(antwort.url()).pathname === '/api/v1/ich/startseite',
  );
  await this.seite.goto(basisUrl);
  await this.seite.evaluate((kennung) => {
    localStorage.setItem('archiv.einfuehrung', JSON.stringify({
      v: 1,
      eintraege: [{ k: kennung, version: 1, art: 'ABGESCHLOSSEN', am: '2026-11-21' }],
    }));
  }, k);
  await this.seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
  await Promise.all([
    this.seite.getByRole('link', { name: /^Mein Konto/ }).waitFor(),
    startseiteGeladen,
  ]);
  await this.seite.locator('app-start [aria-live="polite"]').waitFor({ state: 'detached' });
  await this.seite.locator('app-start .kacheln a').first().waitFor();
});

Then(/^sehe ich die Einführung mit meiner Rolle «(.+)» über den Kacheln$/, async function (rolle) {
  const karte = this.seite.locator('app-start .einfuehrung');
  await karte.waitFor();
  assert.ok((await karte.innerText()).includes(`«${rolle}»`));
  assert.equal(await karte.locator('h2').count(), 1);
  const kachel = this.seite.locator('app-start .kacheln a').first();
  await kachel.waitFor();
  assert.ok((await karte.boundingBox()).y < (await kachel.boundingBox()).y);
});

Then(/^enthält die Schrittfolge für «(.+)» die Schritte «(.*)» und Bereiche «(.*)»$/, async function (rolle, schritte, bereiche) {
  const folge = await einfuehrungsSchritte(this.seite, rolle, 'Archiv');
  const ergebnis = {
    schritte: folge.map((schritt) => schritt.titel),
    bereiche: folge.flatMap((schritt) => schritt.bereiche?.map((bereich) => bereich.text) ?? []),
  };
  assert.deepEqual(ergebnis.schritte, schritte.split('; '));
  assert.deepEqual(ergebnis.bereiche, bereiche ? bereiche.split('; ') : []);
});

Then(/^bleiben die Einführungstexte für «(.+)» bei den Brandings «(.+)» und «(.+)» gleich$/, async function (rolle, erstesBranding, zweitesBranding) {
  const erste = await einfuehrungsSchritte(this.seite, rolle, erstesBranding);
  const zweite = await einfuehrungsSchritte(this.seite, rolle, zweitesBranding);
  assert.equal(erste[0].titel, `Willkommen im ${erstesBranding}`);
  assert.equal(zweite[0].titel, `Willkommen im ${zweitesBranding}`);
  const ohneBranding = (schritte) => schritte.map((schritt, index) =>
    index === 0 ? { ...schritt, titel: '' } : schritt,
  );
  assert.deepEqual(ohneBranding(erste), ohneBranding(zweite));
});

Then('sehe ich die Startseite ohne Einführung', async function () {
  await this.seite.locator('app-start .seitenkopf').waitFor();
  await this.seite.locator('app-start .kacheln, app-start .leer, app-start [role="alert"]').first().waitFor({
    state: 'attached',
  });
  await this.seite.waitForTimeout(500);
  assert.equal(await this.seite.locator('app-start .einfuehrung').count(), 0);
});

Then('sehe ich die Meldung für fehlenden Zugang', async function () {
  await this.seite.getByRole('alert').filter({ hasText: 'kein Mandant oder keine Rolle' }).waitFor();
});

Then('sendet die Startseite mit Einführung dieselben API-Anfragen wie ohne Einführung', async function () {
  const messen = async (bekannt) => {
    const kontext = await this.browser.newContext({ locale: 'de-CH', serviceWorkers: 'block' });
    const seite = await kontext.newPage();
    try {
      const welt = { kontext, seite };
      await archivAttrappe(welt);
      const kc = await keycloakAttrappe(welt);
      kc.benutzer = benutzer('inhaber', 'urinet');
      await seite.goto(basisUrl);
      if (bekannt) {
        const k = createHash('sha256').update(`urinet:${kc.benutzer.id}`).digest('hex');
        await seite.evaluate((kennung) => localStorage.setItem('archiv.einfuehrung', JSON.stringify({
          v: 1, eintraege: [{ k: kennung, version: 1, art: 'ABGESCHLOSSEN', am: '2026-11-21' }],
        })), k);
      }
      const anfragen = [];
      seite.on('request', (anfrage) => {
        const url = new URL(anfrage.url());
        if (url.pathname.startsWith('/api/')) anfragen.push(`${anfrage.method()} ${url.pathname}`);
      });

      await seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
      await seite.getByRole('link', { name: /^Mein Konto/ }).waitFor();
      if (!bekannt) await seite.locator('app-start .einfuehrung').waitFor();
      await seite.waitForLoadState('networkidle');
      return anfragen.sort();
    } finally {
      await kontext.close();
    }
  };
  assert.deepEqual(await messen(false), await messen(true));
});

Then(/^zeigt die Einführung «(Schritt \d+ von \d+)»(?: (ohne Zurück|mit Fokus auf der Schrittüberschrift))?$/, async function (fortschritt, zusatz) {
  const karte = this.seite.locator('app-start .einfuehrung');
  await karte.getByText(fortschritt, { exact: true }).waitFor();
  if (zusatz === 'ohne Zurück') assert.equal(await karte.getByRole('button', { name: 'Zurück', exact: true }).count(), 0);
  if (zusatz === 'mit Fokus auf der Schrittüberschrift') {
    await this.seite.waitForFunction(() => document.activeElement?.id === 'einfuehrung-titel');
  }
});

Then('sind Übergänge und Animationen in der Einführung deaktiviert', async function () {
  const stil = await this.seite.locator('app-start .einfuehrung').evaluate((element) => {
    const berechnet = getComputedStyle(element);
    return { uebergang: berechnet.transitionProperty, animation: berechnet.animationName };
  });
  assert.equal(stil.uebergang, 'none');
  assert.equal(stil.animation, 'none');
});

async function mitTastaturWaehlen(seite, knopf) {
  await seite.evaluate(() => {
    if (document.activeElement instanceof HTMLElement) document.activeElement.blur();
  });
  for (let versuch = 0; versuch < 100; versuch++) {
    await seite.keyboard.press('Tab');
    if (await knopf.evaluate((element) => element === document.activeElement)) {
      await seite.keyboard.press('Enter');
      return;
    }
  }
  assert.fail('Der Knopf ist mit der Tastatur nicht erreichbar.');
}

When(/^ich in der Einführung mit der Tastatur «(.+)» wähle$/, async function (name) {
  const karte = this.seite.locator('app-start .einfuehrung');
  const fortschritt = await karte.locator('p').first().innerText();
  const knopf = karte.getByRole('button', { name, exact: true });
  await mitTastaturWaehlen(this.seite, knopf);
  if (name === 'Weiter' || name === 'Zurück') {
    await this.seite.waitForFunction((alt) =>
      document.querySelector('app-start .einfuehrung p')?.textContent?.trim() !== alt, fortschritt);
  }
});

When('ich die Einführung bis zum letzten Schritt durchgehe', async function () {
  const karte = this.seite.locator('app-start .einfuehrung');
  const fortschritt = await karte.locator('p').first().innerText();
  const [, aktuell, gesamt] = fortschritt.match(/^Schritt (\d+) von (\d+)$/);
  for (let schritt = Number(aktuell) + 1; schritt <= Number(gesamt); schritt++) {
    await mitTastaturWaehlen(this.seite, karte.getByRole('button', { name: 'Weiter', exact: true }));
    await karte.getByText(`Schritt ${schritt} von ${gesamt}`, { exact: true }).waitFor({ timeout: 5000 });
  }
  await karte.getByRole('button', { name: 'Fertig', exact: true }).waitFor();
});

Then(/^ist die Einführung mit «(ABGESCHLOSSEN|UEBERSPRUNGEN)» und der passenden Statusmeldung geschlossen$/, async function (art) {
  await this.seite.locator('app-start .einfuehrung').waitFor({ state: 'detached' });
  const text = art === 'ABGESCHLOSSEN' ? 'Einführung abgeschlossen.' : 'Einführung übersprungen.';
  await this.seite.locator('app-start [role="status"]').getByText(text, { exact: false }).waitFor();
  await this.seite.waitForFunction(() => document.activeElement?.matches('app-start .seitenkopf h1'));
  await this.seite.waitForFunction((wert) => {
    const daten = JSON.parse(localStorage.getItem('archiv.einfuehrung') ?? '{}');
    return daten.eintraege?.length === 1 && daten.eintraege[0].art === wert;
  }, art);
});

When('ich die Einführung über die Anleitung erneut öffne', async function () {
  await this.seite.getByRole('button', { name: 'Hilfe', exact: true }).click();
  await this.seite.getByRole('dialog', { name: 'Hilfe' }).getByRole('link', { name: 'Ganze Anleitung öffnen' }).click();
  await this.seite.locator('app-hilfe-seite').getByRole('link', { name: 'Einführung erneut zeigen' }).click();
  assert.equal(new URL(this.seite.url()).searchParams.has('einfuehrung'), true);
});

When('ich die Startseite vorübergehend verlasse und zurückkehre', async function () {
  await this.seite.getByRole('button', { name: 'Hilfe', exact: true }).click();
  await this.seite.getByRole('dialog', { name: 'Hilfe' }).getByRole('link', { name: 'Ganze Anleitung öffnen' }).click();
  await this.seite.locator('app-hilfe-seite').waitFor();
  await this.seite.goBack();
});

Then('ist noch kein Einführungsvermerk gespeichert', async function () {
  assert.equal(await this.seite.evaluate(() => localStorage.getItem('archiv.einfuehrung')), null);
});

When('ich die Seite neu lade und mich erneut anmelde', async function () {
  await this.seite.reload();
  await this.seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
  await this.seite.getByRole('link', { name: /^Mein Konto/ }).waitFor();
});

Then('bleibt die Startseite mit dem aktuellen Einführungsschritt geöffnet', async function () {
  assert.equal(new URL(this.seite.url()).pathname, '/');
  await this.seite.locator('app-start .einfuehrung').getByText('Schritt 2 von 5', { exact: true }).waitFor({ state: 'attached' });
});
