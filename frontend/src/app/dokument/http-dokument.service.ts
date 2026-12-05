import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, from, map, of, switchMap } from 'rxjs';
import {
  DokumentartenService,
  DokumenteService,
  Dokument,
  DokumentAenderung,
  Dokumentart,
  DownloadAdresse,
  Kontakt,
  KontakteService,
} from '../gemeinsam/api';
import { DokumentPort, Variante, Ansicht } from './dokument-port';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';

/** Dokument und Download-Adresse über den generierten OpenAPI-Client; die Adresse kommt als JSON (Accept). */
@Injectable()
export class HttpDokumentService extends DokumentPort {
  private readonly dokumente = inject(DokumenteService);
  private readonly arten = inject(DokumentartenService);
  private readonly kontakteApi = inject(KontakteService);
  private readonly http = inject(HttpClient);
  private readonly anmeldung = inject(AnmeldungService);

  lesen(id: string): Observable<Dokument> {
    return this.dokumente.apiV1DokumenteIdGet(id);
  }

  dokumentarten(): Observable<Dokumentart[]> {
    return this.arten.apiV1DokumentartenGet();
  }

  adresse(id: string, variante: Variante, ansicht: Ansicht): Observable<DownloadAdresse> {
    if (this.anmeldung.benutzer()?.rolle === 'treuhaender') {
      let params = new HttpParams().set('variante', variante).set('ansicht', ansicht);
      if (variante === 'original') {
        params = params.set('nr', '1');
      }
      return this.http
        .get(`/api/v1/dokumente/${encodeURIComponent(id)}/datei`, {
          params, headers: { Accept: 'application/json' }, responseType: 'blob', observe: 'response',
        })
        .pipe(
          switchMap((antwort) => {
            const blob = antwort.body;
            if (!blob) {
              throw new Error('Dateiantwort ist leer');
            }
            if (antwort.headers.get('Content-Type')?.split(';')[0].trim().toLowerCase() === 'application/json') {
              return from(blob.text()).pipe(map((text): DownloadAdresse => {
                const wert: unknown = JSON.parse(text);
                const gueltigBis = typeof wert === 'object' && wert !== null && 'gueltigBis' in wert
                  ? wert.gueltigBis
                  : undefined;
                if (typeof wert !== 'object' || wert === null || !('url' in wert) || typeof wert.url !== 'string'
                    || (gueltigBis !== undefined && gueltigBis !== null && typeof gueltigBis !== 'string')
                    || !('proxy' in wert) || typeof wert.proxy !== 'boolean') {
                  throw new Error('Download-Adresse ist ungültig');
                }
                return { url: wert.url, gueltigBis, proxy: wert.proxy };
              }));
            }
            return of({
              url: URL.createObjectURL(blob),
              gueltigBis: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
              proxy: false,
            });
          }),
        );
    }
    return this.dokumente.apiV1DokumenteIdDateiGet(id, ansicht, variante === 'original' ? 1 : undefined, variante, 'body', false, {
      httpHeaderAccept: 'application/json',
    });
  }

  datei(id: string, variante: Variante, ansicht: Ansicht): Observable<Blob> {
    return this.dokumente.apiV1DokumenteIdDateiStromGet(
      id,
      ansicht,
      variante === 'original' ? 1 : undefined,
      variante,
      'body',
      false,
      { httpHeaderAccept: 'application/octet-stream' },
    );
  }

  vorschau(id: string, seite: number): Observable<Blob> {
    return this.dokumente.apiV1DokumenteIdVorschauGet(id, seite);
  }

  aendern(id: string, version: number, aenderung: DokumentAenderung): Observable<Dokument> {
    return this.dokumente.apiV1DokumenteIdPatch(id, `"${version}"`, aenderung);
  }

  kontakte(q: string): Observable<Kontakt[]> {
    return this.kontakteApi.apiV1KontakteGet(q);
  }
}
