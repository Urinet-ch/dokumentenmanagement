import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnChanges,
  OnDestroy,
  OnInit,
  SimpleChanges,
  computed,
  inject,
  input,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import {
  StapelMeldung,
  StapelProtokoll,
  StapelService,
  StapelZusammenfassung,
} from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { httpFehlerMeldung } from '../gemeinsam/http-fehler';
import { zeitpunkt } from '../gemeinsam/format';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { Symbol } from '../gemeinsam/symbol';
import { TEXTE } from '../gemeinsam/texte.de-CH';

type VorschauLadezustand = 'laedt' | 'ok' | 'fehler' | 'leer';

@Component({
  selector: 'app-stapel',
  imports: [MatButtonModule, MatProgressBarModule, RouterLink, Symbol],
  templateUrl: './stapel.html',
  styleUrl: './stapel.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Stapel implements OnChanges, OnDestroy, OnInit {
  private readonly api = inject(StapelService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly destroyRef = inject(DestroyRef);

  readonly id = input<string | undefined>();
  protected readonly texte = TEXTE.stapel;
  protected readonly zeitpunkt = zeitpunkt;
  protected readonly stapel = signal<readonly StapelZusammenfassung[]>([]);
  protected readonly listeLaedt = signal(true);
  protected readonly listeFehler = signal<string | null>(null);
  protected readonly protokoll = signal<StapelProtokoll | null>(null);
  protected readonly protokollLaedt = signal(false);
  protected readonly protokollFehler = signal<string | null>(null);
  protected readonly vorschauStatus = signal<VorschauLadezustand>('leer');
  protected readonly vorschauUrl = signal<string | null>(null);
  protected readonly vorschauSeite = signal(1);
  protected readonly aktionLaeuft = signal(false);
  protected readonly aktionGesendetFuerId = signal<string | null>(null);
  protected readonly meldung = signal('');
  protected readonly fehlerAktion = signal<string | null>(null);
  protected readonly darfBearbeiten = computed(() => this.anmeldung.darf('A26'));
  protected readonly seiten = computed(() => this.protokoll()?.seiten ?? []);
  protected readonly dokumente = computed(() => this.protokoll()?.dokumente ?? []);
  private vorschauAnfrage = 0;
  private listeAnfrage = 0;
  private protokollAnfrage = 0;
  private aktionAnfrage = 0;

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['id'] && !changes['id'].firstChange) {
      this.aktionAnfrage++;
      this.aktionLaeuft.set(false);
      this.meldung.set('');
      this.fehlerAktion.set(null);
      this.laden();
    }
  }

  ngOnInit(): void {
    this.laden();
  }

  ngOnDestroy(): void {
    this.protokollAnfrage++;
    this.listeAnfrage++;
    this.vorschauAnfrage++;
    this.aktionAnfrage++;
    this.vorschauZuruecksetzen();
  }

  protected laden(): void {
    this.ladenListe();
    const id = this.id();
    const anfrage = ++this.protokollAnfrage;
    this.vorschauAnfrage++;
    this.protokoll.set(null);
    this.protokollFehler.set(null);
    this.vorschauStatus.set('leer');
    this.vorschauZuruecksetzen();
    if (id) {
      this.ladenProtokoll(id, anfrage);
    } else {
      this.protokollLaedt.set(false);
    }
  }

  protected statusName(status: string | undefined): string {
    return status ? (this.texte.statusNamen[status] ?? status) : this.texte.nichtVerfuegbar;
  }

  protected profilName(profil: string | undefined): string {
    return profil ? (this.texte.profilNamen[profil] ?? profil) : this.texte.nichtVerfuegbar;
  }

  protected seitenTyp(typ: string | undefined): string {
    return typ ? (this.texte.seitenTypen[typ] ?? typ) : this.texte.nichtVerfuegbar;
  }

  protected meldungText(meldung: StapelMeldung): string {
    const code = meldung.code ?? this.texte.nichtVerfuegbar;
    const text = this.texte.meldungen[code] ?? code;
    return meldung.seite ? `${text} (Seite ${meldung.seite})` : text;
  }

  protected seitenZaehler(wert: number | undefined): number {
    return wert ?? 0;
  }

  protected vorschauLaden(nummer: number): void {
    const id = this.id();
    const anfrage = ++this.vorschauAnfrage;
    if (!id || nummer < 1 || nummer > this.seiten().length) {
      this.vorschauStatus.set('leer');
      return;
    }
    this.vorschauStatus.set('laedt');
    this.vorschauSeite.set(nummer);
    this.api
      .apiV1StapelIdSeitenNummerVorschauGet(id, nummer)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (bild) => {
          if (anfrage !== this.vorschauAnfrage) return;
          this.vorschauUrl.update((alt) => {
            if (alt) URL.revokeObjectURL(alt);
            return URL.createObjectURL(bild);
          });
          this.vorschauStatus.set('ok');
        },
        error: () => {
          if (anfrage !== this.vorschauAnfrage) return;
          this.vorschauStatus.set('fehler');
        },
      });
  }

  protected vorschauNavigationMoeglich(richtung: number): boolean {
    const status = this.vorschauStatus();
    const nummer = this.vorschauSeite() + richtung;
    return (
      (status === 'ok' || status === 'fehler') && nummer >= 1 && nummer <= this.seiten().length
    );
  }

  protected vorschauNavigieren(richtung: number): void {
    if (this.vorschauNavigationMoeglich(richtung)) {
      this.vorschauLaden(this.vorschauSeite() + richtung);
    }
  }

  protected aktionAusfuehren(aktion: 'neu-analysieren' | 'als-ein-dokument'): void {
    const id = this.id();
    if (!id || this.aktionGesendetFuerId() === id) return;
    const anfrageNr = ++this.aktionAnfrage;
    this.aktionLaeuft.set(true);
    this.fehlerAktion.set(null);
    const anfrage =
      aktion === 'neu-analysieren'
        ? this.api.apiV1StapelIdNeuAnalysierenPost(id)
        : this.api.apiV1StapelIdAlsEinDokumentPost(id);
    schreibanfrage(anfrage).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        if (anfrageNr !== this.aktionAnfrage || id !== this.id()) return;
        this.meldung.set(this.texte.aktionGesendet);
        this.aktionGesendetFuerId.set(id);
        this.aktionLaeuft.set(false);
      },
      error: (fehler: unknown) => {
        if (anfrageNr !== this.aktionAnfrage || id !== this.id()) return;
        this.fehlerAktion.set(
          fehler instanceof HttpErrorResponse && fehler.status === 409
            ? this.texte.statusKonflikt
            : httpFehlerMeldung(fehler),
        );
        this.aktionLaeuft.set(false);
      },
    });
  }

  protected dokumentTitel(id: string | undefined): string {
    return id ? this.texte.dokumentOeffnen(id) : this.texte.dokument;
  }

  protected protokollHerunterladen(): void {
    const protokoll = this.protokoll();
    if (!protokoll) return;
    const blob = new Blob([`${JSON.stringify(protokoll, null, 2)}\n`], {
      type: 'application/json;charset=utf-8',
    });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'stapelprotokoll.json';
    link.hidden = true;
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 0);
  }

  private ladenListe(): void {
    const anfrage = ++this.listeAnfrage;
    this.listeLaedt.set(true);
    this.listeFehler.set(null);
    this.api
      .apiV1StapelGet()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (stapel) => {
          if (anfrage !== this.listeAnfrage) return;
          this.stapel.set(stapel);
          this.listeLaedt.set(false);
        },
        error: (fehler: unknown) => {
          if (anfrage !== this.listeAnfrage) return;
          this.listeFehler.set(httpFehlerMeldung(fehler));
          this.listeLaedt.set(false);
        },
      });
  }

  private ladenProtokoll(id: string, anfrage: number): void {
    this.protokollLaedt.set(true);
    this.api
      .apiV1StapelIdGet(id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (protokoll) => {
          if (anfrage !== this.protokollAnfrage) return;
          this.protokoll.set(protokoll);
          this.protokollLaedt.set(false);
          if ((protokoll.seiten?.length ?? 0) > 0) {
            this.vorschauLaden(1);
          }
        },
        error: (fehler: unknown) => {
          if (anfrage !== this.protokollAnfrage) return;
          this.protokollFehler.set(httpFehlerMeldung(fehler));
          this.protokollLaedt.set(false);
        },
      });
  }

  private vorschauZuruecksetzen(): void {
    const url = this.vorschauUrl();
    if (url) URL.revokeObjectURL(url);
    this.vorschauUrl.set(null);
  }
}
