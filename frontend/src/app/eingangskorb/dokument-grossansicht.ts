import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnDestroy,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { Subscription, catchError, finalize, throwError } from 'rxjs';
import { sichereAdresse } from '../dokument/dokument-ansicht';
import { DokumentDownloadAdresse, Variante } from '../dokument/dokument-port';
import { HttpDokumentService } from '../dokument/http-dokument.service';
import { TEXTE } from '../gemeinsam/texte.de-CH';

export interface GrossansichtDaten {
  id: string;
  titel: string;
  seiten: number;
}

@Component({
  selector: 'app-dokument-grossansicht',
  imports: [MatButtonModule, MatDialogModule],
  providers: [HttpDokumentService],
  templateUrl: './dokument-grossansicht.html',
  styleUrl: './dokument-grossansicht.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DokumentGrossansicht implements OnDestroy {
  protected readonly daten = inject<GrossansichtDaten>(MAT_DIALOG_DATA);
  protected readonly texte = TEXTE.eingangskorb.grossansicht;
  private readonly port = inject(HttpDokumentService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly seite = signal(1);
  protected readonly zoom = signal(100);
  protected readonly bild = signal<string | null>(null);
  protected readonly bildFehler = signal(false);
  protected readonly dateiFehler = signal(false);
  protected readonly dateiLaedt = signal(false);
  protected readonly datei = signal<DokumentDownloadAdresse | null>(null);
  protected readonly variante = signal<Variante>('pdfa');
  protected readonly originalNr = signal(1);
  protected readonly letztesOriginal = signal<number | null>(null);
  private bildAbo = new Subscription();

  constructor() {
    if (this.daten.seiten > 0) this.bildLaden();
    this.dateiLaden();
  }

  protected wechseln(seite: number): void {
    if (seite < 1 || seite > this.daten.seiten) return;
    this.seite.set(seite);
    this.bildLaden();
  }

  protected vergroessern(schritt: number): void {
    this.zoom.update((wert) => Math.min(300, Math.max(100, wert + schritt)));
  }

  protected originalWechseln(nr: number): void {
    const letztes = this.letztesOriginal();
    if (nr < 1 || nr > 9999 || (letztes !== null && nr > letztes) || this.dateiLaedt()) return;
    this.originalNr.set(nr);
    this.dateiFreigeben();
    this.dateiLaden();
  }

  protected dateiOeffnen(ereignis: MouseEvent): void {
    if (this.dateiLaedt()) {
      ereignis.preventDefault();
      return;
    }
    const datei = this.datei();
    if (datei && Date.parse(datei.gueltigBis) > Date.now() + 15_000) return;
    ereignis.preventDefault();
    const fenster = window.open('', '_blank');
    if (!fenster) {
      this.dateiFehler.set(true);
      return;
    }
    fenster.opener = null;
    this.dateiLaedt.set(true);
    let navigiert = false;
    this.port
      .adresse(this.daten.id, this.variante(), 'vorschau', this.originalNr())
      .pipe(
        takeUntilDestroyed(this.destroyRef),
        finalize(() => {
          this.dateiLaedt.set(false);
          if (!navigiert) fenster.close();
        }),
      )
      .subscribe({
        next: (adresse) => {
          const url = sichereAdresse(adresse.url);
          if (!url) {
            this.dateiFehler.set(true);
            return;
          }
          this.dateiFreigeben();
          this.datei.set(adresse);
          this.dateiFehler.set(false);
          fenster.location.href = url;
          navigiert = true;
        },
        error: () => {
          this.dateiFehler.set(true);
        },
      });
  }

  ngOnDestroy(): void {
    this.bildAbo.unsubscribe();
    this.bildFreigeben();
    this.dateiFreigeben();
  }

  protected bildLaden(): void {
    this.bildAbo.unsubscribe();
    this.bildFreigeben();
    this.bildFehler.set(false);
    this.bildAbo = this.port.vorschau(this.daten.id, this.seite()).subscribe({
      next: (bild) => this.bild.set(URL.createObjectURL(bild)),
      error: () => this.bildFehler.set(true),
    });
  }

  protected dateiLaden(): void {
    this.dateiFehler.set(false);
    this.dateiLaedt.set(true);
    const angeforderteOriginalNr = this.originalNr();
    this.port
      .adresse(this.daten.id, this.variante(), 'vorschau', this.originalNr())
      .pipe(
        catchError((fehler: unknown) => {
          if (
            this.variante() !== 'pdfa' ||
            !(fehler instanceof HttpErrorResponse) ||
            fehler.status !== 404
          ) {
            return throwError(() => fehler);
          }
          this.variante.set('original');
          return this.port.adresse(this.daten.id, 'original', 'vorschau', this.originalNr());
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe({
        next: (adresse) => {
          this.dateiLaedt.set(false);
          if (!sichereAdresse(adresse.url)) {
            this.dateiFehler.set(true);
            return;
          }
          this.dateiFreigeben();
          this.datei.set(adresse);
        },
        error: (fehler: unknown) => {
          this.dateiLaedt.set(false);
          if (
            this.variante() === 'original' &&
            fehler instanceof HttpErrorResponse &&
            fehler.status === 404 &&
            angeforderteOriginalNr > 1
          ) {
            this.letztesOriginal.set(
              Math.min(this.letztesOriginal() ?? 9999, angeforderteOriginalNr - 1),
            );
            this.originalNr.set(angeforderteOriginalNr - 1);
            this.dateiLaden();
            return;
          }
          if (
            this.variante() === 'original' &&
            fehler instanceof HttpErrorResponse &&
            fehler.status === 404
          ) {
            this.letztesOriginal.set(0);
          }
          this.dateiFehler.set(true);
        },
      });
  }

  private bildFreigeben(): void {
    const url = this.bild();
    if (url) URL.revokeObjectURL(url);
    this.bild.set(null);
  }

  private dateiFreigeben(): void {
    const url = this.datei()?.url;
    if (url?.startsWith('blob:')) URL.revokeObjectURL(url);
    this.datei.set(null);
  }
}
