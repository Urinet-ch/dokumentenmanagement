import { Observable, ReplaySubject } from 'rxjs';

/**
 * Startet eine schreibende Anfrage, die auch nach dem Abbestellen fertig läuft. Ohne das bricht das Verlassen der
 * Seite sie ab: Während das Zugriffstoken erneuert wird, wäre sie dann noch gar nicht gesendet, und der ausgelöste
 * Vorgang ginge ohne Meldung verloren. Die Ansicht bestellt nur die Auswertung der Antwort ab.
 */
export function schreibanfrage<T>(anfrage: Observable<T>): Observable<T> {
  const antwort = new ReplaySubject<T>(1);
  anfrage.subscribe(antwort);
  return antwort.asObservable();
}
