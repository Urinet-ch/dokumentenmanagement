import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { BenutzerverwaltungService, VerwaltungRolle } from '../../gemeinsam/api';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { schreibanfrage } from '../../gemeinsam/schreibanfrage';
import { benutzerAktionsfehler } from './benutzer-aktionsfehler';
import { BenutzerFortsetzen, BenutzerFortsetzung, istStepUp } from './benutzer-fortsetzung';
import {
  BenutzerFeld, BenutzerFeldfehler, benutzerFeldbefunde, benutzernameGueltig, emailGueltig, nameGueltig,
} from './benutzer-formregeln';

type Feld = BenutzerFeld;
type Eingabe = Record<Feld, string>;
type Feldfehler = BenutzerFeldfehler;

@Component({
  selector: 'app-benutzer-einladen',
  imports: [MatButtonModule],
  template: `
    <section class="karte">
      <h2>{{ texte.titel }}</h2>
      <p>{{ texte.hinweis }}</p>
      @if (fehler(); as text) { <p class="hinweis gefahr" role="alert">{{ text }}</p> }
      @if (meldung(); as text) { <p class="hinweis ok" role="status">{{ text }}</p> }
      @if (fortsetzungHinweis(); as text) { <p class="hinweis" role="status">{{ text }}</p> }
      @if (laufend()) { <p role="status">{{ texte.laeuft }}</p> }
      <form #formular novalidate (submit)="$event.preventDefault(); senden()">
        @for (feld of textfelder; track feld) {
          <div>
            <label [for]="'einladung-' + feld">{{ texte.felder[feld] }}</label>
            <input [id]="'einladung-' + feld" [value]="eingabe()[feld]"
              [attr.maxlength]="feld === 'benutzername' ? 40 : feld === 'email' ? 508 : 120"
              [attr.autocomplete]="feld === 'email' ? 'email' : feld === 'vorname' ? 'given-name' : feld === 'nachname' ? 'family-name' : 'off'"
              [attr.inputmode]="feld === 'email' ? 'email' : null"
              [attr.aria-invalid]="feldfehler()[feld] ? 'true' : null"
              [attr.aria-describedby]="feldfehler()[feld] ? 'einladung-fehler-' + feld : null"
              [disabled]="laufend()" (input)="setzen(feld, $event)" />
            @if (feldfehler()[feld]; as meldung) {
              <p class="hinweis gefahr" [id]="'einladung-fehler-' + feld">{{ meldung }}</p>
            }
          </div>
        }
        <div>
          <label for="einladung-rolle">{{ texte.felder.rolle }}</label>
          <select id="einladung-rolle" [value]="eingabe().rolle" [disabled]="laufend()"
            [attr.aria-invalid]="feldfehler().rolle ? 'true' : null"
            [attr.aria-describedby]="feldfehler().rolle ? 'einladung-fehler-rolle' : null"
            (change)="setzen('rolle', $event)">
            <option value="">{{ texte.waehlen }}</option>
            @for (rolle of rollen(); track rolle.code) {
              <option [value]="rolle.code" [selected]="rolle.code === eingabe().rolle">{{ rolle.beschreibung }}</option>
            }
          </select>
          @if (feldfehler().rolle; as meldung) {
            <p class="hinweis gefahr" id="einladung-fehler-rolle">{{ meldung }}</p>
          }
        </div>
        <button mat-button type="submit" [disabled]="laufend()">{{ texte.senden }}</button>
      </form>
    </section>`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class BenutzerEinladen {
  readonly rollen = input.required<readonly VerwaltungRolle[]>();
  readonly fortsetzung = input<BenutzerFortsetzung | null>(null);
  readonly verbraucht = output<void>();
  readonly abgeschlossen = output<{ id: string; antrag: boolean }>();

  private readonly api = inject(BenutzerverwaltungService);
  private readonly zerstoert = inject(DestroyRef);
  private readonly stepUp = inject(BenutzerFortsetzen);
  private readonly stepUpFehlgeschlagen = (): void => {
    this.laufend.set(false);
    this.fehler.set(TEXTE.benutzerAktionsfehler.erneuteAnmeldung);
  };
  private readonly formular = viewChild.required<ElementRef<HTMLFormElement>>('formular');
  protected readonly texte = TEXTE.benutzerEinladen;
  protected readonly textfelder = ['benutzername', 'email', 'vorname', 'nachname'] as const;
  protected readonly eingabe = signal<Eingabe>({ benutzername: '', email: '', vorname: '', nachname: '', rolle: '' });
  protected readonly feldfehler = signal<Feldfehler>({});
  protected readonly fehler = signal<string | null>(null);
  protected readonly meldung = signal<string | null>(null);
  protected readonly laufend = signal(false);
  protected readonly fortsetzungHinweis = signal<string | null>(null);

  constructor() {
    effect(() => {
      const fortsetzung = this.fortsetzung();
      if (fortsetzung?.aktion === 'einladen') {
        if (fortsetzung.einladung) {
          this.eingabe.set(fortsetzung.einladung);
          this.fortsetzungHinweis.set(TEXTE.benutzerFortsetzung.einladungFortgesetzt);
        } else {
          this.fortsetzungHinweis.set(TEXTE.benutzerFortsetzung.erneutEingeben);
        }
        this.verbraucht.emit();
      }
    });
  }

  protected setzen(feld: Feld, event: Event): void {
    const wert = (event.target as HTMLInputElement | HTMLSelectElement).value;
    this.eingabe.update((bisher) => ({ ...bisher, [feld]: wert }));
    this.feldfehler.update((bisher) => ({ ...bisher, [feld]: undefined }));
    this.meldung.set(null);
  }

  protected senden(): void {
    if (this.laufend()) return;
    this.fehler.set(null);
    this.meldung.set(null);
    this.fortsetzungHinweis.set(null);
    const eingabe = this.eingabe();
    const befunde = pruefen(eingabe, this.rollen());
    this.feldfehler.set(befunde);
    if (Object.keys(befunde).length) return;
    this.laufend.set(true);
    schreibanfrage(this.api.apiV1BenutzerPost(eingabe)).pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
      next: (antwort) => {
        this.laufend.set(false);
        if (!antwort.id) {
          this.fehler.set(TEXTE.httpFehler.allgemein);
          return;
        }
        this.meldung.set(antwort.antragId ? this.texte.antrag : this.texte.erfolg);
        this.eingabe.set({ benutzername: '', email: '', vorname: '', nachname: '', rolle: '' });
        this.formular().nativeElement.reset();
        this.abgeschlossen.emit({ id: antwort.id, antrag: !!antwort.antragId });
      },
      error: (fehler: unknown) => {
        if (istStepUp(fehler) && this.stepUp.starten(
          { aktion: 'einladen', ziel: '' }, () => this.stepUpFehlgeschlagen(), eingabe,
        )) return;
        this.laufend.set(false);
        if (istStepUp(fehler)) {
          this.fehler.set(TEXTE.benutzerAktionsfehler.erneuteAnmeldung);
          return;
        }
        const felder = benutzerFeldbefunde(fehler);
        this.feldfehler.set(felder);
        this.fehler.set(benutzerAktionsfehler(fehler));
      },
    });
  }
}

function pruefen(eingabe: Eingabe, rollen: readonly VerwaltungRolle[]): Feldfehler {
  const fehler: Feldfehler = {};
  const texte = TEXTE.benutzerEinladen.ungueltig;
  if (!benutzernameGueltig(eingabe.benutzername)) fehler.benutzername = texte.benutzername;
  if (!emailGueltig(eingabe.email)) fehler.email = texte.email;
  if (!nameGueltig(eingabe.vorname)) fehler.vorname = texte.vorname;
  if (!nameGueltig(eingabe.nachname)) fehler.nachname = texte.nachname;
  if (!rollen.some((rolle) => rolle.code === eingabe.rolle)) fehler.rolle = texte.rolle;
  return fehler;
}
