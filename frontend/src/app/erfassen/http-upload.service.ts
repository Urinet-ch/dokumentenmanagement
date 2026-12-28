import { HttpContext, HttpEvent, HttpEventType } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, filter, map, of } from 'rxjs';
import { DokumenteService } from '../gemeinsam/api/api/dokumente.service';
import { MIT_UPLOAD_FORTSCHRITT, UploadEreignis, UploadErgebnis, UploadPort } from './upload-port';
import { uploadProblem } from './upload-problem';

export const UPLOAD_PFAD = '/api/v1/dokumente';

/**
 * Multipart-Upload an POST /api/v1/dokumente mit Fortschritt (design.md «Upload») über den generierten OpenAPI-Client;
 * der Dateiname reist im Multipart-Teil mit (File), «zusammenfassen» nur, wenn gewählt.
 */
@Injectable()
export class HttpUploadService extends UploadPort {
  private readonly dokumente = inject(DokumenteService);

  hochladen(dateien: readonly File[], zusammenfassen: boolean): Observable<UploadEreignis> {
    return this.dokumente
      .apiV1DokumentePost(
        [...dateien],
        undefined,
        zusammenfassen ? true : undefined,
        undefined,
        undefined,
        undefined,
        undefined,
        undefined,
        undefined,
        'events',
        true,
        { context: new HttpContext().set(MIT_UPLOAD_FORTSCHRITT, true) },
      )
      .pipe(
        map(uploadEreignis),
        filter((ereignis): ereignis is UploadEreignis => ereignis !== null),
        catchError((fehler: unknown) => of(fehlerAlsEreignis(fehler))),
      );
  }
}

export function uploadEreignis(ereignis: HttpEvent<UploadErgebnis[]>): UploadEreignis | null {
  if (ereignis.type === HttpEventType.UploadProgress) {
    const prozent = ereignis.total
      ? Math.min(100, Math.round((100 * ereignis.loaded) / ereignis.total))
      : 0;
    return { typ: 'fortschritt', prozent };
  }
  if (ereignis.type === HttpEventType.Response) {
    return { typ: 'fertig', ergebnisse: ereignis.body ?? [] };
  }
  return null;
}

// Sind alle Dateien abgelehnt, kommt Problem Details mit der Erweiterung `ergebnisse` (design.md «Upload»)
function fehlerAlsEreignis(fehler: unknown): UploadEreignis {
  const { ergebnisse, ...problem } = uploadProblem(fehler);
  return ergebnisse ? { typ: 'fertig', ergebnisse } : { typ: 'fehler', fehler: problem };
}
