import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Subscription, map } from 'rxjs';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { VollstndigkeitService } from '../gemeinsam/api/api/vollstndigkeit.service';
import { VollstaendigkeitBerichtDaten } from '../gemeinsam/api/model/vollstaendigkeit-bericht-daten';
import { zeitpunkt } from '../gemeinsam/format';
import { schreibanfrage } from '../gemeinsam/schreibanfrage';
import { TEXTE } from '../gemeinsam/texte.de-CH';

interface Begruendung {
  text: string;
  benutzer: string;
  zeit: string;
}

interface Luecke {
  schluessel: string;
  gruppe: string | null;
  wert: string;
  begruendung: Begruendung | null;
}

interface Kategorie {
  regel: string;
  art: string;
  luecken: Luecke[];
}

interface Bericht {
  geschaeftsjahr: number;
  bestand: {
    quellenOffen: number;
    eingangskorbSichtbar: number;
    eingangskorbVollstaendigEinsehbar: boolean;
    stapelAngehalten: number;
  };
  vollstaendig: boolean;
  nichtVollstaendigGeprueft: boolean;
  kategorien: Kategorie[];
}

interface Bearbeitung {
  regel: string;
  schluessel: string;
  text: string;
}

function berichtAusApi(daten: VollstaendigkeitBerichtDaten): Bericht {
  const bestand = daten?.bestand;
  if (typeof daten?.geschaeftsjahr !== 'number' || typeof daten.vollstaendig !== 'boolean'
    || typeof daten.nichtVollstaendigGeprueft !== 'boolean' || !Array.isArray(daten.kategorien)
    || typeof bestand?.quellenOffen !== 'number' || typeof bestand.eingangskorbSichtbar !== 'number'
    || typeof bestand.eingangskorbVollstaendigEinsehbar !== 'boolean'
    || typeof bestand.stapelAngehalten !== 'number') {
    throw new Error('Unvollständiger Berichtsvertrag');
  }
  const kategorien = daten.kategorien.map((kategorie): Kategorie => {
    if (typeof kategorie?.regel !== 'string' || typeof kategorie.art !== 'string'
      || !Array.isArray(kategorie.luecken)) {
      throw new Error('Unvollständige Kategorie');
    }
    return {
      regel: kategorie.regel,
      art: kategorie.art,
      luecken: kategorie.luecken.map((luecke): Luecke => {
        if (typeof luecke?.schluessel !== 'string' || typeof luecke.wert !== 'string'
          || (luecke.gruppe != null && typeof luecke.gruppe !== 'string')) {
          throw new Error('Unvollständige Lücke');
        }
        const grund = luecke.begruendung;
        let begruendung: Begruendung | null = null;
        if (grund != null) {
          if (typeof grund.text !== 'string' || typeof grund.benutzer !== 'string' || typeof grund.zeit !== 'string') {
            throw new Error('Unvollständige Begründung');
          }
          begruendung = { text: grund.text, benutzer: grund.benutzer, zeit: grund.zeit };
        }
        return {
          schluessel: luecke.schluessel,
          gruppe: luecke.gruppe ?? null,
          wert: luecke.wert,
          begruendung,
        };
      }),
    };
  });
  return {
    geschaeftsjahr: daten.geschaeftsjahr,
    bestand: {
      quellenOffen: bestand.quellenOffen,
      eingangskorbSichtbar: bestand.eingangskorbSichtbar,
      eingangskorbVollstaendigEinsehbar: bestand.eingangskorbVollstaendigEinsehbar,
      stapelAngehalten: bestand.stapelAngehalten,
    },
    vollstaendig: daten.vollstaendig,
    nichtVollstaendigGeprueft: daten.nichtVollstaendigGeprueft,
    kategorien,
  };
}

function zurcherJahr(): number {
  return Number(new Intl.DateTimeFormat('en', {
    timeZone: 'Europe/Zurich', year: 'numeric',
  }).format(new Date()));
}

@Component({
  selector: 'app-vollstaendigkeit',
  imports: [MatButtonModule, MatProgressBarModule],
  templateUrl: './vollstaendigkeit.html',
  styleUrl: './vollstaendigkeit.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VollstaendigkeitSeite implements OnInit {
  private readonly api = inject(VollstndigkeitService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly zerstoert = inject(DestroyRef);
  private ladeanfrage?: Subscription;

  protected readonly texte = TEXTE.vollstaendigkeit;
  protected readonly gruppe = TEXTE.menueGruppen.bestand;
  protected readonly zeitpunkt = zeitpunkt;
  protected readonly darfBegruenden = computed(() => this.anmeldung.darf('A29'));
  protected readonly jahr = signal(zurcherJahr());
  protected readonly bericht = signal<Bericht | null>(null);
  protected readonly laedt = signal(false);
  protected readonly aktionLaeuft = signal(false);
  protected readonly jahrUngueltig = signal(false);
  protected readonly fehler = signal<string | null>(null);
  protected readonly meldung = signal<string | null>(null);
  protected readonly bearbeitung = signal<Bearbeitung | null>(null);
  protected readonly rueckfrage = signal<string | null>(null);

  ngOnInit(): void {
    this.laden();
  }

  protected get jahrMax(): number {
    return zurcherJahr() + 1;
  }

  protected jahrAendern(event: Event): void {
    if (event.target instanceof HTMLInputElement) {
      this.jahr.set(event.target.valueAsNumber);
      this.jahrUngueltig.set(false);
      this.meldung.set(null);
    }
  }

  protected laden(): void {
    if (this.aktionLaeuft()) return;
    const jahr = this.jahr();
    if (!Number.isInteger(jahr) || jahr < 2000 || jahr > this.jahrMax) {
      this.jahrUngueltig.set(true);
      this.fehler.set(this.texte.jahrFehler);
      return;
    }
    this.jahrUngueltig.set(false);
    this.ladeanfrage?.unsubscribe();
    this.fehler.set(null);
    this.bericht.set(null);
    this.bearbeitung.set(null);
    this.rueckfrage.set(null);
    this.laedt.set(true);
    this.ladeanfrage = this.api.apiV1VollstaendigkeitGet(jahr)
      .pipe(map(berichtAusApi), takeUntilDestroyed(this.zerstoert)).subscribe({
      next: (bericht) => {
        this.bericht.set(bericht);
        this.laedt.set(false);
      },
      error: () => {
        this.laedt.set(false);
        this.fehler.set(this.texte.ladeFehler);
      },
    });
  }

  protected bearbeiten(regel: string, luecke: Luecke): void {
    if (!this.darfBegruenden() || this.aktionLaeuft()) return;
    this.fehler.set(null);
    this.meldung.set(null);
    this.rueckfrage.set(null);
    this.bearbeitung.set({ regel, schluessel: luecke.schluessel, text: '' });
  }

  protected textAendern(event: Event): void {
    if (event.target instanceof HTMLTextAreaElement) {
      const text = event.target.value;
      this.bearbeitung.update((aktuell) => aktuell ? { ...aktuell, text } : null);
    }
  }

  protected abbrechen(): void {
    this.bearbeitung.set(null);
    this.rueckfrage.set(null);
    this.fehler.set(null);
  }

  protected speichern(): void {
    const bearbeitung = this.bearbeitung();
    const bericht = this.bericht();
    if (!this.darfBegruenden() || !bearbeitung || !bericht || this.aktionLaeuft()) return;
    if (!bearbeitung.text.trim()) {
      this.fehler.set(this.texte.grundFehlt);
      return;
    }
    this.aktionLaeuft.set(true);
    this.fehler.set(null);
    schreibanfrage(this.api.apiV1VollstaendigkeitRegelJahrLueckenSchluesselPut(
      bericht.geschaeftsjahr, bearbeitung.regel, bearbeitung.schluessel, { text: bearbeitung.text },
    )).pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
      next: () => this.erfolgreich(),
      error: () => this.aktionsfehler(),
    });
  }

  protected fragen(schluessel: string): void {
    if (!this.darfBegruenden() || this.aktionLaeuft()) return;
    this.bearbeitung.set(null);
    this.meldung.set(null);
    this.rueckfrage.set(schluessel);
  }

  protected zurueckziehen(regel: string, schluessel: string): void {
    const bericht = this.bericht();
    if (!this.darfBegruenden() || !bericht || this.rueckfrage() !== schluessel || this.aktionLaeuft()) return;
    this.aktionLaeuft.set(true);
    this.fehler.set(null);
    schreibanfrage(this.api.apiV1VollstaendigkeitRegelJahrLueckenSchluesselDelete(bericht.geschaeftsjahr, regel, schluessel))
      .pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
        next: () => this.erfolgreich(),
        error: () => this.aktionsfehler(),
      });
  }

  private erfolgreich(): void {
    this.aktionLaeuft.set(false);
    this.meldung.set(this.texte.gespeichert);
    this.laden();
  }

  private aktionsfehler(): void {
    this.aktionLaeuft.set(false);
    this.fehler.set(this.texte.aktionFehler);
  }
}
