import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  DOCUMENT,
  OnInit,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Observable, concatMap, of } from 'rxjs';
import {
  BenutzerAnsicht,
  BenutzerverwaltungService,
  SteuerunterlagenService,
} from '../../gemeinsam/api';
import { httpFehlerMeldung } from '../../gemeinsam/http-fehler';
import { schreibanfrage } from '../../gemeinsam/schreibanfrage';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { name } from './benutzer-logik';

const SEITENGROESSE = 50;

@Component({
  selector: 'app-jahresfreigaben',
  imports: [MatButtonModule, MatProgressBarModule],
  templateUrl: './jahresfreigaben.html',
  styleUrl: './jahresfreigaben.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Jahresfreigaben implements OnInit {
  private readonly benutzerApi = inject(BenutzerverwaltungService);
  private readonly steuerApi = inject(SteuerunterlagenService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly dokument = inject(DOCUMENT);
  private readonly zerstoert = inject(DestroyRef);

  protected readonly texte = TEXTE.jahresfreigaben;
  protected readonly benutzerName = name;
  protected readonly treuhaender = signal<readonly BenutzerAnsicht[] | null>(null);
  protected readonly laedt = signal(false);
  protected readonly aktionLaeuft = signal(false);
  protected readonly fehler = signal<string | null>(null);
  protected readonly erfolg = signal<string | null>(null);
  protected readonly keineBerechtigung = signal(false);
  protected readonly jahre = signal<Readonly<Record<string, string>>>({});

  ngOnInit(): void {
    this.laden();
  }

  protected laden(): void {
    if (!this.anmeldung.darf('A37')) {
      this.keineBerechtigung.set(true);
      this.treuhaender.set(null);
      return;
    }

    this.keineBerechtigung.set(false);
    this.fehler.set(null);
    this.treuhaender.set(null);
    this.laedt.set(true);
    this.alleBenutzerLaden(0, [])
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: (benutzer) => {
          this.treuhaender.set(
            benutzer.filter((person) => Array.from(person.rollen ?? []).includes('TREUHAENDER')),
          );
          this.laedt.set(false);
          this.aktionLaeuft.set(false);
        },
        error: (fehler: unknown) => this.fehlerBehandeln(fehler),
      });
  }

  protected darfFreigeben(person: BenutzerAnsicht): boolean {
    const rollen = Array.from(person.rollen ?? []);
    return (
      person.status === 'AKTIV' &&
      person.rollenkonflikt !== true &&
      Boolean(person.id) &&
      rollen.length === 1 &&
      rollen[0] === 'TREUHAENDER'
    );
  }

  /** Widerrufen nimmt nur Rechte weg und geht darum auch bei gesperrten Treuhändern; sonst gälte die Freigabe weiter. */
  protected darfWiderrufen(person: BenutzerAnsicht): boolean {
    return person.status !== 'EINGELADEN' && Boolean(person.id);
  }

  protected jahrGueltig(wert: string): boolean {
    if (!/^\d{1,4}$/.test(wert)) return false;
    const jahr = Number(wert);
    return Number.isInteger(jahr) && jahr >= 1 && jahr <= 9999;
  }

  protected jahrWert(benutzerId: string | undefined): string {
    return benutzerId ? (this.jahre()[benutzerId] ?? '') : '';
  }

  protected jahrEingeben(benutzerId: string | undefined, wert: string): void {
    if (!benutzerId) return;
    this.jahre.update((jahre) => ({ ...jahre, [benutzerId]: wert }));
  }

  protected aendern(
    person: BenutzerAnsicht,
    jahrText: string,
    art: 'erteilen' | 'widerrufen',
  ): void {
    if (
      !this.anmeldung.darf('A37') ||
      this.aktionLaeuft() ||
      !(art === 'erteilen' ? this.darfFreigeben(person) : this.darfWiderrufen(person)) ||
      !person.id ||
      !this.jahrGueltig(jahrText)
    )
      return;
    const jahr = Number(jahrText);
    const personName = this.benutzerName(person);
    const rueckfrage =
      art === 'erteilen'
        ? this.texte.rueckfrageErteilen(personName, jahr)
        : this.texte.rueckfrageWiderrufen(personName, jahr);
    if (!this.dokument.defaultView?.confirm(rueckfrage)) return;

    this.fehler.set(null);
    this.erfolg.set(null);
    this.aktionLaeuft.set(true);
    const anfrage =
      art === 'erteilen'
        ? this.steuerApi.apiV1SteuerJahresfreigabenPost({ jahr, treuhaenderId: person.id })
        : this.steuerApi.apiV1SteuerJahresfreigabenJahrTreuhaenderIdWiderrufenPost(jahr, person.id);
    schreibanfrage(anfrage)
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: () => {
          this.erfolg.set(this.texte.erfolgreich(art, personName, jahr));
          this.laden();
        },
        error: (fehler: unknown) => {
          this.aktionLaeuft.set(false);
          if (fehler instanceof HttpErrorResponse && fehler.status === 403) {
            this.keineBerechtigung.set(true);
            this.treuhaender.set(null);
          } else {
            this.fehler.set(this.texte.aktionFehler(httpFehlerMeldung(fehler)));
          }
        },
      });
  }

  private alleBenutzerLaden(
    seite: number,
    bisher: readonly BenutzerAnsicht[],
  ): Observable<readonly BenutzerAnsicht[]> {
    return this.benutzerApi
      .apiV1BenutzerGet(SEITENGROESSE, undefined, undefined, seite, 'body', false, {
        transferCache: false,
      })
      .pipe(
        concatMap((aktuelleSeite) =>
          aktuelleSeite.length === SEITENGROESSE
            ? this.alleBenutzerLaden(seite + 1, [...bisher, ...aktuelleSeite])
            : of([...bisher, ...aktuelleSeite]),
        ),
      );
  }

  private fehlerBehandeln(fehler: unknown): void {
    this.laedt.set(false);
    this.aktionLaeuft.set(false);
    if (fehler instanceof HttpErrorResponse && fehler.status === 403) {
      this.keineBerechtigung.set(true);
      this.treuhaender.set(null);
    } else {
      this.fehler.set(this.texte.ladeFehler(httpFehlerMeldung(fehler)));
    }
  }
}
