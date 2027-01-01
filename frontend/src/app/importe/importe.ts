import { HttpEventType } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { ImportLauf, ImporteService } from '../gemeinsam/api';
import { Info } from '../gemeinsam/info';
import { Symbol } from '../gemeinsam/symbol';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { ImportArt, MAX_GROESSE, STATUS_TON, fehlerText, groesse, zahl, zeit } from './import-logik';

const SEITE = 20;

/** Seite «Importe»: CSV hochladen und Liste der Läufe (Aufgabe 4.4; Req 13.2, 13.7, 13.10; Recht A12). */
@Component({
  selector: 'app-importe',
  imports: [Info, MatButtonModule, MatCheckboxModule, MatProgressBarModule, RouterLink, Symbol],
  templateUrl: './importe.html',
  styleUrl: './importe.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Importe implements OnInit {
  private readonly importe = inject(ImporteService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private laufend?: Subscription;
  private listenAnfrage = 0;
  private uploadSchluessel: string | null = null;
  /** Zuletzt gewünschte Seite: «Neu laden» wiederholt sie nach einem Fehler. */
  protected angefragteSeite = 0;

  protected readonly texte = TEXTE.importe;
  protected readonly neuLaden = TEXTE.eingangskorb.neuLaden;
  protected readonly zahl = zahl;
  protected readonly zeit = zeit;
  protected readonly ton = STATUS_TON;

  protected readonly art = signal<ImportArt>('kontakt');
  protected readonly vollexport = signal(false);
  protected readonly datei = signal<File | null>(null);
  protected readonly laeuft = signal(false);
  protected readonly prozent = signal(0);
  protected readonly fehler = signal<string | null>(null);

  protected readonly laeufe = signal<readonly ImportLauf[] | null>(null);
  protected readonly gesamt = signal(0);
  protected readonly seite = signal(0);
  protected readonly listeFehler = signal<string | null>(null);

  constructor() {
    this.destroyRef.onDestroy(() => this.laufend?.unsubscribe());
  }

  ngOnInit(): void {
    this.laden(0);
  }

  protected artWaehlen(art: string): void {
    if (this.art() !== art) this.uploadSchluessel = null;
    this.art.set(art === 'verkaufschance' ? 'verkaufschance' : 'kontakt');
    if (art === 'verkaufschance') {
      this.vollexport.set(false);
    }
  }

  protected vollexportWaehlen(vollexport: boolean): void {
    if (this.vollexport() !== vollexport) this.uploadSchluessel = null;
    this.vollexport.set(vollexport);
  }

  protected gewaehlt(eingabe: HTMLInputElement): void {
    const datei = eingabe.files?.[0] ?? null;
    eingabe.value = '';
    this.uploadSchluessel = null;
    this.fehler.set(null);
    // Grenze vorab prüfen, ohne die Datei zu lesen (Req 13.10); der Server prüft sie ebenfalls
    if (datei && datei.size > MAX_GROESSE) {
      this.datei.set(null);
      this.fehler.set(this.texte.zuGross(groesse(datei.size)));
      return;
    }
    this.datei.set(datei);
  }

  protected hochladen(): void {
    const datei = this.datei();
    if (!datei || this.laeuft()) {
      return;
    }
    this.laeuft.set(true);
    this.prozent.set(0);
    this.fehler.set(null);
    const vollexport = this.art() === 'kontakt' && this.vollexport() ? 'true' : 'false';
    const schluessel = this.uploadSchluessel ?? crypto.randomUUID();
    this.uploadSchluessel = schluessel;
    this.laufend = schreibanfrage(this.importe.apiV1ImporteCrmPost(this.art(), vollexport, schluessel, datei, 'events', true))
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (ereignis) => {
        if (ereignis.type === HttpEventType.UploadProgress) {
          this.prozent.set(ereignis.total ? Math.round((100 * ereignis.loaded) / ereignis.total) : 0);
        } else if (ereignis.type === HttpEventType.Response) {
          this.laeuft.set(false);
          this.uploadSchluessel = null;
          const id = ereignis.body?.lauf?.id;
          if (id) {
            void this.router.navigate(['/importe', id]);
          } else {
            this.fehler.set(this.texte.fehlerAllgemein);
          }
        }
      },
      error: (fehler: unknown) => {
        this.laeuft.set(false);
        this.fehler.set(fehlerText(fehler));
      },
    });
  }

  protected laden(seite: number): void {
    const anfrage = ++this.listenAnfrage;
    this.listeFehler.set(null);
    this.angefragteSeite = seite;
    this.importe
      .apiV1ImporteGet(SEITE, seite)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (antwort) => {
          if (anfrage !== this.listenAnfrage) return;
          this.laeufe.set(antwort.eintraege ?? []);
          this.gesamt.set(antwort.gesamt ?? 0);
          this.seite.set(seite);
        },
        error: (fehler: unknown) => {
          if (anfrage !== this.listenAnfrage) return;
          this.listeFehler.set(fehlerText(fehler));
        },
      });
  }

  protected bereich(): { von: string; bis: string; gesamt: string } {
    const von = this.seite() * SEITE + 1;
    const bis = Math.min(this.gesamt(), von + (this.laeufe()?.length ?? 0) - 1);
    return { von: zahl(von), bis: zahl(bis), gesamt: zahl(this.gesamt()) };
  }

  protected hatWeitere(): boolean {
    return (this.seite() + 1) * SEITE < this.gesamt();
  }
}
