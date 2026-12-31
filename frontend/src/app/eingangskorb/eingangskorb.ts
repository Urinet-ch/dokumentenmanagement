import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  OnInit,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
  viewChildren,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import {
  Dokument,
  Dokumentart,
  DokumentartenService,
  DokumenteService,
  StapelService,
} from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { EingangskorbZaehler } from '../gemeinsam/eingangskorb-zaehler';
import { httpFehlerMeldung } from '../gemeinsam/http-fehler';
import { Symbol } from '../gemeinsam/symbol';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { EingangskorbKarte } from './eingangskorb-karte';

const GROESSE = 20;

/** Eingangskorb, neueste zuerst (Req 8.1); das Archiv liefert nur, was der Benutzer sehen darf (Req 2.3, 2.24). */
@Component({
  selector: 'app-eingangskorb',
  imports: [MatButtonModule, RouterLink, EingangskorbKarte, Symbol],
  templateUrl: './eingangskorb.html',
  styleUrl: './eingangskorb.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Eingangskorb implements OnInit {
  private readonly api = inject(DokumenteService);
  private readonly artenApi = inject(DokumentartenService);
  private readonly stapelApi = inject(StapelService);
  private readonly zaehler = inject(EingangskorbZaehler);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly ueberschrift = viewChild.required<ElementRef<HTMLElement>>('ueberschrift');
  private readonly karten = viewChildren(EingangskorbKarte);

  protected readonly texte = TEXTE.eingangskorb;
  protected readonly treuhaender = computed(
    () => this.anmeldung.benutzer()?.rolle === 'treuhaender',
  );
  protected readonly darfStapelSehen = computed(() => this.anmeldung.darf('A25'));
  protected readonly eintraege = signal<readonly Dokument[]>([]);
  protected readonly kiFreigegeben = signal(false);
  protected readonly gesamt = signal(0);
  protected readonly laedt = signal(true);
  protected readonly fehlerLaden = signal<string | null>(null);
  protected readonly fehlerArten = signal<string | null>(null);
  protected readonly fehlerWeitere = signal(false);
  protected readonly meldung = signal('');
  protected readonly angehalteneStapel = signal<number | null>(null);
  protected readonly fehlerStapel = signal(false);
  protected readonly arten = signal<ReadonlyMap<string, Dokumentart>>(new Map());
  private seite = 0;
  private ladeAnfrage = 0;
  /**
   * Seit der letzten gültigen Antwort bearbeitete Dokumente: Ihre Karten schützen keinen Entwurf mehr,
   * bis der Benutzer sie erneut ändert.
   */
  private readonly aktualisiert = new Set<string>();

  ngOnInit(): void {
    this.laden();
    this.ladenArten();
    if (this.darfStapelSehen()) this.ladenAngehalteneStapel();
  }

  protected ladenAngehalteneStapel(): void {
    this.fehlerStapel.set(false);
    this.stapelApi
      .apiV1StapelGet('ANGEHALTEN')
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (stapel) => this.angehalteneStapel.set(stapel.length),
        error: () => {
          this.angehalteneStapel.set(null);
          this.fehlerStapel.set(true);
        },
      });
  }

  protected ladenArten(): void {
    this.artenApi
      .apiV1DokumentartenGet()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (arten) => {
          this.arten.set(new Map(arten.map((a) => [a.code, a])));
          this.fehlerArten.set(null);
        },
        error: (fehler: unknown) => this.fehlerArten.set(httpFehlerMeldung(fehler)),
      });
  }

  protected laden(weitere = false, aktualisiertId?: string, aktionsMeldung?: string): void {
    const anfrage = ++this.ladeAnfrage;
    if (aktualisiertId) this.aktualisiert.add(aktualisiertId);
    const seite = weitere ? this.seite + 1 : 0;
    this.laedt.set(true);
    this.fehlerLaden.set(null);
    this.fehlerWeitere.set(weitere);
    this.api
      .apiV1EingangskorbGet(GROESSE, seite)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (antwort) => {
          if (anfrage !== this.ladeAnfrage) return;
          this.seite = seite;
          this.kiFreigegeben.set(antwort.kiFreigegeben);
          const bisherigeEintraege = this.eintraege();
          const geschuetzt = !weitere
            ? new Set(
                this.karten()
                  .filter(
                    (karte) =>
                      !this.aktualisiert.has(karte.dokument().id) && karte.schuetztEntwurf(),
                  )
                  .map((karte) => karte.dokument().id),
              )
            : new Set<string>();
          if (!weitere) this.aktualisiert.clear();
          const ansage = !weitere
            ? this.lokalerZustandswechsel(antwort.eintraege, bisherigeEintraege, geschuetzt)
            : null;
          if (ansage) this.meldung.set([aktionsMeldung, ansage].filter(Boolean).join(' '));
          // Ändert sich die Liste zwischen zwei Seiten, liefert der Offset Dokumente doppelt (NG0955).
          this.eintraege.update((alt) => {
            if (!weitere) {
              // Bearbeitete Karten behalten auch ihre alte Version für die Konfliktprüfung beim Speichern.
              const bisher = new Map(alt.filter((d) => geschuetzt.has(d.id)).map((d) => [d.id, d]));
              const neu = antwort.eintraege.map((d) => bisher.get(d.id) ?? d);
              const vorhanden = new Set(neu.map((d) => d.id));
              return [...neu, ...alt.filter((d) => geschuetzt.has(d.id) && !vorhanden.has(d.id))];
            }
            const bekannt = new Set(alt.map((d) => d.id));
            return [...alt, ...antwort.eintraege.filter((d) => !bekannt.has(d.id))];
          });
          this.gesamt.set(antwort.gesamt);
          this.laedt.set(false);
          this.fehlerWeitere.set(false);
        },
        error: (fehler: unknown) => {
          if (anfrage !== this.ladeAnfrage) return;
          this.laedt.set(false);
          this.fehlerLaden.set(httpFehlerMeldung(fehler));
        },
      });
  }

  private lokalerZustandswechsel(
    neueEintraege: readonly Dokument[],
    bisherigeEintraege: readonly Dokument[],
    geschuetzt: ReadonlySet<string>,
  ): string | null {
    const bisherigeZustaende = new Map(
      bisherigeEintraege.map(
        (dokument) => [dokument.id, dokument.lokalerKlassifizierungszustand] as const,
      ),
    );
    const meldungen = neueEintraege.flatMap((dokument) => {
      const bisherigerZustand = bisherigeZustaende.get(dokument.id);
      if (
        geschuetzt.has(dokument.id) ||
        !bisherigeZustaende.has(dokument.id) ||
        bisherigerZustand === dokument.lokalerKlassifizierungszustand
      ) {
        return [];
      }

      const titel = dokument.titel?.trim() || dokument.dateiname || this.texte.ohneTitel;
      if (!dokument.lokalerKlassifizierungszustand && bisherigerZustand === 'ONLINE_ANGEFORDERT') {
        return [this.texte.onlineVorschlagEingetroffen(titel)];
      }
      const zustand = dokument.lokalerKlassifizierungszustand
        ? this.texte.lokaleZustaende[dokument.lokalerKlassifizierungszustand]
        : this.texte.lokalerZustandNichtVerfuegbar;
      return [this.texte.lokalerZustandGeaendert(titel, zustand)];
    });
    return meldungen.length > 0 ? meldungen.join(' ') : null;
  }

  protected neuLaden(meldung: string, dokumentId?: string): void {
    this.meldung.set(meldung);
    this.zaehler.auffrischen();
    this.laden(false, dokumentId, meldung);
    afterNextRender(() => this.ueberschrift().nativeElement.focus(), { injector: this.injector });
  }

  protected entwurfGeaendert(dokumentId: string): void {
    this.aktualisiert.delete(dokumentId);
  }
}
