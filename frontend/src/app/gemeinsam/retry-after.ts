import { Observable, distinctUntilChanged, map, takeWhile, timer } from 'rxjs';

const RETRY_AFTER_MAX = 3600;

/** `Retry-After` in Sekunden oder als HTTP-Datum, begrenzt auf 0–3'600; `null` ohne lesbaren Wert. */
export function retryAfterSekunden(wert: string | null, jetzt = Date.now()): number | null {
  if (wert === null || wert.trim() === '') {
    return null;
  }
  const text = wert.trim();
  // Alles ausser reinen Ziffern muss ein HTTP-Datum sein (mit Wochentag, Monatsname); sonst liest Date.parse Zahlen als Jahr
  if (!/^\d+$/.test(text) && !/[A-Za-z]{3}/.test(text)) {
    return null;
  }
  const sekunden = /^\d+$/.test(text) ? Number(text) : Math.ceil((Date.parse(text) - jetzt) / 1000);
  return Number.isNaN(sekunden) ? null : Math.min(RETRY_AFTER_MAX, Math.max(0, sekunden));
}

/** Zählt eine serverseitig vorgegebene Wartezeit bis null herunter. */
export function retryAfterCountdown(sekunden: number): Observable<number> {
  const ende = Date.now() + Math.max(0, sekunden) * 1000;
  return timer(0, 1000).pipe(
    map(() => Math.max(0, Math.ceil((ende - Date.now()) / 1000))),
    distinctUntilChanged(),
    takeWhile((rest) => rest > 0, true),
  );
}
