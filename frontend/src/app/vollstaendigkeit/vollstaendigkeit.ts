import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Subscription } from 'rxjs';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { zeitpunkt } from '../gemeinsam/format';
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

@Component({
  selector: 'app-vollstaendigkeit',
  imports: [MatButtonModule, MatProgressBarModule],
  templateUrl: './vollstaendigkeit.html',
  styleUrl: './vollstaendigkeit.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class VollstaendigkeitSeite implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly zerstoert = inject(DestroyRef);
  private ladeanfrage?: Subscription;

  protected readonly texte = TEXTE.vollstaendigkeit;
  protected readonly gruppe = TEXTE.menueGruppen.bestand;
  protected readonly zeitpunkt = zeitpunkt;
  protected readonly darfBegruenden = computed(() => this.anmeldung.darf('A29'));
  protected readonly jahr = signal(Number(new Intl.DateTimeFormat('en', {
    timeZone: 'Europe/Zurich', year: 'numeric',
  }).format(new Date())));
  protected readonly bericht = signal<Bericht | null>(null);
  protected readonly laedt = signal(false);
  protected readonly aktionLaeuft = signal(false);
  protected readonly fehler = signal<string | null>(null);
  protected readonly meldung = signal<string | null>(null);
  protected readonly bearbeitung = signal<Bearbeitung | null>(null);
  protected readonly rueckfrage = signal<string | null>(null);

  ngOnInit(): void {
    this.laden();
  }

  protected jahrAendern(event: Event): void {
    if (event.target instanceof HTMLInputElement) {
      this.jahr.set(event.target.valueAsNumber);
      this.meldung.set(null);
    }
  }

  protected laden(): void {
    if (this.aktionLaeuft()) return;
    const jahr = this.jahr();
    const naechstes = Number(new Intl.DateTimeFormat('en', {
      timeZone: 'Europe/Zurich', year: 'numeric',
    }).format(new Date())) + 1;
    if (!Number.isInteger(jahr) || jahr < 2000 || jahr > naechstes) {
      this.fehler.set(this.texte.jahrFehler);
      return;
    }
    this.ladeanfrage?.unsubscribe();
    this.fehler.set(null);
    this.bericht.set(null);
    this.bearbeitung.set(null);
    this.rueckfrage.set(null);
    this.laedt.set(true);
    this.ladeanfrage = this.http.get<Bericht>('/api/v1/vollstaendigkeit', {
      params: { geschaeftsjahr: jahr },
    }).pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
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
    this.http.put(this.pfad(bearbeitung.regel, bericht.geschaeftsjahr, bearbeitung.schluessel),
      { text: bearbeitung.text }).pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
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
    this.http.delete(this.pfad(regel, bericht.geschaeftsjahr, schluessel))
      .pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
        next: () => this.erfolgreich(),
        error: () => this.aktionsfehler(),
      });
  }

  private pfad(regel: string, jahr: number, schluessel: string): string {
    return `/api/v1/vollstaendigkeit/${encodeURIComponent(regel)}/${jahr}/luecken/${encodeURIComponent(schluessel)}`;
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
