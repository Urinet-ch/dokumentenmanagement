import { strict as assert } from 'node:assert';
import { EventEmitter } from 'node:events';
import { test } from 'node:test';
import { downloadWarten } from '../e2e/hilfen/download-warten.mjs';

test('nimmt einen während des Klicks bereits eingetroffenen Download', async () => {
  const download = {};
  const downloads = [];
  const ereignisse = new EventEmitter();
  ereignisse.on('download', (datei) => downloads.push(datei));
  ereignisse.emit('download', download);
  assert.equal(await downloadWarten(downloads, ereignisse, AbortSignal.timeout(100)), download);
});

test('wartet auf einen späteren Download und bricht ohne Ereignis ab', async () => {
  const download = {};
  const ereignisse = new EventEmitter();
  const ergebnis = downloadWarten([], ereignisse, AbortSignal.timeout(1_000));
  ereignisse.emit('download', download);
  assert.equal(await ergebnis, download);
  await assert.rejects(downloadWarten([], ereignisse, AbortSignal.abort()), { name: 'AbortError' });
});
