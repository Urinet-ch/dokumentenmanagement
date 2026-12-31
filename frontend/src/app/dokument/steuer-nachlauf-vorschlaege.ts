import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { toObservable, toSignal, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { catchError, forkJoin, map, of, startWith, switchMap } from 'rxjs';
import {
  SteuerMarkierung,
  SteuerNachlaufResourceService,
  SteuerunterlagenService,
  VorschlagStand,
} from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { betrag } from '../gemeinsam/format';
import { httpFehlerMeldung } from '../gemeinsam/http-fehler';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { TEXTE } from '../gemeinsam/texte.de-CH';

type Korrektur = {
  steuerjahr: string;
  kategorieCode: string;
  betrag: string;
  waehrung: string;
  begruendung: string;
};

@Component({
  selector: 'app-steuer-nachlauf-vorschlaege',
  imports: [MatButtonModule],
  templateUrl: './steuer-nachlauf-vorschlaege.html',
  styleUrl: './steuer-nachlauf-vorschlaege.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SteuerNachlaufVorschlaege {
  private readonly nachlauf = inject(SteuerNachlaufResourceService);
  private readonly steuer = inject(SteuerunterlagenService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly destroyRef = inject(DestroyRef);

  readonly dokumentId = input.required<string>();
  readonly fortschritt = input(0);
  private readonly revision = signal(0);
  private readonly anfrage = computed(() => ({
    id: this.dokumentId(),
    fortschritt: this.fortschritt(),
    revision: this.revision(),
  }));
  protected readonly daten = toSignal(
    toObservable(this.anfrage).pipe(
      switchMap(({ id }) =>
        forkJoin({
          ergebnisse: this.nachlauf.apiV1SteuerNachlaeufeDokumenteIdVorschlaegeGet(id),
          markierungen: this.steuer.apiV1DokumenteIdSteuerMarkierungenGet(id),
        }).pipe(
          map((inhalt) => {
            if (inhalt.ergebnisse.some((ergebnis) =>
              !Number.isSafeInteger(ergebnis.auftragId) || !Array.isArray(ergebnis.vorschlaege)
              || ergebnis.vorschlaege.some((stand) =>
                !Number.isInteger(stand.position) || stand.position! < 0 || !stand.vorschlag))
              || inhalt.markierungen.some((markierung) =>
                !markierung.id || markierung.version === undefined || !markierung.status)) {
              throw new Error('Ungültige Steuervorschläge');
            }
            return { status: 'ok' as const, id, ...inhalt };
          }),
          catchError(() => of({ status: 'fehler' as const, id, ergebnisse: [], markierungen: [] })),
          startWith({ status: 'laedt' as const, id, ergebnisse: [], markierungen: [] }),
        ),
      ),
    ),
    { initialValue: { status: 'laedt' as const, id: '', ergebnisse: [], markierungen: [] } },
  );
  protected readonly texte = TEXTE.dokument;
  protected readonly korb = TEXTE.eingangskorb;
  protected readonly betrag = betrag;
  protected readonly darfPruefen = computed(() => this.anmeldung.darf('A31') && this.anmeldung.darf('A7'));
  protected readonly fehler = signal<string | null>(null);
  protected readonly meldung = signal<string | null>(null);
  protected readonly laeuft = signal(false);
  protected readonly ablehnung = signal<string | null>(null);
  private readonly korrekturen = signal<Record<string, Korrektur>>({});
  private dokumentVersion = 0;

  constructor() {
    effect(() => {
      this.dokumentId();
      untracked(() => {
        this.dokumentVersion++;
        this.korrekturen.set({});
        this.fehler.set(null);
        this.meldung.set(null);
        this.ablehnung.set(null);
        this.laeuft.set(false);
      });
    });
  }

  protected neuLaden(): void {
    this.revision.update((wert) => wert + 1);
  }

  protected korrektur(auftrag: number, stand: VorschlagStand): Korrektur {
    const key = `${this.dokumentId()}:${auftrag}:${stand.position}`;
    return this.korrekturen()[key] ?? {
      steuerjahr: stand.vorschlag?.steuerjahr ?? '',
      kategorieCode: stand.vorschlag?.kategorieCode ?? '',
      betrag: stand.vorschlag?.betrag?.toString() ?? '',
      waehrung: stand.vorschlag?.waehrung ?? '',
      begruendung: '',
    };
  }

  protected aendern(auftrag: number, stand: VorschlagStand, feld: keyof Korrektur, ereignis: Event): void {
    const key = `${this.dokumentId()}:${auftrag}:${stand.position}`;
    const wert = (ereignis.target as HTMLInputElement).value;
    this.korrekturen.update((alt) => ({ ...alt, [key]: { ...this.korrektur(auftrag, stand), [feld]: wert } }));
  }

  protected gueltig(auftrag: number, stand: VorschlagStand): boolean {
    const wert = this.korrektur(auftrag, stand);
    const jahr = Number(wert.steuerjahr);
    return stand.position !== undefined && Number.isInteger(jahr) && jahr >= 1 && jahr <= 9999
      && wert.kategorieCode.trim().length > 0
      && /^-?\d{1,10}(?:\.\d{1,2})?$/.test(wert.betrag)
      && /^[A-Z]{3}$/.test(wert.waehrung)
      && wert.begruendung.trim().length > 0;
  }

  protected speichern(auftrag: number, stand: VorschlagStand): void {
    if (stand.position === undefined || !this.gueltig(auftrag, stand) || this.laeuft()) return;
    const wert = this.korrektur(auftrag, stand);
    this.laeuft.set(true);
    this.fehler.set(null);
    this.meldung.set(null);
    const dokumentId = this.dokumentId();
    const dokumentVersion = this.dokumentVersion;
    schreibanfrage(this.nachlauf.apiV1SteuerNachlaeufeDokumenteIdVorschlaegeAuftragIdPositionKorrigierenPost(
      auftrag, dokumentId, stand.position, {
        steuerjahr: Number(wert.steuerjahr),
        kategorieCode: wert.kategorieCode.trim(),
        betrag: Number(wert.betrag),
        waehrung: wert.waehrung,
        begruendung: wert.begruendung.trim(),
      },
    )).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        if (this.dokumentId() !== dokumentId || this.dokumentVersion !== dokumentVersion) return;
        this.laeuft.set(false);
        this.meldung.set(this.texte.steuerNachlaufKorrekturGespeichert);
        this.neuLaden();
      },
      error: (fehler: unknown) => {
        if (this.dokumentId() !== dokumentId || this.dokumentVersion !== dokumentVersion) return;
        this.laeuft.set(false);
        this.fehler.set(httpFehlerMeldung(fehler));
        this.neuLaden();
      },
    });
  }

  protected statusSetzen(markierung: SteuerMarkierung, aktion: 'bestaetigen' | 'ablehnen'): void {
    if (!markierung.id || markierung.version === undefined || this.laeuft() || !this.darfPruefen()) return;
    this.laeuft.set(true);
    this.fehler.set(null);
    this.meldung.set(null);
    const dokumentId = this.dokumentId();
    const dokumentVersion = this.dokumentVersion;
    const etag = `"${markierung.version}"`;
    const anfrage = aktion === 'bestaetigen'
      ? this.steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdBestaetigenPost(
          dokumentId, markierung.id, etag)
      : this.steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdAblehnenPost(
          dokumentId, markierung.id, etag);
    schreibanfrage(anfrage).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        if (this.dokumentId() !== dokumentId || this.dokumentVersion !== dokumentVersion) return;
        this.laeuft.set(false);
        this.ablehnung.set(null);
        this.meldung.set(this.texte.steuerNachlaufGeprueft);
        this.neuLaden();
      },
      error: (fehler: unknown) => {
        if (this.dokumentId() !== dokumentId || this.dokumentVersion !== dokumentVersion) return;
        this.laeuft.set(false);
        this.ablehnung.set(null);
        this.fehler.set(httpFehlerMeldung(fehler));
        this.neuLaden();
      },
    });
  }
}
