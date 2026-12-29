import { HttpErrorResponse } from '@angular/common/http';
import { retryAfterSekunden } from '../gemeinsam/retry-after';
import { httpFehlerText } from '../gemeinsam/http-fehler';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { UploadErgebnis, UploadFehler } from './upload-port';

export interface UploadProblem extends UploadFehler {
  /** Sind alle Dateien abgelehnt, trägt Problem Details die Ergebnisse je Datei (design.md «Upload»). */
  ergebnisse?: UploadErgebnis[];
}

/** Liest Status und Problem Details (RFC 9457) aus einem Fehler von POST /api/v1/dokumente; Status 0 ohne Antwort. */
export function uploadProblem(fehler: unknown): UploadProblem {
  const antwort = fehler instanceof HttpErrorResponse ? fehler : null;
  const inhalt: unknown = antwort?.error;
  const problem = typeof inhalt === 'object' && inhalt !== null ? (inhalt as Record<string, unknown>) : {};
  return {
    status: antwort?.status ?? 0,
    fehlercode: typeof problem['fehlercode'] === 'string' ? problem['fehlercode'] : undefined,
    detail: typeof problem['detail'] === 'string' ? problem['detail'] : undefined,
    ...(antwort?.status === 429
      ? { retryAfter: retryAfterSekunden(antwort.headers.get('Retry-After')) }
      : {}),
    ergebnisse: Array.isArray(problem['ergebnisse']) ? (problem['ergebnisse'] as UploadErgebnis[]) : undefined,
  };
}

export function gesamtMeldung(fehler: UploadFehler): string {
  if (fehler.status === 413) {
    return TEXTE.upload.fehlerAnfrageZuGross;
  }
  if (fehler.status === 422) {
    const meldung =
      fehler.detail || (fehler.fehlercode && TEXTE.upload.fehlercode[fehler.fehlercode])
      || httpFehlerText(fehler.status, fehler.retryAfter ?? null);
    return fehler.fehlercode ? `${meldung} (${fehler.fehlercode})` : meldung;
  }
  if ([0, 401, 403, 404, 409, 412, 429].includes(fehler.status) || fehler.status >= 500) {
    return httpFehlerText(fehler.status, fehler.retryAfter ?? null);
  }
  const code = fehler.fehlercode;
  return fehler.detail || (code && TEXTE.upload.fehlercode[code]) || TEXTE.upload.fehlerAllgemein;
}
