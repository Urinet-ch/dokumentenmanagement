import assert from 'node:assert/strict';
import { mkdtempSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { afterEach, test } from 'node:test';
import { pruefeScannerWorker } from './pruefe-scanner-worker.mjs';

const verzeichnisse = [];

function buildMit(...dateien) {
  const verzeichnis = mkdtempSync(join(tmpdir(), 'scanner-worker-'));
  verzeichnisse.push(verzeichnis);
  for (const datei of dateien) {
    const pfad = join(verzeichnis, datei);
    mkdirSync(dirname(pfad), { recursive: true });
    writeFileSync(pfad, 'bundle');
  }
  return verzeichnis;
}

afterEach(() => {
  for (const verzeichnis of verzeichnisse.splice(0)) {
    rmSync(verzeichnis, { recursive: true, force: true });
  }
});

test('Production-Build enthält genau einen Scanner-Worker im Route-Muster', () => {
  assert.doesNotThrow(() =>
    pruefeScannerWorker(buildMit('main-ABC123.js', 'worker-OTI2IWZW.js', 'ngsw-worker.js')),
  );
});

test('Production-Build ohne oder mit mehreren passenden Workern schlägt fehl', () => {
  assert.throws(
    () => pruefeScannerWorker(buildMit('main-ABC123.js')),
    /genau ein Scanner-Worker-Bundle/,
  );
  assert.throws(
    () => pruefeScannerWorker(buildMit('worker-OTI2IWZW.js', 'worker-ABCD1234.js')),
    /genau ein Scanner-Worker-Bundle/,
  );
});

test('Production-Build schlägt fehl, wenn ein Worker die Route nicht mehr erfüllt', () => {
  assert.throws(
    () => pruefeScannerWorker(buildMit('worker-basic.min.js')),
    /genau ein Scanner-Worker-Bundle/,
  );
});

test('ein Worker-Bundle in einem Unterverzeichnis entspricht der Root-Route nicht', () => {
  assert.throws(
    () => pruefeScannerWorker(buildMit('assets/worker-OTI2IWZW.js')),
    /genau ein Scanner-Worker-Bundle/,
  );
});

test('Service Worker hält nur Dateien der App vor, keine Antworten der Schnittstelle', () => {
  const ngsw = JSON.parse(readFileSync(new URL('../ngsw-config.json', import.meta.url), 'utf8'));
  assert.deepEqual(ngsw.dataGroups ?? [], []);
  for (const gruppe of ngsw.assetGroups) {
    assert.deepEqual(gruppe.resources.urls ?? [], [], gruppe.name);
  }
  assert.ok(ngsw.navigationUrls.includes('!/api/**'));
});
