import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  OnDestroy,
  OnInit,
  Signal,
  afterNextRender,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import {
  Observable,
  Subject,
  Subscription,
  catchError,
  distinctUntilChanged,
  map,
  of,
  startWith,
  switchMap,
  tap,
  timer,
} from 'rxjs';
import {
  Dokument,
  DokumentAenderung,
  Dokumentart,
  DokumenteService,
  Bewertung,
  Kontakt,
  KontakteService,
  SteuerMarkierung,
  SteuerMarkierungAngaben,
  SteuerunterlagenService,
} from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import {
  EingabeWert,
  EingabeWerte,
  EingabenFortsetzung,
} from '../gemeinsam/anmeldung/eingaben-fortsetzung';
import { TitelAnzeige, anzeigeTitel } from '../gemeinsam/anzeige-titel';
import { httpFehlerText } from '../gemeinsam/http-fehler';
import { WarteSperre429 } from '../gemeinsam/retry-after';
import { Info } from '../gemeinsam/info';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { Symbol } from '../gemeinsam/symbol';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { EingangskorbEntwurfSpeicher } from './entwurf-speicher';
import { DublettenVergleich } from './dubletten-vergleich';
import { Scanqualitaet } from './scanqualitaet';
import { DokumentGrossansicht } from './dokument-grossansicht';
import {
  ZusatzFeld,
  anzeigeText,
  gleicheKlassifikationen,
  istListe,
  listeAus,
  listeZu,
  zusatzFelder as schemaZusatzFelder,
  zusatzGueltig,
} from '../dokument/aenderung';
import { KlassifikationenFormular } from '../dokument/klassifikationen-formular';
import {
  DokumentKlassifikationenService,
  KlassifikationenLadezustand,
  LEERE_DOKUMENT_KLASSIFIKATIONEN,
} from '../dokument/klassifikationen';
import { Listenfeld } from '../dokument/listenfeld';
import { zeitpunkt } from '../gemeinsam/format';
import { zahlEingabeLesen } from '../gemeinsam/zahlformat';
import {
  AktionFehler,
  Entwurf,
  EntwurfFeld,
  bestaetigungAus,
  betragAnzeige,
  betragGueltig,
  bittePruefen,
  datumAnzeige,
  eingangAnzeige,
  entwurfAus,
  erkannterPartner,
  feldName,
  fehlerAus,
  istProbelaufVorschlag,
} from './entwurf';

type Modus = 'ansicht' | 'formular' | 'rueckfragePdfa' | 'rueckfrageFrist' | 'verwerfen';
type Zusatz = { ohnePdfa?: boolean; fristAbgelaufenAkzeptiert?: boolean };
type SteuerVorschlagAnzeige = {
  steuerjahr: string | null;
  kategorieCode: string | null;
  betrag: number | null;
  bittePruefen: boolean;
  waehrung?: string | null;
};
type SteuerKorrektur = {
  steuerjahr: string;
  kategorieCode: string;
  betrag: string;
  waehrung: string;
  begruendung: string;
};
type SteuerKorrekturFeld = keyof SteuerKorrektur;

function steuerjahrVorbelegung(datum: string, eingang: string): string {
  const belegjahr = /^(\d{4})-\d{2}-\d{2}$/.exec(datum)?.[1];
  if (belegjahr) return belegjahr;
  const zeitpunkt = new Date(eingang);
  return Number.isNaN(zeitpunkt.getTime())
    ? ''
    : new Intl.DateTimeFormat('en', { timeZone: 'Europe/Zurich', year: 'numeric' }).format(
        zeitpunkt,
      );
}

function steuerVorschlaegeAus(vorschlag: object | null | undefined): SteuerVorschlagAnzeige[] {
  if (!vorschlag || typeof vorschlag !== 'object') return [];
  const werte = (vorschlag as Record<string, unknown>)['steuerVorschlaege'];
  if (!Array.isArray(werte)) return [];
  return werte
    .filter(
      (wert): wert is SteuerVorschlagAnzeige =>
        typeof wert === 'object' &&
        wert !== null &&
        ((wert as SteuerVorschlagAnzeige).steuerjahr === null ||
          typeof (wert as SteuerVorschlagAnzeige).steuerjahr === 'string') &&
        ((wert as SteuerVorschlagAnzeige).kategorieCode === null ||
          typeof (wert as SteuerVorschlagAnzeige).kategorieCode === 'string') &&
        ((wert as SteuerVorschlagAnzeige).betrag === null ||
          typeof (wert as SteuerVorschlagAnzeige).betrag === 'number') &&
        typeof (wert as SteuerVorschlagAnzeige).bittePruefen === 'boolean' &&
        ((wert as SteuerVorschlagAnzeige).waehrung === null ||
          (wert as SteuerVorschlagAnzeige).waehrung === undefined ||
          typeof (wert as SteuerVorschlagAnzeige).waehrung === 'string'),
    )
    .map((wert) => {
      const waehrung = wert.waehrung && /^[A-Z]{3}$/.test(wert.waehrung) ? wert.waehrung : null;
      return { ...wert, waehrung, bittePruefen: wert.bittePruefen || !waehrung };
    });
}

function istObjekt(wert: unknown): wert is Record<string, unknown> {
  return typeof wert === 'object' && wert !== null && !Array.isArray(wert);
}

function probeWertVorhanden(wert: unknown): boolean {
  return (
    wert !== null &&
    wert !== undefined &&
    !(typeof wert === 'string' && wert.trim() === '') &&
    !(Array.isArray(wert) && wert.length === 0)
  );
}

const NEU_LADEN = new Set(['STATUS_KONFLIKT', 'VERSION_KONFLIKT', 'NICHT_GEFUNDEN']);
const IM_FORMULAR: Record<string, string> = {
  BELEGNUMMER_VERGEBEN: 'belegnummer',
  PARTNER_UNBEKANNT: 'partner',
  KLASSIFIKATION_UNGUELTIG: '',
  ANFRAGE_UNGUELTIG: '',
};

/** Ein Dokument im Eingangskorb mit Vorschau, Vorschlag und den Aktionen nach Rechtematrix (Req 8.1, 8.5, 8.7). */
@Component({
  selector: 'app-eingangskorb-karte',
  imports: [
    MatButtonModule,
    MatDialogModule,
    RouterLink,
    TitelAnzeige,
    Listenfeld,
    KlassifikationenFormular,
    DublettenVergleich,
    Scanqualitaet,
    Info,
    Symbol,
  ],
  templateUrl: './eingangskorb-karte.html',
  styleUrl: './eingangskorb-karte.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class EingangskorbKarte implements OnInit, OnDestroy {
  private readonly api = inject(DokumenteService);
  private readonly kontakte = inject(KontakteService);
  private readonly steuerApi = inject(SteuerunterlagenService);
  private readonly klassifikationenService = inject(DokumentKlassifikationenService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly eingabenFortsetzung = inject(EingabenFortsetzung);
  private readonly entwurfSpeicher = inject(EingangskorbEntwurfSpeicher);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly destroyRef = inject(DestroyRef);
  private readonly dialog = inject(MatDialog);

  readonly dokument = input.required<Dokument>();
  readonly arten = input<ReadonlyMap<string, Dokumentart>>(new Map());
  readonly kiFreigegeben = input(false);
  /** Aktion gelungen; die Seite zeigt die Meldung und lädt neu. */
  readonly erledigt = output<string>();
  readonly dublettenEntschieden = output<string>();
  /** Der Benutzer hat nach einem Konflikt das Neuladen bestätigt. */
  readonly veraltet = output<string>();

  protected readonly texte = TEXTE.eingangskorb;
  protected readonly texteHttp = TEXTE.httpFehler;
  protected readonly texteFortsetzung = TEXTE.eingabenFortsetzung;
  protected readonly betragAnzeige = betragAnzeige;
  protected readonly richtungen = ['EINNAHME', 'AUSGABE'];
  protected readonly vertraulichkeiten = ['', 'NORMAL', 'INTERN', 'PERSONAL'];

  protected readonly entwurf = linkedSignal<Entwurf>(() => entwurfAus(this.dokument()));
  protected readonly zusatzEingaben = linkedSignal<Record<string, string>>(() =>
    this.zusatzStart(),
  );
  private readonly kiVorschlagEreignis = computed(() => {
    const dokument = this.dokument();
    return `${dokument.version}|${dokument.status}|${dokument.fehler ?? ''}|${Boolean(dokument.vorschlag)}|${this.kiFreigegeben()}`;
  });
  protected readonly kiVorschlagNeuanforderungErfolgreich = linkedSignal({
    source: () => this.kiVorschlagEreignis(),
    computation: () => false,
  });
  protected readonly klassifikationEingaben = linkedSignal<
    Readonly<Record<string, readonly string[]>>
  >(() =>
    Object.fromEntries(
      Object.entries(this.dokument().klassifikationen ?? {}).map(([code, werte]) => [
        code,
        [...werte],
      ]),
    ),
  );
  private readonly aktuelleVersion = linkedSignal(() => this.dokument().version);
  private readonly aenderungGespeichert = signal(false);
  protected readonly modus = signal<Modus>('ansicht');
  protected readonly laeuft = signal(false);
  protected readonly probeBewertungen = linkedSignal<Record<string, Bewertung>>(() => {
    this.dokument();
    return {};
  });
  protected readonly fehler = signal('');
  protected readonly konfliktNeuLaden = signal(false);
  protected readonly entwurfWiederhergestellt = signal(false);
  protected readonly eingabenWiederhergestellt = signal(false);
  protected readonly dateiNeuWaehlen = signal(false);
  protected readonly fehlerFelder = signal<readonly string[]>([]);
  protected readonly grund = signal('');
  protected readonly vorschauUrl = signal<string | null>(null);
  protected readonly treffer = signal<readonly Kontakt[] | null>(null);
  protected readonly darfPartnerAnlegen = computed(() => this.anmeldung.darf('A12'));
  protected readonly partnerNeuOffen = signal(false);
  protected readonly partnerNeuName = signal('');
  protected readonly partnerNeuTyp = signal<'' | 'PERSON' | 'ORGANISATION'>('');
  protected readonly partnerNeuTreffer = signal<readonly Kontakt[] | null>(null);
  protected readonly partnerNeuGeprueft = signal('');
  private readonly partnerNeuSchluessel = signal<string | null>(null);
  protected readonly partnerNeuLaeuft = signal(false);
  protected readonly partnerNeuFehler = signal('');
  private zusatz: Zusatz = {};
  /** Hat der Benutzer die Vertraulichkeit im Formular selbst gewählt? Sonst folgt sie der Art (Req 2.22). */
  private vertraulichkeitGewaehlt = false;
  private zurueck: Modus = 'ansicht';
  private readonly suche = new Subject<string>();
  protected readonly retrySperre = new WarteSperre429();
  protected readonly retryNach = this.retrySperre.restzeit;

  schuetztEntwurf(): boolean {
    return this.modus() !== 'ansicht' || this.entwurfWiederhergestellt();
  }

  protected readonly id = computed(() => this.dokument().id);
  protected readonly probe = computed(() => istProbelaufVorschlag(this.dokument()));
  private readonly probeVorschlag = computed(() => {
    const vorschlag = this.dokument().vorschlag;
    return istObjekt(vorschlag) ? vorschlag : {};
  });
  private readonly probeArtCode = computed(() => {
    const art = this.probeVorschlag()['art'];
    return this.probe() && typeof art === 'string' ? art : '';
  });
  /** Titel, Vorschlag oder Dateiname als Platzhalter (Req 8.11); der Dateiname geht nie in `titel` des Entwurfs. */
  protected readonly anzeige = computed(() =>
    anzeigeTitel(this.dokument().titel, this.entwurf().titel, this.dokument().dateiname),
  );
  protected readonly titel = computed(() => this.anzeige().text);
  protected grossansichtOeffnen(): void {
    const dokument = this.dokument();
    this.dialog.open(DokumentGrossansicht, {
      data: { id: dokument.id, titel: this.titel(), seiten: dokument.seiten ?? 0 },
      width: '100vw',
      height: '100dvh',
      maxWidth: '1100px',
      maxHeight: '1000px',
      ariaLabel: this.texte.grossansicht.dialogTitel(this.titel()),
      ariaModal: true,
    });
  }
  protected readonly steuerVorschlaege = computed(() =>
    steuerVorschlaegeAus(this.dokument().vorschlag),
  );
  protected readonly qrHinweis = computed(() => {
    const vorschlag = this.dokument().vorschlag;
    if (!istObjekt(vorschlag) || !istObjekt(vorschlag['qr'])) {
      return null;
    }
    const qr = vorschlag['qr'];
    const anzahl = qr['anzahl'];
    const mehrere =
      typeof anzahl === 'number' && Number.isInteger(anzahl) && anzahl > 1
        ? this.texte.qr.mehrere(anzahl)
        : '';
    if (qr['gueltig'] !== false && !mehrere) {
      return null;
    }
    const grund = typeof qr['grund'] === 'string' ? qr['grund'] : '';
    const ungueltig =
      qr['gueltig'] === false ? (this.texte.qr.gruende[grund] ?? this.texte.qr.unbekannt) : '';
    return [ungueltig, mehrere, this.texte.qr.bitteVergleichen].filter(Boolean).join(' ');
  });
  private readonly steuerjahrVorbelegung = computed(() =>
    steuerjahrVorbelegung(this.entwurf().datum, this.dokument().eingang),
  );
  protected readonly status = computed(() => this.dokument().status);
  protected readonly imKorb = computed(() => this.status() === 'EINGANGSKORB');
  protected readonly lokalerKlassifizierungszustand = computed(
    () => this.dokument().lokalerKlassifizierungszustand,
  );
  protected readonly ohneLokalesErgebnis = computed(
    () => this.imKorb() && this.lokalerKlassifizierungszustand() === 'OHNE_ERGEBNIS',
  );
  protected readonly onlineVorschlagAngefordert = computed(
    () => this.imKorb() && this.lokalerKlassifizierungszustand() === 'ONLINE_ANGEFORDERT',
  );
  protected readonly wartetAufLokalenVorschlag = computed(
    () => this.imKorb() && this.lokalerKlassifizierungszustand() === 'WARTET',
  );
  protected readonly darfBestaetigen = computed(() => this.imKorb() && this.anmeldung.darf('A7'));
  protected readonly darfSteuerBestaetigen = computed(
    () => this.darfBestaetigen() && this.anmeldung.darf('A31') && this.anmeldung.darf('A32'),
  );
  protected readonly darfSteuerKorrigieren = computed(
    () => this.imKorb() && this.anmeldung.darf('A30') && this.anmeldung.darf('A6'),
  );
  protected readonly steuerKorrekturLaeuft = signal<number | null>(null);
  private readonly steuerKorrekturen = linkedSignal<Record<number, SteuerKorrektur>>(() => {
    this.id();
    this.probe();
    return {};
  });
  private readonly steuerKorrekturSchluessel = linkedSignal<Record<number, string>>(() => {
    this.id();
    this.probe();
    return {};
  });
  private readonly steuerKorrekturenLokal = linkedSignal(() => {
    this.dokument();
    return [] as SteuerMarkierung[];
  });
  private readonly steuerLadeAnfrage = computed(() =>
    this.darfSteuerBestaetigen() && this.steuerVorschlaege().length > 0 ? this.id() : '',
  );
  protected readonly steuerMarkierungen = toSignal(
    toObservable(this.steuerLadeAnfrage).pipe(
      distinctUntilChanged(),
      switchMap(
        (anfrage): Observable<{ status: 'ok' | 'fehler' | 'laedt'; daten: SteuerMarkierung[] }> =>
          anfrage
            ? this.steuerApi.apiV1DokumenteIdSteuerMarkierungenGet(anfrage).pipe(
                map((daten) => ({ status: 'ok' as const, daten })),
                catchError(() => of({ status: 'fehler' as const, daten: [] })),
                startWith({ status: 'laedt' as const, daten: [] }),
              )
            : of({ status: 'ok' as const, daten: [] }),
      ),
    ),
    { initialValue: { status: 'laedt' as const, daten: [] } },
  );
  protected readonly steuerAuswahl = linkedSignal<ReadonlySet<string>>(() => {
    this.dokument();
    return new Set<string>();
  });
  protected readonly steuerPruefbar = computed(() =>
    [...this.steuerMarkierungen().daten, ...this.steuerKorrekturenLokal()]
      .filter((m, index, alle) => alle.findIndex((e) => e.id === m.id) === index)
      .filter((m) => m.status === 'VORGESCHLAGEN' && !!m.id && m.version !== undefined),
  );
  protected readonly darfAendern = computed(
    () => this.darfBestaetigen() && this.anmeldung.darf('A6'),
  );

  protected steuerAuswaehlen(id: string, ereignis: Event): void {
    const ausgewaehlt = (ereignis.target as HTMLInputElement).checked;
    this.steuerAuswahl.update((bisher) => {
      const neu = new Set(bisher);
      if (ausgewaehlt) neu.add(id);
      else neu.delete(id);
      return neu;
    });
  }
  protected steuerKorrektur(index: number): SteuerKorrektur {
    return (
      this.steuerKorrekturen()[index] ?? {
        steuerjahr: this.probe()
          ? ''
          : this.steuerjahrVorbelegung() || this.steuerVorschlaege()[index]?.steuerjahr || '',
        kategorieCode: this.probe() ? '' : (this.steuerVorschlaege()[index]?.kategorieCode ?? ''),
        betrag: this.probe() ? '' : (this.steuerVorschlaege()[index]?.betrag?.toString() ?? ''),
        waehrung: this.probe() ? '' : (this.steuerVorschlaege()[index]?.waehrung ?? ''),
        begruendung: '',
      }
    );
  }
  protected steuerKorrekturAendern(
    index: number,
    feld: SteuerKorrekturFeld,
    ereignis: Event,
  ): void {
    const wert = (ereignis.target as HTMLInputElement).value;
    if (this.steuerKorrektur(index)[feld] !== wert) {
      this.steuerKorrekturSchluessel.update((bisher) => {
        const neu = { ...bisher };
        delete neu[index];
        return neu;
      });
    }
    this.steuerKorrekturen.update((bisher) => ({
      ...bisher,
      [index]: { ...this.steuerKorrektur(index), [feld]: wert },
    }));
  }
  protected steuerKorrekturGueltig(index: number): boolean {
    const korrektur = this.steuerKorrektur(index);
    return (
      Number.isInteger(Number(korrektur.steuerjahr)) &&
      Number(korrektur.steuerjahr) >= 1 &&
      Number(korrektur.steuerjahr) <= 9999 &&
      korrektur.kategorieCode.trim().length > 0 &&
      /^-?\d{1,10}(?:\.\d{1,2})?$/.test(korrektur.betrag) &&
      /^[A-Z]{3}$/.test(korrektur.waehrung) &&
      korrektur.begruendung.trim().length > 0
    );
  }
  protected steuerKorrekturSpeichern(index: number): void {
    if (!this.steuerKorrekturGueltig(index) || this.steuerKorrekturLaeuft() !== null) return;
    const korrektur = this.steuerKorrektur(index);
    const angaben: SteuerMarkierungAngaben = {
      steuerjahr: Number(korrektur.steuerjahr),
      kategorieCode: korrektur.kategorieCode.trim(),
      betrag: Number(korrektur.betrag),
      waehrung: korrektur.waehrung,
      betragQuelle: 'MANUELL',
      teilbetrag: false,
      begruendung: korrektur.begruendung.trim(),
    };
    this.steuerKorrekturLaeuft.set(index);
    const schluessel = this.steuerKorrekturSchluessel()[index] ?? crypto.randomUUID();
    this.steuerKorrekturSchluessel.update((bisher) => ({ ...bisher, [index]: schluessel }));
    schreibanfrage(this.steuerApi.apiV1DokumenteIdSteuerMarkierungenPost(this.id(), angaben, schluessel))
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (markierung) => {
          this.steuerKorrekturenLokal.update((bisher) => [...bisher, markierung]);
          this.steuerKorrekturSchluessel.update((bisher) => {
            const neu = { ...bisher };
            delete neu[index];
            return neu;
          });
          this.steuerKorrekturLaeuft.set(null);
          this.erledigt.emit(this.texte.steuerKorrekturGespeichert);
        },
        error: (fehler: unknown) => {
          this.steuerKorrekturLaeuft.set(null);
          this.fehler.set(this.meldung(fehlerAus(fehler)));
        },
      });
  }
  protected readonly darfVertraulichkeit = computed(() => this.anmeldung.darf('A8'));
  protected readonly darfVerwerfen = computed(
    () => (this.imKorb() || this.status() === 'FEHLER') && this.anmeldung.darf('A9'),
  );
  protected readonly darfWiederholen = computed(
    () =>
      (this.status() === 'FEHLER' || this.status() === 'ARCHIVIERUNG_FEHLER') &&
      this.anmeldung.darf('A10'),
  );
  protected readonly darfLokalZuruecksetzen = computed(
    () => this.ohneLokalesErgebnis() && this.anmeldung.darf('A10'),
  );
  protected readonly darfKiVorschlagNeuAnfordern = computed(
    () =>
      this.imKorb() &&
      (!this.hatVorschlag() || this.lokalerVorschlag()) &&
      !this.onlineVorschlagAngefordert() &&
      this.kiFreigegeben() &&
      !this.kiVorschlagNeuanforderungErfolgreich() &&
      this.anmeldung.darf('A10'),
  );
  protected readonly lokalerVorschlag = computed(
    () => Boolean(this.dokument().lokalesModell) && this.hatVorschlag() && !this.onlineVorschlag(),
  );
  protected readonly zeitpunktLokalBereitstellung = computed(() =>
    zeitpunkt(this.dokument().lokalBereitgestelltAm),
  );
  protected readonly onlineVorschlag = computed(() => {
    const vorschlag = this.dokument().vorschlag;
    if (!istObjekt(vorschlag)) {
      return false;
    }
    return (
      vorschlag['vorschlagHerkunft'] === 'ONLINE' ||
      (istObjekt(vorschlag['herkunft']) && vorschlag['herkunft']['vorschlag'] === 'ONLINE')
    );
  });
  protected readonly ohneAktion = computed(
    () =>
      !this.darfBestaetigen() &&
      !this.darfVerwerfen() &&
      !this.darfWiederholen() &&
      !this.darfLokalZuruecksetzen() &&
      !this.kiVorschlagNeuanforderungErfolgreich() &&
      !this.darfKiVorschlagNeuAnfordern(),
  );
  protected readonly art = computed(() =>
    this.arten().get(this.entwurf().art || this.probeArtCode()),
  );
  private readonly probeArt = computed(() => this.arten().get(this.probeArtCode()));
  protected readonly klassifikationenStatus = this.klassifikationenLaden(
    computed(() => this.art()?.code ?? ''),
  );
  private readonly probeKlassifikationenStatus = this.klassifikationenLaden(this.probeArtCode);

  private klassifikationenLaden(code: Signal<string>) {
    return toSignal(
      toObservable(code).pipe(
        distinctUntilChanged(),
        switchMap((code): Observable<KlassifikationenLadezustand> =>
          code
            ? this.klassifikationenService.fuerArt(code).pipe(
                map((daten) => ({ status: 'ok', daten }) as const),
                catchError(
                  () => of({ status: 'fehler' }) as Observable<KlassifikationenLadezustand>,
                ),
                startWith({ status: 'laedt' } as const),
              )
            : of({ status: 'ok', daten: LEERE_DOKUMENT_KLASSIFIKATIONEN } as const),
        ),
      ),
      { initialValue: { status: 'laedt' } as const },
    );
  }
  protected readonly klassifikationenWerte = computed(() => {
    const werte = { ...this.klassifikationEingaben() };
    const status = this.klassifikationenStatus();
    if (status.status === 'ok') {
      for (const feld of status.daten.art) {
        if (!Object.hasOwn(werte, feld.code) && feld.standardWert) {
          werte[feld.code] = [feld.standardWert];
        }
      }
    }
    return werte;
  });
  protected readonly klassifikationenAlt = computed(() => {
    const status = this.klassifikationenStatus();
    if (status.status !== 'ok') {
      return [];
    }
    const zugeordnet = new Set(status.daten.art.map((feld) => feld.code));
    return Object.entries(this.klassifikationenWerte())
      .filter(([code, werte]) => werte.length > 0 && !zugeordnet.has(code))
      .map(([code, werte]) => {
        const definition = status.daten.alle.find((feld) => feld.code === code);
        const anzeigename = new Map(definition?.werte.map((wert) => [wert.code, wert.name]) ?? []);
        return {
          name: definition?.name ?? code,
          werte: werte.map((wert) => anzeigename.get(wert) ?? wert).join(', '),
        };
      });
  });
  protected readonly klassifikationUngueltigeCodes = computed(() => [
    ...new Set([
      ...(this.dokument().klassifikationenUngueltig ?? []),
      ...this.fehlerFelder()
        .filter((feld) => feld.startsWith('klassifikationen.'))
        .map((feld) => feld.substring('klassifikationen.'.length)),
    ]),
  ]);
  protected readonly klassifikationFehlt = computed(() => {
    const status = this.klassifikationenStatus();
    if (status.status !== 'ok') {
      return [];
    }
    return status.daten.art
      .filter(
        (feld) => feld.pflicht && (this.klassifikationenWerte()[feld.code] ?? []).length === 0,
      )
      .map((feld) => `klassifikationen.${feld.code}`);
  });
  protected readonly mitFinanz = computed(() => this.art()?.gruppen.includes('finanz') ?? false);
  protected readonly probeFelder = computed(() => {
    if (!this.probe()) return [];
    return (this.dokument().probeFelder ?? []).map((feld) => ({
      feld,
      name: this.probeFeldName(feld),
      wert: this.probeFeldWert(feld),
      vorhanden: probeWertVorhanden(this.probeVorschlag()[feld]),
    }));
  });
  protected readonly probeBewertungsfortschritt = computed(() => {
    const felder = this.probeFelder();
    const bewertungen = this.probeBewertungen();
    const bewertet = felder.filter((feld) => Object.hasOwn(bewertungen, feld.feld)).length;
    return {
      bewertet,
      gesamt: felder.length,
      unvollstaendig: this.dokument().probeFelder == null || bewertet < felder.length,
    };
  });
  protected readonly zusatzFelder = computed(() =>
    schemaZusatzFelder(this.art()).filter((feld) => feld.name !== 'veroeffentlicht'),
  );
  protected readonly zusatzWerte = computed(() => {
    const werte = { ...this.zusatzEingaben() };
    const eigenschaften = objekt(objekt(this.art()?.zusatzSchema)['properties']);
    for (const feld of schemaZusatzFelder(this.art())) {
      if (Object.hasOwn(werte, feld.name)) {
        continue;
      }
      const standard = objekt(eigenschaften[feld.name])['default'];
      const wert =
        standard ??
        (feld.name === 'zugriff' ? 'mitglieder' : feld.name === 'veroeffentlicht' ? false : '');
      werte[feld.name] =
        wert === null || wert === undefined
          ? ''
          : Array.isArray(wert)
            ? listeZu(wert.map(String))
            : String(wert);
    }
    return werte;
  });
  protected readonly istListe = istListe;
  protected readonly zugriffOptionen = ['oeffentlich', 'mitglieder', 'vorstand'];
  protected readonly artenWahl = computed(() =>
    [...this.arten().values()].filter((a) => a.aktiv || a.code === this.entwurf().art),
  );
  protected readonly mitGueltigkeit = computed(() => {
    const art = this.art();
    return (
      !!art &&
      (art.aufbewahrungAb === 'GUELTIG_BIS' ||
        art.pflichtfelder.includes('gueltig_ab') ||
        art.pflichtfelder.includes('gueltig_bis'))
    );
  });
  protected readonly zusatzFehlt = computed(() => {
    const werte = this.zusatzWerte();
    // Auch Pflicht nur über `required` im Schema (Seed vhf-gsk) zählt.
    const ausSchema = this.zusatzFelder()
      .filter((f) => f.pflicht)
      .map((f) => `zusatz.${f.name}`);
    const pflicht = new Set([
      ...(this.art()?.pflichtfelder ?? []).filter((f) => f.startsWith('zusatz.')),
      ...ausSchema,
    ]);
    return [...pflicht].filter((f) => {
      const name = f.substring('zusatz.'.length);
      const wert = werte[name];
      return (
        wert === undefined ||
        wert.trim() === '' ||
        (name === 'zugriff' && !this.zugriffOptionen.includes(wert))
      );
    });
  });
  protected readonly zusatzFehltImFormular = computed(() => {
    const bearbeitbar = new Set(schemaZusatzFelder(this.art()).map((feld) => feld.name));
    return this.zusatzFehlt().filter((feld) => bearbeitbar.has(feld.substring('zusatz.'.length)));
  });
  protected readonly zusatzUngueltig = computed(() => {
    const werte = this.zusatzWerte();
    return schemaZusatzFelder(this.art())
      .filter((feld) => feld.name !== 'veroeffentlicht' && feld.name !== 'zugriff')
      .filter((feld) => !zusatzGueltig(feld, werte[feld.name] ?? ''))
      .map((feld) => `zusatz.${feld.name}`);
  });
  protected readonly zusatzAlt = computed(() => {
    const bekannt = new Set(this.zusatzFelder().map((feld) => feld.name));
    const alteFelder = new Map(
      schemaZusatzFelder(this.arten().get(this.dokument().art ?? '')).map((feld) => [
        feld.name,
        feld,
      ]),
    );
    return Object.entries(this.zusatzWerte())
      .filter(([name, wert]) => wert.trim() !== '' && !bekannt.has(name))
      .map(([name, wert]) => {
        const feld = alteFelder.get(name);
        const werte =
          feld && istListe(feld)
            ? listeAus(wert)
                .map((eintrag) => anzeigeText(feld, eintrag))
                .join(', ')
            : feld
              ? anzeigeText(feld, wert)
              : wert;
        return { name: feld ? this.zusatzBeschriftung(feld) : name, wert: werte };
      });
  });
  protected readonly regelWarnungen = computed(() =>
    this.dokument().warnungen.filter((warnung) => warnung.code !== 'BELEGNUMMER_BEKANNT'),
  );
  /**
   * Steht die Art nur im KI-Vorschlag oder ist sie hier ungespeichert gewählt, geht sie als `?art=` an die
   * Dokumentansicht; dort gilt sie als Artwechsel, damit die Zusatzfelder dieser Art erscheinen (Review #106). Die
   * Dokumentansicht übernimmt nur eine aktive Art; eine inaktive geht nicht mit (Review #107).
   */
  private readonly artNeu = computed(() => {
    const art = this.entwurf().art;
    return art && art !== (this.dokument().art ?? '') ? art : null;
  });
  protected readonly artUebernehmen = computed(() => {
    const art = this.artNeu();
    return art && this.art()?.aktiv ? { art } : null;
  });
  protected readonly artInaktiv = computed(() => !!this.artNeu() && this.art()?.aktiv === false);
  protected readonly erkannterPartner = computed(() =>
    this.entwurf().partnerId ? null : erkannterPartner(this.dokument()),
  );
  protected readonly belegnummerWarnungen = computed(() =>
    this.dokument().warnungen.filter((w) => w.code === 'BELEGNUMMER_BEKANNT'),
  );
  /** Zeilen der Übersicht; leere Felder fallen weg. */
  protected readonly angaben = computed(() => {
    const e = this.entwurf();
    const zeilen: { feld: EntwurfFeld; wert: string }[] = [
      { feld: 'art', wert: this.art()?.name ?? e.art },
      { feld: 'datum', wert: datumAnzeige(e.datum) },
      { feld: 'partnerName', wert: e.partnerName },
      ...(this.mitFinanz()
        ? [
            { feld: 'belegnummer' as const, wert: e.belegnummer },
            {
              feld: 'richtung' as const,
              wert: e.richtung ? (this.texte.richtung[e.richtung] ?? e.richtung) : '',
            },
            { feld: 'betrag' as const, wert: e.betrag ? betragAnzeige(e.betrag, e.waehrung) : '' },
            { feld: 'faelligkeit' as const, wert: datumAnzeige(e.faelligkeit) },
          ]
        : []),
    ];
    return zeilen.filter((z) => z.wert !== '');
  });
  /** Felder mit «bitte prüfen» auf der Karte (Titel und Übersicht), für die Pille im Prototyp. */
  protected readonly unsichereFelder = computed(
    () =>
      (!this.dokument().titel && this.entwurf().titel && this.bittePruefen('titel') ? 1 : 0) +
      this.angaben().filter((z) => this.bittePruefen(z.feld)).length,
  );
  protected readonly hatVorschlag = computed(
    () => Object.keys(this.dokument().vorschlag ?? {}).length > 0,
  );
  /** «Vorschlag vollständig» nur mit Vorschlag, ohne unsichere Felder und ohne fehlende Pflichtangaben der Art. */
  protected readonly vorschlagVollstaendig = computed(
    () =>
      !this.probe() &&
      this.hatVorschlag() &&
      this.unsichereFelder() === 0 &&
      !this.steuerVorschlaege().some(
        (v) => v.bittePruefen || !v.steuerjahr || !v.kategorieCode || v.betrag === null,
      ) &&
      this.zusatzFehlt().length === 0,
  );

  protected readonly weitereFelder = computed(() => {
    const felder: { feld: EntwurfFeld; typ: string; modus?: string }[] = [
      { feld: 'projekt', typ: 'text' },
    ];
    if (this.mitFinanz()) {
      felder.unshift(
        { feld: 'belegnummer', typ: 'text' },
        { feld: 'betrag', typ: 'text', modus: 'decimal' },
        { feld: 'waehrung', typ: 'text' },
        { feld: 'faelligkeit', typ: 'date' },
        { feld: 'qrReferenz', typ: 'text' },
      );
    }

    if (this.mitGueltigkeit()) {
      felder.push({ feld: 'gueltigAb', typ: 'date' }, { feld: 'gueltigBis', typ: 'date' });
    }
    return felder;
  });

  constructor() {
    effect((onCleanup) => {
      if (this.modus() !== 'formular') return;
      const dokument = this.dokument();
      const abmelden = this.eingabenFortsetzung.registrieren(
        {
          ansicht: `eingangskorb-metadaten:${dokument.id}`,
          route: '/eingangskorb',
          formular: 'eingangskorb',
          datensatzVersion: () => this.dokument().version,
          erfassen: () => {
            const e = this.entwurf();
            return {
              art: e.art,
              titel: e.titel,
              datum: e.datum,
              partnerId: e.partnerId,
              partnerName: e.partnerName,
              projekt: e.projekt,
              belegnummer: e.belegnummer,
              richtung: e.richtung,
              betrag: e.betrag,
              waehrung: e.waehrung,
              faelligkeit: e.faelligkeit,
              qrReferenz: e.qrReferenz,
              gueltigAb: e.gueltigAb,
              gueltigBis: e.gueltigBis,
              vertraulichkeit: e.vertraulichkeit,
              tags: e.tags,
              zusatz: this.zusatzEingaben(),
              klassifikationen: this.klassifikationEingaben(),
            };
          },
          wiederherstellen: (werte, dateiAusgewaehlt) => {
            this.entwurf.update((e) => ({
              ...e,
              art: textWert(werte, 'art', e.art),
              titel: textWert(werte, 'titel', e.titel),
              datum: textWert(werte, 'datum', e.datum),
              partnerId: textWert(werte, 'partnerId', e.partnerId),
              partnerName: textWert(werte, 'partnerName', e.partnerName),
              projekt: textWert(werte, 'projekt', e.projekt),
              belegnummer: textWert(werte, 'belegnummer', e.belegnummer),
              richtung: textWert(werte, 'richtung', e.richtung),
              betrag: textWert(werte, 'betrag', e.betrag),
              waehrung: textWert(werte, 'waehrung', e.waehrung),
              faelligkeit: textWert(werte, 'faelligkeit', e.faelligkeit),
              qrReferenz: textWert(werte, 'qrReferenz', e.qrReferenz),
              gueltigAb: textWert(werte, 'gueltigAb', e.gueltigAb),
              gueltigBis: textWert(werte, 'gueltigBis', e.gueltigBis),
              vertraulichkeit: textWert(werte, 'vertraulichkeit', e.vertraulichkeit),
              tags: stringListe(werte['tags']) ? [...werte['tags']] : e.tags,
            }));
            this.zusatzEingaben.set(textMappe(werte['zusatz'], this.zusatzEingaben()));
            this.klassifikationEingaben.set(
              listenMappe(werte['klassifikationen'], this.klassifikationEingaben()),
            );
            this.eingabenWiederhergestellt.set(true);
            this.dateiNeuWaehlen.set(dateiAusgewaehlt);
            this.vertraulichkeitGewaehlt =
              textWert(werte, 'vertraulichkeit', this.entwurf().vertraulichkeit) !== '';
          },
          veraltet: () => this.veraltet.emit(TEXTE.eingangskorb.fehlercode['VERSION_KONFLIKT']),
        },
        this.anmeldung.benutzer(),
      );
      onCleanup(abmelden);
    });
    this.suche
      .pipe(
        // Gleiches Muster wie im Bearbeiten-Formular (design.md «Umsetzung 4.6»): Abbruch vor dem Warten, damit jeder
        // neue Begriff (auch '' nach «Wählen»/«Entfernen») eine laufende Wartezeit oder einen Abruf verwirft (Review #117).
        switchMap((q): Observable<readonly Kontakt[] | null> =>
          q.length < 2
            ? of(null)
            : timer(300).pipe(
                switchMap(() => this.kontakte.apiV1KontakteGet(q).pipe(catchError(() => of([])))),
              ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((liste) => this.treffer.set(liste));
  }

  ngOnInit(): void {
    const dokument = this.dokument();
    const benutzerId = this.anmeldung.benutzer()?.id;
    if (benutzerId) {
      const gespeichert = this.entwurfSpeicher.lesen(benutzerId, dokument.id);
      if (gespeichert) {
        this.entwurf.set(gespeichert.entwurf);
        this.zusatzEingaben.set(gespeichert.zusatz);
        this.entwurfWiederhergestellt.set(true);
        this.vertraulichkeitGewaehlt = gespeichert.entwurf.vertraulichkeit !== '';
      }
    }
    void this.eingabenFortsetzung
      .wartetAuf(
        `eingangskorb-metadaten:${dokument.id}`,
        '/eingangskorb',
        this.anmeldung.benutzer(),
      )
      .then((wartet) => {
        if (wartet && this.dokument().id === dokument.id && this.modus() === 'ansicht') {
          this.modus.set('formular');
        }
      });
    if (!dokument.seiten || dokument.seiten < 1) {
      return;
    }
    this.api
      .apiV1DokumenteIdVorschauGet(dokument.id, 1)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (bild) => this.vorschauUrl.set(URL.createObjectURL(bild)),
        error: () => this.vorschauUrl.set(null),
      });
  }

  ngOnDestroy(): void {
    this.retrySperre.stoppen();
    const url = this.vorschauUrl();
    if (url) {
      URL.revokeObjectURL(url);
    }
  }

  protected feldText(feld: string): string {
    return feld === 'partnerName' ? this.texte.feld['partner'] : this.texte.feld[feld];
  }

  protected probeBewertung(feld: string): Bewertung | null {
    return this.probeBewertungen()[feld] ?? null;
  }

  protected probeBewertungSetzen(feld: string, bewertung: Bewertung): void {
    if (!this.probeFelder().some((eintrag) => eintrag.feld === feld)) return;
    this.probeBewertungen.update((bisher) => ({ ...bisher, [feld]: bewertung }));
    if (
      this.fehler() === this.texte.probe.unvollstaendig &&
      !this.probeBewertungsfortschritt().unvollstaendig
    ) {
      this.fehler.set('');
    }
  }

  protected probeBewertungsoptionen(feld: { vorhanden: boolean }): readonly Bewertung[] {
    return feld.vorhanden ? ['UNVERAENDERT', 'KORRIGIERT', 'NICHT_ANWENDBAR'] : ['NICHT_ANWENDBAR'];
  }

  protected probeBewertungText(bewertung: Bewertung): string {
    return this.texte.probe.bewertung[bewertung];
  }

  private probeFeldName(feld: string): string {
    if (feld.startsWith('klassifikationen.')) {
      const code = feld.substring('klassifikationen.'.length);
      const status = this.probeKlassifikationenStatus();
      return status.status === 'ok'
        ? (status.daten.art.find((klassifikation) => klassifikation.code === code)?.name ?? code)
        : code;
    }
    if (feld.startsWith('zusatz.')) {
      const name = feld.substring('zusatz.'.length);
      const schemaFeld = schemaZusatzFelder(this.probeArt()).find(
        (eintrag) => eintrag.name === name,
      );
      return schemaFeld ? this.zusatzBeschriftung(schemaFeld) : feldName(feld);
    }
    return this.feldText(feld);
  }

  private probeFeldWert(feld: string): string | null {
    const wert = this.probeVorschlag()[feld];
    if (!probeWertVorhanden(wert)) return null;
    if (feld === 'art' && typeof wert === 'string') return this.arten().get(wert)?.name ?? wert;
    if ((feld === 'datum' || feld === 'faelligkeit') && typeof wert === 'string') {
      return datumAnzeige(wert);
    }
    if (feld === 'richtung' && typeof wert === 'string') return this.texte.richtung[wert] ?? wert;
    if (feld === 'vertraulichkeit' && typeof wert === 'string') {
      return this.texte.vertraulichkeit[wert] ?? wert;
    }
    if (feld === 'betrag' && (typeof wert === 'string' || typeof wert === 'number')) {
      const waehrung = this.probeVorschlag()['waehrung'];
      return betragAnzeige(String(wert), typeof waehrung === 'string' ? waehrung : 'CHF');
    }
    if (Array.isArray(wert)) return wert.map(String).join(', ');
    if (typeof wert === 'object') return JSON.stringify(wert) ?? String(wert);
    if (typeof wert === 'boolean') return wert ? this.texte.ja : this.texte.nein;
    return String(wert);
  }

  protected zusatzNamen(): string {
    return this.zusatzFehlt().map(feldName).join(', ');
  }

  protected klassifikationNamen(felder: readonly string[]): string {
    const status = this.klassifikationenStatus();
    return felder
      .map((feld) => {
        const code = feld.substring('klassifikationen.'.length);
        return status.status === 'ok'
          ? (status.daten.art.find((klassifikation) => klassifikation.code === code)?.name ?? code)
          : code;
      })
      .join(', ');
  }

  protected bittePruefen(feld: EntwurfFeld): boolean {
    return bittePruefen(this.dokument(), feld);
  }

  protected qrHerkunft(feld: EntwurfFeld, angezeigterWert = this.entwurf()[feld]): boolean {
    const vorschlag = this.dokument().vorschlag;
    if (!istObjekt(vorschlag) || !istObjekt(vorschlag['herkunft'])) {
      return false;
    }
    const quelle = vorschlag['herkunft'][feld];
    const wert = vorschlag[feld];
    if (
      (quelle !== 'QR' && quelle !== 'QR_S1') ||
      !(typeof wert === 'string' || (typeof wert === 'number' && Number.isFinite(wert))) ||
      wert === ''
    ) {
      return false;
    }
    if (feld === 'betrag') {
      const aktuell = zahlEingabeLesen(angezeigterWert, 'betrag');
      const vorgeschlagen = zahlEingabeLesen(String(wert), 'betrag');
      return (
        aktuell.gueltig &&
        aktuell.wert !== null &&
        vorgeschlagen.gueltig &&
        vorgeschlagen.wert !== null &&
        aktuell.wert === vorgeschlagen.wert
      );
    }
    return angezeigterWert === String(wert);
  }

  protected eingang(): string {
    return this.texte.eingang(eingangAnzeige(this.dokument().eingang));
  }

  protected pflicht(feld: string): boolean {
    const snake = feld.replace(/[A-Z]/g, (b) => `_${b.toLowerCase()}`);
    return (
      this.art()?.pflichtfelder.includes(snake === 'partner_name' ? 'partner' : snake) ?? false
    );
  }

  protected ungueltig(feld: string): boolean {
    return this.fehlerFelder().includes(feld);
  }

  protected setze(feld: EntwurfFeld, wert: string): void {
    if (feld === 'art') {
      this.aenderungGespeichert.set(false);
    }
    if (feld === 'vertraulichkeit') {
      this.vertraulichkeitGewaehlt = true;
    }
    this.entwurf.update((e) => {
      const neu = { ...e, [feld]: wert };
      if (feld === 'art' && !this.vertraulichkeitGewaehlt) {
        // Der Vorschlag zur Vertraulichkeit gilt nur für die vorgeschlagene Art; sonst greift der Standard der Art.
        const start = entwurfAus(this.dokument());
        neu.vertraulichkeit = wert === start.art ? start.vertraulichkeit : '';
      }
      return neu;
    });
  }

  protected setzeZusatz(name: string, wert: string): void {
    this.aenderungGespeichert.set(false);
    this.zusatzEingaben.update((werte) => ({ ...werte, [name]: wert }));
  }

  protected setzeKlassifikationen(werte: Readonly<Record<string, readonly string[]>>): void {
    this.aenderungGespeichert.set(false);
    this.klassifikationEingaben.set(werte);
  }

  protected zusatzBeschriftung(feld: ZusatzFeld): string {
    const namen: Record<string, string> = {
      reihe: 'Reihe',
      ausgabe: 'Ausgabe-Nr.',
      jahr: 'Erscheinungsjahr',
      fachgebiet: 'Fachgebiet',
      zugriff: 'Zugriffsstufe',
    };
    return namen[feld.name] ?? this.texte.feld[feld.name] ?? this.texte.zusatzFeld(feld.name);
  }

  protected zusatzOption(feld: ZusatzFeld, wert: string): string {
    if (feld.name !== 'zugriff') {
      return wert;
    }
    return this.texte.zugriff[wert] ?? wert;
  }

  protected wert(ereignis: Event): string {
    return (ereignis.target as HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement).value;
  }

  protected partnerSuchen(q: string): void {
    this.suche.next(q.trim());
  }

  protected partnerWaehlen(kontakt: Kontakt): void {
    this.aenderungGespeichert.set(false);
    this.partnerNeuOffen.set(false);
    const name = [kontakt.vorname, kontakt.name].filter(Boolean).join(' ');
    this.entwurf.update((e) => ({ ...e, partnerId: kontakt.id ?? '', partnerName: name }));
    this.suche.next('');
    this.treffer.set(null);
    this.fokus('[data-test="partner-gewaehlt"]');
  }

  protected partnerNeuOeffnen(): void {
    this.suche.next('');
    this.treffer.set(null);
    this.partnerNeuName.set(this.erkannterPartner() ?? '');
    this.partnerNeuTyp.set('');
    this.partnerNeuTreffer.set(null);
    this.partnerNeuGeprueft.set('');
    this.partnerNeuSchluessel.set(null);
    this.partnerNeuFehler.set('');
    this.partnerNeuOffen.set(true);
    this.fokus('[data-test="partner-neu-name"]');
  }

  protected partnerNeuNameSetzen(name: string): void {
    this.partnerNeuName.set(name);
    this.partnerNeuTreffer.set(null);
    this.partnerNeuGeprueft.set('');
    this.partnerNeuSchluessel.set(null);
    this.partnerNeuFehler.set('');
  }

  protected partnerNeuTypSetzen(typ: string): void {
    const neuerTyp = typ === 'PERSON' || typ === 'ORGANISATION' ? typ : '';
    if (neuerTyp !== this.partnerNeuTyp()) {
      this.partnerNeuSchluessel.set(null);
    }
    this.partnerNeuTyp.set(neuerTyp);
  }

  protected partnerNeuPruefen(): void {
    const name = this.partnerNeuName().trim();
    if (!name || name.length > 200 || !this.partnerNeuTyp()) {
      this.partnerNeuFehler.set(this.texte.partnerNeuPflicht);
      return;
    }
    this.partnerNeuFehler.set('');
    this.partnerNeuLaeuft.set(true);
    this.kontakte
      .apiV1KontakteGet(name)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (kontakte) => {
          this.partnerNeuTreffer.set(kontakte);
          this.partnerNeuGeprueft.set(name);
          this.partnerNeuLaeuft.set(false);
          this.fokus(
            kontakte.length
              ? '[data-test="partner-neu-treffer"] button'
              : '[data-test="partner-neu-speichern"]',
          );
        },
        error: (fehler: unknown) => {
          this.partnerNeuLaeuft.set(false);
          this.partnerNeuFehler.set(this.partnerNeuFehlerText(fehler));
        },
      });
  }

  protected partnerNeuSpeichern(): void {
    const name = this.partnerNeuName().trim();
    const typ = this.partnerNeuTyp();
    if (this.partnerNeuLaeuft() || !typ || !name || name !== this.partnerNeuGeprueft()) return;
    this.partnerNeuLaeuft.set(true);
    this.partnerNeuFehler.set('');
    const schluessel = this.partnerNeuSchluessel() ?? crypto.randomUUID();
    this.partnerNeuSchluessel.set(schluessel);
    schreibanfrage(this.kontakte.apiV1KontaktePost({ name, typ }, schluessel))
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (kontakt) => {
          this.partnerNeuLaeuft.set(false);
          if (!kontakt.id) {
            this.partnerNeuGeprueft.set('');
            this.partnerNeuFehler.set(this.texte.partnerNeuAntwortFehler);
            return;
          }
          this.partnerNeuSchluessel.set(null);
          this.partnerNeuOffen.set(false);
          this.partnerWaehlen(kontakt);
        },
        error: (fehler: unknown) => {
          this.partnerNeuLaeuft.set(false);
          this.partnerNeuGeprueft.set('');
          if (fehler instanceof HttpErrorResponse && fehler.status === 0) {
            this.partnerNeuFehler.set(this.texte.partnerNeuVerbindung);
          } else if (fehler instanceof HttpErrorResponse && fehler.status === 409) {
            this.partnerNeuFehler.set(this.texte.partnerNeuKonflikt);
          } else if (
            fehler instanceof HttpErrorResponse &&
            (fehler.status === 401 || fehler.status === 403)
          ) {
            this.partnerNeuFehler.set(httpFehlerText(fehler.status));
          } else {
            this.partnerNeuFehler.set(this.texte.partnerNeuSpeicherFehler);
          }
        },
      });
  }

  protected partnerNeuAuswaehlen(kontakt: Kontakt): void {
    this.partnerNeuSchluessel.set(null);
    this.partnerNeuOffen.set(false);
    this.partnerWaehlen(kontakt);
  }

  protected partnerNeuAbbrechen(): void {
    this.partnerNeuSchluessel.set(null);
    this.partnerNeuOffen.set(false);
    this.fokus('[data-test="partner-neu-oeffnen"]');
  }

  private partnerNeuFehlerText(fehler: unknown): string {
    if (fehler instanceof HttpErrorResponse && fehler.status === 409) {
      return this.texte.partnerNeuKonflikt;
    }
    return fehler instanceof HttpErrorResponse
      ? httpFehlerText(fehler.status)
      : this.texte.partnerNeuAntwortFehler;
  }

  protected partnerEntfernen(): void {
    this.aenderungGespeichert.set(false);
    this.entwurf.update((e) => ({ ...e, partnerId: '', partnerName: '' }));
    this.suche.next('');
    this.treffer.set(null);
    this.fokus('[data-test="partner-suche"]');
  }

  protected kontaktName(kontakt: Kontakt): string {
    const name = [kontakt.vorname, kontakt.name].filter(Boolean).join(' ');
    return kontakt.ort ? `${name}, ${kontakt.ort}` : name;
  }

  protected oeffnen(modus: Modus): void {
    this.fehler.set('');
    this.konfliktNeuLaden.set(false);
    this.fehlerFelder.set([]);
    this.modus.set(modus);
    this.fokus(`[data-fokus="${modus}"]`);
  }

  protected schliessen(): void {
    if (this.modus() === 'formular') {
      this.partnerNeuOffen.set(false);
      this.entwurf.set(entwurfAus(this.dokument()));
      this.zusatzEingaben.set(this.zusatzStart());
      this.klassifikationEingaben.set(this.dokument().klassifikationen ?? {});
      this.aenderungGespeichert.set(false);
      this.vertraulichkeitGewaehlt = false;
    }
    const ziel =
      this.modus() === 'rueckfragePdfa' || this.modus() === 'rueckfrageFrist'
        ? this.zurueck
        : 'ansicht';
    this.fehler.set('');
    this.konfliktNeuLaden.set(false);
    this.fehlerFelder.set([]);
    this.modus.set(ziel);
    this.fokus(ziel === 'formular' ? '[data-fokus="formular"]' : '[data-test="aktionen"] button');
  }

  protected entwurfVerwerfen(): void {
    const benutzerId = this.anmeldung.benutzer()?.id;
    if (benutzerId) {
      this.entwurfSpeicher.loeschen(benutzerId, this.id());
    }
    this.entwurf.set(entwurfAus(this.dokument()));
    this.zusatzEingaben.set(this.zusatzStart());
    this.aenderungGespeichert.set(false);
    this.vertraulichkeitGewaehlt = false;
    this.eingabenWiederhergestellt.set(false);
    this.entwurfWiederhergestellt.set(false);
  }

  protected bestaetigen(zusatz: Zusatz = {}): void {
    if (this.partnerNeuOffen()) return;
    if (this.probeBewertungsfortschritt().unvollstaendig && this.probe()) {
      this.imFormular(this.texte.probe.unvollstaendig, []);
      return;
    }
    if (
      this.steuerAuswahl().size !==
      this.steuerPruefbar().filter((m) => m.id && this.steuerAuswahl().has(m.id)).length
    ) {
      this.imFormular(this.texte.steuerLadenFehler, []);
      return;
    }
    if (this.klassifikationenStatus().status !== 'ok') {
      this.imFormular(this.texte.klassifikationenFehler, []);
      return;
    }
    const benutzerId = this.anmeldung.benutzer()?.id ?? '';
    const entwurf = this.entwurf();
    if (!entwurf.art) {
      this.imFormular(this.texte.artWaehlen, ['art']);
      return;
    }
    if (this.mitFinanz() && !betragGueltig(entwurf.betrag)) {
      this.imFormular(this.texte.betragUngueltig, ['betrag']);
      return;
    }
    const fehlendeZusatzfelder = this.zusatzFehltImFormular();
    if (fehlendeZusatzfelder.length > 0) {
      this.imFormular(
        this.texte.fehlerPflichtfelder(fehlendeZusatzfelder.map(feldName).join(', ')),
        fehlendeZusatzfelder,
      );
      return;
    }
    const ungueltigeZusatzfelder = this.zusatzUngueltig();
    if (ungueltigeZusatzfelder.length > 0) {
      this.imFormular(
        this.texte.zusatzUngueltig(ungueltigeZusatzfelder.map(feldName).join(', ')),
        ungueltigeZusatzfelder,
      );
      return;
    }
    const fehlendeKlassifikationen = this.klassifikationFehlt();
    if (fehlendeKlassifikationen.length > 0) {
      this.imFormular(
        this.texte.fehlerPflichtfelder(this.klassifikationNamen(fehlendeKlassifikationen)),
        fehlendeKlassifikationen,
      );
      return;
    }
    if (this.dokument().pdfaFehlt && !zusatz.ohnePdfa) {
      this.rueckfrage('rueckfragePdfa', zusatz);
      return;
    }
    const artNeu = this.artNeu();
    const zusatzBody = this.zusatzBody();
    const klassifikationenBody = this.klassifikationenBody();
    const bisherigerZusatz = objekt(this.dokument().zusatz);
    const bisherigeKlassifikationen = this.dokument().klassifikationen ?? {};
    // Bei einem Artwechsel gehen die Klassifikationen immer mit (nur Werte der neuen Art).
    const artGewechselt = !!artNeu && !!this.dokument().art;
    const klassifikationenGeaendert =
      artGewechselt ||
      !gleicheKlassifikationen(this.klassifikationenWerte(), bisherigeKlassifikationen);
    const aendern = this.aenderungGespeichert()
      ? of(this.dokument())
      : JSON.stringify(zusatzBody) === JSON.stringify(bisherigerZusatz) &&
          !klassifikationenGeaendert
        ? of(this.dokument())
        : this.api
            .apiV1DokumenteIdPatch(this.id(), this.etag(), {
              ...(artNeu ? { art: artNeu } : {}),
              zusatz: zusatzBody,
              ...(klassifikationenGeaendert ? { klassifikationen: klassifikationenBody } : {}),
            } as DokumentAenderung)
            .pipe(
              tap((dokument) => {
                this.aktuelleVersion.set(dokument.version);
                this.aenderungGespeichert.set(true);
              }),
            );
    this.ausfuehren(
      aendern.pipe(
        switchMap(() =>
          this.api.apiV1DokumenteIdBestaetigenPost(this.id(), `"${this.aktuelleVersion()}"`, {
            ...bestaetigungAus(entwurf, this.dokument(), {
              ...zusatz,
              mitFinanz: this.mitFinanz(),
              ...(this.probe() ? { probeBewertungen: this.probeBewertungen() } : {}),
            }),
            ...(this.steuerAuswahl().size > 0
              ? {
                  steuerMarkierungen: this.steuerPruefbar()
                    .filter((m) => m.id && this.steuerAuswahl().has(m.id))
                    .map((m) => ({ id: m.id!, version: m.version! })),
                }
              : {}),
          }),
        ),
      ),
      this.texte.erfolgBestaetigt(this.titel()),
      zusatz,
      benutzerId,
    );
  }

  protected rueckfrageJa(): void {
    if (this.modus() === 'rueckfragePdfa') {
      this.bestaetigen({ ...this.zusatz, ohnePdfa: true });
    } else {
      this.bestaetigen({ ...this.zusatz, fristAbgelaufenAkzeptiert: true });
    }
  }

  protected verwerfen(): void {
    const grund = this.grund().trim();
    if (!grund) {
      this.fehler.set(this.texte.grundFehlt);
      this.fehlerFelder.set(['grund']);
      this.fokus('[data-fokus="verwerfen"]');
      return;
    }
    this.ausfuehren(
      this.api.apiV1DokumenteIdVerwerfenPost(this.id(), this.etag(), { grund }),
      this.texte.erfolgVerworfen(this.titel()),
    );
  }

  protected wiederholen(): void {
    const meldung =
      this.status() === 'ARCHIVIERUNG_FEHLER'
        ? this.texte.erfolgArchivierung(this.titel())
        : this.texte.erfolgWiederholt(this.titel());
    this.ausfuehren(this.api.apiV1DokumenteIdWiederholenPost(this.id(), this.etag()), meldung);
  }

  protected lokaleKlassifizierungZuruecksetzen(): void {
    this.ausfuehren(
      this.api.apiV1EingangskorbIdLokaleKlassifizierungZuruecksetzenPost(this.id()),
      this.texte.lokaleKlassifizierungZurueckgesetzt(this.titel()),
    );
  }

  protected kiVorschlagNeuAnfordern(): void {
    this.ausfuehren(
      this.api
        .apiV1DokumenteIdKiVorschlagPost(this.id(), this.etag())
        .pipe(tap(() => this.kiVorschlagNeuanforderungErfolgreich.set(true))),
      this.texte.erfolgKiVorschlagNeuAnfordern(this.titel()),
    );
  }

  private etag(): string {
    return `"${this.aktuelleVersion()}"`;
  }

  private zusatzStart(): Record<string, string> {
    const dokument = this.dokument();
    const vorhandene = objekt(dokument.zusatz);
    return Object.fromEntries(
      Object.entries(vorhandene).map(([name, wert]) => [
        name,
        typeof wert === 'string' || typeof wert === 'number' || typeof wert === 'boolean'
          ? String(wert)
          : Array.isArray(wert) && wert.every((e) => typeof e === 'string')
            ? listeZu(wert)
            : '',
      ]),
    );
  }

  private klassifikationenBody(): Record<string, string[]> {
    const status = this.klassifikationenStatus();
    if (status.status !== 'ok') {
      return {};
    }
    const result: Record<string, string[]> = {};
    for (const feld of status.daten.art) {
      const werte = this.klassifikationenWerte()[feld.code] ?? [];
      if (werte.length > 0) {
        result[feld.code] = [...werte];
      }
    }
    return result;
  }

  private zusatzBody(): Record<string, unknown> {
    // Bei abweichender Art nur Schlüssel der gewählten Art behalten (additionalProperties false im Schema).
    const bekannt = new Set(Object.keys(objekt(objekt(this.art()?.zusatzSchema)['properties'])));
    const body = Object.fromEntries(
      Object.entries(objekt(this.dokument().zusatz)).filter(
        ([k]) => !this.artNeu() || bekannt.has(k),
      ),
    );
    const werte = this.zusatzWerte();
    for (const feld of schemaZusatzFelder(this.art())) {
      if (feld.name === 'veroeffentlicht') {
        body[feld.name] = false;
        continue;
      }
      const roh = (werte[feld.name] ?? '').trim();
      if (roh === '') {
        delete body[feld.name];
        continue;
      }
      if (feld.name === 'zugriff') {
        if (this.zugriffOptionen.includes(roh)) {
          body[feld.name] = roh;
        } else {
          delete body[feld.name];
        }
        continue;
      }
      switch (feld.typ) {
        case 'zahl':
        case 'ganzzahl':
          body[feld.name] = zahlEingabeLesen(roh, feld.typ).wert;
          break;
        case 'janein':
          body[feld.name] = roh === 'true';
          break;
        case 'mehrfach':
        case 'liste':
          body[feld.name] = listeAus(roh);
          break;
        default:
          body[feld.name] = roh;
      }
    }
    return body;
  }

  private ausfuehren(
    aufruf: Observable<unknown>,
    erfolg: string,
    zusatz: Zusatz = {},
    benutzerId = '',
  ): void {
    if (this.laeuft() || this.retryNach() !== null) return;
    this.retrySperre.abgelaufeneMeldungLoeschen();
    this.laeuft.set(true);
    this.fehler.set('');
    this.konfliktNeuLaden.set(false);
    schreibanfrage(aufruf)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.laeuft.set(false);
          if (benutzerId) {
            this.entwurfSpeicher.loeschen(benutzerId, this.id());
            this.entwurfWiederhergestellt.set(false);
          }
          this.erledigt.emit(erfolg);
        },
        error: (fehler: unknown) => {
          this.laeuft.set(false);
          const aktionFehler = fehlerAus(fehler);
          if (
            aktionFehler.status === 401 &&
            benutzerId &&
            this.anmeldung.zustand() === 'abgelaufen'
          ) {
            this.entwurfSpeicher.speichern(
              benutzerId,
              this.id(),
              this.entwurf(),
              this.zusatzEingaben(),
            );
          }
          this.fehlerBehandeln(aktionFehler, zusatz);
          if (aktionFehler.status === 429) {
            if (!this.wartenNach429(aktionFehler.retryAfter ?? null)) {
              this.fehler.set(TEXTE.httpFehler.zuViele(0));
            }
          }
        },
      });
  }

  private wartenNach429(sekunden: number | null): boolean {
    const gestartet = this.retrySperre.standardStarten(sekunden);
    if (gestartet) this.fehler.set('');
    return gestartet;
  }

  private fehlerBehandeln(fehler: AktionFehler, zusatz: Zusatz): void {
    const code = fehler.fehlercode ?? '';
    if (code === 'PFLICHTFELD_FEHLT') {
      const felder = fehler.felder.filter((f) => f !== 'ohnePdfa');
      if (felder.length === 0 && fehler.felder.includes('ohnePdfa')) {
        this.rueckfrage('rueckfragePdfa', zusatz);
      } else {
        const namen = felder.map(feldName).join(', ');
        const meldung = this.texte.fehlerPflichtfelder(namen);
        this.imFormular(
          felder.some((f) => f.startsWith('zusatz.'))
            ? `${meldung} ${this.texte.zusatzBleibtImKorb}`
            : meldung,
          felder.map(camel),
        );
      }
      return;
    }
    if (code === 'FRIST_ABGELAUFEN') {
      this.rueckfrage('rueckfrageFrist', zusatz);
      return;
    }
    if (
      NEU_LADEN.has(code) ||
      fehler.status === 404 ||
      fehler.status === 412 ||
      (fehler.status === 409 && (!code || NEU_LADEN.has(code)))
    ) {
      this.konfliktNeuLaden.set(true);
      this.fehler.set(this.texte.fehlercode[code] ?? this.texte.fehlercode['VERSION_KONFLIKT']);
      return;
    }
    if (code in IM_FORMULAR && this.modus() !== 'verwerfen') {
      const feld = IM_FORMULAR[code];
      const felder = fehler.felder.length > 0 ? fehler.felder.map(camel) : feld ? [feld] : [];
      this.imFormular(this.texte.fehlercode[code], felder);
      return;
    }
    this.fehler.set(this.meldung(fehler));
  }

  private meldung(fehler: AktionFehler): string {
    // 409 mit fachlichem Code: dessen Text statt «Bitte neu laden», denn hier gibt es keinen «Neu laden»-Knopf
    const fachlich =
      fehler.status === 409 && fehler.fehlercode
        ? this.texte.fehlercode[fehler.fehlercode]
        : undefined;
    if (fachlich) {
      return fachlich;
    }
    if ([0, 401, 403, 404, 409, 412, 429].includes(fehler.status) || fehler.status >= 500) {
      return httpFehlerText(fehler.status, fehler.retryAfter ?? null);
    }
    return (
      (fehler.fehlercode && this.texte.fehlercode[fehler.fehlercode]) || this.texte.fehlerAllgemein
    );
  }

  private imFormular(meldung: string, felder: readonly string[]): void {
    if (this.darfAendern()) {
      this.modus.set('formular');
    }
    this.fehler.set(meldung);
    this.fehlerFelder.set(felder);
    this.fokus('[data-test="fehler"]');
  }

  protected neuLadenNachKonflikt(): void {
    const meldung = this.fehler();
    this.fehler.set('');
    this.konfliktNeuLaden.set(false);
    this.veraltet.emit(meldung);
  }

  private rueckfrage(modus: 'rueckfragePdfa' | 'rueckfrageFrist', zusatz: Zusatz): void {
    if (this.modus() !== 'rueckfragePdfa' && this.modus() !== 'rueckfrageFrist') {
      this.zurueck = this.modus();
    }
    this.zusatz = zusatz;
    this.fehler.set('');
    this.konfliktNeuLaden.set(false);
    this.modus.set(modus);
    this.fokus(`[data-fokus="${modus}"]`);
  }

  private fokus(selektor: string): void {
    afterNextRender(() => this.host.nativeElement.querySelector<HTMLElement>(selektor)?.focus(), {
      injector: this.injector,
    });
  }
}

function camel(feld: string): string {
  return feld.replace(/_([a-z])/g, (_, b: string) => b.toUpperCase());
}

function textWert(werte: EingabeWerte, feld: string, standard: string): string {
  const wert = werte[feld];
  return typeof wert === 'string' ? wert : standard;
}

function stringListe(wert: EingabeWert | undefined): wert is readonly string[] {
  return Array.isArray(wert) && wert.every((eintrag) => typeof eintrag === 'string');
}

function textMappe(
  wert: EingabeWert | undefined,
  standard: Readonly<Record<string, string>>,
): Readonly<Record<string, string>> {
  if (!wert || typeof wert !== 'object' || Array.isArray(wert)) return standard;
  const eintraege: [string, string][] = [];
  for (const [name, text] of Object.entries(wert)) {
    if (typeof text !== 'string') return standard;
    eintraege.push([name, text]);
  }
  return Object.fromEntries(eintraege);
}

function listenMappe(
  wert: EingabeWert | undefined,
  standard: Readonly<Record<string, readonly string[]>>,
): Readonly<Record<string, readonly string[]>> {
  if (!wert || typeof wert !== 'object' || Array.isArray(wert)) return standard;
  const eintraege: [string, readonly string[]][] = [];
  for (const [code, liste] of Object.entries(wert)) {
    if (!Array.isArray(liste) || !liste.every((text) => typeof text === 'string')) return standard;
    eintraege.push([code, [...liste]]);
  }
  return Object.fromEntries(eintraege);
}

function objekt(wert: unknown): Record<string, unknown> {
  return wert && typeof wert === 'object' && !Array.isArray(wert)
    ? (wert as Record<string, unknown>)
    : {};
}
