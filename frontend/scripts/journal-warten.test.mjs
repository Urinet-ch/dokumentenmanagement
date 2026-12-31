import { strict as assert } from 'node:assert';
import { EventEmitter } from 'node:events';
import { test } from 'node:test';
import { journalWarten } from '../e2e/hilfen/journal-warten.mjs';

test('beachtet vorhandene und spätere passende Journaleinträge', async () => {
  const ereignisse = new EventEmitter();
  const eintraege = ['vorhanden'];
  await journalWarten(ereignisse, () => eintraege.includes('vorhanden'), 'vorhanden');
  const warten = journalWarten(ereignisse, () => eintraege.includes('neu'), 'neu');
  let fertig = false;
  warten.then(() => (fertig = true));
  eintraege.push('anderer');
  ereignisse.emit('aenderung');
  await new Promise((weiter) => setImmediate(weiter));
  assert.equal(fertig, false, 'ein anderer Eintrag beendet das Warten nicht');
  eintraege.push('neu');
  ereignisse.emit('aenderung');
  await warten;
  assert.equal(ereignisse.listenerCount('aenderung'), 0);
});

test('bricht nach der Obergrenze ab und entfernt den Listener', async () => {
  const ereignisse = new EventEmitter();
  const warten = journalWarten(ereignisse, () => false, 'Eintrag fehlt', 20);
  const halteProzessOffen = setTimeout(() => {}, 100);
  try {
    await assert.rejects(warten, /Zeitüberschreitung: Eintrag fehlt/);
    assert.equal(ereignisse.listenerCount('aenderung'), 0);
  } finally {
    clearTimeout(halteProzessOffen);
  }
});
