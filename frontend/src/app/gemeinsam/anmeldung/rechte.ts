// Rechtematrix (Spec 01, Req 2.6; Spec 11 A30) für die Oberfläche: Sie blendet nur aus,
// das Backend prüft jede Aktion selbst.

export type Rolle = 'inhaber' | 'geschaeftsstelle' | 'mitarbeiter' | 'treuhaender';

// Rangfolge nach Req 2.2: Bei mehreren Archiv-Rollen gilt nur die stärkste, die Rechte werden nicht vereinigt.
const RANGFOLGE: readonly Rolle[] = ['inhaber', 'geschaeftsstelle', 'mitarbeiter', 'treuhaender'];

// EXPORT: Jahresexport (Spec 02, Req 7.1, 7.5); A24: Chat-Auswertung (Spec 02, Req 15.5–15.8).
export type Aktion =
  | 'A1'
  | 'A2'
  | 'A3'
  | 'A4'
  | 'A5'
  | 'A6'
  | 'A7'
  | 'A8'
  | 'A9'
  | 'A10'
  | 'A11'
  | 'A12'
  | 'A13'
  | 'A14'
  | 'A15'
  | 'A16'
  | 'A17'
  | 'A18'
  | 'A19'
  | 'A20'
  | 'A21'
  | 'A22'
  | 'A23'
  | 'A24'
  | 'A25'
  | 'A26'
  | 'A27'
  | 'A28'
  | 'A29'
  | 'A30'
  | 'A31'
  | 'A32'
  | 'A33'
  | 'A34'
  | 'A35'
  | 'A36'
  | 'A37'
  | 'EXPORT'
  | 'VOLLSTAENDIGKEIT';

// Rollen, für die die Aktion nicht 403 ist (A2: alle Rollen; Einschränkungen nach Vertraulichkeit macht das Backend).
const ERLAUBT: Record<Aktion, readonly Rolle[]> = {
  A1: ['inhaber', 'mitarbeiter', 'geschaeftsstelle'],
  A2: ['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'],
  A3: ['inhaber', 'treuhaender', 'geschaeftsstelle'],
  A4: ['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'],
  A5: ['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'],
  A6: ['inhaber', 'geschaeftsstelle'],
  A7: ['inhaber', 'geschaeftsstelle'],
  A8: ['inhaber', 'geschaeftsstelle'],
  A9: ['inhaber', 'geschaeftsstelle'],
  A10: ['inhaber', 'geschaeftsstelle'],
  A11: ['inhaber'],
  A12: ['inhaber'],
  A13: ['inhaber'],
  A14: ['inhaber'],
  A15: ['inhaber', 'mitarbeiter', 'treuhaender', 'geschaeftsstelle'],
  A16: ['inhaber', 'geschaeftsstelle'],
  A17: ['inhaber', 'geschaeftsstelle'],
  A18: ['inhaber', 'mitarbeiter', 'geschaeftsstelle'],
  A19: ['inhaber'],
  A20: ['inhaber'],
  A21: ['inhaber'],
  A22: ['inhaber'],
  A23: ['inhaber'],
  A24: ['inhaber'],
  A25: ['inhaber', 'treuhaender', 'geschaeftsstelle'],
  A26: ['inhaber', 'geschaeftsstelle'],
  A27: ['inhaber', 'treuhaender', 'geschaeftsstelle'],
  A28: ['inhaber'],
  A29: ['inhaber'],
  A30: ['inhaber'],
  A31: ['inhaber'],
  // Für Treuhänder prüft das Backend A32–A35 zusätzlich für das konkrete Jahr auf aktive Freigabe.
  A32: ['inhaber', 'treuhaender'],
  A33: ['inhaber', 'treuhaender'],
  A34: ['inhaber', 'treuhaender'],
  A35: ['inhaber', 'treuhaender'],
  A36: ['inhaber'],
  A37: ['inhaber'],
  EXPORT: ['inhaber', 'treuhaender'],
  VOLLSTAENDIGKEIT: ['inhaber', 'treuhaender', 'geschaeftsstelle'],
};

/** Alle Aktionen, die die Oberfläche kennt (Prüfung der Bedingungen im Hilfe-Katalog, Spec 07, Req 7.2). */
export const AKTIONEN = Object.keys(ERLAUBT) as readonly Aktion[];

export function rolleAusRealmRollen(rollen: readonly unknown[] | undefined): Rolle | null {
  if (!Array.isArray(rollen)) {
    return null;
  }
  return RANGFOLGE.find((rolle) => rollen.includes(rolle)) ?? null;
}

/** Rechte der Wissensbasis (Spec 04, Req 12.1); sie wirken nur bei freigeschaltetem Wissen (Spec 04, Req 22.6). */
export const WISSEN_AKTIONEN: ReadonlySet<Aktion> = new Set<Aktion>([
  'A15',
  'A16',
  'A17',
  'A18',
  'A19',
]);

export function darf(rolle: Rolle | null, aktion: Aktion): boolean {
  return rolle !== null && ERLAUBT[aktion].includes(rolle);
}
