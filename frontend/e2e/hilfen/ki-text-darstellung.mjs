import assert from 'node:assert/strict';

const BEISPIEL_ADRESSE = 'https://example.invalid';
const NETZRUHE_MS = 500;
const MAX_NETZRUHE_WARTEZEIT_MS = 5_000;

export async function kiTextDarstellungBeobachten(welt) {
  const beobachtung = {
    anfragen: [],
    aktiveAnfragen: new Set(),
    letzteNetzaktivitaet: Date.now(),
    popups: [],
    startUrl: welt.seite.url(),
  };
  welt.seite.on('request', (request) => {
    beobachtung.aktiveAnfragen.add(request);
    beobachtung.letzteNetzaktivitaet = Date.now();
  });
  const anfrageBeendet = (request) => {
    beobachtung.aktiveAnfragen.delete(request);
    beobachtung.letzteNetzaktivitaet = Date.now();
  };
  welt.seite.on('requestfinished', anfrageBeendet);
  welt.seite.on('requestfailed', anfrageBeendet);
  await welt.kontext.route(`${BEISPIEL_ADRESSE}/**`, async (route) => {
    beobachtung.anfragen.push(route.request().url());
    await route.abort();
  });
  welt.seite.on('popup', (popup) => beobachtung.popups.push(popup));
  welt.kiTextBeobachtung = beobachtung;
}

function aufNetzruheWarten(seite, beobachtung) {
  return new Promise((resolve, reject) => {
    let ruheTimer;
    let zeitgrenzeTimer;

    const beenden = (fehler) => {
      clearTimeout(ruheTimer);
      clearTimeout(zeitgrenzeTimer);
      seite.off('request', anfrageGestartet);
      seite.off('requestfinished', netzruhePruefen);
      seite.off('requestfailed', netzruhePruefen);
      if (fehler) {
        reject(fehler);
      } else {
        resolve();
      }
    };

    const netzruhePruefen = () => {
      clearTimeout(ruheTimer);
      if (beobachtung.aktiveAnfragen.size > 0) {
        return;
      }
      const vergangen = Date.now() - beobachtung.letzteNetzaktivitaet;
      const verbleibend = Math.max(0, NETZRUHE_MS - vergangen);
      ruheTimer = setTimeout(() => {
        if (
          beobachtung.aktiveAnfragen.size === 0 &&
          Date.now() - beobachtung.letzteNetzaktivitaet >= NETZRUHE_MS
        ) {
          beenden();
        } else {
          netzruhePruefen();
        }
      }, verbleibend);
    };

    const anfrageGestartet = () => clearTimeout(ruheTimer);
    seite.on('request', anfrageGestartet);
    seite.on('requestfinished', netzruhePruefen);
    seite.on('requestfailed', netzruhePruefen);
    zeitgrenzeTimer = setTimeout(
      () => beenden(new Error('Innerhalb von 5 Sekunden trat keine Netzruhe ein.')),
      MAX_NETZRUHE_WARTEZEIT_MS,
    );
    netzruhePruefen();
  });
}

export async function kiTextDarstellungPruefen(welt, textElement) {
  const beobachtung = welt.kiTextBeobachtung;
  assert.ok(beobachtung, 'Die Textdarstellung wurde nicht beobachtet');
  await aufNetzruheWarten(welt.seite, beobachtung);
  assert.equal(await textElement.locator('*').count(), 0);
  assert.deepEqual(beobachtung.anfragen, []);
  assert.equal(beobachtung.popups.length, 0);
  assert.equal(welt.kontext.pages().length, 1);
  assert.notEqual(new URL(welt.seite.url()).hostname, 'example.invalid');
  if (beobachtung.startUrl !== 'about:blank') {
    assert.equal(welt.seite.url(), beobachtung.startUrl);
  }
}
