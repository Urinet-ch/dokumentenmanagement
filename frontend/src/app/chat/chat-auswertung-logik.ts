import { TEXTE } from '../gemeinsam/texte.de-CH';

const DATUM_ZUERICH = new Intl.DateTimeFormat('en', {
  timeZone: 'Europe/Zurich',
  year: 'numeric',
  month: '2-digit',
  day: '2-digit',
});

export function datumEingabe(datum: Date): string {
  const teile = Object.fromEntries(DATUM_ZUERICH.formatToParts(datum).map(({ type, value }) => [type, value]));
  return `${teile['year']}-${teile['month']}-${teile['day']}`;
}

function datumGueltig(wert: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(wert)) return false;
  const datum = new Date(`${wert}T12:00:00Z`);
  return !Number.isNaN(datum.getTime()) && datum.toISOString().slice(0, 10) === wert;
}

export function datumVorZwoelfMonaten(wert: string): string {
  const datum = new Date(`${wert}T12:00:00Z`);
  const tag = datum.getUTCDate();
  datum.setUTCDate(1);
  datum.setUTCFullYear(datum.getUTCFullYear() - 1);
  const monatsende = new Date(datum);
  monatsende.setUTCMonth(monatsende.getUTCMonth() + 1, 0);
  datum.setUTCDate(Math.min(tag, monatsende.getUTCDate()));
  return datum.toISOString().slice(0, 10);
}

export function zeitraumFehler(von: string, bis: string, heute = new Date()): string | null {
  if (!von || !bis) return TEXTE.chat.auswertung.zeitraumFehlt;
  if (!datumGueltig(von) || !datumGueltig(bis) || bis < von) {
    return TEXTE.chat.auswertung.zeitraumUngueltig;
  }
  if (bis > datumEingabe(heute)) return TEXTE.chat.auswertung.zukunft;

  return von < datumVorZwoelfMonaten(bis) ? TEXTE.chat.auswertung.zeitraumZuLang : null;
}
