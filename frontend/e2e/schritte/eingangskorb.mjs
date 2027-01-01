// Eingangskorb-Seite im Browser (Aufgabe 3.6) gegen die Attrappe der Archiv-API (hilfen/archiv-attrappe.mjs); mit
// weitergeleiteten Anfragen (hilfen/echtes-backend.mjs, Aufgabe 4.10) dieselben Schritte gegen das Archiv im Testmodus.
// Getippt wird mit click(); jeder Tipp zählt für Req 8.4 («Bestätigen in höchstens zwei Tipps»).
import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import { axeBefunde, farbschemaSetzen, mobilesMenue } from './gemeinsam.mjs';
import { perTabErreichen, tabBisErreichen } from './barrierefreiheit-ergaenzung.mjs';
import { basisUrl, benutzer, keycloakAttrappe } from '../hilfen/keycloak-attrappe.mjs';
import { archivAttrappe, dokumentAus } from '../hilfen/archiv-attrappe.mjs';
import { direktLesen, echteDokumente } from '../hilfen/echtes-backend.mjs';
import { platzhalterPruefen } from '../hilfen/platzhalter.mjs';

async function statusKennzeichnungPruefen(kennzeichnung) {
  assert.equal(await kennzeichnung.getAttribute('role'), null);
  assert.equal(await kennzeichnung.getAttribute('aria-live'), null);
  assert.equal(await kennzeichnung.getAttribute('aria-label'), null);
}

async function kennzeichnungBarrierefreiPruefen(welt, kennzeichnung, dateiPraefix) {
  const bildordner = process.env.EINGANGSKORB_BILDER;
  if (bildordner) await mkdir(bildordner, { recursive: true });
  await kennzeichnung.waitFor();
  await statusKennzeichnungPruefen(kennzeichnung);

  for (const breite of [320, 375, 1280]) {
    await welt.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
    await welt.seite.waitForFunction((viewport) => {
      const navigation = document.querySelector('mat-sidenav');
      return (
        navigation &&
        !navigation.classList.contains('mat-drawer-animating') &&
        (viewport < 960 || navigation.classList.contains('mat-drawer-opened'))
      );
    }, breite);
    for (const [schema, farbschema] of [
      ['hell', 'light'],
      ['dunkel', 'dark'],
    ]) {
      await farbschemaSetzen(welt.seite, farbschema);
      const ueberlauf = await welt.seite.evaluate(() =>
        [document.documentElement, document.querySelector('mat-sidenav-content')].some(
          (element) => element.scrollWidth > element.clientWidth,
        ),
      );
      const befunde = await axeBefunde(welt.seite, null);
      assert.equal(ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
      assert.deepEqual(befunde, [], `${schema}, ${breite}px: ${JSON.stringify(befunde)}`);
      if (bildordner) {
        await welt.seite.screenshot({
          path: join(bildordner, `${dateiPraefix}-${breite}-${schema}.png`),
          fullPage: true,
          animations: 'disabled',
        });
      }
    }
  }
}

Then(
  /^erklärt der Eingangskorb dem Treuhänder den leeren, gefilterten Zustand$/,
  async function () {
    const hinweis = this.seite.locator('.treuhaender-hinweis');
    await hinweis.waitFor();
    assert.equal(
      (await hinweis.textContent())?.trim(),
      'Es werden nur bestätigte Dokumente angezeigt, die für Sie sichtbar sind. Unbestätigte Dokumente sind für Ihre Rolle nicht sichtbar.',
    );
  },
);

Then(
  /^ist der leere Eingangskorb bei 375 und 1280 px in beiden Farbschemata ohne Layoutfehler$/,
  async function () {
    const bildordner = process.env.EINGANGSKORB_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });

    for (const breite of [320, 375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        return (
          navigation &&
          !navigation.classList.contains('mat-drawer-animating') &&
          (viewport < 960 || navigation.classList.contains('mat-drawer-opened'))
        );
      }, breite);
      for (const [schema, farbschema] of [
        ['hell', 'light'],
        ['dunkel', 'dark'],
      ]) {
        await this.seite.emulateMedia({ colorScheme: farbschema });
        const ueberlauf = await this.seite.evaluate(() =>
          [document.documentElement, document.querySelector('mat-sidenav-content')].some(
            (element) => element.scrollWidth > element.clientWidth,
          ),
        );
        const befunde = await axeBefunde(this.seite, null);
        assert.equal(ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
        assert.deepEqual(befunde, [], `${schema}, ${breite}px: ${JSON.stringify(befunde)}`);
        if (bildordner) {
          await this.seite.screenshot({
            path: join(bildordner, `eingangskorb-treuhaender-${breite}-${schema}.png`),
            fullPage: true,
          });
        }
      }
    }
  },
);

Then(
  /^ist die Herkunftskennzeichnung von «([^»]+)» bei 320, 375 und 1280 px in beiden Farbschemata barrierefrei$/,
  { timeout: 120_000 },
  async function (titel) {
    const kennzeichnung = eintrag(this, titel).locator(
      '[data-test=lokal-vorbereitet], [data-test=online-vorschlag]',
    );
    await kennzeichnungBarrierefreiPruefen(this, kennzeichnung, 'eingangskorb-herkunft');
  },
);

// Karten der Dokumente, die das Szenario im echten Archiv angelegt hat (über ihre ID, damit ein weiterer Lauf gegen
// dasselbe Archiv nicht die Karten früherer Läufe mit demselben Namen trifft); sonst alle Karten.
const karten = (welt) => {
  const ids = [...(welt.echteDokumente?.values() ?? [])];
  return welt.seite.locator(
    ids.length
      ? ids.map((id) => `[data-test=eintrag][aria-labelledby="titel-${id}"]`).join(', ')
      : '[data-test=eintrag]',
  );
};

const eintrag = (welt, titel) =>
  karten(welt).filter({
    has: welt.seite.getByRole('heading', { name: welt.echteTitel?.get(titel) ?? titel }),
  });

Then('ist der Eingangskorb leer', async function () {
  const leer = this.seite.locator('[data-test=leer]');
  await leer.waitFor({ state: 'visible' });
  assert.equal((await leer.innerText()).trim(), 'Der Eingangskorb ist leer.');
  assert.equal(await this.seite.locator('[data-test=eintrag]').count(), 0);
});

Then(
  /^zeigt der Eintrag «([^»]+)» die Herkunft «lokal vorbereitet» samt Modell «([^»]+)»$/,
  async function (titel, modell) {
    const kennzeichnung = eintrag(this, titel).locator('[data-test=lokal-vorbereitet]');
    await kennzeichnung.waitFor();
    assert.equal((await kennzeichnung.innerText()).trim(), `lokal vorbereitet · ${modell}`);
  },
);

Then(
  /^zeigt der Eintrag «([^»]+)» den Status «wartet auf lokalen Vorschlag» seit «([^»]+)»$/,
  async function (titel, zeitpunkt) {
    const kennzeichnung = eintrag(this, titel).locator('[data-test=wartet-lokaler-vorschlag]');
    await kennzeichnung.waitFor();
    assert.equal(
      (await kennzeichnung.innerText()).trim(),
      `wartet auf lokalen Vorschlag · bereitgestellt am ${zeitpunkt}`,
    );
  },
);

Then(
  /^zeigt der Eintrag «([^»]+)» «lokal ohne Ergebnis – Online-Vorschlag möglich» und bietet den Online-Vorschlag an$/,
  async function (titel) {
    const karte = eintrag(this, titel);
    const kennzeichnung = karte.locator('[data-test=lokal-ohne-ergebnis]');
    await kennzeichnung.waitFor();
    assert.equal(
      (await kennzeichnung.innerText()).trim(),
      'lokal ohne Ergebnis – Online-Vorschlag möglich',
    );
    const anfordern = karte.locator('[data-test=online-vorschlag-anfordern]');
    await anfordern.waitFor();
    assert.equal((await anfordern.innerText()).trim(), 'Online-Vorschlag anfordern');
    assert.ok((await anfordern.getAttribute('class')).includes('online-vorschlag-fallback'));
    await statusKennzeichnungPruefen(kennzeichnung);
  },
);

Then(
  /^zeigt der Eintrag «([^»]+)» die Herkunft «online» statt «lokal vorbereitet»$/,
  async function (titel) {
    const karte = eintrag(this, titel);
    const kennzeichnung = karte.locator('[data-test=online-vorschlag]');
    await kennzeichnung.waitFor();
    assert.equal((await kennzeichnung.innerText()).trim(), 'Online-Vorschlag');
    assert.equal(await karte.locator('[data-test=lokal-vorbereitet]').count(), 0);
    await statusKennzeichnungPruefen(kennzeichnung);
  },
);

Then(
  /^ist die Wartekennzeichnung von «([^»]+)» bei 320, 375 und 1280 px in beiden Farbschemata barrierefrei$/,
  { timeout: 120_000 },
  async function (titel) {
    const kennzeichnung = eintrag(this, titel).locator('[data-test=wartet-lokaler-vorschlag]');
    await kennzeichnungBarrierefreiPruefen(this, kennzeichnung, 'eingangskorb-wartet-lokal');
  },
);

Then(
  /^ist die Kennzeichnung «lokal ohne Ergebnis» von «([^»]+)» bei 320, 375 und 1280 px in beiden Farbschemata barrierefrei$/,
  { timeout: 120_000 },
  async function (titel) {
    const kennzeichnung = eintrag(this, titel).locator('[data-test=lokal-ohne-ergebnis]');
    await kennzeichnungBarrierefreiPruefen(this, kennzeichnung, 'eingangskorb-lokal-ohne-ergebnis');
  },
);

Then(/^sehe ich den echten Eingangskorb-Eintrag «(.+)»$/, async function (titel) {
  await eintrag(this, titel).waitFor({ state: 'visible' });
});

Then(/^kann ich den erkannten Partner auf der Karte mit Tastatur anlegen$/, async function () {
  const karte = eintrag(this, 'Rechnung Bürobedarf');
  const knopf = karte.locator('[data-test=partner-neu-oeffnen]');
  await perTabErreichen(this.seite, knopf);
  await this.seite.keyboard.press('Enter');
  const name = karte.locator('[data-test=partner-neu-name]');
  await name.waitFor();
  assert.equal(await name.inputValue(), 'Papeterie Muster AG');
  await this.seite.waitForFunction(
    () => document.activeElement?.getAttribute('data-test') === 'partner-neu-name',
  );
  const typ = karte.locator('[data-test=partner-neu-typ]');
  await this.seite.keyboard.press('Tab');
  assert.equal(await typ.evaluate((feld) => feld === document.activeElement), true);
  await this.seite.keyboard.type('Org');
  assert.equal(await typ.inputValue(), 'ORGANISATION');
  const pruefen = karte.locator('[data-test=partner-neu-pruefen]');
  await tabBisErreichen(this.seite, pruefen);
  await this.seite.keyboard.press('Enter');
  await karte.getByText('Keine ähnlichen Kontakte gefunden.').waitFor();
  assert.equal(this.archiv.kontakte.length, 0);
});

Then(
  /^ist die Partneranlage bei 375 und 1280 px in beiden Farbschemata bedienbar$/,
  { timeout: 120_000 },
  async function () {
    const bildordner = process.env.KBQANEU_BILDER ?? process.env.EINGANGSKORB_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      const menue = await mobilesMenue(this.seite, breite);
      if (menue && (await menue.getAttribute('aria-expanded')) === 'true') {
        await menue.click();
      }
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        return (
          navigation &&
          !navigation.classList.contains('mat-drawer-animating') &&
          (viewport < 960
            ? !navigation.classList.contains('mat-drawer-opened')
            : navigation.classList.contains('mat-drawer-opened'))
        );
      }, breite);
      for (const schema of ['light', 'dark']) {
        await farbschemaSetzen(this.seite, schema);
        const ueberlauf = await this.seite.evaluate(() =>
          [document.documentElement, document.querySelector('mat-sidenav-content')].some(
            (element) => element.scrollWidth > element.clientWidth,
          ),
        );
        assert.equal(ueberlauf, false);
        assert.deepEqual(await axeBefunde(this.seite, null), []);
        if (bildordner) {
          await this.seite.screenshot({
            path: join(bildordner, `partneranlage-${breite}-${schema}.png`),
            fullPage: true,
            animations: 'disabled',
          });
        }
      }
    }
  },
);

When(/^ich den neuen Partner speichere$/, async function () {
  const speichern = eintrag(this, 'Rechnung Bürobedarf').locator(
    '[data-test=partner-neu-speichern]',
  );
  await perTabErreichen(this.seite, speichern);
  await this.seite.keyboard.press('Enter');
});

Then(/^ist der Partner nur im Entwurf der Karte gewählt$/, async function () {
  await eintrag(this, 'Rechnung Bürobedarf').locator('[data-test=partner-gewaehlt]').waitFor();
  assert.equal(this.archiv.kontakte.length, 1);
  assert.equal(this.archiv.aktionen.length, 0);
  assert.ok(!this.archiv.eintraege[0].partnerId);
});

Then(
  /^lässt sich die Grossansicht über das Vorschaubild öffnen und schliessen, ohne den Entwurf zu verlieren$/,
  async function () {
    const karte = eintrag(this, 'Beispielbeleg');
    const bild = karte.locator('button.vorschau-knopf');
    await bild.focus();
    const scrollVorher = await this.seite
      .locator('mat-sidenav-content')
      .evaluate((element) => element.scrollTop);
    await this.seite.keyboard.press('Enter');
    const dialog = this.seite.getByRole('dialog');
    await dialog.waitFor();
    assert.equal(await dialog.getAttribute('aria-modal'), 'true');
    await dialog.evaluate(async (element) => {
      await Promise.all(
        element.getAnimations({ subtree: true }).map((animation) => animation.finished),
      );
    });
    const schliessen = dialog.locator('[data-test=grossansicht-schliessen]');
    const bildbereich = dialog.locator('.bildbereich');
    await this.seite.waitForFunction(
      () => document.activeElement?.getAttribute('data-test') === 'grossansicht-schliessen',
    );
    await bildbereich.focus();
    await this.seite.keyboard.press('Tab');
    assert.equal(await schliessen.evaluate((element) => element === document.activeElement), true);
    await this.seite.keyboard.press('Shift+Tab');
    assert.equal(await bildbereich.evaluate((element) => element === document.activeElement), true);
    assert.equal(await dialog.locator('[data-test=seitenzahl]').innerText(), 'Seite 1 von 2');
    await dialog.locator('[data-test=naechste-seite]').click();
    await dialog.getByText('Seite 2 von 2', { exact: true }).waitFor();
    await dialog.locator('[data-test=grosses-bild]').waitFor();
    assert.equal(await dialog.locator('[data-test=seitenzahl]').innerText(), 'Seite 2 von 2');
    await dialog.locator('[data-test=vergroessern]').click();
    await dialog.getByText('125 %', { exact: true }).waitFor();
    assert.equal(
      await dialog.locator('[data-test=grosses-bild]').evaluate((img) => img.style.width),
      '125%',
    );
    await dialog.locator('[data-test=datei-oeffnen]').waitFor();
    if (this.weiterleitung) {
      const dokumentId = echteDokumente(this).get('Beispielbeleg');
      assert.ok(dokumentId, 'kein echtes Eingangskorb-Dokument angelegt');
      const vorschau = (seite) =>
        this.weiterleitung.anfragen.find(
          (anfrage) =>
            anfrage.methode === 'GET' &&
            anfrage.pfad === `/api/v1/dokumente/${dokumentId}/vorschau` &&
            anfrage.query.get('seite') === String(seite) &&
            anfrage.status === 200,
        );
      await warten(() => vorschau(1) && vorschau(2), 'echte Seitenvorschauen fehlen');
      assert.equal(vorschau(1).headers['content-type'], 'image/png');
      assert.equal(vorschau(2).headers['content-type'], 'image/png');
      const dokument = await direktLesen('inhaber', 'urinet', dokumentId);
      assert.equal(dokument.status, 'EINGANGSKORB');
      assert.equal(dokument.titel, 'Beispielbeleg');
    } else {
      assert.ok(this.archiv.vorschauAufrufe.some((aufruf) => aufruf.seite === 2));
      assert.deepEqual(this.archiv.dateiAufrufe[0], {
        id: 'd-1',
        variante: 'pdfa',
        ansicht: 'vorschau',
        nr: null,
      });
    }
    await this.seite.keyboard.press('Escape');
    await dialog.waitFor({ state: 'hidden' });
    assert.equal(await karte.getByLabel('Titel').inputValue(), 'Geänderter Entwurf');
    await warten(
      () => bild.evaluate((element) => element === document.activeElement),
      'Fokus kehrt nicht zum Vorschaubild zurück',
    );
    assert.equal(await bild.evaluate((element) => element === document.activeElement), true);
    assert.equal(
      await this.seite.locator('mat-sidenav-content').evaluate((element) => element.scrollTop),
      scrollVorher,
    );
  },
);

Then(
  /^ist die Grossansicht bei 375 und 1280 px bedienbar$/,
  { timeout: 120_000 },
  async function () {
    const karte = eintrag(this, 'Beispielbeleg');
    const bildordner = process.env.KBQANEU_BILDER ?? process.env.EINGANGSKORB_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      await karte.locator('[data-test=grossansicht-oeffnen]').click();
      const dialog = this.seite.getByRole('dialog');
      await dialog.waitFor();
      await dialog.evaluate(async (element) => {
        await Promise.all(
          element.getAnimations({ subtree: true }).map((animation) => animation.finished),
        );
      });
      await dialog.locator('[data-test=grosses-bild]').waitFor();
      const ziele = await dialog
        .locator('button:not([disabled]), a[mat-stroked-button]')
        .evaluateAll((knoepfe) =>
          knoepfe.map((knopf) => {
            const ziel = knopf.querySelector('.mat-mdc-button-touch-target') ?? knopf;
            const box = ziel.getBoundingClientRect();
            return { text: knopf.textContent.trim(), breite: box.width, hoehe: box.height };
          }),
        );
      for (const ziel of ziele) {
        assert.ok(
          ziel.breite >= 44 && ziel.hoehe >= 44,
          `${breite}px: Touch-Ziel ${JSON.stringify(ziel)}`,
        );
      }
      for (const schema of ['light', 'dark']) {
        await farbschemaSetzen(this.seite, schema);
        await dialog.locator('[data-test=grosses-bild]').evaluate((bild) => bild.decode());
        const box = await dialog.boundingBox();
        assert.ok(box && box.width <= breite && box.width > breite * 0.8);
        if (breite === 375) assert.ok(box.height >= 800);
        assert.deepEqual(await axeBefunde(this.seite, null), []);
        if (bildordner) {
          await this.seite.screenshot({
            path: join(bildordner, `grossansicht-${breite}-${schema}.png`),
            fullPage: true,
            animations: 'disabled',
          });
        }
      }
      await dialog.locator('[data-test=grossansicht-schliessen]').click();
      await dialog.waitFor({ state: 'hidden' });
      assert.equal(await karte.getByLabel('Titel').inputValue(), 'Geänderter Entwurf');
    }
  },
);

Then(
  /^lässt sich bei «([^»]+)» das Original und bei «([^»]+)» die PDF\/A-Fassung öffnen$/,
  async function (fehler, archivierung) {
    for (const [titel, id, variante] of [
      [fehler, 'd-1', 'original'],
      [archivierung, 'd-2', 'pdfa'],
    ]) {
      const karte = eintrag(this, titel);
      await karte.locator('[data-test=grossansicht-oeffnen]').click();
      const dialog = this.seite.getByRole('dialog');
      await dialog.locator('[data-test=datei-oeffnen]').waitFor();
      assert.ok(
        this.archiv.dateiAufrufe.some(
          (aufruf) =>
            aufruf.id === id && aufruf.variante === variante && aufruf.ansicht === 'vorschau',
        ),
      );
      if (variante === 'original') {
        await dialog.locator('[data-test=naechstes-original]').click();
        await dialog.getByText('Originaldatei 2', { exact: true }).waitFor();
        await dialog.locator('[data-test=datei-oeffnen]').waitFor();
        assert.ok(
          this.archiv.dateiAufrufe.some(
            (aufruf) => aufruf.id === id && aufruf.variante === 'original' && aufruf.nr === '2',
          ),
        );
        await dialog.locator('[data-test=naechstes-original]').click();
        await dialog.getByRole('alert').waitFor();
        assert.equal(await dialog.locator('[data-test=datei-oeffnen]').count(), 0);
      }
      await dialog.locator('[data-test=grossansicht-schliessen]').click();
      await dialog.waitFor({ state: 'hidden' });
    }
  },
);

async function tippen(welt, ziel) {
  await ziel.click();
  welt.tipps = (welt.tipps ?? 0) + 1;
}

async function warten(pruefung, nachricht) {
  for (let i = 0; i < 50; i++) {
    if (await pruefung()) {
      return;
    }
    await new Promise((r) => setTimeout(r, 100));
  }
  assert.fail(typeof nachricht === 'function' ? await nachricht() : nachricht);
}

Given(/^der Eingangskorb enthält:$/, function (tabelle) {
  this.archiv.eintraege = tabelle.hashes().map(dokumentAus);
});

When('ein Entwurf liegt im Gerätespeicher', async function () {
  const benutzer = this.keycloak.benutzer.id;
  await this.seite.evaluate((id) => {
    const entwurf = Object.fromEntries(
      [
        'art',
        'titel',
        'datum',
        'partnerId',
        'partnerName',
        'projekt',
        'belegnummer',
        'richtung',
        'betrag',
        'waehrung',
        'faelligkeit',
        'qrReferenz',
        'gueltigAb',
        'gueltigBis',
        'vertraulichkeit',
      ].map((feld) => [feld, '']),
    );
    entwurf.titel = 'Lokaler Entwurf';
    entwurf.tags = [];
    sessionStorage.setItem('archiv.eingangskorb.entwurf.benutzer', id);
    sessionStorage.setItem(
      `archiv.eingangskorb.entwurf.v1:${encodeURIComponent(id)}:d-1`,
      JSON.stringify({ version: 1, entwurf, zusatz: {} }),
    );
  }, benutzer);
});

Then('liegt der Entwurf im Gerätespeicher', async function () {
  await this.seite.waitForFunction(() =>
    Object.keys(sessionStorage).some(
      (key) =>
        key.startsWith('archiv.eingangskorb.entwurf.v1:') &&
        sessionStorage.getItem(key)?.includes('Lokaler Entwurf'),
    ),
  );
});

Then('ist der lokale Entwurf wiederhergestellt', async function () {
  await eintrag(this, 'Beispielbeleg')
    .getByRole('button', { name: 'Angaben ändern', exact: true })
    .click();
  assert.equal(
    await eintrag(this, 'Beispielbeleg').getByLabel('Titel').inputValue(),
    'Lokaler Entwurf',
  );
});

Then('ist der lokale Entwurf nach der Anmeldung wiederhergestellt', async function () {
  const titel = eintrag(this, 'Beispielbeleg').getByLabel('Titel');
  await titel.waitFor();
  assert.equal(await titel.inputValue(), 'Lokaler Entwurf');
  assert.equal(await this.seite.locator('[data-test=entwurf-wiederhergestellt]').count(), 1);
  assert.equal(await this.seite.locator('[data-test=eingaben-wiederhergestellt]').count(), 0);
});

Then('sind keine Eingangskorb-Entwürfe im Gerätespeicher', async function () {
  assert.deepEqual(
    await this.seite.evaluate(() =>
      Object.keys(sessionStorage).filter((key) => key.startsWith('archiv.eingangskorb.entwurf.')),
    ),
    [],
  );
});

Then('sieht der zweite Benutzer keinen lokalen Entwurf', async function () {
  await this.seite.locator('[data-test=anzahl], [data-test=leer]').first().waitFor();
  assert.equal(await this.seite.getByText('Lokaler Entwurf', { exact: true }).count(), 0);
  assert.equal(
    await this.seite
      .locator('input')
      .evaluateAll((felder) => felder.some((feld) => feld.value === 'Lokaler Entwurf')),
    false,
  );
});

const PROBE_FELDER = [
  'art',
  'titel',
  'datum',
  'partnerName',
  'belegnummer',
  'richtung',
  'betrag',
  'waehrung',
  'faelligkeit',
  'vertraulichkeit',
  'qrReferenz',
  'tags',
];

Given(/^der Vorschlag «([^»]+)» ist eine Probe aus Lauf «([^»]+)»$/, function (titel, laufId) {
  const dokument = this.archiv.eintraege.find(
    (eintrag) => eintrag.titel === titel || eintrag.dateiname === titel,
  );
  assert.ok(dokument, `Dokument «${titel}» fehlt in der Attrappe.`);
  dokument.vorschlag ??= {};
  dokument.vorschlag.probe = true;
  dokument.vorschlag.probeLauf = laufId;
  dokument.probeFelder = [...PROBE_FELDER];
});

Given('die Probe-Art und die korrigierte Art haben unterschiedliche KI-Felder', function () {
  this.archiv.arten = this.archiv.arten.map((art) => ({
    ...art,
    kiFelder:
      art.code === 'LIEFERANTENRECHNUNG'
        ? ['probeFeld']
        : art.code === 'QUITTUNG'
          ? ['anderesFeld']
          : (art.kiFelder ?? []),
  }));
  this.archiv.klassifikationen = ['probeKlasse', 'andereKlasse'].map((code) => ({
    code,
    name: code,
    aktiv: true,
    kiVorschlag: true,
    mehrfach: false,
    werte: [],
  }));
  this.archiv.klassifikationenJeArt = {
    LIEFERANTENRECHNUNG: [{ klassifikation: 'probeKlasse', pflicht: false, standardWert: null }],
    QUITTUNG: [{ klassifikation: 'andereKlasse', pflicht: false, standardWert: null }],
  };
  for (const dokument of this.archiv.eintraege) {
    if (dokument.vorschlag?.probe && dokument.vorschlag.art === 'LIEFERANTENRECHNUNG') {
      dokument.probeFelder.push('zusatz.probeFeld', 'klassifikationen.probeKlasse');
    }
  }
});

Given('das Archiv hat getrennte Probelauf-Einträge je Mandant', function () {
  const eintrag = (titel) => {
    const dokument = dokumentAus({ titel, art: 'QUITTUNG', datum: '2026-11-02' }, 0);
    dokument.vorschlag.probe = true;
    dokument.vorschlag.probeLauf = 'lauf-synthetisch';
    dokument.probeFelder = [...PROBE_FELDER];
    return [dokument];
  };
  this.archiv.eintraegeJeMandant = new Map([
    ['urinet', eintrag('Probe UriNet')],
    ['vhf-gsk', eintrag('Probe VHF')],
  ]);
});

Given(/^der Vorschlag «([^»]+)» hat QR-Herkunftsfelder:$/, function (titel, tabelle) {
  const dokument = this.archiv.eintraege.find((eintrag) => eintrag.titel === titel);
  assert.ok(dokument, `Dokument «${titel}» fehlt in der Attrappe.`);
  dokument.vorschlag ??= {};
  dokument.vorschlag.herkunft = Object.fromEntries(
    tabelle.hashes().map(({ feld, herkunft }) => [feld, herkunft]),
  );
});

Given(
  /^der Vorschlag «([^»]+)» enthält einen ungültigen QR-Code «([^»]+)»$/,
  function (titel, grund) {
    const dokument = this.archiv.eintraege.find((eintrag) => eintrag.titel === titel);
    assert.ok(dokument, `Dokument «${titel}» fehlt in der Attrappe.`);
    dokument.vorschlag ??= {};
    dokument.vorschlag.qr = { gueltig: false, grund, anzahl: 1 };
  },
);

Given(/^der Eingangskorb enthält (\d+) Dokumente$/, function (anzahl) {
  this.archiv.eintraege = Array.from({ length: Number(anzahl) }, (_, i) =>
    dokumentAus({ titel: `Beleg ${i + 1}` }, i),
  );
});

Given(/^der Steuer-Vorschlag enthält fehlende Werte$/, function () {
  this.archiv.eintraege[0].vorschlag.steuerVorschlaege = [
    { steuerjahr: null, kategorieCode: null, betrag: null, bittePruefen: true, waehrung: null },
  ];
});

Given(/^der Steuer-Vorschlag enthält Jahr, Kategorie und Betrag$/, function () {
  this.archiv.eintraege[0].vorschlag.steuerVorschlaege = [
    {
      steuerjahr: '2026',
      kategorieCode: 'AUFWAND',
      betrag: 12.35,
      bittePruefen: false,
      waehrung: 'CHF',
    },
  ];
});

Then(
  /^zeigt der Eingangskorb den unbestätigten Steuer-Vorschlag mit Jahr, Kategorie und Betrag$/,
  async function () {
    const hinweis = this.seite.locator('[data-test=steuer-vorschlaege]');
    await hinweis.waitFor();
    const text = await hinweis.innerText();
    for (const wert of ['2026', 'AUFWAND', '12.35', 'nicht automatisch bestätigt']) {
      assert.ok(text.includes(wert), `Fehlender Vorschlagswert: ${wert}`);
    }
  },
);

Then(/^zeigt der Eingangskorb die QR-Herkunft und den QR-Prüfhinweis$/, async function () {
  const qrKarte = eintrag(this, 'QR-Rechnung');
  for (const feld of ['datum', 'belegnummer', 'betrag']) {
    await qrKarte
      .locator(`[data-feld="${feld}"] [data-test=qr-herkunft]`)
      .getByText('aus QR-Rechnung')
      .waitFor();
  }
  const unbekannteKarte = eintrag(this, 'Weitere Herkunft');
  assert.equal(await unbekannteKarte.locator('[data-test=qr-herkunft]').count(), 0);

  const fehlerKarte = eintrag(this, 'QR-Code prüfen');
  const hinweis = fehlerKarte.locator('[data-test=qr-hinweis]');
  await hinweis.waitFor();
  const text = await hinweis.innerText();
  assert.ok(text.includes('Die Prüfziffer der Referenz im QR-Code stimmt nicht.'));
  assert.ok(text.includes('Bitte die markierten Werte mit dem Beleg vergleichen.'));
  assert.equal(text.includes('CH4431999123000889012'), false);

  const bildordner = process.env.EINGANGSKORB_BILDER;
  if (bildordner) await mkdir(bildordner, { recursive: true });
  for (const breite of [375, 1280]) {
    await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
    await this.seite.waitForFunction((viewport) => {
      const navigation = document.querySelector('mat-sidenav');
      return (
        navigation &&
        !navigation.classList.contains('mat-drawer-animating') &&
        (viewport < 960 || navigation.classList.contains('mat-drawer-opened'))
      );
    }, breite);
    for (const [schema, farbschema] of [
      ['hell', 'light'],
      ['dunkel', 'dark'],
    ]) {
      await this.seite.emulateMedia({ colorScheme: farbschema });
      const ueberlauf = await this.seite.evaluate(
        () => document.documentElement.scrollWidth > document.documentElement.clientWidth,
      );
      assert.equal(ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
      assert.deepEqual(
        await axeBefunde(this.seite, null),
        [],
        `${schema}, ${breite}px: axe-Befund`,
      );
      if (bildordner) {
        await this.seite.screenshot({
          path: join(bildordner, `qr-herkunft-${breite}-${schema}.png`),
          fullPage: true,
        });
      }
    }
  }

  await qrKarte.getByRole('button', { name: 'Angaben ändern' }).click();
  await qrKarte.locator('#d-1-qrReferenz').waitFor();
  const datum = qrKarte.locator('#d-1-datum');
  const datumHerkunft = qrKarte.locator('.feld:has(#d-1-datum) [data-test=qr-herkunft]');
  await datumHerkunft.waitFor();
  await datum.fill('2026-11-03');
  assert.equal(await datumHerkunft.count(), 0);
  await datum.fill('2026-11-02');
  await datumHerkunft.waitFor();
  await qrKarte
    .locator('.feld:has(#d-1-qrReferenz) [data-test=qr-herkunft]')
    .getByText('aus QR-Rechnung')
    .waitFor();
  const betrag = qrKarte.locator('#d-1-betrag');
  await betrag.fill('15.00');
  assert.equal(await qrKarte.locator('[data-feld="betrag"] [data-test=qr-herkunft]').count(), 0);
  assert.equal(await qrKarte.locator('.feld:has(#d-1-betrag) [data-test=qr-herkunft]').count(), 0);
  await betrag.fill('12.5');
  await qrKarte.locator('[data-feld="betrag"] [data-test=qr-herkunft]').waitFor();
  await qrKarte.locator('.feld:has(#d-1-betrag) [data-test=qr-herkunft]').waitFor();
});

Then(
  /^sind die fehlenden Steuerwerte bei 375 und 1280 px in beiden Farbschemata sichtbar und ohne Layoutfehler$/,
  { timeout: 120_000 },
  async function () {
    const hinweis = this.seite.locator('[data-test=steuer-vorschlaege]');
    await hinweis.waitFor();
    const text = await hinweis.innerText();
    for (const wert of ['Steuerjahr fehlt', 'Kategorie fehlt', 'Betrag fehlt', 'bitte prüfen']) {
      assert.ok(text.includes(wert), `Fehlender Hinweis: ${wert}`);
    }
    assert.equal(await this.seite.locator('[data-test=vorschlag-vollstaendig]').count(), 0);
    const korrektur = this.seite.locator('[data-test=steuer-korrektur-0]');
    const steuerjahr = korrektur.getByLabel('Steuerjahr', { exact: true });
    const kategorie = korrektur.getByLabel('Kategoriecode', { exact: true });
    await steuerjahr.focus();
    assert.equal(await steuerjahr.evaluate((element) => element === document.activeElement), true);
    await this.seite.keyboard.press('Tab');
    assert.equal(await kategorie.evaluate((element) => element === document.activeElement), true);
    for (const name of ['Betrag', 'Währung', 'Begründung']) {
      assert.equal(await korrektur.getByLabel(name, { exact: true }).count(), 1);
    }
    const bildordner = process.env.EINGANGSKORB_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        const modus = viewport < 960 ? 'mat-drawer-over' : 'mat-drawer-side';
        return (
          navigation &&
          navigation.classList.contains(modus) &&
          !navigation.classList.contains('mat-drawer-animating')
        );
      }, breite);
      for (const [schema, farbschema] of [
        ['hell', 'light'],
        ['dunkel', 'dark'],
      ]) {
        await this.seite.emulateMedia({ colorScheme: farbschema });
        await this.seite
          .locator('.seitenkopf')
          .getByRole('heading', {
            name: 'Eingangskorb',
            level: 1,
            exact: true,
          })
          .waitFor({ state: 'visible' });
        const ueberlauf = await this.seite.evaluate(
          () => document.documentElement.scrollWidth > document.documentElement.clientWidth,
        );
        const befunde = await axeBefunde(this.seite, null);
        assert.equal(ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
        assert.deepEqual(befunde, [], `${schema}, ${breite}px: ${JSON.stringify(befunde)}`);
        if (bildordner) {
          await this.seite.screenshot({
            path: join(bildordner, `steuer-vorschlag-${breite}-${schema}.png`),
            fullPage: true,
          });
        }
      }
    }
  },
);

Given(/^das Archiv kennt den Kontakt «([^»]+)» in «([^»]+)»$/, function (name, ort) {
  this.archiv.kontakte.push({
    id: `k-${this.archiv.kontakte.length + 1}`,
    typ: 'ORGANISATION',
    name,
    ort,
  });
});

Given(/^das Archiv verweigert das Bestätigen, weil «([^»]+)» fehlt$/, function (feld) {
  this.archiv.ablehnung = {
    status: 422,
    body: {
      status: 422,
      fehlercode: 'PFLICHTFELD_FEHLT',
      detail: 'Pflichtfelder fehlen',
      felder: [feld],
    },
  };
});

When('das Archiv meldet beim Bestätigen eine abgelaufene Sitzung', function () {
  this.archiv.ablehnung = {
    status: 401,
    body: { status: 401, fehlercode: 'NICHT_ANGEMELDET' },
  };
});

When(
  /^ich als «([^»]+)» im Mandanten «([^»]+)» den Eingangskorb auf dem Handy öffne$/,
  async function (rolle, mandant) {
    const kc = await keycloakAttrappe(this);
    kc.benutzer = benutzer(rolle, mandant);
    await this.seite.setViewportSize({ width: 375, height: 812 });
    await this.seite.goto(`${basisUrl}/eingangskorb`);
    // Anmelden gehört nicht zum Bestätigen (Req 8.4): Die Tipps zählen erst danach.
    await this.seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
    await this.seite.waitForURL((url) => url.pathname === '/eingangskorb');
    await this.seite.locator('[data-test=anzahl], [data-test=leer]').first().waitFor();
    this.tipps = 0;
  },
);

When(
  /^ich in einem neuen Browser-Tab als «([^»]+)» im Mandanten «([^»]+)» den Eingangskorb öffne$/,
  async function (rolle, mandant) {
    const kc = await keycloakAttrappe(this);
    kc.benutzer = benutzer(rolle, mandant);
    await this.seite.close();
    this.seite = await this.kontext.newPage();
    await archivAttrappe(this, this.seite);
    await this.seite.setViewportSize({ width: 375, height: 812 });
    await this.seite.goto(`${basisUrl}/eingangskorb`);
    await this.seite.getByRole('button', { name: 'Anmelden', exact: true }).click();
    await this.seite.waitForURL((url) => url.pathname === '/eingangskorb');
    await this.seite.locator('[data-test=anzahl], [data-test=leer]').first().waitFor();
  },
);

When(/^ich beim Eintrag «([^»]+)» auf «([^»]+)» tippe$/, async function (titel, knopf) {
  const dokument = this.archiv.eintraege.find((eintrag) => eintrag.titel === titel);
  this.letzteEingangskorbAktion = { titel, status: dokument?.status };
  await tippen(this, eintrag(this, titel).getByRole('button', { name: knopf, exact: true }));
});

When('ich alle Felder der Probe bewerte', async function () {
  const felder = this.seite.locator('[data-test=probe-bewertung] [data-probe-feld]');
  for (let index = 0; index < (await felder.count()); index++) {
    await felder.nth(index).locator('input[type=radio]').first().check();
  }
});

When(
  /^ich beim Eintrag «([^»]+)» in «([^»]+)» «([^»]*)» eingebe$/,
  async function (titel, feld, text) {
    await eintrag(this, titel).getByLabel(feld).fill(text);
  },
);

When(
  /^ich beim Eintrag «([^»]+)» den Partner «([^»]+)» suche und «([^»]+)» wähle$/,
  async function (titel, suche, treffer) {
    const e = eintrag(this, titel);
    await e.getByLabel('Partner suchen').fill(suche);
    await tippen(this, e.getByRole('button', { name: treffer, exact: true }));
  },
);

Then(
  /^ist die Partnersuche beim Eintrag «([^»]+)» mit Info-Hinweis ohne Layoutfehler$/,
  async function (titel) {
    const karte = eintrag(this, titel);
    const feld = karte.getByLabel('Partner suchen', { exact: true });
    const info = karte.getByRole('button', { name: 'Hinweis zu «Partner suchen»', exact: true });
    const kennungen = (await feld.getAttribute('aria-describedby')).split(' ');
    assert.equal(kennungen.length, 2);
    assert.match(await karte.locator(`[id="${kennungen[1]}"]`).innerText(), /Papeterie Muster AG/);
    const blase = karte.locator(`[id="${kennungen[0]}"]`);
    assert.equal(await blase.isVisible(), false);
    await info.focus();
    await blase.waitFor({ state: 'visible' });
    await info.click();
    await blase.waitFor({ state: 'hidden' });
    await feld.focus();
    await info.focus();
    await blase.waitFor({ state: 'visible' });
    assert.equal(await blase.innerText(), 'Mindestens 2 Zeichen; höchstens 20 Treffer.');
    const bildordner = process.env.EINGANGSKORB_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      for (const [schema, farbschema] of [
        ['hell', 'light'],
        ['dunkel', 'dark'],
      ]) {
        await this.seite.emulateMedia({ colorScheme: farbschema });
        if (!(await blase.isVisible())) {
          await feld.focus();
          await info.focus();
        }
        await blase.waitFor({ state: 'visible' });
        const befunde = await axeBefunde(this.seite, null);
        assert.deepEqual(befunde, [], `${schema}, ${breite}px: ${JSON.stringify(befunde)}`);
        if (bildordner) {
          await this.seite.screenshot({
            path: join(bildordner, `partnersuche-${breite}-${schema}.png`),
            fullPage: true,
          });
        }
      }
    }
  },
);

When(
  /^ich beim Eintrag «([^»]+)» «([^»]+)» mit der Tastatur wähle$/,
  async function (titel, knopf) {
    const ziel = eintrag(this, titel).getByRole('button', { name: knopf, exact: true });
    await ziel.waitFor();
    await perTabErreichen(this.seite, ziel);
    await this.seite.keyboard.press('Enter');
  },
);

Then(/^zeigt der Eingangskorb (\d+) (?:Eintrag|Einträge)$/, async function (anzahl) {
  await this.seite.waitForFunction(
    (erwartet) => document.querySelectorAll('[data-test=eintrag]').length === erwartet,
    Number(anzahl),
  );
});

Then(
  /^zeigt der Eintrag «([^»]+)» den Probelaufvorschlag dauerhaft als «Probe»$/,
  async function (titel) {
    const karte = eintrag(this, titel);
    await karte.locator('[data-test=probe-marker]').getByText('Probe', { exact: true }).waitFor();
  },
);

Then(
  /^sind beim Probe-Eintrag «([^»]+)» Art und Belegdatum nicht vorbelegt$/,
  async function (titel) {
    const karte = eintrag(this, titel);
    assert.equal(await karte.locator('select[id$="-art"]').inputValue(), '');
    assert.equal(await karte.locator('input[id$="-datum"]').inputValue(), '');
  },
);

Then(
  /^ist die Probenbewertung bei 375 und 1280 px in beiden Farbschemata barrierefrei$/,
  { timeout: 120_000 },
  async function () {
    const bildordner = process.env.EINGANGSKORB_BILDER;
    if (bildordner) await mkdir(bildordner, { recursive: true });
    for (const breite of [375, 1280]) {
      await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
      await this.seite.waitForFunction((viewport) => {
        const navigation = document.querySelector('mat-sidenav');
        return (
          navigation &&
          !navigation.classList.contains('mat-drawer-animating') &&
          (viewport < 960
            ? !navigation.classList.contains('mat-drawer-opened')
            : navigation.classList.contains('mat-drawer-opened'))
        );
      }, breite);
      await this.seite.locator('mat-sidenav-content').evaluate((element) => element.scrollTo(0, 0));
      for (const [schema, farbschema] of [
        ['hell', 'light'],
        ['dunkel', 'dark'],
      ]) {
        await farbschemaSetzen(this.seite, farbschema);
        const ueberlauf = await this.seite.evaluate(() =>
          [document.documentElement, document.querySelector('mat-sidenav-content')].some(
            (element) => element.scrollWidth > element.clientWidth,
          ),
        );
        assert.equal(ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
        assert.deepEqual(await axeBefunde(this.seite), []);
        if (bildordner) {
          await this.seite.screenshot({
            path: join(bildordner, `eingangskorb-probe-${breite}-${schema}.png`),
            fullPage: true,
            animations: 'disabled',
          });
        }
      }
    }
    await this.seite.setViewportSize({ width: 375, height: 812 });
    await farbschemaSetzen(this.seite, 'light');
  },
);

Then('ist die Probenbewertung unvollständig', async function () {
  await this.seite.locator('[data-test=probe-unvollstaendig]').waitFor();
});

Then('hat die Attrappe die Probenbewertungen je Feld erhalten', function () {
  const bewertungen = this.archiv.aktionen.at(-1)?.body?.probeBewertungen;
  assert.ok(bewertungen && typeof bewertungen === 'object');
  assert.equal(bewertungen.art, 'UNVERAENDERT');
  assert.equal(bewertungen.datum, 'UNVERAENDERT');
  assert.equal(bewertungen.partnerName, 'NICHT_ANWENDBAR');
});

Then('gehören die gesendeten Bewertungen zur ursprünglichen Probe-Art', function () {
  const body = this.archiv.aktionen.at(-1)?.body;
  assert.equal(body.art, 'QUITTUNG');
  assert.ok(Object.hasOwn(body.probeBewertungen, 'zusatz.probeFeld'));
  assert.ok(Object.hasOwn(body.probeBewertungen, 'klassifikationen.probeKlasse'));
  assert.ok(!Object.hasOwn(body.probeBewertungen, 'zusatz.anderesFeld'));
  assert.ok(!Object.hasOwn(body.probeBewertungen, 'klassifikationen.andereKlasse'));
});

Then('hat die Bestätigung keine Probenbewertungen', function () {
  const body = this.archiv.aktionen.at(-1)?.body;
  assert.ok(body && !Object.hasOwn(body, 'probeBewertungen'));
});

Then(/^zeigt der Eingangskorb nur den Probe-Eintrag «([^»]+)»$/, async function (sichtbar) {
  const verborgen = sichtbar === 'Probe UriNet' ? 'Probe VHF' : 'Probe UriNet';
  await eintrag(this, sichtbar).locator('[data-test=probe-marker]').waitFor();
  assert.equal(
    await eintrag(this, verborgen).count(),
    0,
    `Fremder Probe-Eintrag «${verborgen}» sichtbar`,
  );
});

Then(/^zeigt der Eintrag «([^»]+)» ein Vorschaubild$/, async function (titel) {
  const bild = eintrag(this, titel).locator('img[data-test=vorschau]');
  await bild.waitFor();
  await warten(
    () => bild.evaluate((img) => img.complete && img.naturalWidth > 0),
    'Vorschaubild nicht geladen',
  );
  assert.match((await bild.getAttribute('alt')) ?? '', new RegExp(titel));
});

Then(
  /^zeigt der Eintrag «([^»]+)» bei «([^»]+)» den Wert «([^»]+)» (mit|ohne) «bitte prüfen»$/,
  async function (titel, feld, wert, mitOhne) {
    const zeile = eintrag(this, titel)
      .locator('.zeile')
      .filter({ has: this.seite.locator('dt', { hasText: new RegExp(`^${feld}$`) }) });
    const text = (await zeile.locator('dd').innerText()).trim();
    assert.ok(text.startsWith(wert), `${feld}: ${text}`);
    assert.equal(text.includes('bitte prüfen'), mitOhne === 'mit', `${feld}: ${text}`);
  },
);

Then(/^zeigt der Eintrag «([^»]+)» den erkannten Partner «([^»]+)»$/, async function (titel, name) {
  const hinweis = eintrag(this, titel).locator('[data-test=partner-vorschlag]');
  assert.match(await hinweis.innerText(), new RegExp(`«${name}»`));
});

Then('zeigt die Karte den Beispieltext des Vorschlags', async function () {
  const text =
    '![Abbildung](https://example.invalid/bild.png) [Weitere Informationen](https://example.invalid/ziel)';
  const vorschlag = this.seite.locator('[data-test=partner-vorschlag]');
  await vorschlag.waitFor();
  assert.ok((await vorschlag.textContent())?.includes(text));
  this.kiTextZiel = vorschlag;
});

Then(/^zeigt der Eintrag «([^»]+)» den Fehlertext «([^»]+)»$/, async function (titel, text) {
  assert.equal(
    (await eintrag(this, titel).locator('[data-test=fehlertext]').innerText()).trim(),
    text,
  );
});

Then(/^zeigt der Eintrag «([^»]+)» nur die Aktionen «(.*)»$/, async function (titel, liste) {
  const knoepfe = eintrag(this, titel).locator('[data-test=aktionen] button');
  const namen = (await knoepfe.allInnerTexts()).map((t) => t.trim());
  assert.deepEqual(namen, liste ? liste.split(', ') : []);
});

Then(/^zeigt der Eintrag «([^»]+)» den Hinweis «([^»]+)»$/, async function (titel, text) {
  await eintrag(this, titel).getByText(text, { exact: true }).waitFor();
});

Then(
  /^zeigt der Eintrag «([^»]+)» die Warnung zur Belegnummer mit Verweis auf «([^»]+)»$/,
  async function (titel, ziel) {
    const warnung = eintrag(this, titel).locator('[data-test=warnung-belegnummer]');
    assert.match(await warnung.innerText(), /gleicher Belegnummer/);
    const link = warnung.getByRole('link', { name: 'Vorhandenes Dokument öffnen' });
    assert.equal(await link.getAttribute('href'), ziel);
    assert.equal(
      await eintrag(this, titel)
        .getByRole('button', { name: 'Bestätigen', exact: true })
        .isEnabled(),
      true,
    );
  },
);

Then('scrollt die Seite nicht horizontal', async function () {
  const breiten = await this.seite.evaluate(() => ({
    scroll: document.documentElement.scrollWidth,
    sichtbar: document.documentElement.clientWidth,
  }));
  assert.ok(
    breiten.scroll <= breiten.sichtbar,
    `scrollWidth ${breiten.scroll} > clientWidth ${breiten.sichtbar}`,
  );
});

async function aktionPruefen(welt, titel, was, felder = {}) {
  const aktion = { bestätigt: 'bestaetigen', verworfen: 'verwerfen', wiederholt: 'wiederholen' }[
    was
  ];
  const archivierungFehler =
    welt.letzteEingangskorbAktion?.titel === titel &&
    welt.letzteEingangskorbAktion.status === 'ARCHIVIERUNG_FEHLER';
  const erfolg = {
    bestätigt: `«${titel}» bestätigt, wird archiviert.`,
    verworfen: `«${titel}» verworfen.`,
    wiederholt: archivierungFehler
      ? `Archivierung von «${titel}» wird wiederholt.`
      : `«${titel}» wird erneut verarbeitet.`,
  }[was];
  await welt.seite.locator('[data-test=meldung]').getByText(erfolg, { exact: true }).waitFor();
  const treffer = () =>
    welt.archiv.aktionen.find((a) => a.titel === titel && a.aktion === aktion && !a.abgelehnt);
  await warten(() => Boolean(treffer()), `«${titel}» nicht ${was}`);
  const { body, ifMatch } = treffer();
  assert.equal(ifMatch, '"1"');
  for (const [feld, wert] of Object.entries(felder)) {
    assert.equal(String(body?.[feld]), wert, feld);
  }
}

Then(/^hat das Archiv «([^»]+)» (bestätigt|verworfen|wiederholt)$/, async function (titel, was) {
  await aktionPruefen(this, titel, was);
});

Then(/^hat das Archiv «([^»]+)» neu angefordert$/, async function (titel) {
  await this.seite
    .locator('[data-test=meldung]')
    .getByText(`Für «${titel}» wird ein Online-Vorschlag angefordert.`, { exact: true })
    .waitFor();
  await warten(
    () =>
      this.archiv.aktionen.some(
        (aktion) => aktion.titel === titel && aktion.aktion === 'ki-vorschlag' && !aktion.abgelehnt,
      ),
    `KI-Vorschlag für «${titel}» nicht angefordert`,
  );
});

Then(
  /^hat das Archiv «([^»]+)» (bestätigt|verworfen|wiederholt) mit:$/,
  async function (titel, was, tabelle) {
    await aktionPruefen(this, titel, was, tabelle.rowsHash());
  },
);

Then(/^hat das Archiv nichts (?:bestätigt|verworfen)$/, function () {
  assert.deepEqual(
    this.archiv.aktionen.filter((a) => !a.abgelehnt),
    [],
  );
});

Then(/^habe ich dafür höchstens (\d+) Mal getippt$/, function (anzahl) {
  assert.ok(this.tipps <= Number(anzahl), `${this.tipps} Tipps`);
});

Then(
  /^ist beim Eintrag «([^»]+)» das Feld «([^»]+)» als ungültig markiert$/,
  async function (titel, feld) {
    // nur Eingabefelder: Das Formular selbst heisst «Angaben zu «Ohne Titel · …»» und enthielte «Titel»
    const element = eintrag(this, titel)
      .getByLabel(feld)
      .and(this.seite.locator('input, select, textarea'));
    await warten(
      async () => (await element.getAttribute('aria-invalid')) === 'true',
      `«${feld}» nicht ungültig`,
    );
  },
);

Then(/^steht der Fokus auf «([^»]+)»$/, async function (name) {
  await warten(
    () =>
      this.seite.evaluate((n) => {
        const el = document.activeElement;
        const label = el?.id ? document.querySelector(`label[for="${el.id}"]`)?.textContent : null;
        return (label ?? el?.textContent ?? '').replace('*', '').trim() === n;
      }, name),
    `Fokus nicht auf «${name}»`,
  );
});

Then(/^zeigt die Navigation den Eingangskorb-Zähler «(\d+)»$/, async function (anzahl) {
  const zaehler = this.seite.locator('[data-test=eingangskorb-zaehler]');
  await warten(
    async () =>
      (await zaehler.count()) === 1 && (await zaehler.textContent())?.trim() === String(anzahl),
    `Zähler nicht ${anzahl}`,
  );
  const vorgelesen = await this.seite
    .locator('.punkt', { has: zaehler })
    .locator('.nur-screenreader')
    .textContent();
  assert.match(vorgelesen ?? '', new RegExp(anzahl));
});

Then(
  /^zeigt der Eintrag «([^»]+)» den Dateinamen als Platzhalter statt eines Titels$/,
  async function (name) {
    const karte = eintrag(this, name);
    await platzhalterPruefen(karte.locator('h2'), name);
    await karte
      .getByRole('heading', { name: `Ohne Titel, Dateiname ${name}`, exact: true, level: 2 })
      .waitFor();
  },
);

Then(
  /^zeigt der Eintrag mit dem Fehlertext «([^»]+)» den Titel «([^»]+)» ohne Platzhalter$/,
  async function (fehler, titel) {
    const karte = karten(this).filter({ hasText: fehler });
    assert.equal((await karte.locator('h2').innerText()).trim(), titel);
    assert.equal(await karte.locator('[data-test=titel-platzhalter]').count(), 0);
  },
);

Then(/^ist beim Eintrag «([^»]+)» das Feld «([^»]+)» leer$/, async function (titel, feld) {
  assert.equal(await eintrag(this, titel).getByLabel(feld, { exact: true }).inputValue(), '');
});

/** Weitergeleitete Bestätigungen des Dokuments mit diesem Dateinamen an das echte Archiv. */
const bestaetigungen = (welt, name) =>
  welt.weiterleitung.anfragen.filter(
    (a) =>
      a.methode === 'POST' &&
      a.pfad === `/api/v1/dokumente/${echteDokumente(welt).get(name)}/bestaetigen` &&
      a.status !== undefined,
  );

Then(
  /^hat das Archiv den Eintrag mit dem Dateinamen «([^»]+)» ohne Titel bestätigt$/,
  async function (name) {
    const treffer = () =>
      this.weiterleitung
        ? bestaetigungen(this, name).find((a) => a.status === 202)
        : this.archiv.aktionen.find(
            (a) => a.dateiname === name && a.aktion === 'bestaetigen' && !a.abgelehnt,
          );
    await warten(() => Boolean(treffer()), `«${name}» nicht bestätigt`);
    const { body } = treffer();
    assert.equal(body.titel ?? null, null, JSON.stringify(body));
    assert.ok(!JSON.stringify(body).includes(name), JSON.stringify(body));
  },
);

// Die Meldung isoliert den Dateinamen mit FSI … PDI (U+2068, U+2069), damit Schrift von rechts nach links den Satz
// nicht umdreht; im Szenario steht der Name ohne die unsichtbaren Zeichen.
Then(/^sehe ich die Meldung «(.+)» mit isoliertem Dateinamen$/, async function (text) {
  const erwartet = text.replace(/ · ([^»]+)»/, ' · \u2068$1\u2069»');
  assert.notEqual(erwartet, text, 'kein Dateiname im Platzhalter');
  await this.seite.getByText(erwartet, { exact: true }).waitFor();
});

Then('kündigt die Eingangskorb-Statusmeldung die Online-Anforderung an', async function () {
  const meldung = this.seite.locator('[data-test=meldung]');
  await meldung
    .getByText('Für «Ohne lokale Klassierung» wird ein Online-Vorschlag angefordert.', {
      exact: true,
    })
    .waitFor();
  assert.equal(await meldung.getAttribute('role'), 'status');
  for (const schema of ['light', 'dark']) {
    await this.seite.setViewportSize({ width: 320, height: 800 });
    await farbschemaSetzen(this.seite, schema);
    assert.deepEqual(await axeBefunde(this.seite), [], `320px ${schema}`);
  }
});

When(/^ich beim Eintrag «([^»]+)» die Art «([^»]+)» wähle$/, async function (titel, art) {
  // Das Pflichtfeld trägt « *» im Label; ein Label «Art» ohne exact träfe auch «Partner suchen»
  await eintrag(this, titel)
    .getByLabel(/^Art( \*)?$/)
    .selectOption({ label: art });
});

// Req 8.3: Der Platzhalter füllt kein Pflichtfeld; die PWA sendet weder Titel noch Dateinamen, das Archiv lehnt ab.
Then(
  /^hat das Archiv das Bestätigen von «([^»]+)» ohne Titel abgelehnt, weil «([^»]+)» fehlt$/,
  async function (name, feld) {
    await warten(
      () => bestaetigungen(this, name).some((a) => a.antwort !== undefined),
      `«${name}» nicht beantwortet`,
    );
    const [{ status, body, antwort }] = bestaetigungen(this, name);
    assert.equal(status, 422, JSON.stringify(antwort));
    assert.equal(antwort.fehlercode, 'PFLICHTFELD_FEHLT', JSON.stringify(antwort));
    assert.ok(antwort.felder.includes(feld), JSON.stringify(antwort));
    assert.equal(body.titel ?? null, null, JSON.stringify(body));
    assert.ok(!JSON.stringify(body).includes(name), JSON.stringify(body));
  },
);

// Listenfelder (Arrays) im Zusatz-Schema der Art (Spec 03, 3.1: Geschäftsstelle bestätigt im Eingangskorb)
Given(
  /^das Archiv kennt die Dokumentart «([^»]+)» mit dem Pflichtfeld «([^»]+)» als Mehrfachauswahl «([^»]+)» mit den Beschriftungen «([^»]+)»$/,
  function (name, feld, werte, texte) {
    const roh = werte.split(', ');
    const beschriftungen = texte.split(', ');
    assert.equal(
      beschriftungen.length,
      roh.length,
      'Beschriftungen und Werte passen nicht zusammen',
    );
    this.archiv.arten.push({
      code: name.toUpperCase(),
      name,
      gruppen: [],
      // Wie im Seed vhf-gsk: Das Pflichtfeld steht nur im Schema unter `required`, nicht in `pflichtfelder`.
      pflichtfelder: ['titel'],
      zusatzSchema: {
        type: 'object',
        properties: {
          [feld]: {
            type: 'array',
            items: { type: 'string', enum: roh },
            // Wie im Seed vhf-gsk: Anzeigetexte je Wert; gespeichert und gesendet wird der Rohwert.
            'x-labels': Object.fromEntries(roh.map((w, i) => [w, beschriftungen[i]])),
            minItems: 1,
            uniqueItems: true,
          },
        },
        required: [feld],
        additionalProperties: false,
      },
      vertraulichkeit: 'NORMAL',
      gesetzlichePflicht: false,
      aktiv: true,
    });
  },
);

const auswahl = (welt, titel, feld) =>
  eintrag(welt, titel).getByRole('group', { name: new RegExp(`^${feld}`) });

When(
  /^ich beim Eintrag «([^»]+)» im Feld «([^»]+)» «([^»]+)» ankreuze$/,
  async function (titel, feld, wert) {
    await tippen(
      this,
      auswahl(this, titel, feld).getByRole('checkbox', { name: wert, exact: true }),
    );
  },
);

When(
  /^ich beim Eintrag «([^»]+)» im Feld «([^»]+)» «([^»]+)» mit der Tastatur ankreuze$/,
  async function (titel, feld, wert) {
    const box = auswahl(this, titel, feld).getByRole('checkbox', { name: wert, exact: true });
    await box.focus();
    await this.seite.keyboard.press('Space');
  },
);

Then(
  /^ist beim Eintrag «([^»]+)» im Feld «([^»]+)» «([^»]+)» angekreuzt$/,
  async function (titel, feld, wert) {
    assert.ok(
      await auswahl(this, titel, feld)
        .getByRole('checkbox', { name: wert, exact: true })
        .isChecked(),
    );
  },
);

Then(
  /^ist beim Eintrag «([^»]+)» die Auswahl «([^»]+)» als ungültig markiert$/,
  async function (titel, feld) {
    const box = auswahl(this, titel, feld).getByRole('checkbox').first();
    await warten(
      async () => (await box.getAttribute('aria-invalid')) === 'true',
      `Auswahl «${feld}» nicht ungültig`,
    );
  },
);

Then(
  /^hat das Archiv für «([^»]+)» die Zusatzangabe «([^»]+)» als Liste «([^»]+)» gespeichert und bestätigt$/,
  async function (titel, feld, werte) {
    await this.seite
      .locator('[data-test=meldung]')
      .getByText(`«${titel}» bestätigt, wird archiviert.`, { exact: true })
      .waitFor();
    const aktion = (name) => () =>
      this.archiv.aktionen.find((a) => a.titel === titel && a.aktion === name && !a.abgelehnt);
    await warten(() => Boolean(aktion('bestaetigen')()), `«${titel}» nicht bestätigt`);
    const aendern = aktion('aendern')();
    assert.ok(aendern, 'Zusatzangaben nicht gespeichert');
    assert.deepEqual(aendern.body.zusatz[feld], werte.split(', '));
    assert.equal(aendern.ifMatch, '"1"');
    // das Bestätigen folgt auf die gespeicherte Version
    assert.equal(aktion('bestaetigen')().ifMatch, '"2"');
  },
);
