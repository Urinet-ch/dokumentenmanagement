import { HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { filter, firstValueFrom, map } from 'rxjs';
import { DokumenteService } from '../../../gemeinsam/api';
import { aufnahmeName } from '../../../gemeinsam/aufnahme-name';
import { uploadProblem } from '../../upload-problem';
import { UploadFortschritt, UploadUnterbrochen } from '../../upload-fortschritt';
import { uploadEreignis } from '../../http-upload.service';
import { MIT_UPLOAD_FORTSCHRITT, UploadEreignis } from '../../upload-port';
import { Ausgang, Eintrag } from './eintrag';

/** Sendet einen Eintrag der Warteschlange als ein Dokument an POST /api/v1/dokumente (design.md «Upload», Req 4.7). */
@Injectable({ providedIn: 'root' })
export class WarteschlangeUpload {
  private readonly dokumente = inject(DokumenteService);
  private readonly fortschritt = inject(UploadFortschritt);

  async senden(eintrag: Eintrag): Promise<Ausgang> {
    // Req 4.9: Name aus der ersten Seite, nicht aus dem Zeitpunkt des Uploads
    const name = aufnahmeName(new Date(eintrag.aufgenommen));
    const originale = eintrag.seiten.map((s) => new File([s.original], name, { type: s.original.type }));
    const arbeitsfassungen = eintrag.seiten.map(
      (s, i) => new File([s.arbeitsfassung], `${name} Seite ${i + 1}.jpg`, { type: 'image/jpeg' }),
    );
    try {
      const quelle = this.dokumente.apiV1DokumentePost(
        originale, arbeitsfassungen, true, undefined, undefined, undefined, undefined, undefined, undefined, 'events', true,
        { context: new HttpContext().set(MIT_UPLOAD_FORTSCHRITT, true) },
      ).pipe(
        map(uploadEreignis),
        filter((ereignis): ereignis is UploadEreignis => ereignis !== null),
      );
      const ergebnis = await firstValueFrom(this.fortschritt.verfolgen([name], quelle).pipe(
        filter((ereignis): ereignis is Extract<UploadEreignis, { typ: 'fertig' }> => ereignis.typ === 'fertig'),
      ));
      return { art: 'angenommen', ergebnisse: ergebnis.ergebnisse };
    } catch (fehler) {
      if (fehler instanceof UploadUnterbrochen) {
        return { art: 'unterbrochen' };
      }
      return { art: 'abgelehnt', ...uploadProblem(fehler) };
    }
  }
}
