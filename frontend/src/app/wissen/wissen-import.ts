import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { Subject, Subscription, takeUntil, tap } from 'rxjs';
import { Anzahl, Antwort2, WissensbasisService } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { httpFehlerMeldung } from '../gemeinsam/http-fehler';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { Symbol } from '../gemeinsam/symbol';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { WissenEntwurfZaehler } from './wissen-entwurf-zaehler';

const MAX_PAKET_BYTES = 10 * 1024 * 1024;

type ImportBefund = { code: string; pfad: string };
interface ImportBericht extends Antwort2 {
  entwurfId: string; status: 'OFFEN'; paketSha256: string; anzahl: Required<Anzahl>;
  befunde: ImportBefund[]; hinweise: ImportBefund[];
}

function istBefund(wert: unknown): wert is ImportBefund {
  return wert !== null && typeof wert === 'object'
    && 'code' in wert && typeof wert.code === 'string'
    && 'pfad' in wert && typeof wert.pfad === 'string';
}

function istBericht(wert: Antwort2): wert is ImportBericht {
  if (!wert || typeof wert !== 'object') return false;
  const anzahl = wert.anzahl;
  return typeof wert.entwurfId === 'string' && !!wert.entwurfId.trim() && wert.status === 'OFFEN'
    && typeof wert.paketSha256 === 'string' && /^[a-f0-9]{64}$/i.test(wert.paketSha256)
    && !!anzahl && [anzahl.neu, anzahl.aendern, anzahl.unveraendert, anzahl.ignoriert]
      .every((zahl) => typeof zahl === 'number' && Number.isInteger(zahl) && zahl >= 0)
    && Array.isArray(wert.befunde) && wert.befunde.every(istBefund)
    && Array.isArray(wert.hinweise) && wert.hinweise.every(istBefund);
}

@Component({
  selector: 'app-wissen-import',
  imports: [RouterLink, FormsModule, MatButtonModule, Symbol],
  templateUrl: './wissen-import.html',
  styleUrls: ['./wissen.scss', './wissen-import.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class WissenImport {
  private readonly api = inject(WissensbasisService);
  private readonly destroy = inject(DestroyRef);
  private readonly zaehler = inject(WissenEntwurfZaehler);
  protected readonly anmeldung = inject(AnmeldungService);
  protected readonly texte = TEXTE.wissen.import;
  protected readonly entwuerfe = TEXTE.wissen.entwuerfe;
  protected readonly datei = signal<File | null>(null);
  protected readonly dateiFehler = signal<string | null>(null);
  protected readonly sendet = signal(false);
  protected readonly bericht = signal<ImportBericht | null>(null);
  protected readonly fehler = signal<string | null>(null);
  protected readonly fehlerBefunde = signal<ImportBefund[]>([]);
  protected readonly vorhandenerEntwurf = signal<string | null>(null);
  private readonly kontextwechsel = new Subject<void>();
  private readonly kontext = computed(() => {
    const benutzer = this.anmeldung.benutzer();
    return `${benutzer?.id}/${benutzer?.mandant}/${benutzer?.rolle}/${this.anmeldung.darf('A17')}`;
  });
  private laufend?: Subscription;
  private readonly dateiFeld = viewChild<ElementRef<HTMLInputElement>>('paket');

  constructor() {
    effect(() => {
      this.kontext();
      untracked(() => {
        this.kontextwechsel.next();
        this.laufend?.unsubscribe();
        this.datei.set(null);
        const feld = this.dateiFeld();
        if (feld) feld.nativeElement.value = '';
        this.sendet.set(false);
        this.zuruecksetzen();
      });
    });
  }

  protected waehlen(datei: File | null): void {
    this.laufend?.unsubscribe();
    this.sendet.set(false);
    this.datei.set(datei);
    this.zuruecksetzen();
    if (datei && datei.size > MAX_PAKET_BYTES) {
      this.dateiFehler.set(this.texte.dateiZuGross);
    }
  }

  protected importieren(): void {
    if (this.sendet() || this.dateiFehler()) return;
    this.zuruecksetzen();
    if (!this.anmeldung.darf('A17')) {
      this.fehler.set(this.texte.nichtErlaubt);
      return;
    }
    const datei = this.datei();
    if (!datei) {
      this.fehler.set(this.texte.dateiFehlt);
      return;
    }
    this.sendet.set(true);
    const anfrage = this.api.apiV1WissensentwuerfeImportPost(datei).pipe(
      takeUntil(this.kontextwechsel),
      tap((antwort) => {
        if (istBericht(antwort)) this.zaehler.auffrischen();
      }),
    );
    this.laufend = schreibanfrage(anfrage)
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next: (antwort) => {
          this.sendet.set(false);
          if (!istBericht(antwort)) {
            this.fehler.set(this.texte.berichtFehlt);
            return;
          }
          this.bericht.set(antwort);
        },
        error: (fehler: unknown) => {
          this.sendet.set(false);
          if (fehler instanceof HttpErrorResponse && fehler.status === 413) {
            this.dateiFehler.set(this.texte.dateiZuGross);
            return;
          }
          this.fehler.set(httpFehlerMeldung(fehler));
          const antwort: unknown = fehler instanceof HttpErrorResponse ? fehler.error : null;
          if (antwort && typeof antwort === 'object') {
            if ('befunde' in antwort && Array.isArray(antwort.befunde)) {
              this.fehlerBefunde.set(antwort.befunde.filter(istBefund));
            }
            if (fehler instanceof HttpErrorResponse && fehler.status === 409
              && 'entwurfId' in antwort && typeof antwort.entwurfId === 'string' && antwort.entwurfId.trim()) {
              this.vorhandenerEntwurf.set(antwort.entwurfId);
            }
          }
        },
      });
  }

  private zuruecksetzen(): void {
    this.bericht.set(null);
    this.fehler.set(null);
    this.dateiFehler.set(null);
    this.fehlerBefunde.set([]);
    this.vorhandenerEntwurf.set(null);
  }
}
