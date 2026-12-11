import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import { test } from 'node:test';
import {
  kiTextDarstellungBeobachten,
  kiTextDarstellungPruefen,
} from '../e2e/hilfen/ki-text-darstellung.mjs';

function weltErstellen() {
  const seite = new EventEmitter();
  seite.url = () => 'https://archiv.example.test/';
  const kontext = {
    pages: () => [seite],
    route: async (_muster, handler) => {
      kontext.routeHandler = handler;
    },
  };
  return { seite, kontext };
}

function textElementErstellen() {
  return { locator: () => ({ count: async () => 0 }) };
}

async function beispielAnfrageAusloesen(welt) {
  const request = { url: () => 'https://example.invalid/verzoegert' };
  welt.seite.emit('request', request);
  await welt.kontext.routeHandler({
    request: () => request,
    abort: async () => {},
  });
  welt.seite.emit('requestfailed', request);
}

test('Textprüfung wartet auf eine neue Netzruhe', async () => {
  const welt = weltErstellen();
  await kiTextDarstellungBeobachten(welt);
  await kiTextDarstellungPruefen(welt, textElementErstellen());
});

test('eine verzögerte Anfrage lässt die Textprüfung fehlschlagen', async () => {
  const welt = weltErstellen();
  await kiTextDarstellungBeobachten(welt);
  const anfrage = new Promise((resolve) => {
    setTimeout(() => resolve(beispielAnfrageAusloesen(welt)), 50);
  });
  const pruefung = kiTextDarstellungPruefen(welt, textElementErstellen());

  const [pruefErgebnis] = await Promise.allSettled([pruefung, anfrage]);
  assert.equal(pruefErgebnis.status, 'rejected');
  assert.ok(pruefErgebnis.reason instanceof assert.AssertionError);
  assert.deepEqual(welt.kiTextBeobachtung.anfragen, ['https://example.invalid/verzoegert']);
});
