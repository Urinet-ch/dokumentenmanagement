import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, from, map, of, switchMap } from 'rxjs';
import { DokumentartenService } from '../gemeinsam/api/api/dokumentarten.service';
import { DokumenteService } from '../gemeinsam/api/api/dokumente.service';
import { KontakteService } from '../gemeinsam/api/api/kontakte.service';
import type { Dokument, DokumentAenderung, Dokumentart, Kontakt } from '../gemeinsam/api/model/models';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { DokumentDownloadAdresse, DokumentPort, Variante, Ansicht } from './dokument-port';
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

  adresse(id: string, variante: Variante, ansicht: Ansicht, nr = 1): Observable<DokumentDownloadAdresse> {
    if (this.anmeldung.benutzer()?.rolle === 'treuhaender') {
      let params = new HttpParams().set('variante', variante).set('ansicht', ansicht);
      if (variante === 'original') {
        params = params.set('nr', nr);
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
              return from(blob.text()).pipe(map((text): DokumentDownloadAdresse => {
                const wert: unknown = JSON.parse(text);
                if (typeof wert !== 'object' || wert === null || !('url' in wert) || typeof wert.url !== 'string'
                    || !('gueltigBis' in wert) || typeof wert.gueltigBis !== 'string') {
                  throw new Error('Download-Adresse ist ungültig');
                }
                return { url: wert.url, gueltigBis: wert.gueltigBis };
              }));
            }
            const dateiname = dateinameAusContentDisposition(antwort.headers.get('Content-Disposition'));
            return of({
              url: URL.createObjectURL(blob),
              gueltigBis: new Date(Date.now() + 60 * 60 * 1000).toISOString(),
              ...(dateiname ? { dateiname } : {}),
            });
          }),
        );
    }
    return this.dokumente.apiV1DokumenteIdDateiGet(id, ansicht, variante === 'original' ? nr : undefined, variante, 'body', false, {
      httpHeaderAccept: 'application/json',
    });
  }

  vorschau(id: string, seite: number): Observable<Blob> {
    return this.dokumente.apiV1DokumenteIdVorschauGet(id, seite);
  }

  aendern(id: string, version: number, aenderung: DokumentAenderung): Observable<Dokument> {
    return schreibanfrage(this.dokumente.apiV1DokumenteIdPatch(id, `"${version}"`, aenderung));
  }

  kontakte(q: string): Observable<Kontakt[]> {
    return this.kontakteApi.apiV1KontakteGet(q);
  }
}

function dateinameAusContentDisposition(header: string | null): string | undefined {
  if (!header) {
    return undefined;
  }
  const erweitert = header.match(/(?:^|;)\s*filename\*\s*=\s*(?:"((?:\\.|[^"])*)"|([^;]*))/i);
  const wertErweitert = erweitert?.[1] ?? erweitert?.[2]?.trim();
  if (wertErweitert) {
    const teile = wertErweitert.match(/^([^']*)'[^']*'(.*)$/);
    if (teile?.[1].toLowerCase() === 'utf-8') {
      try {
        const dateiname = dateinameBereinigen(decodeURIComponent(teile[2]));
        if (dateiname) {
          return dateiname;
        }
      } catch {
        // Ungültige RFC-5987-Werte fallen auf `filename` oder den bisherigen Namen zurück.
      }
    }
  }
  const einfach = header.match(/(?:^|;)\s*filename\s*=\s*(?:"((?:\\.|[^"])*)"|([^;]*))/i);
  const wertEinfach = einfach?.[1]?.replace(/\\(.)/g, '$1') ?? einfach?.[2]?.trim();
  return wertEinfach ? dateinameBereinigen(wertEinfach) : undefined;
}

function dateinameBereinigen(wert: string): string | undefined {
  const dateiname = wert.replace(/[\u0000-\u001f\u007f]/g, '').trim().replace(/[\\/]/g, '_').replace(/^\.+/, '');
  return dateiname || undefined;
}
