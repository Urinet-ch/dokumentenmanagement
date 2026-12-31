export type ZahlEingabeTyp = 'betrag' | 'zahl' | 'ganzzahl';

export type ZahlEingabeErgebnis =
  { gueltig: true; wert: number | null } | { gueltig: false; wert: null };

const MUSTER: Record<ZahlEingabeTyp, RegExp> = {
  betrag: /^-?\d{1,10}([.,]\d{1,2})?$/,
  zahl: /^-?\d{1,15}([.,]\d+)?$/,
  ganzzahl: /^-?\d{1,15}$/,
};

export function zahlEingabeLesen(eingabe: string, typ: ZahlEingabeTyp): ZahlEingabeErgebnis {
  const roh = eingabe.trim();
  if (roh === '') {
    return { gueltig: true, wert: null };
  }
  const normalisiert = roh.replace(/['’]/g, '');
  if (normalisiert === '' || !MUSTER[typ].test(normalisiert)) {
    return { gueltig: false, wert: null };
  }
  const wert = Number(normalisiert.replace(',', '.'));
  return Number.isFinite(wert) ? { gueltig: true, wert } : { gueltig: false, wert: null };
}
