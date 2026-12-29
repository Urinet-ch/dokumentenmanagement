import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { BreakpointObserver } from '@angular/cdk/layout';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, RouterLink } from '@angular/router';
import {
  Subject,
  Subscription,
  catchError,
  debounceTime,
  distinctUntilChanged,
  map,
  of,
  switchMap,
} from 'rxjs';
import { Dokumentart, Kontakt, Suchtreffer, WissensIndexZeile } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { AnzeigeTitel, TitelAnzeige, anzeigeTitel } from '../gemeinsam/anzeige-titel';
import { betrag, datum } from '../gemeinsam/format';
import { httpFehlerMeldung, httpRetryAfterSekunden } from '../gemeinsam/http-fehler';
import { Info } from '../gemeinsam/info';
import { retryAfterCountdown } from '../gemeinsam/retry-after';
import { Symbol } from '../gemeinsam/symbol';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { SucheZustand } from './suche-zustand';
import { Suchanfrage, SuchePort } from './suche-port';
import { HttpSucheService } from './http-suche.service';
import { Filterwerte, GROESSE, HYBRID_MAX, LEERE_FILTER, Pruefung, SEITE_MAX, aktiveFilter, imModus, pruefen, wirksamerModus } from './suchfilter';

const STATI = [
  'NEU',
  'VERARBEITUNG',
  'EINGANGSKORB',
  'ARCHIVIERUNG',
  'ARCHIVIERUNG_FEHLER',
  'ARCHIVIERT',
  'FEHLER',
  'VERWORFEN',
] as const;

/**
 * Seite «Suche» (Req 14.1, 14.2, 14.4, 14.7): Suchfeld, Filterleiste und Trefferliste mit hervorgehobener Textstelle.
 * Was sichtbar ist, entscheidet allein das Archiv (Req 2.3); die Seite zeigt nur, was die API liefert.
 */
@Component({
  selector: 'app-suche',
  providers: [{ provide: SuchePort, useClass: HttpSucheService }],
  imports: [Info, MatButtonModule, MatProgressBarModule, RouterLink, Symbol, TitelAnzeige],
  templateUrl: './suche.html',
  styleUrl: './suche.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Suche {
  private readonly port = inject(SuchePort);
  private readonly zustand = inject(SucheZustand);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly zerstoert = inject(DestroyRef);

  protected readonly texte = TEXTE.suche;
  protected readonly stati = STATI;
  protected readonly datum = datum;
  protected readonly betrag = betrag;

  protected readonly mobil = toSignal(
    inject(BreakpointObserver)
      .observe('(max-width: 959.98px)')
      .pipe(map((z) => z.matches)),
    { initialValue: true },
  );
  private readonly filterGeoeffnet = signal<boolean | null>(null);
  /** Seltene Filter unter «Weitere Filter» (Entscheid Fabian 29.11.2026): Zahl der gesetzten. */
  protected readonly weitereGesetzt = computed(() => {
    const f = this.filter();
    return [f.betragVon, f.betragBis, f.richtung, f.geschaeftsjahr, f.belegnummer].filter(
      (wert) => String(wert ?? '').trim() !== '',
    ).length;
  });
  protected readonly filterOffen = computed(() => this.filterGeoeffnet() ?? !this.mobil());

  protected readonly filter = this.zustand.filter;
  protected readonly ergebnis = this.zustand.ergebnis;
  protected readonly arten = signal<Dokumentart[]>([]);
  protected readonly laeuft = signal(false);
  protected readonly pruefFehler = signal<Pruefung[]>([]);
  protected readonly fehler = signal<string | null>(null);
  protected readonly wiederholbar = signal(false);
  protected readonly wissenTreffer = signal<WissensIndexZeile[]>([]);
  protected readonly wissenLaeuft = signal(false);
  protected readonly wissenFehler = signal<string | null>(null);
  protected readonly wissenDegradiert = signal(false);
  protected readonly wissenBegriff = signal<string | null>(null);
  protected readonly wissenWiederholbar = signal(false);
  private wissenAnfrage?: Suchanfrage;
  private wissenLaufend?: Subscription;
  private retryWarte?: Subscription;
  protected readonly retryNach = signal<number | null>(null);

  protected readonly darfKontakte = computed(() => this.anmeldung.darf('A6'));
  /** Wissensseiten in den Treffern nur bei freigeschaltetem Wissen (Spec 04, Req 22.5); bis geladen keine. */
  protected readonly wissen = computed(() => this.anmeldung.darf('A15'));
  protected readonly partnerEingabe = signal('');
  protected readonly partnerVorschlaege = signal<Kontakt[] | null>(null);
  private readonly partnerSuche = new Subject<string>();
  private fehlerAnfrage: Suchanfrage | null = null;

  protected readonly anzahlFilter = computed(() => aktiveFilter(this.filter()));
  private readonly weitereGeoeffnet = signal(false);
  protected readonly weitereOffen = this.weitereGeoeffnet.asReadonly();
  protected readonly artName = computed(() => {
    const namen = new Map(this.arten().map((a) => [a.code, a.name]));
    return (code: string | null | undefined) =>
      code ? (namen.get(code) ?? code) : this.texte.ohneArt;
  });
  /** Massgebend ist der Modus der gesendeten Anfrage, nicht die Antwort allein. */
  protected readonly hybrid = computed(() => this.zustand.gesendet()?.modus === 'hybrid');
  protected readonly angezeigt = computed(() => {
    const e = this.ergebnis();
    return e ? (this.hybrid() ? e.treffer.slice(0, HYBRID_MAX) : e.treffer) : [];
  });
  protected readonly volltextAn = computed(() => wirksamerModus(this.filter()) === 'volltext');
  protected readonly seiten = computed(() => {
    const e = this.ergebnis();
    return e ? Math.max(1, Math.min(Math.ceil(e.gesamt / (e.groesse || GROESSE)), SEITE_MAX + 1)) : 0;
  });

  private readonly trefferUeberschrift = viewChild<ElementRef<HTMLElement>>('trefferUeberschrift');
  private laufend?: Subscription;

  constructor() {
    // Werden die Funktionen erst nach der Suche geladen, folgt die Wissenssuche für den gesendeten Begriff nach
    effect(() => {
      if (this.wissen()) {
        untracked(() => {
          if (this.wissenAnfrage?.q && this.wissenBegriff() === null) this.wissenSuchen(this.wissenAnfrage);
        });
      }
    });
    this.zustand.fuer(`${this.anmeldung.benutzer()?.mandant ?? ''}/${this.anmeldung.benutzer()?.id ?? ''}`);
    const arten = this.port
      .dokumentarten()
      .pipe(catchError(() => of([] as Dokumentart[])))
      .subscribe((liste) => this.arten.set([...liste].sort((a, b) => a.name.localeCompare(b.name, 'de-CH'))));
    const partner = this.partnerSuche
      .pipe(
        map((q) => q.trim()),
        debounceTime(300),
        distinctUntilChanged(),
        switchMap((q) =>
          q.length < 2 ? of(null) : this.port.kontakte(q).pipe(catchError(() => of([] as Kontakt[]))),
        ),
      )
      .subscribe((liste) => this.partnerVorschlaege.set(liste === null ? null : liste.slice(0, 10)));
    this.zerstoert.onDestroy(() => {
      arten.unsubscribe();
      partner.unsubscribe();
      this.laufend?.unsubscribe();
      this.wissenLaufend?.unsubscribe();
      this.retryWarte?.unsubscribe();
    });
    // Begriff aus der Suche in der Kopfzeile (`/suche?q=`): ersetzt die übrigen Filter und sucht sofort
    let ausKopfzeile = false;
    const begriff = inject(ActivatedRoute, { optional: true })
      ?.queryParamMap.pipe(
        map((p) => p.get('q')),
        distinctUntilChanged(),
      )
      .subscribe((q) => {
        if (q !== null) {
          ausKopfzeile = true;
          this.filter.set({ ...LEERE_FILTER, q });
          this.suchen(0, false);
        }
      });
    this.zerstoert.onDestroy(() => begriff?.unsubscribe());
    if (this.weitereGesetzt() > 0) {
      this.weitereGeoeffnet.set(true);
      this.filterGeoeffnet.set(true);
    }
    if (!ausKopfzeile && this.ergebnis() === null) {
      this.suchen(0, false);
    } else if (!ausKopfzeile && this.zustand.gesendet()) {
      this.wissenSuchen(this.zustand.gesendet()!);
    }
  }

  protected setzen<K extends keyof Filterwerte>(feld: K, wert: Filterwerte[K]): void {
    this.filter.update((f) => ({ ...f, [feld]: wert }));
  }

  /** Wer nach Datum sortiert, sucht im Volltext (Req 2.7); die Oberfläche zeigt den Modus, der gesendet wird. */
  protected sortierungSetzen(sortierung: Filterwerte['sortierung']): void {
    this.filter.update((f) => ({ ...f, sortierung, volltext: sortierung === 'DATUM' ? true : f.volltext }));
  }

  /** Sendet die zuletzt gesendete Anfrage im neuen Modus ab Seite 0; wer «Volltext» ausschaltet, sortiert nach Relevanz. */
  protected volltextSetzen(an: boolean, fokus = false): void {
    this.filter.update((f) => ({ ...f, volltext: an, sortierung: 'RELEVANZ' }));
    const letzte = this.zustand.gesendet();
    if (letzte?.q) {
      this.senden(imModus(letzte, an), fokus);
    }
  }

  protected wert(ereignis: Event): string {
    return (ereignis.target as HTMLInputElement | HTMLSelectElement).value;
  }

  protected weitereUmschalten(): void {
    this.weitereGeoeffnet.set(!this.weitereOffen());
  }

  protected filterUmschalten(): void {
    this.filterGeoeffnet.set(!this.filterOffen());
  }

  protected absenden(ereignis: Event): void {
    ereignis.preventDefault();
    this.suchen(0, true);
  }

  protected zuruecksetzen(): void {
    this.filter.update((f) => ({ ...LEERE_FILTER, q: f.q, sortierung: f.sortierung, volltext: f.volltext }));
    this.partnerEingabe.set('');
    this.partnerVorschlaege.set(null);
    this.suchen(0, false);
  }

  protected partnerTippen(text: string): void {
    this.partnerEingabe.set(text);
    this.partnerSuche.next(text);
  }

  protected partnerWaehlen(id: string | null | undefined, name: string | null | undefined): void {
    if (!id) {
      return;
    }
    this.filter.update((f) => ({ ...f, partnerId: id, partnerName: name ?? '' }));
    this.partnerEingabe.set('');
    this.partnerVorschlaege.set(null);
    this.suchen(0, true);
  }

  protected partnerEntfernen(): void {
    this.filter.update((f) => ({ ...f, partnerId: '', partnerName: '' }));
    this.suchen(0, true);
  }

  protected kontaktName(k: Kontakt): string {
    return [k.vorname, k.name].filter(Boolean).join(' ') + (k.ort ? `, ${k.ort}` : '');
  }

  protected blaettern(richtung: -1 | 1): void {
    const letzte = this.zustand.gesendet();
    if (!letzte) {
      this.suchen(this.zustand.seite() + richtung, true);
      return;
    }
    this.senden({ ...letzte, seite: Math.min(Math.max((letzte.seite ?? 0) + richtung, 0), SEITE_MAX) }, true);
  }

  protected wiederholen(): void {
    if (this.retryNach() === null && this.fehlerAnfrage) {
      this.senden(this.fehlerAnfrage, true);
    }
  }

  protected wissenWiederholen(): void {
    if (this.retryNach() === null && this.wissenAnfrage) this.wissenSuchen(this.wissenAnfrage);
  }

  private wissenSuchen(anfrage: Suchanfrage): void {
    if (this.retryNach() !== null) return;
    this.wissenLaufend?.unsubscribe();
    this.wissenAnfrage = anfrage;
    this.wissenTreffer.set([]);
    this.wissenFehler.set(null);
    this.wissenDegradiert.set(false);
    this.wissenWiederholbar.set(false);
    const q = untracked(() => this.wissen()) ? anfrage.q : undefined;
    this.wissenBegriff.set(q ?? null);
    this.wissenLaeuft.set(!!q);
    if (!q) return;
    this.wissenLaufend = this.port.wissen(q, anfrage.modus).subscribe({
      next: (ergebnis) => {
        this.wissenTreffer.set(ergebnis.treffer);
        this.wissenDegradiert.set(ergebnis.degradiert);
        this.wissenLaeuft.set(false);
      },
      error: (fehler: unknown) => {
        this.wissenFehler.set(meldung(fehler));
        this.wissenLaeuft.set(false);
        const status = fehler instanceof HttpErrorResponse ? fehler.status : 0;
        this.wissenWiederholbar.set(status === 0 || status === 429 || status >= 500);
        if (status === 429) {
          this.wartenNach429(fehler, (text) => this.wissenFehler.set(text));
        }
      },
    });
  }

  /** Ohne Titel der Dateiname als Platzhalter, auch in NEU, VERARBEITUNG und FEHLER (Req 14.9). */
  protected titel(t: Suchtreffer): AnzeigeTitel {
    return anzeigeTitel(t.titel, null, t.dateiname);
  }

  private suchen(seite: number, fokus: boolean): void {
    const geprueft = pruefen(this.filter(), seite);
    if (geprueft.fehler) {
      this.pruefFehler.set(geprueft.fehler);
      this.filterGeoeffnet.set(true);
      return;
    }
    this.pruefFehler.set([]);
    this.senden(geprueft.anfrage, fokus);
  }

  private senden(anfrage: Suchanfrage, fokus: boolean): void {
    if (this.retryNach() !== null) return;
    this.retryWarte?.unsubscribe();
    this.retryNach.set(null);
    this.wissenSuchen(anfrage);
    this.fehler.set(null);
    this.wiederholbar.set(false);
    this.laeuft.set(true);
    this.fehlerAnfrage = anfrage;
    this.laufend?.unsubscribe();
    this.laufend = this.port.suchen(anfrage).subscribe({
      next: (ergebnis) => {
        this.zustand.seite.set(anfrage.seite ?? 0);
        this.zustand.gesendet.set(anfrage);
        this.ergebnis.set(ergebnis);
        this.laeuft.set(false);
        this.fehlerAnfrage = null;
        if (fokus) {
          queueMicrotask(() => this.trefferUeberschrift()?.nativeElement.focus());
        }
      },
      error: (fehler: unknown) => {
        this.laeuft.set(false);
        this.fehler.set(meldung(fehler));
        // 400/401/403/404 liefern beim selben Request wieder dasselbe: «Erneut versuchen» nur bei vorübergehenden Fehlern
        const status = fehler instanceof HttpErrorResponse ? fehler.status : 0;
        this.wiederholbar.set(status === 0 || status === 429 || status >= 500);
        if (status === 429) {
          this.wartenNach429(fehler, (text) => this.fehler.set(text));
        }
      },
    });
  }

  private wartenNach429(fehler: unknown, meldungSetzen: (text: string) => void): void {
    const sekunden = httpRetryAfterSekunden(fehler);
    if (sekunden === 0) return;
    const wartezeit = Math.max(sekunden ?? 1, this.retryNach() ?? 0);
    this.retryWarte?.unsubscribe();
    this.retryNach.set(wartezeit);
    meldungSetzen(TEXTE.httpFehler.zuViele(wartezeit));
    this.retryWarte = retryAfterCountdown(wartezeit).subscribe((rest) => {
      this.retryNach.set(rest || null);
      meldungSetzen(TEXTE.httpFehler.zuViele(rest));
    });
  }
}

function meldung(fehler: unknown): string {
  const status = fehler instanceof HttpErrorResponse ? fehler.status : -1;
  return status === 400 ? TEXTE.suche.fehlerAnfrage : httpFehlerMeldung(fehler);
}
