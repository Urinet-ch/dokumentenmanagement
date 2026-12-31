import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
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
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { Router } from '@angular/router';
import { VerwaltungService, ZugangEinstellung } from '../../gemeinsam/api';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { MandantFunktionen } from '../../gemeinsam/mandant-funktionen';
import { schreibanfrage } from '../../gemeinsam/schreibanfrage';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { ZugangBestaetigung, ZugangBestaetigungDaten } from './zugang-bestaetigung';

interface ZugangFortsetzung {
  readonly typ: 'zugang';
  readonly benutzer: string;
  readonly mandant: string;
  readonly etag: string;
  readonly nurTailnet: boolean;
  readonly ausnahmeWebseiten: boolean;
  readonly erstellt: number;
}

const FORTSETZUNG_MAX_ALTER_MS = 10 * 60 * 1000;

function bestaetigungsDaten(
  stand: ZugangEinstellung,
  nurTailnet: boolean,
  ausnahmeWebseiten: boolean,
): ZugangBestaetigungDaten {
  const ausnahmeGeaendert = stand.ausnahmeWebseiten !== ausnahmeWebseiten;
  const aenderung =
    stand.nurTailnet !== nurTailnet ? (nurTailnet ? 'einschalten' : 'ausschalten') : 'ausnahme';
  return { aenderung, ausnahmeWebseiten, ausnahmeGeaendert };
}

function zugangEinstellung(wert: unknown): wert is ZugangEinstellung {
  return (
    wert !== null &&
    typeof wert === 'object' &&
    'nurTailnet' in wert &&
    typeof wert.nurTailnet === 'boolean' &&
    'ausnahmeWebseiten' in wert &&
    typeof wert.ausnahmeWebseiten === 'boolean'
  );
}

@Component({
  selector: 'app-zugang',
  imports: [MatButtonModule, MatCheckboxModule, MatDialogModule],
  templateUrl: './zugang.html',
  styleUrl: './zugang.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Zugang implements OnInit {
  private readonly api = inject(VerwaltungService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly funktionen = inject(MandantFunktionen);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private readonly zerstoert = inject(DestroyRef);
  private etag: string | null = null;
  private fortsetzung: ZugangFortsetzung | null = null;
  private fortsetzungUngueltig = false;

  protected readonly texte = TEXTE.zugang;
  protected readonly zustand = signal<ZugangEinstellung | null>(null);
  protected readonly nurTailnet = signal(false);
  protected readonly ausnahmeWebseiten = signal(true);
  protected readonly laedt = signal(true);
  protected readonly speichert = signal(false);
  protected readonly fehler = signal<string | null>(null);
  protected readonly meldung = signal<string | null>(null);
  protected readonly geaendert = computed(() => {
    const zustand = this.zustand();
    return (
      !!zustand &&
      (zustand.nurTailnet !== this.nurTailnet() ||
        zustand.ausnahmeWebseiten !== this.ausnahmeWebseiten())
    );
  });

  ngOnInit(): void {
    const fortsetzung = this.anmeldung.fortsetzungEntnehmen();
    if (fortsetzung) {
      this.fortsetzung = this.fortsetzungLesen(fortsetzung);
      this.fortsetzungUngueltig = this.fortsetzung === null;
    }
    this.laden();
  }

  protected laden(): void {
    this.ladenMitFehler(null);
  }

  private ladenMitFehler(fehlerNachLaden: string | null): void {
    this.fehler.set(fehlerNachLaden);
    this.laedt.set(true);
    this.zustand.set(null);
    this.etag = null;
    this.api
      .apiV1VerwaltungZugangGet('response', false, { transferCache: false })
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: (antwort) => this.antwortLaden(antwort),
        error: (fehler: unknown) => {
          this.laedt.set(false);
          if (fehler instanceof HttpErrorResponse && fehler.status === 403) {
            void this.router.navigateByUrl('/nicht-gefunden');
          } else {
            this.fehler.set(this.texte.fehlerLaden);
          }
        },
      });
  }

  protected speichern(): void {
    const zustand = this.zustand();
    if (!zustand || !this.etag || !this.geaendert() || this.speichert()) {
      return;
    }
    const daten = bestaetigungsDaten(zustand, this.nurTailnet(), this.ausnahmeWebseiten());
    this.dialog
      .open(ZugangBestaetigung, { data: daten })
      .afterClosed()
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe((bestaetigt: boolean | undefined) => {
        if (bestaetigt) this.aendern(false);
      });
  }

  private antwortLaden(antwort: HttpResponse<ZugangEinstellung>): void {
    const stand = antwort.body;
    const etag = antwort.headers.get('ETag');
    this.laedt.set(false);
    if (!zugangEinstellung(stand) || !etag) {
      this.fehler.set(this.texte.antwortUngueltig);
      return;
    }
    this.etag = etag;
    this.zustand.set(stand);
    this.nurTailnet.set(stand.nurTailnet);
    this.ausnahmeWebseiten.set(stand.ausnahmeWebseiten);
    if (this.fortsetzungUngueltig) {
      this.fehler.set(this.texte.fehlerFortsetzung);
      this.fortsetzungUngueltig = false;
      return;
    }
    const fortsetzung = this.fortsetzung;
    this.fortsetzung = null;
    if (fortsetzung) {
      if (fortsetzung.etag !== etag) {
        this.fehler.set(this.texte.fehlerVersion);
        return;
      }
      this.nurTailnet.set(fortsetzung.nurTailnet);
      this.ausnahmeWebseiten.set(fortsetzung.ausnahmeWebseiten);
      const daten = bestaetigungsDaten(
        stand,
        fortsetzung.nurTailnet,
        fortsetzung.ausnahmeWebseiten,
      );
      this.dialog
        .open(ZugangBestaetigung, { data: daten })
        .afterClosed()
        .pipe(takeUntilDestroyed(this.zerstoert))
        .subscribe((bestaetigt: boolean | undefined) => {
          if (bestaetigt) this.aendern(true);
        });
    }
  }

  private aendern(nachStepup: boolean): void {
    const etag = this.etag;
    if (!etag || !this.geaendert() || this.speichert()) {
      return;
    }
    const daten = {
      nurTailnet: this.nurTailnet(),
      ausnahmeWebseiten: this.ausnahmeWebseiten(),
      bestaetigt: true,
    };
    this.speichert.set(true);
    this.fehler.set(null);
    this.meldung.set(null);
    schreibanfrage(this.api.apiV1VerwaltungZugangPut(daten, etag, 'response', false, { transferCache: false }))
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: (antwort) => this.aenderungGespeichert(antwort),
        error: (fehler: unknown) => this.aenderungFehler(fehler, etag, nachStepup),
      });
  }

  private aenderungGespeichert(antwort: HttpResponse<ZugangEinstellung>): void {
    this.speichert.set(false);
    if (!zugangEinstellung(antwort.body)) {
      this.fehler.set(this.texte.antwortUngueltig);
      return;
    }
    this.meldung.set(this.texte.gespeichert);
    this.laden();
  }

  private aenderungFehler(fehler: unknown, etag: string, nachStepup: boolean): void {
    this.speichert.set(false);
    if (
      fehler instanceof HttpErrorResponse &&
      fehler.status === 403 &&
      this.problemcode(fehler) === 'ZWEITER_FAKTOR_NOETIG'
    ) {
      if (nachStepup) {
        this.fehler.set(this.texte.fehlerPasskey);
      } else {
        this.passkeyAnfordern(etag);
      }
    } else if (fehler instanceof HttpErrorResponse && fehler.status === 403) {
      this.fehler.set(this.texte.fehlerBerechtigung);
    } else if (
      fehler instanceof HttpErrorResponse &&
      fehler.status === 409 &&
      this.problemcode(fehler) === 'ZUGANG_NICHT_TAILNET'
    ) {
      this.fehler.set(this.texte.fehlerTailnet);
    } else if (fehler instanceof HttpErrorResponse && fehler.status === 412) {
      this.ladenMitFehler(this.texte.fehlerVersion);
    } else if (fehler instanceof HttpErrorResponse && fehler.status === 428) {
      this.fehler.set(this.texte.fehlerVersionFehlt);
    } else {
      this.fehler.set(this.texte.fehlerSpeichern);
    }
  }

  private passkeyAnfordern(etag: string): void {
    const benutzer = this.anmeldung.benutzer();
    if (!benutzer?.id || !benutzer.mandant || !this.funktionen.darfZugang(benutzer)) {
      this.fehler.set(this.texte.erneuteAnmeldungFehler);
      return;
    }
    const fortsetzung: ZugangFortsetzung = {
      typ: 'zugang',
      benutzer: benutzer.id,
      mandant: benutzer.mandant,
      etag,
      nurTailnet: this.nurTailnet(),
      ausnahmeWebseiten: this.ausnahmeWebseiten(),
      erstellt: Date.now(),
    };
    this.speichert.set(true);
    void this.anmeldung
      .anmelden('/verwaltung/einstellungen/zugang', true, JSON.stringify(fortsetzung), '2')
      .catch((fehler: unknown) => {
        this.speichert.set(false);
        if (!(fehler instanceof Error)) throw fehler;
        this.fehler.set(this.texte.erneuteAnmeldungFehler);
      });
  }

  private fortsetzungLesen(text: string): ZugangFortsetzung | null {
    let daten: unknown;
    try {
      daten = JSON.parse(text);
    } catch (fehler: unknown) {
      if (!(fehler instanceof SyntaxError)) throw fehler;
      return null;
    }
    if (daten === null || typeof daten !== 'object') return null;
    const wert = daten as Record<string, unknown>;
    const typ = wert['typ'];
    const id = wert['benutzer'];
    const mandant = wert['mandant'];
    const etag = wert['etag'];
    const nurTailnet = wert['nurTailnet'];
    const ausnahmeWebseiten = wert['ausnahmeWebseiten'];
    const erstellt = wert['erstellt'];
    const benutzer = this.anmeldung.benutzer();
    const jetzt = Date.now();
    if (
      typ !== 'zugang' ||
      typeof id !== 'string' ||
      id !== benutzer?.id ||
      typeof mandant !== 'string' ||
      mandant !== benutzer?.mandant ||
      !this.funktionen.darfZugang(benutzer) ||
      typeof etag !== 'string' ||
      !etag ||
      typeof nurTailnet !== 'boolean' ||
      typeof ausnahmeWebseiten !== 'boolean' ||
      typeof erstellt !== 'number' ||
      !Number.isFinite(erstellt) ||
      erstellt > jetzt ||
      jetzt - erstellt > FORTSETZUNG_MAX_ALTER_MS
    ) {
      return null;
    }
    return { typ, benutzer: id, mandant, etag, nurTailnet, ausnahmeWebseiten, erstellt };
  }

  private problemcode(fehler: HttpErrorResponse): string | null {
    if (
      typeof fehler.error !== 'object' ||
      fehler.error === null ||
      !('fehlercode' in fehler.error)
    )
      return null;
    const code = fehler.error.fehlercode;
    return typeof code === 'string' ? code : null;
  }
}
