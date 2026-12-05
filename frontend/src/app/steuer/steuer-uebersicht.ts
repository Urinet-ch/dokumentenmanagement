import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { datum } from '../gemeinsam/format';
import { map } from 'rxjs';
import { TEXTE } from '../gemeinsam/texte.de-CH';

interface Zeile {
  markierungId: string;
  dokumentId: string;
  version: number;
  datum: string | null;
  partner: string | null;
  kategorieCode: string;
  kategorieName: string;
  betrag: string;
  waehrung: string;
  kategorieSumme: string;
  jahresSumme: string;
}

interface Summe {
  kategorieCode: string;
  kategorieName: string;
  waehrung: string;
  kategorieSumme: string;
  jahresSumme: string;
}

interface Seite {
  zeilen: Zeile[];
  summen: Summe[];
  seite: number;
  weitere: boolean;
}

@Component({
  selector: 'app-steuer-uebersicht',
  imports: [RouterLink, MatButtonModule, MatProgressBarModule],
  templateUrl: './steuer-uebersicht.html',
  styleUrl: './steuer-uebersicht.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SteuerUebersicht implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly zerstoert = inject(DestroyRef);
  private readonly anmeldung = inject(AnmeldungService);
  protected readonly texte = TEXTE.steuer;
  protected readonly gruppe = TEXTE.menueGruppen.bestand;
  protected readonly datum = datum;
  protected readonly darfGemeinsamAendern = computed(() =>
    (['A30', 'A6', 'A32', 'A2', 'A3', 'A4'] as const).every(aktion => this.anmeldung.darf(aktion)));
  protected readonly jahr = signal(Number(new Intl.DateTimeFormat('en', {
    timeZone: 'Europe/Zurich', year: 'numeric',
  }).format(new Date())));
  protected readonly zeilen = signal<readonly Zeile[] | null>(null);
  protected readonly summen = signal<readonly Summe[]>([]);
  protected readonly seite = signal(0);
  protected readonly weitere = signal(false);
  protected readonly laedt = signal(false);
  protected readonly fehler = signal<string | null>(null);
  protected readonly ausgewaehlt = signal<ReadonlySet<string>>(new Set());
  protected readonly neuesJahr = signal('');
  protected readonly neueKategorie = signal('');
  protected readonly begruendung = signal('');
  protected readonly meldung = signal<string | null>(null);
  protected readonly kategorien = computed(() => {
    const gruppen = new Map<string, Zeile[]>();
    for (const zeile of this.zeilen() ?? []) {
      const schluessel = `${zeile.kategorieCode}\u0000${zeile.waehrung}`;
      const gruppe = gruppen.get(schluessel) ?? [];
      gruppe.push(zeile);
      gruppen.set(schluessel, gruppe);
    }
    return this.summen().map(summe => ({
      summe, zeilen: gruppen.get(`${summe.kategorieCode}\u0000${summe.waehrung}`) ?? [],
    }));
  });
  protected readonly jahressummen = computed(() => {
    const summen = new Map<string, string>();
    for (const summe of this.summen()) summen.set(summe.waehrung, summe.jahresSumme);
    return [...summen.entries()];
  });

  ngOnInit(): void {
    this.laden();
  }

  protected jahrAendern(event: Event): void {
    if (event.target instanceof HTMLInputElement) {
      this.jahr.set(event.target.valueAsNumber);
      this.zeilen.set(null);
      this.summen.set([]);
      this.seite.set(0);
      this.ausgewaehlt.set(new Set());
      this.meldung.set(null);
    }
  }

  protected laden(seite = 0): void {
    if (this.laedt()) return;
    const jahr = this.jahr();
    this.zeilen.set(null);
    if (!Number.isInteger(jahr) || jahr < 1 || jahr > 9999) {
      this.fehler.set(this.texte.jahrFehler);
      return;
    }
    this.fehler.set(null);
    this.ausgewaehlt.set(new Set());
    this.laedt.set(true);
    this.http.get<Seite>(`/api/v1/steuer/uebersicht/${jahr}`, { params: { seite } })
      .pipe(map(stand => {
        const summeGueltig = (s: Summe) => !!s && !!s.kategorieCode && !!s.kategorieName
          && /^[A-Z]{3}$/.test(s.waehrung)
          && [s.kategorieSumme, s.jahresSumme].every(w => /^-?\d+\.\d{2}$/.test(w));
        if (!stand || !Array.isArray(stand.zeilen) || !Array.isArray(stand.summen)
          || stand.seite !== seite || typeof stand.weitere !== 'boolean'
          || stand.summen.some(s => !summeGueltig(s))
          || stand.zeilen.some(z => !z || !z.markierungId || !z.dokumentId
          || !Number.isInteger(z.version) || z.version < 1 || !z.kategorieCode || !z.kategorieName
          || !/^[A-Z]{3}$/.test(z.waehrung)
          || ![z.betrag, z.kategorieSumme, z.jahresSumme].every(w => /^-?\d+\.\d{2}$/.test(w)))) {
          throw new Error('Ungültiger Vertrag der Steuerübersicht');
        }
        return stand;
      }), takeUntilDestroyed(this.zerstoert)).subscribe({
        next: stand => {
          this.zeilen.set(stand.zeilen);
          this.summen.set(stand.summen);
          this.seite.set(stand.seite);
          this.weitere.set(stand.weitere);
          this.laedt.set(false);
        },
        error: () => {
          this.laedt.set(false);
          this.fehler.set(this.texte.ladeFehler);
        },
      });
  }

  protected auswahlAendern(zeile: Zeile, event: Event): void {
    if (!(event.target instanceof HTMLInputElement)) return;
    const auswahl = new Set(this.ausgewaehlt());
    if (event.target.checked) auswahl.add(zeile.markierungId);
    else auswahl.delete(zeile.markierungId);
    this.ausgewaehlt.set(auswahl);
  }

  protected feldAendern(feld: 'jahr' | 'kategorie' | 'begruendung', event: Event): void {
    if (!(event.target instanceof HTMLInputElement)) return;
    if (feld === 'jahr') this.neuesJahr.set(event.target.value);
    else if (feld === 'kategorie') this.neueKategorie.set(event.target.value);
    else this.begruendung.set(event.target.value);
  }

  protected gemeinsamAendern(): void {
    if (this.laedt()) return;
    const ausgewaehlt = (this.zeilen() ?? []).filter(z => this.ausgewaehlt().has(z.markierungId));
    const jahrText = this.neuesJahr().trim();
    const kategorie = this.neueKategorie().trim();
    const begruendung = this.begruendung().trim();
    const jahr = jahrText ? Number(jahrText) : null;
    if (!ausgewaehlt.length || ausgewaehlt.length > 100 || (!jahrText && !kategorie)
      || (jahr !== null && (!Number.isInteger(jahr) || jahr < 1 || jahr > 9999))) {
      this.fehler.set(this.texte.auswahlFehler);
      return;
    }
    if (!begruendung || Array.from(begruendung).length > 1000) {
      this.fehler.set(this.texte.begruendungFehlt);
      return;
    }
    this.fehler.set(null);
    this.meldung.set(null);
    this.laedt.set(true);
    this.http.patch(`/api/v1/steuer/uebersicht/${this.jahr()}/mehrfach`, {
      markierungen: ausgewaehlt.map(z => ({
        dokumentId: z.dokumentId, markierungId: z.markierungId, etag: `"${z.version}"`,
      })),
      steuerjahr: jahr,
      kategorieCode: kategorie || null,
      begruendung,
    }).pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
      next: () => {
        this.laedt.set(false);
        this.neuesJahr.set('');
        this.neueKategorie.set('');
        this.begruendung.set('');
        this.meldung.set(this.texte.geaendert);
        this.laden();
      },
      error: () => {
        this.laedt.set(false);
        this.fehler.set(this.texte.aendernFehler);
      },
    });
  }

  protected betrag(wert: string, waehrung: string): string {
    const teile = /^(-?)(\d+)\.(\d{2})$/.exec(wert);
    if (!teile) throw new Error('Ungültiger Betrag');
    return `${waehrung} ${teile[1]}${teile[2].replace(/\B(?=(\d{3})+(?!\d))/g, "'")}.${teile[3]}`;
  }
}
