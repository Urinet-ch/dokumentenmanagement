import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, distinctUntilChanged, forkJoin, map, of, startWith, switchMap } from 'rxjs';
import { Dokument, DokumenteService } from '../gemeinsam/api';
import { TEXTE } from '../gemeinsam/texte.de-CH';

type Zeile = { von: Dokument; zu: Dokument; typ: string };
type Zustand = { status: 'laedt' } | { status: 'fehler' } | { status: 'ok'; zeilen: Zeile[] };

@Component({
  selector: 'app-dokument-beziehungen',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let stand = zustand();
    <section class="karte" [attr.aria-label]="texte.titel">
      <h2>{{ texte.titel }}</h2>
      @if (stand.status === 'laedt') {
        <p role="status">{{ texte.laden }}</p>
      } @else if (stand.status === 'fehler') {
        <p class="hinweis gefahr" role="alert">{{ texte.fehler }}</p>
      } @else if (stand.zeilen.length === 0) {
        <p class="leer">{{ texte.leer }}</p>
      } @else {
        <ul>
          @for (zeile of stand.zeilen; track $index) {
            <li>
              <a [routerLink]="['/dokument', zeile.von.id]">{{ name(zeile.von) }}</a>
              – {{ texte.typ[zeile.typ] || zeile.typ }} –
              <a [routerLink]="['/dokument', zeile.zu.id]">{{ name(zeile.zu) }}</a>
            </li>
          }
        </ul>
      }
    </section>
  `,
})
export class DokumentBeziehungen {
  private readonly api = inject(DokumenteService);
  readonly dokumentId = input.required<string>();
  protected readonly texte = TEXTE.dokument.beziehungen;
  protected readonly name = (dokument: Dokument) =>
    dokument.titel || dokument.dateiname || TEXTE.eingangskorb.ohneTitel;

  protected readonly zustand = toSignal(
    toObservable(this.dokumentId).pipe(
      distinctUntilChanged(),
      switchMap((id) =>
        this.api.apiV1DublettenBeziehungenGet(id).pipe(
          switchMap((beziehungen) => {
            if (beziehungen.length === 0) return of([] as Zeile[]);
            if (beziehungen.some((b) => !b.vonId || !b.zuId || !b.typ)) {
              throw new Error('Unvollständige Dokumentbeziehung');
            }
            const ids = [...new Set(beziehungen.flatMap((b) => [b.vonId!, b.zuId!]))];
            return forkJoin(ids.map((dokumentId) => this.api.apiV1DokumenteIdGet(dokumentId))).pipe(
              map((dokumente) => {
                const nachId = new Map(dokumente.map((dokument) => [dokument.id, dokument]));
                return beziehungen.map((b) => {
                  const von = nachId.get(b.vonId!);
                  const zu = nachId.get(b.zuId!);
                  if (!von || !zu) throw new Error('Dokument einer Beziehung fehlt');
                  return { von, zu, typ: b.typ! };
                });
              }),
            );
          }),
          map((zeilen): Zustand => ({ status: 'ok', zeilen })),
          catchError(() => of({ status: 'fehler' } as const)),
          startWith({ status: 'laedt' } as const),
        ),
      ),
    ),
    { initialValue: { status: 'laedt' } as Zustand },
  );
}
