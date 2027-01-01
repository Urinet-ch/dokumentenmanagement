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
import { Observable, concatMap, forkJoin, of } from 'rxjs';
import {
  AktiveJahresfreigabeDto,
  BenutzerAnsicht,
  BenutzerverwaltungService,
  SteuerunterlagenService,
} from '../../gemeinsam/api';
import { httpFehlerMeldung } from '../../gemeinsam/http-fehler';
import { zeitpunkt } from '../../gemeinsam/format';
import { schreibanfrage } from '../../gemeinsam/schreibanfrage';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { name } from './benutzer-logik';

const SEITENGROESSE = 50;

type PersonMitFreigaben = {
  id: string;
  benutzer?: BenutzerAnsicht;
  freigaben: AktiveJahresfreigabeDto[];
};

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
  protected readonly zeitpunkt = zeitpunkt;
  protected readonly personen = signal<readonly PersonMitFreigaben[] | null>(null);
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
      this.personen.set(null);
      return;
    }

    this.keineBerechtigung.set(false);
    this.fehler.set(null);
    this.personen.set(null);
    this.laedt.set(true);
    forkJoin({
      benutzer: this.alleBenutzerLaden(0, []),
      freigaben: this.steuerApi.apiV1SteuerJahresfreigabenGet('body', false, {
        transferCache: false,
      }),
    })
      .pipe(takeUntilDestroyed(this.zerstoert))
      .subscribe({
        next: ({ benutzer, freigaben }) => {
          this.personen.set(this.gruppieren(benutzer, freigaben));
          this.laedt.set(false);
          this.aktionLaeuft.set(false);
        },
        error: (fehler: unknown) => this.fehlerBehandeln(fehler),
      });
  }

  protected darfFreigeben(person: PersonMitFreigaben): boolean {
    const benutzer = person.benutzer;
    const rollen = Array.from(benutzer?.rollen ?? []);
    return (
      Boolean(benutzer?.id) &&
      benutzer?.status === 'AKTIV' &&
      benutzer.rollenkonflikt !== true &&
      rollen.length === 1 &&
      rollen[0] === 'TREUHAENDER'
    );
  }

  protected personName(person: PersonMitFreigaben): string {
    return person.benutzer ? this.benutzerName(person.benutzer) : this.texte.unbekanntePerson;
  }

  protected personBezeichnung(person: PersonMitFreigaben): string {
    return `${this.personName(person)} (${this.texte.benutzerId}: ${person.id})`;
  }

  protected jahrGueltig(wert: string): boolean {
    if (!/^\d{1,4}$/.test(wert)) return false;
    const jahr = Number(wert);
    return Number.isInteger(jahr) && jahr >= 1 && jahr <= 9999;
  }

  protected jahrWert(benutzerId: string): string {
    return this.jahre()[benutzerId] ?? '';
  }

  protected jahrEingeben(benutzerId: string, wert: string): void {
    this.jahre.update((jahre) => ({ ...jahre, [benutzerId]: wert }));
  }

  protected aendern(
    person: PersonMitFreigaben,
    jahrText: string,
    art: 'erteilen' | 'widerrufen',
  ): void {
    if (
      !this.anmeldung.darf('A37') ||
      this.aktionLaeuft() ||
      !person.id ||
      (art === 'erteilen' && !this.darfFreigeben(person)) ||
      !this.jahrGueltig(jahrText)
    )
      return;
    const jahr = Number(jahrText);
    const personName = this.personName(person);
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
        ? this.steuerApi.apiV1SteuerJahresfreigabenPost({
            jahr,
            treuhaenderId: person.id,
          })
        : this.steuerApi.apiV1SteuerJahresfreigabenJahrTreuhaenderIdWiderrufenPost(
            jahr,
            person.id,
          );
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
            this.personen.set(null);
          } else {
            this.fehler.set(this.texte.aktionFehler(httpFehlerMeldung(fehler)));
          }
        },
      });
  }

  private gruppieren(
    benutzer: readonly BenutzerAnsicht[],
    freigaben: readonly AktiveJahresfreigabeDto[],
  ): readonly PersonMitFreigaben[] {
    const personen = new Map<string, PersonMitFreigaben>();
    for (const person of benutzer) {
      if (person.id) {
        personen.set(person.id, { id: person.id, benutzer: person, freigaben: [] });
      }
    }
    for (const freigabe of freigaben) {
      const person = personen.get(freigabe.treuhaenderId) ?? {
        id: freigabe.treuhaenderId,
        freigaben: [],
      };
      person.freigaben.push(freigabe);
      personen.set(person.id, person);
    }
    return [...personen.values()]
      .filter(
        (person) =>
          person.freigaben.length > 0 ||
          Array.from(person.benutzer?.rollen ?? []).includes('TREUHAENDER'),
      )
      .map((person) => ({
        ...person,
        freigaben: [...person.freigaben].sort((a, b) => b.jahr - a.jahr),
      }))
      .sort(
        (a, b) =>
          this.personName(a).localeCompare(this.personName(b), 'de-CH') ||
          a.id.localeCompare(b.id, 'de-CH'),
      );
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
      this.personen.set(null);
    } else {
      this.fehler.set(this.texte.ladeFehler(httpFehlerMeldung(fehler)));
    }
  }
}
