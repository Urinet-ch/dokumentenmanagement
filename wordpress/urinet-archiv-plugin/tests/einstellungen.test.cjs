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

async function chatMeldung(antwort) {
  const browser = await chromium.launch();
  try {
    const seite = await browser.newPage();
    await seite.setContent(`
      <section data-urinet-chatbot>
        <textarea data-urinet-chat-frage>Synthetische Frage</textarea>
        <button type="button" data-urinet-chat-senden>Fragen</button>
        <div data-urinet-chat-ausgabe></div>
      </section>`);
    await seite.evaluate((inhalt) => {
      window.urinetArchivChatbot = { url: 'https://example.invalid/chat', dokumentUrl: 'https://example.invalid/' };
      window.fetch = async () => ({ ok: false, status: 429, json: async () => JSON.parse(inhalt) });
    }, antwort);
    await seite.addScriptTag({ path: join(__dirname, '../assets/chatbot.js') });
    await seite.getByRole('button', { name: 'Fragen' }).click();
    const ausgabe = seite.locator('[data-urinet-chat-ausgabe]');
    await seite.waitForFunction(() => !document.querySelector('[data-urinet-chat-ausgabe]').textContent.includes('gesucht'));
    assert.equal(await ausgabe.locator('b').count(), 0);
    return await ausgabe.textContent();
  } finally {
    await browser.close();
  }
}

test('Chat zeigt die Meldung des Plugins als Text', async () => {
  assert.equal(await chatMeldung('{"message":"<b>Der Chatbot ist ausgelastet</b>"}'), '<b>Der Chatbot ist ausgelastet</b>');
});

test('Chat zeigt ohne lesbare Meldung den festen Text', async () => {
  assert.match(await chatMeldung('kein JSON'), /momentan nicht verfügbar/);
});
