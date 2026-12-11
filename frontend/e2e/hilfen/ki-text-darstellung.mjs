import assert from 'node:assert/strict';

const BEISPIEL_ADRESSE = 'https://example.invalid';

export async function kiTextDarstellungBeobachten(welt) {
  const beobachtung = { anfragen: [], popups: [], startUrl: welt.seite.url() };
  await welt.kontext.route(`${BEISPIEL_ADRESSE}/**`, async (route) => {
    beobachtung.anfragen.push(route.request().url());
    await route.abort();
  });
  welt.seite.on('popup', (popup) => beobachtung.popups.push(popup));
  welt.kiTextBeobachtung = beobachtung;
}

export async function kiTextDarstellungPruefen(welt, textElement) {
  const beobachtung = welt.kiTextBeobachtung;
  assert.ok(beobachtung, 'Die Textdarstellung wurde nicht beobachtet');
  await welt.seite.waitForLoadState('networkidle');
  assert.equal(await textElement.locator('*').count(), 0);
  assert.deepEqual(beobachtung.anfragen, []);
  assert.equal(beobachtung.popups.length, 0);
  assert.equal(welt.kontext.pages().length, 1);
  assert.notEqual(new URL(welt.seite.url()).hostname, 'example.invalid');
  if (beobachtung.startUrl !== 'about:blank') {
    assert.equal(welt.seite.url(), beobachtung.startUrl);
  }
}
