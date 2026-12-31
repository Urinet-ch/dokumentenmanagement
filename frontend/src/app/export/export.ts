import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Export as ExportEintrag, ExporteService } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { Info } from '../gemeinsam/info';
import { MandantFunktionen } from '../gemeinsam/mandant-funktionen';
import { Symbol, SymbolName } from '../gemeinsam/symbol';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { groesse, zahl, zeit } from '../importe/import-logik';
import {
  ABFRAGE_MS,
  JAHR_MAX,
  JAHR_MIN,
  STATUS_TON,
  fehlerArtText,
  fehlerText,
  inArbeit,
  jahrGueltig,
  standardJahr,
  weiterFragen,
} from './export-logik';

/**
 * Seite «Export» (Spec 02, Aufgabe 6.5; Req 7.1, 7.2, 7.5): Geschäftsjahr wählen, Export anfordern, Status verfolgen
 * und das ZIP herunterladen. Nur für Inhaber und Treuhänder (Route und Menü); das Backend prüft dasselbe.
 */
@Component({
  selector: 'app-export',
  imports: [Info, MatButtonModule, MatProgressBarModule, Symbol],
  templateUrl: './export.html',
  styleUrl: './export.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Export implements OnInit {
  private readonly destroyRef = inject(DestroyRef);
  private readonly exporte = inject(ExporteService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly mandantFunktionen = inject(MandantFunktionen);
  private abfrage?: ReturnType<typeof setTimeout>;
  private listenAnfrage?: Subscription;
  private listeSequenz = 0;
  private beendet = false;

  protected readonly texte = TEXTE.export;
  protected readonly texteNeuLaden = TEXTE.eingangskorb.neuLaden;
  protected readonly zahl = zahl;
  protected readonly zeit = zeit;
  protected readonly ton = STATUS_TON;
  protected readonly fehlerArtText = fehlerArtText;
  protected readonly groesse = groesse;
  protected readonly min = JAHR_MIN;
  protected readonly max = JAHR_MAX;

  protected readonly jahr = signal<number | null>(standardJahr(new Date()));
  protected readonly laeuft = signal(false);
  protected readonly meldung = signal<string | null>(null);
  protected readonly fehler = signal<string | null>(null);
  protected readonly liste = signal<readonly ExportEintrag[] | null>(null);
  protected readonly listeLaedt = signal(false);
  protected readonly listeFehler = signal<string | null>(null);
  protected readonly downloadFehler = signal<string | null>(null);
  /** Der Export in Arbeit (Status `OFFEN`); ohne Fortschritt in Prozent, den liefert die API nicht. */
  protected readonly offen = computed(
    () => this.liste()?.find((e) => e.status === 'OFFEN') ?? null,
  );
  protected readonly steuerjahrHinweisAnzeigen = computed(
    () =>
      this.anmeldung.benutzer()?.rolle === 'treuhaender'
      && this.mandantFunktionen.steuerjahrExportVerfuegbar(),
  );

  /** Aufbau des ZIP nach Req 7.1 (Spec 02, design.md «ZIP-Aufbau»), ohne Zahlen. */
  protected readonly inhalt: readonly { symbol: SymbolName; name: string; text: string }[] = [
    { symbol: 'dokument', ...this.texte.inhalt.belege },
    { symbol: 'tabelle', ...this.texte.inhalt.belegliste },
    { symbol: 'dokument', ...this.texte.inhalt.vollstaendigkeit },
    { symbol: 'protokoll', ...this.texte.inhalt.pruefsummen },
    { symbol: 'schloss', ...this.texte.inhalt.manifeste },
  ];

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.beendet = true;
      clearTimeout(this.abfrage);
      this.listeSequenz++;
      this.listenAnfrage?.unsubscribe();
    });
  }

  ngOnInit(): void {
    this.laden();
  }

  protected jahrSetzen(wert: string): void {
    const zahlwert = Number(wert);
    this.jahr.set(wert.trim() === '' || Number.isNaN(zahlwert) ? null : zahlwert);
  }

  protected jahrOk(): boolean {
    return jahrGueltig(this.jahr());
  }

  protected anfordern(): void {
    const jahr = this.jahr();
    if (!jahrGueltig(jahr) || this.laeuft()) {
      return;
    }
    this.laeuft.set(true);
    this.meldung.set(null);
    this.fehler.set(null);
    schreibanfrage(this.exporte.apiV1ExportePost({ geschaeftsjahr: jahr })).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.laeuft.set(false);
        this.meldung.set(this.texte.angefordert);
        this.laden();
      },
      error: (fehler: unknown) => {
        this.laeuft.set(false);
        this.fehler.set(fehlerText(fehler));
      },
    });
  }

  /** Fordert das Geschäftsjahr eines gescheiterten Exports erneut an. */
  protected erneutAnfordern(eintrag: ExportEintrag): void {
    this.jahr.set(eintrag.geschaeftsjahr);
    this.anfordern();
  }

  protected herunterladen(eintrag: ExportEintrag): void {
    this.downloadFehler.set(null);
    this.exporte.apiV1ExporteIdGet(eintrag.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (abruf) => {
        if (abruf.url === `/api/v1/exporte/${eintrag.id}/datei`) {
          this.exporte.apiV1ExporteIdDateiGet(eintrag.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
            next: (zip) => this.zipSpeichern(eintrag, zip),
            error: (fehler: unknown) => this.downloadFehlerSetzen(eintrag, fehler),
          });
        } else if (abruf.url) {
          window.location.assign(abruf.url);
        } else {
          this.laden();
        }
      },
      error: (fehler: unknown) => this.downloadFehlerSetzen(eintrag, fehler),
    });
  }

  private zipSpeichern(eintrag: ExportEintrag, zip: Blob): void {
    const url = URL.createObjectURL(zip);
    const link = document.createElement('a');
    link.href = url;
    link.download = `jahresexport-${eintrag.geschaeftsjahr}.zip`;
    link.hidden = true;
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(url), 0);
  }

  /** `still`: Nachfragen im Hintergrund, ohne alle paar Sekunden einen Ladehinweis ein- und auszublenden. */
  protected laden(still = false): void {
    clearTimeout(this.abfrage);
    this.listenAnfrage?.unsubscribe();
    const sequenz = ++this.listeSequenz;
    if (!still) {
      this.listeLaedt.set(true);
      this.listeFehler.set(null);
    }
    this.listenAnfrage = this.exporte.apiV1ExporteGet().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (liste) => {
        if (sequenz !== this.listeSequenz) return;
        this.listeLaedt.set(false);
        this.listeFehler.set(null);
        this.liste.set(liste);
        this.weiter(inArbeit(liste));
      },
      error: (fehler: unknown) => {
        if (sequenz !== this.listeSequenz) return;
        this.listeLaedt.set(false);
        // die letzte Liste bleibt stehen; ein vorübergehender Fehler beendet das Nachfragen nicht
        this.listeFehler.set(fehlerText(fehler));
        if (fehler instanceof HttpErrorResponse && [403, 404].includes(fehler.status)) {
          this.liste.set(null);
        }
        this.weiter(inArbeit(this.liste()) && weiterFragen(fehler));
      },
    });
  }

  private downloadFehlerSetzen(eintrag: ExportEintrag, fehler: unknown): void {
    this.downloadFehler.set(
      fehler instanceof HttpErrorResponse && fehler.status === 404
        ? this.texte.fehlercode['NICHT_GEFUNDEN']
        : fehlerText(fehler),
    );
    if (fehler instanceof HttpErrorResponse && [403, 404].includes(fehler.status)) {
      this.liste.update((liste) => liste?.filter((item) => item.id !== eintrag.id) ?? null);
    }
  }

  private weiter(nochmals: boolean): void {
    if (nochmals && !this.beendet) {
      this.abfrage = setTimeout(() => this.laden(true), ABFRAGE_MS);
    }
  }
}
