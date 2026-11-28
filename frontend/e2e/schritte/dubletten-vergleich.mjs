import { Given, Then } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { mkdir } from 'node:fs/promises';
import { join } from 'node:path';
import axe from 'axe-core';
import { dokumentAus } from '../hilfen/archiv-attrappe.mjs';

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
        ? { id: 'vergleich-1', dokumentId: dokument.id, kandidatId: kandidat.id, stufe: 'SICHER' }
        : { dokumentId: dokument.id, hinweis: 'nicht sichtbar' }],
    }),
  );
  await welt.seite.route(`**/api/v1/dokumente/${kandidat.id}**`, (route) => {
    if (new URL(route.request().url()).pathname.endsWith('/vorschau')) {
      return route.fulfill({ contentType: 'image/png', body: PNG });
    }
    return route.fulfill({ json: kandidat });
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

Then('ist der Dublettenvergleich bei 375 und 1280 px in beiden Farbschemata barrierefrei', async function () {
  await this.seite.addScriptTag({ content: axe.source });
  const bildordner = process.env.DUBLETTEN_BILDER;
  if (bildordner) await mkdir(bildordner, { recursive: true });
  for (const breite of [375, 1280]) {
    await this.seite.setViewportSize({ width: breite, height: breite === 375 ? 812 : 800 });
    await this.seite.waitForFunction((viewport) => {
      const navigation = document.querySelector('mat-sidenav');
      return navigation && !navigation.classList.contains('mat-drawer-animating')
        && (viewport < 960 || navigation.classList.contains('mat-drawer-opened'));
    }, breite);
    for (const [schema, farbschema] of [['hell', 'light'], ['dunkel', 'dark']]) {
      await this.seite.emulateMedia({ colorScheme: farbschema });
      const ergebnis = await this.seite.evaluate(async () => ({
        ueberlauf: [document.documentElement, document.querySelector('mat-sidenav-content')].some(
          (element) => element.scrollWidth > element.clientWidth,
        ),
        befunde: (await window.axe.run(document)).violations.map(({ id, nodes }) => ({
          id, targets: nodes.map((node) => node.target),
        })),
      }));
      assert.equal(ergebnis.ueberlauf, false, `${schema}, ${breite}px: waagrechter Bildlauf`);
      assert.deepEqual(ergebnis.befunde, [], `${schema}, ${breite}px: ${JSON.stringify(ergebnis.befunde)}`);
      if (bildordner) {
        await this.seite.screenshot({ path: join(bildordner, `dubletten-${breite}-${schema}.png`), fullPage: true });
        await this.seite.locator('app-dubletten-vergleich .vergleich').screenshot({
          path: join(bildordner, `vergleich-${breite}-${schema}.png`),
        });
      }
    }
  }
});
