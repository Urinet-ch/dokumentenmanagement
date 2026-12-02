import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { DokumenteService, DokumentSeitenvermerk } from '../gemeinsam/api';
import { Symbol } from '../gemeinsam/symbol';
import { TEXTE } from '../gemeinsam/texte.de-CH';

@Component({
  selector: 'app-scanqualitaet',
  imports: [MatButtonModule, Symbol],
  templateUrl: './scanqualitaet.html',
  styleUrl: './scanqualitaet.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Scanqualitaet {
  private readonly api = inject(DokumenteService);
  readonly dokumentId = input.required<string>();
  readonly vermerke = input.required<readonly DokumentSeitenvermerk[]>();
  protected readonly texte = TEXTE.eingangskorb.scanqualitaet;
  protected readonly auswahl = signal<number | null>(null);
  protected readonly bild = signal<string | null>(null);
  protected readonly fehler = signal(false);
  protected readonly seiten = computed(() => [...new Set(this.vermerke().map((v) => v.seite))].sort((a, b) => a - b));
  protected readonly aktuelleSeite = computed(() => {
    const seiten = this.seiten();
    const auswahl = this.auswahl();
    return auswahl !== null && seiten.includes(auswahl) ? auswahl : seiten[0] ?? null;
  });
  protected readonly aktuelleVermerke = computed(() =>
    this.vermerke().filter((v) => v.seite === this.aktuelleSeite()),
  );

  constructor() {
    effect((aufraeumen) => {
      const id = this.dokumentId();
      const seite = this.aktuelleSeite();
      this.bild.set(null);
      this.fehler.set(false);
      if (seite === null) return;
      let url: string | null = null;
      const abo = this.api.apiV1DokumenteIdVorschauGet(id, seite).subscribe({
        next: (blob) => {
          if (url) URL.revokeObjectURL(url);
          url = URL.createObjectURL(blob);
          this.bild.set(url);
        },
        error: () => this.fehler.set(true),
      });
      aufraeumen(() => {
        abo.unsubscribe();
        if (url) URL.revokeObjectURL(url);
      });
    });
  }
}
