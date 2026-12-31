import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  DOCUMENT,
  Injector,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  output,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import {
  catchError,
  concat,
  exhaustMap,
  forkJoin,
  interval,
  map,
  of,
  startWith,
  switchMap,
} from 'rxjs';
import { Dokument, DokumenteService, DubletteAktion, DubletteAntwort } from '../gemeinsam/api';
import { anzeigeTitel, TitelAnzeige } from '../gemeinsam/anzeige-titel';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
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
  imports: [FormsModule, MatButtonModule, RouterLink, TitelAnzeige, DublettenVorschau],
  templateUrl: './dubletten-vergleich.html',
  styleUrl: './dubletten-vergleich.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DublettenVergleich {
  private readonly api = inject(DokumenteService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly dokumentObjekt = inject(DOCUMENT);
  private readonly injector = inject(Injector);
  readonly dokument = input.required<Dokument>();
  readonly vorschauUrl = input<string | null>(null);
  readonly darfEntscheiden = input(false);
  readonly darfVerwerfen = input(false);
  readonly erledigt = output<string>();
  protected readonly texte = TEXTE.eingangskorb.dubletten;
  protected readonly felder = TEXTE.eingangskorb.feld;
  protected readonly aktuellerEntwurf = computed(() => entwurfAus(this.dokument()));
  protected readonly titel = anzeigeTitel;
  protected readonly entwurf = entwurfAus;
  protected readonly datum = datumAnzeige;
  protected readonly betrag = betragAnzeige;
  protected readonly aktionen = DubletteAktion;
  protected readonly auswahl = signal<Record<string, DubletteAktion | ''>>({});
  protected readonly gruende = signal<Record<string, string>>({});
  protected readonly laeuft = signal(false);
  protected readonly entscheidFehler = signal('');
  protected readonly bestaetigung = signal<string | null>(null);
  private entscheidAnfrage = 0;

  constructor() {
    effect(() => {
      this.dokument().id;
      untracked(() => {
        this.entscheidAnfrage++;
        this.laeuft.set(false);
        this.bestaetigung.set(null);
        this.entscheidFehler.set('');
      });
    });
  }

  protected entscheidDokument(dublette: DubletteAntwort): string {
    return dublette.entscheidDokumentId === this.dokument().id
      ? this.texte.aktuellesDokument
      : this.texte.gefundenesDokument;
  }

  protected setzen(id: string, aktion: DubletteAktion | ''): void {
    this.auswahl.update((werte) => ({ ...werte, [id]: aktion }));
    this.bestaetigung.set(null);
    this.entscheidFehler.set('');
  }

  protected grundSetzen(id: string, grund: string): void {
    this.gruende.update((werte) => ({ ...werte, [id]: grund }));
    if (this.entscheidFehler() === this.texte.grundFehlt) {
      this.entscheidFehler.set('');
    }
  }

  protected grundErforderlich(id: string): boolean {
    const aktion = this.auswahl()[id];
    return !!aktion && aktion !== DubletteAktion.KeinDuplikat;
  }

  protected grundUngueltig(id: string): boolean {
    return this.grundErforderlich(id) && this.entscheidFehler() === this.texte.grundFehlt;
  }

  protected entscheiden(dublette: DubletteAntwort): void {
    const id = dublette.id;
    if (!id || !dublette.entscheidDokumentId || !dublette.entscheidKandidatId || this.laeuft())
      return;
    const aktion = this.auswahl()[id];
    if (
      !aktion ||
      (aktion === DubletteAktion.Verwerfen ? !this.darfVerwerfen() : !this.darfEntscheiden())
    )
      return;
    const grund = (this.gruende()[id] ?? '').trim();
    if (aktion !== DubletteAktion.KeinDuplikat && !grund) {
      this.entscheidFehler.set(this.texte.grundFehlt);
      return;
    }
    if (aktion === DubletteAktion.Verwerfen) {
      if (this.bestaetigung() !== id) {
        this.bestaetigung.set(id);
        afterNextRender(
          () =>
            this.dokumentObjekt
              .getElementById(`dublette-verwerfen-bestaetigen-${this.dokument().id}-${id}`)
              ?.focus(),
          { injector: this.injector },
        );
      }
      return;
    }
    this.speichern(id, aktion, grund);
  }

  protected endgueltigVerwerfen(dublette: DubletteAntwort): void {
    const id = dublette.id;
    if (
      !id ||
      this.bestaetigung() !== id ||
      this.auswahl()[id] !== DubletteAktion.Verwerfen ||
      !dublette.entscheidDokumentId ||
      !dublette.entscheidKandidatId ||
      !this.darfVerwerfen() ||
      this.laeuft()
    ) {
      return;
    }
    const grund = (this.gruende()[id] ?? '').trim();
    if (!grund) {
      this.entscheidFehler.set(this.texte.grundFehlt);
      return;
    }
    this.speichern(id, DubletteAktion.Verwerfen, grund);
  }

  private speichern(id: string, aktion: DubletteAktion, grund: string): void {
    const dokumentId = this.dokument().id;
    const anfrageNr = ++this.entscheidAnfrage;
    this.entscheidFehler.set('');
    this.laeuft.set(true);
    schreibanfrage(this.api.apiV1DublettenIdEntscheidenPost(id, { aktion, grund }))
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          if (anfrageNr !== this.entscheidAnfrage || this.dokument().id !== dokumentId) return;
          this.laeuft.set(false);
          this.erledigt.emit(this.texte.erfolg);
        },
        error: () => {
          if (anfrageNr !== this.entscheidAnfrage || this.dokument().id !== dokumentId) return;
          this.laeuft.set(false);
          this.bestaetigung.set(null);
          this.entscheidFehler.set(this.texte.entscheidFehler);
        },
      });
  }

  protected readonly zustand = toSignal(
    toObservable(this.dokument).pipe(
      switchMap((dokument) =>
        concat(of(0), interval(30_000)).pipe(
          exhaustMap(() =>
            this.api.apiV1DublettenGet(dokument.id).pipe(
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
            ),
          ),
          startWith({ status: 'laedt' } as const),
        ),
      ),
    ),
    { initialValue: { status: 'laedt' } as Zustand },
  );
}
