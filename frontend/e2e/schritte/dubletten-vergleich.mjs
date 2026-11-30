import { Given, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import axe from 'axe-core';
import { dokumentAus } from '../hilfen/archiv-attrappe.mjs';
import { DOKUMENTE } from '../hilfen/suche-attrappe.mjs';

const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNkYAAAAAYAAjCB0C8AAAAASUVORK5CYII=',
  'base64',
);

async function dublette(welt, sichtbar) {
  const dokument = dokumentAus({ titel: 'Synthetischer Beleg', art: 'QUITTUNG' }, 0);
  const kandidat = dokumentAus({ titel: 'Synthetische Kopie', art: 'QUITTUNG' }, 1);
  welt.archiv.eintraege = [dokument];
  await welt.seite.route('**/api/v1/dubletten?**', (route) =>
    route.fulfill({
      json: [sichtbar
        ? { id: 'vergleich-1', dokumentId: dokument.id, kandidatId: kandidat.id,
          entscheidDokumentId: dokument.id, entscheidKandidatId: kandidat.id, stufe: 'SICHER',
          regel: 'gleiche Belegnummer', vorschlag: 'FASSUNG' }
        : { dokumentId: dokument.id, hinweis: 'nicht sichtbar' }],
    }),
  );
  await welt.seite.route(`**/api/v1/dokumente/${kandidat.id}**`, (route) => {
    if (new URL(route.request().url()).pathname.endsWith('/vorschau')) {
      return route.fulfill({ contentType: 'image/png', body: PNG });
    }
    return route.fulfill({ json: kandidat });
  });
  await welt.seite.route('**/api/v1/dubletten/vergleich-1/entscheiden', (route) => {
    welt.dublettenentscheid = route.request().postDataJSON();
    return route.fulfill({ status: 204 });
  });
}

Given('eine synthetische sichtbare Dublette liegt im Eingangskorb', async function () {
  await dublette(this, true);
});

Given('eine synthetische unsichtbare Dublette liegt im Eingangskorb', async function () {
  await dublette(this, false);
});

Then('zeigt der Dublettenvergleich beide Dokumente und die Trefferstufe', async function () {
  const vergleich = this.seite.locator('app-dubletten-vergleich .vergleich');
  await vergleich.getByText('Synthetische Kopie', { exact: true }).waitFor();
  assert.match(await vergleich.innerText(), /sicher/i);
  assert.match(await vergleich.innerText(), /Synthetischer Beleg/);
  assert.equal(await vergleich.locator('.kachel').count(), 2);
  assert.equal(await vergleich.locator('img').count(), 2);
});

Then('zeigt der Dublettenvergleich nur den allgemeinen Hinweis', async function () {
  const vergleich = this.seite.locator('app-dubletten-vergleich .vergleich');
  await vergleich.getByText(/das Sie nicht sehen dürfen/).waitFor();
  assert.equal(await vergleich.locator('.kachel, a').count(), 0);
  assert.doesNotMatch(await vergleich.innerText(), /Synthetische Kopie|d-2/);
});

When('ich die Dublette als Fassung mit Grund verknüpfe', async function () {
  const vergleich = this.seite.locator('app-dubletten-vergleich .vergleich');
  await vergleich.getByText('Synthetische Kopie', { exact: true }).waitFor();
  await vergleich.getByLabel('Entscheid', { exact: true }).selectOption('FASSUNG');
  await vergleich.getByLabel(/Grund/).fill('Gleicher Beleg');
  await vergleich.getByRole('button', { name: 'Entscheid speichern' }).click();
});

Then('speichert das Archiv den Dublettenentscheid mit Grund', async function () {
  await this.seite.getByText('Der Dublettenentscheid wurde gespeichert.').waitFor();
  assert.deepEqual(this.dublettenentscheid, { aktion: 'FASSUNG', grund: 'Gleicher Beleg' });
});

Given('eine synthetische Fassung und ein Anhang sind verknüpft', function () {
  this.suche.beziehungen = [
    { vonId: DOKUMENTE[1].id, zuId: DOKUMENTE[0].id, typ: 'FASSUNG' },
    { vonId: DOKUMENTE[4].id, zuId: DOKUMENTE[0].id, typ: 'ANHANG' },
  ];
});

Then('zeigt die Dokumentansicht die verknüpfte Fassung und den Anhang', async function () {
  const beziehungen = this.seite.locator('app-dokument-beziehungen');
  await beziehungen.getByText('Fassung von', { exact: false }).first().waitFor();
  assert.equal(await beziehungen.getByRole('link').count(), 4);
  assert.match(await beziehungen.innerText(), /Anhang zu/);
});

async function pruefen(welt, name, selektor) {
  await welt.seite.addScriptTag({ content: axe.source });
  const bildordner = process.env.DUBLETTEN_BILDER;
  if (bildordner) await mkdir(bildordner, { recursive: true });
  for (const breite of [375, 1280]) {
    await welt.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
    await welt.seite.waitForFunction((viewport) => {
      const navigation = document.querySelector('mat-sidenav');
      const inhalt = document.querySelector('mat-sidenav-content');
      return navigation && !navigation.classList.contains('mat-drawer-animating')
        && (viewport < 960
          ? !navigation.classList.contains('mat-drawer-opened') && getComputedStyle(inhalt).marginLeft === '0px'
          : navigation.classList.contains('mat-drawer-opened'));
    }, breite);
    for (const [schema, farbschema] of [['hell', 'light'], ['dunkel', 'dark']]) {
      await welt.seite.emulateMedia({ colorScheme: farbschema });
      const ergebnis = await welt.seite.evaluate(async () => ({
        ueberlauf: [document.documentElement, document.querySelector('mat-sidenav-content')].some(
          (element) => element.scrollWidth > element.clientWidth,
        ),
        befunde: (await window.axe.run(document)).violations.map(({ id, nodes }) => ({
          id, targets: nodes.map((node) => node.target),
        })),
      }));
      if (bildordner) {
        await welt.seite.screenshot({ path: join(bildordner, `${name}-${breite}-${schema}.png`), fullPage: true });
      }
      assert.equal(ergebnis.ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
      assert.deepEqual(ergebnis.befunde, [], `${schema}, ${breite}px: ${JSON.stringify(ergebnis.befunde)}`);
      if (bildordner) {
        await welt.seite.locator(selektor).screenshot({
          path: join(bildordner, `${name}-ausschnitt-${breite}-${schema}.png`),
        });
      }
    }
  }
}

Then('ist der Dublettenvergleich bei 375 und 1280 px in beiden Farbschemata barrierefrei', async function () {
  await pruefen(this, 'dubletten', 'app-dubletten-vergleich .vergleich');
});

Then('ist die Dokumentansicht mit Verknüpfungen bei 375 und 1280 px in beiden Farbschemata barrierefrei', async function () {
  await pruefen(this, 'dokument', 'app-dokument-beziehungen');
});
