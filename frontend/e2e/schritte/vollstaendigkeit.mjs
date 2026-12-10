import { Given, Then } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { basisUrl } from '../hilfen/keycloak-attrappe.mjs';
import { backend, echtesToken, exportAbarbeiten } from '../hilfen/echtes-backend.mjs';
import { ohneUeberlaufUndAxe } from './mein-konto.mjs';

const origin = new URL(basisUrl).origin;
const schluessel = 'a'.repeat(64);

Given('die Vollständigkeits-Schnittstelle ist eine Attrappe', async function () {
  this.vollstaendigkeit = { grund: null, anfragen: [] };
  await this.seite.route((url) => url.origin === origin && url.pathname.startsWith('/api/v1/vollstaendigkeit'),
    async (route) => {
      const anfrage = route.request();
      const url = new URL(anfrage.url());
      this.vollstaendigkeit.anfragen.push(anfrage.method());
      if (!(await anfrage.headerValue('authorization'))?.startsWith('Bearer ')) {
        return route.fulfill({ status: 401 });
      }
      if (anfrage.method() === 'GET') {
        return route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({
            geschaeftsjahr: Number(url.searchParams.get('geschaeftsjahr')),
            bestand: { quellenOffen: 1, eingangskorbSichtbar: 0, eingangskorbVollstaendigEinsehbar: true,
              stapelAngehalten: 0 },
            vollstaendig: false,
            nichtVollstaendigGeprueft: false,
            kategorien: [{ regel: 'probe', art: 'TEST', luecken: [
              { schluessel, wert: '2003-02', begruendung: this.vollstaendigkeit.grund },
            ] }],
          }),
        });
      }
      if (anfrage.method() === 'PUT') {
        const text = anfrage.postDataJSON().text;
        this.vollstaendigkeit.grund = { text, benutzer: 'test', zeit: '2026-01-01T00:00:00Z' };
        return route.fulfill({ status: 204 });
      }
      if (anfrage.method() === 'DELETE') {
        this.vollstaendigkeit.grund = null;
        return route.fulfill({ status: 204 });
      }
      return route.fallback();
    });
});

Then('sehe ich die synthetische Lücke und kann sie begründen und zurückziehen', async function () {
  await this.seite.getByText('2003-02', { exact: true }).waitFor();
  await this.seite.getByRole('button', { name: 'Begründen', exact: true }).click();
  await this.seite.getByLabel('Begründung', { exact: true }).fill('Synthetischer Grund');
  await this.seite.getByRole('button', { name: 'Begründung speichern', exact: true }).click();
  await this.seite.getByText('Synthetischer Grund', { exact: true }).waitFor();
  await this.seite.getByRole('button', { name: 'Begründung zurückziehen', exact: true }).click();
  await this.seite.getByRole('button', { name: 'Ja, zurückziehen', exact: true }).click();
  await this.seite.getByRole('button', { name: 'Begründen', exact: true }).waitFor();
  assert.deepEqual(this.vollstaendigkeit.anfragen.filter((m) => m !== 'GET'), ['PUT', 'DELETE']);
});

Then('ist die Seite «Vollständigkeit» ohne Überlauf und Sichtbefund', async function () {
  await ohneUeberlaufUndAxe(this, 'vollstaendigkeit', process.env.VOLLSTAENDIGKEIT_BILDER);
});

Then('zeigt der Jahresexport die Berichtsdateien ohne Überlauf und Sichtbefund', async function () {
  await this.seite.getByText('Inhalt des ZIP', { exact: true }).click();
  await this.seite.getByText('vollstaendigkeit.json und vollstaendigkeit.pdf', { exact: true }).waitFor();
  await ohneUeberlaufUndAxe(this, 'jahresexport', process.env.VOLLSTAENDIGKEIT_BILDER);
});

Then('kann ich die synthetische Lücke nur lesen', async function () {
  await this.seite.getByText('2003-02', { exact: true }).waitFor();
  assert.equal(await this.seite.getByRole('button', { name: 'Begründen', exact: true }).count(), 0);
});

Then('hat die PWA den Vollständigkeitsbericht nicht abgerufen', function () {
  assert.deepEqual(this.vollstaendigkeit.anfragen, []);
});

Then('zeigt die Berichtsseite das Geschäftsjahr {int} aus dem Archiv', async function (jahr) {
  await this.seite.getByRole('heading', { name: 'Vollständigkeit', exact: true }).waitFor();
  await this.seite.getByLabel('Geschäftsjahr', { exact: true }).fill(String(jahr));
  const antwort = this.seite.waitForResponse((response) =>
    response.url().includes(`/api/v1/vollstaendigkeit?geschaeftsjahr=${jahr}`) && response.status() === 200);
  await this.seite.getByRole('button', { name: 'Bericht anzeigen', exact: true }).click();
  await antwort;
  await this.seite.getByText('Offene Quellen', { exact: true }).waitFor();
  assert.equal(await this.seite.getByRole('alert').count(), 0);
});

Then('der echte Jahresexport {int} enthält JSON und PDF des Vollständigkeitsberichts', async function (jahr) {
  const headers = { authorization: `Bearer ${await echtesToken('inhaber', 'urinet')}` };
  const angefordert = await fetch(`${backend().api}/api/v1/exporte`, {
    method: 'POST',
    headers: { ...headers, 'content-type': 'application/json' },
    body: JSON.stringify({ geschaeftsjahr: jahr }),
  });
  const antworttext = await angefordert.text();
  assert.equal(angefordert.status, 202, antworttext);
  const { id } = JSON.parse(antworttext);
  assert.ok(id, 'Export-ID fehlt');
  await exportAbarbeiten(id);
  const abruf = await fetch(`${backend().api}/api/v1/exporte/${id}`, { headers });
  assert.equal(abruf.status, 200);
  const exportiert = await abruf.json();
  assert.equal(exportiert.status, 'FERTIG');
  const heruntergeladen = await fetch(exportiert.url);
  assert.equal(heruntergeladen.status, 200);
  const zip = Buffer.from(await heruntergeladen.arrayBuffer());
  const ende = zip.lastIndexOf(Buffer.from([0x50, 0x4b, 0x05, 0x06]));
  assert.ok(ende >= 0, 'ZIP-Endverzeichnis fehlt');
  const anzahl = zip.readUInt16LE(ende + 10);
  let position = zip.readUInt32LE(ende + 16);
  const dateien = new Map();
  for (let i = 0; i < anzahl; i++) {
    assert.equal(zip.readUInt32LE(position), 0x02014b50, 'ZIP-Zentralverzeichnis ungültig');
    const laenge = zip.readUInt16LE(position + 28);
    const name = zip.subarray(position + 46, position + 46 + laenge).toString('utf8');
    dateien.set(name, zip.readUInt32LE(position + 24));
    position += 46 + laenge + zip.readUInt16LE(position + 30) + zip.readUInt16LE(position + 32);
  }
  for (const name of ['vollstaendigkeit.json', 'vollstaendigkeit.pdf']) {
    assert.ok(dateien.get(name) > 0, `${name} fehlt oder ist leer`);
  }
});
