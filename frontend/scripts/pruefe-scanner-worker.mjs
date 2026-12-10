import { readdirSync } from 'node:fs';
import { join, relative, sep } from 'node:path';

const SCANNER_WORKER_PFAD = /^\/worker-[A-Z0-9]+\.js$/;

function javascriptDateien(verzeichnis, basis = verzeichnis) {
  return readdirSync(verzeichnis, { withFileTypes: true }).flatMap((eintrag) => {
    const pfad = join(verzeichnis, eintrag.name);
    if (eintrag.isDirectory()) {
      return javascriptDateien(pfad, basis);
    }
    return eintrag.isFile() && eintrag.name.endsWith('.js')
      ? [relative(basis, pfad).split(sep).join('/')]
      : [];
  });
}

export function pruefeScannerWorker(verzeichnis) {
  const bundles = javascriptDateien(verzeichnis);
  const workerBundles = bundles.filter((pfad) => /^worker-[^.]+\.js$/.test(pfad));
  const passendeBundles = bundles.filter((pfad) => SCANNER_WORKER_PFAD.test(`/${pfad}`));

  if (
    workerBundles.length !== 1 ||
    passendeBundles.length !== 1 ||
    workerBundles[0] !== passendeBundles[0]
  ) {
    throw new Error(
      `Production-Build muss genau ein Scanner-Worker-Bundle passend zu /worker-<HASH>.js enthalten; gefunden: ${workerBundles.length} Worker-Bundles, ${passendeBundles.length} passende Bundles.`,
    );
  }
}
