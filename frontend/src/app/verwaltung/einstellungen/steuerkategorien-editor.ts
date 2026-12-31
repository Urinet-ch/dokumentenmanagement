import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { Router } from '@angular/router';
import { httpFehlerMeldung } from '../../gemeinsam/http-fehler';
import { schreibanfrage } from '../../gemeinsam/schreibanfrage';
import { TEXTE } from '../../gemeinsam/texte.de-CH';

type Mandantenart = 'PRIVAT' | 'FIRMA';
type Bereich = 'PRIVAT' | 'FIRMA';
type Status = 'AKTIV' | 'INAKTIV' | 'GESPERRT_SCHUTZ_33_3';
type Vertraulichkeit = 'NORMAL' | 'INTERN' | 'PERSONAL';

interface Steuerkategorie {
  code: string;
  name: string;
  beschreibung: string | null;
  bereich: Bereich;
  status: Status;
  mindestVertraulichkeit: Vertraulichkeit;
  besondersSchuetzenswert: boolean;
  reihenfolge: number;
  dokumentarten: string[];
}

interface SteuerKonfiguration {
  mandantenart: Mandantenart;
  funktionAktiv: boolean;
  kategorien: Steuerkategorie[];
}

type Konfigurationsdatei = Record<string, unknown> & { basisVersion: number; steuer: SteuerKonfiguration };

function objekt(wert: unknown): Record<string, unknown> | null {
  return wert !== null && typeof wert === 'object' && !Array.isArray(wert)
    ? wert as Record<string, unknown>
    : null;
}

function konfigurationsdateiLesen(wert: unknown): Konfigurationsdatei | null {
  let geparst = wert;
  if (typeof geparst === 'string') {
    try {
      geparst = JSON.parse(geparst) as unknown;
    } catch {
      return null;
    }
  }
  const datei = objekt(geparst);
  const steuer = objekt(datei?.['steuer']);
  const kategorien = steuer?.['kategorien'];
  const mandantenart = steuer?.['mandantenart'];
  if (!datei || !Number.isSafeInteger(datei['basisVersion']) || !steuer
      || (mandantenart !== 'PRIVAT' && mandantenart !== 'FIRMA')
      || typeof steuer['funktionAktiv'] !== 'boolean' || !Array.isArray(kategorien)) {
    return null;
  }
  const gelesen: Steuerkategorie[] = [];
  for (const wert of kategorien) {
    const kategorie = objekt(wert);
    const reihenfolge = kategorie?.['reihenfolge'];
    if (!kategorie || typeof kategorie['code'] !== 'string' || typeof kategorie['name'] !== 'string'
        || (typeof kategorie['beschreibung'] !== 'string' && kategorie['beschreibung'] !== null)
        || (kategorie['bereich'] !== 'PRIVAT' && kategorie['bereich'] !== 'FIRMA')
        || !['AKTIV', 'INAKTIV', 'GESPERRT_SCHUTZ_33_3'].includes(String(kategorie['status']))
        || !['NORMAL', 'INTERN', 'PERSONAL'].includes(String(kategorie['mindestVertraulichkeit']))
        || typeof kategorie['besondersSchuetzenswert'] !== 'boolean'
        || typeof reihenfolge !== 'number' || !Number.isSafeInteger(reihenfolge)
        || (kategorie['dokumentarten'] !== undefined
          && (!Array.isArray(kategorie['dokumentarten'])
            || !kategorie['dokumentarten'].every((code) => typeof code === 'string')))) {
      return null;
    }
    gelesen.push({
      code: kategorie['code'],
      name: kategorie['name'],
      beschreibung: kategorie['beschreibung'],
      bereich: kategorie['bereich'],
      status: kategorie['status'] as Status,
      mindestVertraulichkeit: kategorie['mindestVertraulichkeit'] as Vertraulichkeit,
      besondersSchuetzenswert: kategorie['besondersSchuetzenswert'],
      reihenfolge,
      dokumentarten: (kategorie['dokumentarten'] as string[] | undefined) ?? [],
    });
  }
  return {
    ...datei,
    basisVersion: datei['basisVersion'] as number,
    steuer: {
      mandantenart,
      funktionAktiv: steuer['funktionAktiv'],
      kategorien: gelesen,
    },
  };
}

@Component({
  selector: 'app-steuerkategorien-editor',
  imports: [MatButtonModule],
  templateUrl: './steuerkategorien-editor.html',
  styleUrl: './steuerkategorien-editor.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SteuerkategorienEditor implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);
  private readonly zerstoert = inject(DestroyRef);
  private readonly datei = signal<Konfigurationsdatei | null>(null);
  private readonly statusVorSchutz = new Map<string, Status>();

  protected readonly texte = TEXTE.steuerkategorien;
  protected readonly steuer = signal<SteuerKonfiguration | null>(null);
  protected readonly laedt = signal(false);
  protected readonly speichert = signal(false);
  protected readonly gespeichert = signal(false);
  protected readonly fehler = signal<string | null>(null);
  protected readonly geaendert = signal(false);
  protected readonly neuerCode = signal('');
  protected readonly neuerName = signal('');
  protected readonly neuerBereich = signal<Bereich>('FIRMA');
  protected readonly neueVertraulichkeit = signal<Vertraulichkeit>('NORMAL');
  protected readonly neuerSchutzbedarf = signal(false);
  protected readonly validierungsfehler = computed(() => this.konfigurationFehler());
  protected readonly hatAktiveKategorie = computed(() =>
    this.steuer()?.kategorien.some((kategorie) => kategorie.status === 'AKTIV' && !kategorie.besondersSchuetzenswert)
      ?? false);
  protected readonly speicherbar = computed(() =>
    this.geaendert() && !this.laedt() && !this.speichert() && !this.validierungsfehler());

  ngOnInit(): void {
    this.laden();
  }

  protected laden(): void {
    this.fehler.set(null);
    this.gespeichert.set(false);
    this.laedt.set(true);
    this.http.get<unknown>('/api/v1/konfiguration').pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
      next: (antwort) => {
        this.laedt.set(false);
        const datei = konfigurationsdateiLesen(antwort);
        if (!datei) {
          this.datei.set(null);
          this.steuer.set(null);
          this.fehler.set(this.texte.ungueltig);
          return;
        }
        this.datei.set(datei);
        this.steuer.set(datei.steuer);
        this.statusVorSchutz.clear();
        this.geaendert.set(false);
      },
      error: (fehler: unknown) => {
        this.laedt.set(false);
        if (fehler instanceof HttpErrorResponse && fehler.status === 403) {
          void this.router.navigateByUrl('/nicht-gefunden');
        } else {
          this.fehler.set(httpFehlerMeldung(fehler));
        }
      },
    });
  }

  protected funktionAendern(event: Event): void {
    const aktiviert = (event.target as HTMLInputElement).checked;
    if (aktiviert && !this.hatAktiveKategorie()) {
      this.fehler.set(this.texte.schalterOhneKategorie);
      return;
    }
    this.steuer.update((aktuell) => aktuell ? { ...aktuell, funktionAktiv: aktiviert } : aktuell);
    this.geaendert.set(true);
    this.gespeichert.set(false);
    this.fehler.set(null);
  }

  protected textAendern(index: number, feld: 'name' | 'beschreibung', wert: string): void {
    this.kategorieAendern(index, { [feld]: wert });
  }

  protected bereichAendern(index: number, wert: string): void {
    if (wert === 'PRIVAT' || wert === 'FIRMA') {
      this.kategorieAendern(index, { bereich: wert });
    }
  }

  protected vertraulichkeitAendern(index: number, wert: string): void {
    if (wert === 'NORMAL' || wert === 'INTERN' || wert === 'PERSONAL') {
      this.kategorieAendern(index, { mindestVertraulichkeit: wert });
    }
  }

  protected statusAendern(index: number, wert: string): void {
    if (wert === 'AKTIV' || wert === 'INAKTIV') {
      this.kategorieAendern(index, { status: wert });
    }
  }

  protected reihenfolgeAendern(index: number, wert: string): void {
    const reihenfolge = Number(wert);
    if (Number.isSafeInteger(reihenfolge)) {
      this.kategorieAendern(index, { reihenfolge });
    }
  }

  protected schutzbedarfAendern(index: number, event: Event): void {
    const schutzbedarf = (event.target as HTMLInputElement).checked;
    const kategorie = this.steuer()?.kategorien[index];
    if (!kategorie || this.schutzbedarfGespeichert(kategorie.code)) {
      return;
    }
    if (schutzbedarf) {
      this.statusVorSchutz.set(kategorie.code, kategorie.status);
    }
    this.kategorieAendern(index, {
      besondersSchuetzenswert: schutzbedarf,
      status: schutzbedarf ? 'GESPERRT_SCHUTZ_33_3' : this.statusVorSchutz.get(kategorie.code) ?? 'INAKTIV',
    });
    if (!schutzbedarf) {
      this.statusVorSchutz.delete(kategorie.code);
    }
  }

  protected schutzbedarfGespeichert(code: string): boolean {
    return this.datei()?.steuer.kategorien.some((kategorie) =>
      kategorie.code === code && kategorie.besondersSchuetzenswert) ?? false;
  }

  protected kategorieHinzufuegen(): void {
    const steuer = this.steuer();
    const code = this.neuerCode().trim();
    const name = this.neuerName().trim();
    if (!steuer || !/^[A-Z][A-Z0-9_]{1,39}$/.test(code) || !name
        || steuer.kategorien.some((kategorie) => kategorie.code === code)) {
      this.fehler.set(this.texte.neueKategorieUngueltig);
      return;
    }
    const schutzbedarf = this.neuerSchutzbedarf();
    const kategorien = [...steuer.kategorien, {
      code,
      name,
      beschreibung: '',
      bereich: this.neuerBereich(),
      status: schutzbedarf ? 'GESPERRT_SCHUTZ_33_3' as const : 'INAKTIV' as const,
      mindestVertraulichkeit: this.neueVertraulichkeit(),
      besondersSchuetzenswert: schutzbedarf,
      reihenfolge: steuer.kategorien.length * 10 + 10,
      dokumentarten: [],
    }];
    this.steuer.set({ ...steuer, kategorien });
    this.neuerCode.set('');
    this.neuerName.set('');
    this.neuerSchutzbedarf.set(false);
    this.geaendert.set(true);
    this.gespeichert.set(false);
    this.fehler.set(null);
  }

  protected speichern(): void {
    const datei = this.datei();
    const steuer = this.steuer();
    if (!datei || !steuer || !this.speicherbar()) {
      return;
    }
    this.speichert.set(true);
    this.fehler.set(null);
    const body = { ...datei, steuer };
    schreibanfrage(this.http.put<unknown>('/api/v1/konfiguration', body, {
      headers: new HttpHeaders({ 'X-Aenderungsgrund': 'Steuerkategorien in der App angepasst' }),
    })).pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
      next: (antwort) => {
        this.speichert.set(false);
        const ergebnis = objekt(antwort);
        if (!ergebnis || !Number.isSafeInteger(ergebnis['version'])) {
          this.fehler.set(this.texte.ungueltig);
          return;
        }
        this.datei.set({ ...body, basisVersion: ergebnis['version'] as number });
        this.statusVorSchutz.clear();
        this.geaendert.set(false);
        this.gespeichert.set(true);
      },
      error: (fehler: unknown) => {
        this.speichert.set(false);
        this.fehler.set(httpFehlerMeldung(fehler));
      },
    });
  }

  private kategorieAendern(index: number, aenderung: Partial<Steuerkategorie>): void {
    this.steuer.update((aktuell) => aktuell ? {
      ...aktuell,
      kategorien: aktuell.kategorien.map((kategorie, nummer) =>
        nummer === index ? { ...kategorie, ...aenderung } : kategorie),
    } : aktuell);
    this.geaendert.set(true);
    this.gespeichert.set(false);
    this.fehler.set(null);
  }

  private konfigurationFehler(): string | null {
    const steuer = this.steuer();
    if (!steuer) {
      return null;
    }
    if (steuer.funktionAktiv && !this.hatAktiveKategorie()) {
      return this.texte.schalterOhneKategorie;
    }
    const codes = new Set<string>();
    for (const kategorie of steuer.kategorien) {
      if (!/^[A-Z][A-Z0-9_]{1,39}$/.test(kategorie.code) || !kategorie.name.trim()
          || !['NORMAL', 'INTERN', 'PERSONAL'].includes(kategorie.mindestVertraulichkeit)
          || codes.has(kategorie.code)
          || (steuer.mandantenart === 'FIRMA' && kategorie.bereich === 'PRIVAT')
          || (kategorie.besondersSchuetzenswert && kategorie.status !== 'GESPERRT_SCHUTZ_33_3')) {
        return this.texte.kategorienUngueltig;
      }
      codes.add(kategorie.code);
    }
    return null;
  }
}
