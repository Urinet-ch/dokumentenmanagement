const { test } = require('node:test');
const assert = require('node:assert/strict');
const { join } = require('node:path');
const { chromium } = require('playwright');

async function mitEinstellungen(pruefen) {
  const browser = await chromium.launch();
  try {
    const seite = await browser.newPage();
    await seite.setContent(`
      <form id="urinet-archiv-formular">
        <input name="_wpnonce" value="nonce-probe">
        <input name="urinet_archiv_einstellungen[cache_minuten]" value="10">
        <input name="anderes_feld" value="probe">
        <button type="submit">Speichern</button>
      </form>
      <div id="urinet-archiv-meldung"></div>`);
    await seite.evaluate(() => {
      window.fetch = async (url, optionen) => {
        window.testAnfrage = { url, optionen };
        return { ok: false, json: async () => ({ success: false, data: { message: '<b>Prüfung</b>' } }) };
      };
    });
    await seite.addScriptTag({ path: join(__dirname, '../assets/einstellungen.js') });
    await seite.evaluate(() => document.dispatchEvent(new Event('DOMContentLoaded')));
    await seite.getByRole('button', { name: 'Speichern' }).click();
    await seite.waitForFunction(() => document.getElementById('urinet-archiv-meldung').textContent !== '');
    await pruefen(seite);
  } finally {
    await browser.close();
  }
}

test('Einstellungsanfrage enthält den Nonce und das feste Schema', async () => {
  await mitEinstellungen(async (seite) => {
    const anfrage = await seite.evaluate(() => window.testAnfrage.optionen);
    assert.equal(anfrage.method, 'POST');
    assert.equal(anfrage.credentials, 'same-origin');
    assert.deepEqual(JSON.parse(anfrage.body), { _wpnonce: 'nonce-probe', cache_minuten: '10' });
  });
});

test('Einstellungsmeldung bleibt Text', async () => {
  await mitEinstellungen(async (seite) => {
    const meldung = seite.locator('#urinet-archiv-meldung');
    assert.equal(await meldung.textContent(), '<b>Prüfung</b>');
    assert.equal(await meldung.locator('b').count(), 0);
  });
});
