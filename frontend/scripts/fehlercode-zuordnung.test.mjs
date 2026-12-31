import assert from 'node:assert/strict';
import { readFile, readdir } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { test } from 'node:test';

const datei = (pfad) => fileURLToPath(new URL(pfad, import.meta.url));
const fehlercodeDatei = datei(
  '../../backend/src/main/java/ch/urinet/archiv/gemeinsam/domain/Fehlercode.java',
);
const texteDatei = datei('../src/app/gemeinsam/texte.de-CH.ts');
const frontendQuellen = datei('../src/app/');

const eigene = [
  'ANFRAGE_UNGUELTIG',
  'TRENNBLATT_UNGUELTIG',
  'NICHT_ERLAUBT',
  'STEP_UP_NOETIG',
  'ZWEITER_FAKTOR_NOETIG',
  'NICHT_GEFUNDEN',
  'API_TOKEN_ABGELAUFEN',
  'ZUGANG_NICHT_TAILNET',
  'STATUS_KONFLIKT',
  'KI_NICHT_FREIGEGEBEN',
  'LETZTER_INHABER',
  'BENUTZER_EXISTIERT',
  'BESTAETIGUNG_NOETIG',
  'BELEGNUMMER_VERGEBEN',
  'DUBLETTE_OFFEN',
  'DUBLETTE_PRUEFUNG_AUSSTEHEND',
  'FRIST_ABGELAUFEN',
  'DOKUMENTART_IN_GEBRAUCH',
  'KONFIGURATION_IN_GEBRAUCH',
  'KONFIGURATION_VERALTET',
  'DOKUMENTART_EXISTIERT',
  'QUELLE_EXISTIERT',
  'QUELLE_LAEUFT',
  'VERSION_KONFLIKT',
  'DATEI_ZU_GROSS',
  'BEWERTUNG_EXPORT_ZU_GROSS',
  'STEUER_UEBERSICHT_ZU_GROSS',
  'DATEITYP_UNBEKANNT',
  'DATEI_UNGUELTIG',
  'PFLICHTFELD_FEHLT',
  'PARTNER_UNBEKANNT',
  'KLASSIFIKATION_UNGUELTIG',
  'ZUSATZ_UNGUELTIG',
  'CSV_LEER',
  'KEINE_WISSENSQUELLE',
  'ANALYSE_NICHT_MOEGLICH',
  'IDENTITAETSDIENST_FEHLER',
  'IDENTITAETSDIENST_NICHT_ERREICHBAR',
  'VERSION_FEHLT',
];

const eigeneTextcodes = [
  'ANFRAGE_UNGUELTIG',
  'NICHT_ERLAUBT',
  'NICHT_GEFUNDEN',
  'STATUS_KONFLIKT',
  'KI_NICHT_FREIGEGEBEN',
  'BELEGNUMMER_VERGEBEN',
  'DUBLETTE_OFFEN',
  'DUBLETTE_PRUEFUNG_AUSSTEHEND',
  'VERSION_KONFLIKT',
  'DATEI_ZU_GROSS',
  'DATEITYP_UNBEKANNT',
  'DATEI_UNGUELTIG',
  'PARTNER_UNBEKANNT',
  'ZUSATZ_UNGUELTIG',
  'KLASSIFIKATION_UNGUELTIG',
  'CSV_LEER',
  'ANALYSE_NICHT_MOEGLICH',
  'VERSION_FEHLT',
];

const allgemein = [
  'METADATEN_ZU_LANG',
  'NICHT_ANGEMELDET',
  'MANDANT_FEHLT',
  'ESKALATION_VERBOTEN',
  'SPERRE_UNGUELTIG',
  'DOKUMENT_GEAENDERT',
  'VERSION_ABWEICHEND',
  'STAPEL_STATUS',
  'REFERENZ_VERGEBEN',
  'CURSOR_ABGELAUFEN',
  'MEDIENTYP_FALSCH',
  'VORSCHLAG_UNGUELTIG',
  'PARTNER_MEHRDEUTIG',
  'KONFIGURATION_UNGUELTIG',
  'REGEL_VERLETZT',
  'CSV_UNGUELTIG',
  'ENTWURF_BEFUND',
  'PAKET_UNGUELTIG',
  'VERTRAULICHKEIT_ZU_TIEF',
  'VERTRAULICHKEIT_UNGUELTIG',
  'ZU_VIELE_ANFRAGEN',
  'BUDGET',
  'INTERNER_FEHLER',
  'UEBERLASTET',
  'SPEICHERPLATZ_FEHLT',
  'SPEICHER_NICHT_ERREICHBAR',
  'DUBLETTE_STATUS',
];

const keine = ['WISSEN_NICHT_FREIGESCHALTET'];

async function quelltexteLaden(verzeichnis) {
  const eintraege = await readdir(verzeichnis, { withFileTypes: true });
  const dateien = await Promise.all(
    eintraege.map((eintrag) => {
      const pfad = datei(`${verzeichnis}/${eintrag.name}`);
      if (eintrag.isDirectory()) return quelltexteLaden(pfad);
      return eintrag.name.endsWith('.ts') && !eintrag.name.endsWith('.spec.ts')
        ? readFile(pfad, 'utf8')
        : '';
    }),
  );
  return dateien.flat().join('\n');
}

test('jeder Backend-Fehlercode ist als eigene, allgemeine oder fehlende Meldung eingeordnet', async () => {
  const [fehlercodeQuelle, texteQuelle, frontendQuelle] = await Promise.all([
    readFile(fehlercodeDatei, 'utf8'),
    readFile(texteDatei, 'utf8'),
    quelltexteLaden(frontendQuellen),
  ]);
  const backendCodes = [...fehlercodeQuelle.matchAll(/^\s{4}([A-Z][A-Z0-9_]*)\(\d{3},/gm)]
    .map((treffer) => treffer[1])
    .sort();
  const zuordnungen = [...eigene, ...allgemein, ...keine];

  assert.equal(
    new Set(zuordnungen).size,
    zuordnungen.length,
    'Jeder Code darf nur einmal eingeordnet sein.',
  );
  assert.deepEqual(
    [...zuordnungen].sort(),
    backendCodes,
    'Neue Backend-Fehlercodes brauchen eine Zuordnung.',
  );

  for (const code of eigene) {
    assert.ok(frontendQuelle.includes(code), `${code} braucht eine eigene Oberflächenbehandlung.`);
  }
  for (const code of eigeneTextcodes) {
    assert.match(
      texteQuelle,
      new RegExp(`^\\s*${code}:`, 'm'),
      `${code} braucht einen eigenen Oberflächentext.`,
    );
  }
});
