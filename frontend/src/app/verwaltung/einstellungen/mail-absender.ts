import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { httpFehlerMeldung } from '../../gemeinsam/http-fehler';
import { schreibanfrage } from '../../gemeinsam/schreibanfrage';
import { TEXTE } from '../../gemeinsam/texte.de-CH';

interface Stand {
  mandant: string;
  sammeladresse: string | null;
  adressen: string[];
}

@Component({
  selector: 'app-mail-absender',
  imports: [MatButtonModule],
  template: `
    <section class="karte">
      <h2>{{ texte.titel }}</h2>
      @if (fehler(); as meldung) {
        <div class="hinweis gefahr" role="alert">
          <p>{{ meldung }}</p>
          @if (ladefehler()) {
            <button mat-button type="button" (click)="laden()">{{ texte.erneut }}</button>
          }
        </div>
      }
      @if (stand(); as daten) {
        <dl><dt>{{ texte.sammeladresse }}</dt><dd>{{ daten.sammeladresse ?? texte.nichtEingerichtet }}</dd></dl>
        <p>{{ texte.gegenprobe(daten.mandant) }}</p>
        <h3>{{ texte.zugelassene }}</h3>
        @if (daten.adressen.length === 0) {
          <p class="leer">{{ texte.keine }}</p>
        } @else {
          <ul>
            @for (adresse of daten.adressen; track adresse) {
              <li>{{ adresse }}
                @if (entfernenWahl() === adresse) {
                  <span>{{ texte.entfernenFrage }}</span>
                  <button mat-button type="button" [disabled]="arbeitet()" (click)="entfernen(adresse)">{{ texte.bestaetigen }}</button>
                  <button mat-button type="button" (click)="entfernenWahl.set(null)">{{ texte.abbrechen }}</button>
                } @else {
                  <button mat-button type="button" [disabled]="arbeitet()" (click)="entfernenWahl.set(adresse)"
                          [attr.aria-label]="texte.entfernen + ': ' + adresse">{{ texte.entfernen }}</button>
                }
              </li>
            }
          </ul>
        }
        <label for="mail-adresse">{{ texte.adresse }}</label>
        <input id="mail-adresse" type="email" [value]="eingabe()" (input)="eingabe.set(feld.value)" #feld
               [disabled]="arbeitet()" autocomplete="off" />
        <button mat-flat-button type="button" [disabled]="arbeitet() || !eingabe().trim()"
                (click)="hinzufuegen()">{{ texte.hinzufuegen }}</button>
      } @else if (!fehler()) {
        <p role="status">{{ texte.laden }}</p>
      }
    </section>
  `,
  styles: `
    :host { display: block; min-width: 0; }
    .karte { overflow-wrap: anywhere; }
    h2, h3 { font-size: .9375rem; font-weight: 600; }
    dt { color: var(--text-gedaempft); }
    dd { margin: .25rem 0 0; }
    label { display: block; margin-top: 1rem; }
    input {
      box-sizing: border-box;
      display: block;
      width: min(100%, 30rem);
      min-height: 2.75rem;
      margin: .25rem 0 .75rem;
      padding: .5rem;
      font: inherit;
      color: var(--text);
      background: var(--karte);
      border: 1px solid var(--linie-stark);
      border-radius: var(--radius-klein);
    }
    li { margin-block: .5rem; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MailAbsender implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly zerstoert = inject(DestroyRef);
  private readonly pfad = '/api/v1/einstellungen/mail-absender';
  protected readonly texte = TEXTE.mailAbsender;
  protected readonly stand = signal<Stand | null>(null);
  protected readonly fehler = signal<string | null>(null);
  protected readonly ladefehler = signal(false);
  protected readonly arbeitet = signal(false);
  protected readonly eingabe = signal('');
  protected readonly entfernenWahl = signal<string | null>(null);

  ngOnInit(): void {
    this.laden();
  }

  protected laden(): void {
    this.fehler.set(null);
    this.ladefehler.set(false);
    this.http.get<unknown>(this.pfad).pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
      next: (wert) => {
        if (!istStand(wert)) {
          this.fehler.set(this.texte.antwortUngueltig);
          this.ladefehler.set(true);
          return;
        }
        this.stand.set(wert);
      },
      error: (fehler: unknown) => {
        this.fehler.set(httpFehlerMeldung(fehler));
        this.ladefehler.set(true);
      },
    });
  }

  protected hinzufuegen(): void {
    this.schreiben('POST', this.eingabe());
  }

  protected entfernen(adresse: string): void {
    this.schreiben('DELETE', adresse);
  }

  private schreiben(methode: 'POST' | 'DELETE', adresse: string): void {
    if (this.arbeitet()) return;
    this.arbeitet.set(true);
    this.fehler.set(null);
    this.ladefehler.set(false);
    schreibanfrage(this.http.request(methode, this.pfad, { body: { adresse } }))
      .pipe(takeUntilDestroyed(this.zerstoert)).subscribe({
        next: () => {
          this.arbeitet.set(false);
          this.eingabe.set('');
          this.entfernenWahl.set(null);
          this.laden();
        },
        error: (fehler: unknown) => {
          this.arbeitet.set(false);
          this.fehler.set(this.meldung(fehler));
        },
      });
  }

  private meldung(fehler: unknown): string {
    if (fehler instanceof HttpErrorResponse && fehler.status === 422
        && Array.isArray(fehler.error?.befunde)) {
      const code: unknown = fehler.error.befunde[0]?.code;
      if (code === 'BELEGT') return this.texte.belegt;
      if (code === 'GRENZE') return this.texte.grenze;
      if (code === 'ADRESSE') return this.texte.ungueltig;
    }
    return httpFehlerMeldung(fehler);
  }
}

function istStand(wert: unknown): wert is Stand {
  if (!wert || typeof wert !== 'object') return false;
  const daten = wert as Record<string, unknown>;
  return typeof daten['mandant'] === 'string'
    && (daten['sammeladresse'] === null || typeof daten['sammeladresse'] === 'string')
    && Array.isArray(daten['adressen']) && daten['adressen'].every((adresse: unknown) => typeof adresse === 'string');
}
