import { signal } from '@angular/core';
import { Observable, Subscription, distinctUntilChanged, map, takeWhile, timer } from 'rxjs';
import { TEXTE } from './texte.de-CH';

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

/** Eine lokale, beim Zerstören zu stoppende Sperre für genau einen 429-Fehlerstrom. */
export class WarteSperre429 {
  readonly restzeit = signal<number | null>(null);
  readonly meldung = signal<string | null>(null);
  private lauf?: Subscription;

  standardStarten(sekunden: number | null, abgelaufen?: () => void): boolean {
    return this.starten(
      sekunden ?? 1,
      TEXTE.httpFehler.zuVieleBeginn,
      TEXTE.httpFehler.zuVieleEnde,
      abgelaufen,
    );
  }

  starten(
    sekunden: number,
    meldungBeginn: string,
    meldungEnde: string,
    abgelaufen?: () => void,
  ): boolean {
    if (sekunden <= 0) {
      if (this.restzeit() === null) this.meldung.set(null);
      return false;
    }
    const dauer = Math.max(sekunden, this.restzeit() ?? 0);
    this.lauf?.unsubscribe();
    this.restzeit.set(dauer);
    this.meldung.set(meldungBeginn);
    this.lauf = retryAfterCountdown(dauer).subscribe((rest) => {
      this.restzeit.set(rest || null);
      if (rest === 0) {
        this.meldung.set(meldungEnde);
        abgelaufen?.();
      }
    });
    return true;
  }

  stoppen(): void {
    this.lauf?.unsubscribe();
    this.lauf = undefined;
  }

  abgelaufeneMeldungLoeschen(): void {
    if (this.restzeit() === null) this.meldung.set(null);
  }
}
