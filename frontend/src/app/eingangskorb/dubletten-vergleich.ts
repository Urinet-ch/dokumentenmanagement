import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, distinctUntilChanged, forkJoin, map, of, startWith, switchMap } from 'rxjs';
import { Dokument, DokumenteService, DubletteAntwort } from '../gemeinsam/api';
import { anzeigeTitel, TitelAnzeige } from '../gemeinsam/anzeige-titel';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { betragAnzeige, datumAnzeige, entwurfAus } from './entwurf';
import { DublettenVorschau } from './dubletten-vorschau';

type Treffer = {
  dublette: DubletteAntwort;
  gegenstueck: Dokument | null;
  fehler: boolean;
};

type Zustand = { status: 'laedt' } | { status: 'fehler' } | { status: 'ok'; treffer: Treffer[] };

@Component({
  selector: 'app-dubletten-vergleich',
  imports: [RouterLink, TitelAnzeige, DublettenVorschau],
  templateUrl: './dubletten-vergleich.html',
  styleUrl: './dubletten-vergleich.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DublettenVergleich {
  private readonly api = inject(DokumenteService);
  readonly dokument = input.required<Dokument>();
  readonly vorschauUrl = input<string | null>(null);
  protected readonly texte = TEXTE.eingangskorb.dubletten;
  protected readonly felder = TEXTE.eingangskorb.feld;
  protected readonly aktuellerEntwurf = computed(() => entwurfAus(this.dokument()));
  protected readonly titel = anzeigeTitel;
  protected readonly entwurf = entwurfAus;
  protected readonly datum = datumAnzeige;
  protected readonly betrag = betragAnzeige;

  protected readonly zustand = toSignal(
    toObservable(this.dokument).pipe(
      map((dokument) => dokument.id),
      distinctUntilChanged(),
      switchMap((id) =>
        this.api.apiV1DublettenGet(id).pipe(
          switchMap((dubletten) =>
            dubletten.length === 0
              ? of([] as Treffer[])
              : forkJoin(
                  dubletten.map((dublette) =>
                    dublette.hinweis
                      ? of({ dublette, gegenstueck: null, fehler: false })
                      : dublette.kandidatId
                        ? this.api.apiV1DokumenteIdGet(dublette.kandidatId).pipe(
                            map((gegenstueck): Treffer => ({
                              dublette,
                              gegenstueck,
                              fehler: false,
                            })),
                            catchError(() => of({ dublette, gegenstueck: null, fehler: true })),
                          )
                        : of({ dublette, gegenstueck: null, fehler: true }),
                  ),
                ),
          ),
          map((treffer): Zustand => ({ status: 'ok', treffer })),
          catchError(() => of({ status: 'fehler' } as const)),
          startWith({ status: 'laedt' } as const),
        ),
      ),
    ),
    { initialValue: { status: 'laedt' } as Zustand },
  );
}
