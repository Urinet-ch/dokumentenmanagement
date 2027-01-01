import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  computed,
  inject,
  signal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { EingabenFortsetzung } from '../gemeinsam/anmeldung/eingaben-fortsetzung';
import { Symbol } from '../gemeinsam/symbol';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { WarteSperre429 } from '../gemeinsam/retry-after';
import { HilfeLeiste } from '../hilfe/hilfe-leiste.service';
import { UploadErgebnis, UploadFehler, UploadPort } from './upload-port';
import { UploadFortschritt, UploadUnterbrochen, uploadInhaber } from './upload-fortschritt';
import { gesamtMeldung, uploadProblem } from './upload-problem';

export const ERLAUBTE_TYPEN =
  '.pdf,.jpg,.jpeg,.png,.heic,.heif,.tif,.tiff,application/pdf,image/jpeg,image/png,image/heic,image/heif,image/tiff';

const BILD_TYP = /^image\/(jpeg|png|heic|heif|tiff)$/;
const BILD_ENDUNG = /\.(jpe?g|png|heic|heif|tiff?)$/i;

export type Ausgang = 'angenommen' | 'vorhanden' | 'abgelehnt';

export interface Zeile {
  datei: File;
  ausgang?: Ausgang;
  meldung?: string;
  fehlercode?: string;
  vorhandenId?: string;
}

/** Seite «Erfassen»: Upload im Browser (Req 3.1, 3.3–3.8). Die Typprüfung macht das Archiv am Inhalt (Req 3.3). */
@Component({
  selector: 'app-upload',
  imports: [MatButtonModule, MatCheckboxModule, MatProgressBarModule, RouterLink, Symbol],
  templateUrl: './upload.html',
  styleUrl: './upload.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Upload {
  private readonly upload = inject(UploadPort);
  private readonly uploadFortschritt = inject(UploadFortschritt);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly eingabenFortsetzung = inject(EingabenFortsetzung);
  private readonly injector = inject(Injector);
  protected readonly hilfe = inject(HilfeLeiste);
  private laufend?: Subscription;
  protected readonly retrySperre = new WarteSperre429();

  protected readonly texte = TEXTE.upload;
  protected readonly texteHttp = TEXTE.httpFehler;
  protected readonly hilfeTexte = TEXTE.hilfe;
  protected readonly texteFortsetzung = TEXTE.eingabenFortsetzung;
  protected readonly erlaubteTypen = ERLAUBTE_TYPEN;

  protected readonly dateien = signal<readonly File[]>([]);
  protected readonly zusammenfassenGewaehlt = signal(false);
  protected readonly laeuft = signal(false);
  protected readonly retryNach = this.retrySperre.restzeit;
  protected readonly prozent = signal(0);
  protected readonly ergebnisse = signal<readonly UploadErgebnis[] | null>(null);
  protected readonly gesamtFehler = signal<string | null>(null);
  protected readonly ziehen = signal(false);
  protected readonly eingabenWiederhergestellt = signal(false);

  protected readonly zusammenfassenMoeglich = computed(
    () => this.dateien().length >= 2 && this.dateien().every(istBild),
  );
  protected readonly zusammenfassen = computed(
    () => this.zusammenfassenMoeglich() && this.zusammenfassenGewaehlt(),
  );
  protected readonly abgeschlossen = computed(() => this.ergebnisse() !== null);
  protected readonly zeilen = computed<Zeile[]>(() => {
    const ergebnisse = this.ergebnisse();
    const dateien = this.dateien();
    return dateien.map((datei, index) => {
      const ergebnis = zuordnen(ergebnisse, dateien, index);
      return { datei, ...auswerten(ergebnis, !!ergebnisse) };
    });
  });
  protected readonly hatAbgelehntenUpload = computed(() =>
    this.zeilen().some((zeile) => zeile.ausgang === 'abgelehnt'),
  );

  private readonly dateiwahl = viewChild.required<ElementRef<HTMLInputElement>>('dateiwahl');
  private readonly ergebnisUeberschrift =
    viewChild<ElementRef<HTMLElement>>('ergebnisUeberschrift');

  constructor() {
    const abmelden = this.eingabenFortsetzung.registrieren(
      {
        ansicht: 'erfassen-datei-upload',
        route: '/erfassen',
        formular: 'datei-upload',
        erfassen: () => ({}),
        dateiAusgewaehlt: () => this.dateien().length > 0,
        wiederherstellen: () => this.eingabenWiederhergestellt.set(true),
      },
      this.anmeldung.benutzer?.() ?? null,
    );
    inject(DestroyRef).onDestroy(() => {
      abmelden();
      this.laufend?.unsubscribe();
      this.retrySperre.stoppen();
    });
  }

  protected auswaehlen(): void {
    this.dateiwahl().nativeElement.click();
  }

  protected gewaehlt(eingabe: HTMLInputElement): void {
    this.hinzufuegen(eingabe.files);
    eingabe.value = '';
  }

  protected ueberZiehen(ereignis: DragEvent): void {
    ereignis.preventDefault();
    if (!this.laeuft()) {
      this.ziehen.set(true);
    }
  }

  protected abgelegt(ereignis: DragEvent): void {
    ereignis.preventDefault();
    this.ziehen.set(false);
    this.hinzufuegen(ereignis.dataTransfer?.files ?? null);
  }

  protected verschieben(index: number, richtung: -1 | 1): void {
    const ziel = index + richtung;
    const liste = [...this.dateien()];
    if (ziel < 0 || ziel >= liste.length) {
      return;
    }
    [liste[index], liste[ziel]] = [liste[ziel], liste[index]];
    this.dateien.set(liste);
  }

  protected entfernen(index: number): void {
    this.dateien.update((liste) => liste.filter((_, i) => i !== index));
  }

  protected neu(): void {
    this.dateien.set([]);
    this.ergebnisse.set(null);
    this.gesamtFehler.set(null);
    this.zusammenfassenGewaehlt.set(false);
  }

  protected hochladen(): void {
    if (this.laeuft() || this.retryNach() !== null || this.dateien().length === 0) {
      return;
    }
    this.retrySperre.abgelaufeneMeldungLoeschen();
    this.laeuft.set(true);
    this.prozent.set(0);
    this.gesamtFehler.set(null);
    this.uploadFortschritt.benutzerWechsel(uploadInhaber(this.anmeldung.benutzer()));
    this.laufend = this.uploadFortschritt
      .verfolgen(
        this.dateien().map((datei) => datei.name),
        this.upload.hochladen(this.dateien(), this.zusammenfassen()),
      )
      .subscribe({
        next: (ereignis) => {
          if (ereignis.typ === 'fortschritt') {
            this.prozent.set(ereignis.prozent);
          } else if (ereignis.typ === 'fertig') {
            this.ergebnisse.set(ereignis.ergebnisse);
            this.beenden();
          } else {
            if (ereignis.fehler.status === 429) {
              this.gesamtFehler.set(
                this.retrySperre.standardStarten(ereignis.fehler.retryAfter ?? null)
                  ? null
                  : TEXTE.httpFehler.zuViele(0),
              );
            } else {
              this.gesamtFehler.set(gesamtMeldung(ereignis.fehler));
            }
            this.beenden();
          }
        },
        error: (fehler: unknown) => {
          const problem = uploadProblem(fehler);
          if (problem.status === 429) {
            this.gesamtFehler.set(
              this.retrySperre.standardStarten(problem.retryAfter ?? null)
                ? null
                : TEXTE.httpFehler.zuViele(0),
            );
          } else {
            this.gesamtFehler.set(
              fehler instanceof UploadUnterbrochen
                ? TEXTE.upload.fortschrittUnterbrochen
                : gesamtMeldung(problem),
            );
          }
          this.beenden();
        },
      });
  }

  private beenden(): void {
    this.laeuft.set(false);
    afterNextRender(() => this.ergebnisUeberschrift()?.nativeElement.focus(), {
      injector: this.injector,
    });
  }

  private hinzufuegen(neue: FileList | null): void {
    if (!neue?.length || this.laeuft()) {
      return;
    }
    if (this.abgeschlossen()) {
      this.neu();
    }
    this.gesamtFehler.set(null);
    this.dateien.update((liste) => [...liste, ...Array.from(neue)]);
  }
}

function istBild(datei: File): boolean {
  return BILD_TYP.test(datei.type) || BILD_ENDUNG.test(datei.name);
}

// Die Antwort führt die Dateien in der gesendeten Reihenfolge. Passt der Name an dieser Stelle nicht, wird nur dann über
// den Namen gesucht, wenn er in Auswahl und Antwort je genau einmal vorkommt (zweimal «image.jpg» vom iPhone).
function zuordnen(
  ergebnisse: readonly UploadErgebnis[] | null,
  dateien: readonly File[],
  index: number,
): UploadErgebnis | undefined {
  const name = dateien[index].name;
  if (!ergebnisse || ergebnisse[index]?.datei === name) {
    return ergebnisse?.[index];
  }
  const treffer = ergebnisse.filter((e) => e.datei === name);
  return treffer.length === 1 && dateien.filter((d) => d.name === name).length === 1
    ? treffer[0]
    : undefined;
}

function auswerten(
  ergebnis: UploadErgebnis | undefined,
  abgeschlossen: boolean,
): Omit<Zeile, 'datei'> {
  if (!abgeschlossen) {
    return {};
  }
  if (!ergebnis) {
    return { ausgang: 'abgelehnt', meldung: TEXTE.upload.fehlerUnbekannt };
  }
  if (ergebnis.status === 'DUBLETTE') {
    return {
      ausgang: 'vorhanden',
      meldung: TEXTE.upload.bereitsVorhanden,
      vorhandenId: ergebnis.vorhandenId,
    };
  }
  if (ergebnis.status === 'ABGELEHNT' || ergebnis.fehler) {
    return {
      ausgang: 'abgelehnt',
      meldung: dateiMeldung(ergebnis.fehler),
      fehlercode: ergebnis.fehler?.fehlercode,
    };
  }
  return { ausgang: 'angenommen', meldung: TEXTE.upload.angenommen };
}

function dateiMeldung(fehler: UploadFehler | undefined): string {
  const code = fehler?.fehlercode;
  return fehler?.detail || (code && TEXTE.upload.fehlercode[code]) || TEXTE.upload.fehlerUnbekannt;
}
