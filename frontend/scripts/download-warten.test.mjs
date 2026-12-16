import { strict as assert } from 'node:assert';
import { EventEmitter } from 'node:events';
import { test } from 'node:test';
import { downloadWarten } from '../e2e/hilfen/download-warten.mjs';

test('erfasst einen sofortigen Download ab dem Klick und ignoriert alte und fremde Downloads', async () => {
  const ereignisse = new EventEmitter();
  const alt = { name: 'alt' };
  const download = { name: 'neu' };
  ereignisse.emit('download', alt);
  const ergebnis = await downloadWarten(
    ereignisse,
    () => {
      ereignisse.emit('download', alt);
      ereignisse.emit('download', download);
    },
    (datei) => datei.name === 'neu',
    AbortSignal.timeout(100),
  );
  assert.equal(ergebnis, download);
  assert.equal(ereignisse.listenerCount('download'), 0);
});

test('wartet auf einen späteren Download und räumt bei Fehlern auf', async () => {
  const ereignisse = new EventEmitter();
  const download = {};
  const ergebnis = downloadWarten(
    ereignisse,
    () => {
      setImmediate(() => ereignisse.emit('download', download));
    },
    () => true,
    AbortSignal.timeout(1_000),
  );
  assert.equal(await ergebnis, download);
  await assert.rejects(
    downloadWarten(
      ereignisse,
      () => {},
      () => true,
      AbortSignal.abort(),
    ),
    { name: 'AbortError' },
  );
  await assert.rejects(
    downloadWarten(
      ereignisse,
      () => {
        throw new Error('Klick fehlgeschlagen');
      },
      () => true,
      AbortSignal.timeout(1_000),
    ),
    /Klick fehlgeschlagen/,
  );
  assert.equal(ereignisse.listenerCount('download'), 0);
});
