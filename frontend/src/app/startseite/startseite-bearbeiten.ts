import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { StartseitenElementId } from '../gemeinsam/navigation';
import { Symbol } from '../gemeinsam/symbol';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { StartseitenKachel, StartseiteLayout } from './startseite-layout';

@Component({
  selector: 'app-startseite-bearbeiten',
  imports: [MatButtonModule, NgTemplateOutlet, Symbol],
  template: `
    <section class="bearbeiten" aria-labelledby="startseite-bearbeiten-titel">
      <h2 id="startseite-bearbeiten-titel" tabindex="-1">{{ texte.titel }}</h2>
      <p class="status" role="status" aria-live="polite">{{ meldung() }}</p>
      @if (!online()) {
        <p class="status">{{ texte.offline }}</p>
      }
      @if (fehler()) {
        <div class="hinweis gefahr" role="alert">
          <app-symbol name="warnung" />
          <p>{{ fehler() }}</p>
        </div>
      }
      <div class="aktionen">
        <button
          mat-flat-button
          type="button"
          [disabled]="speichert() || !online()"
          (click)="speichern.emit()"
        >
          {{ texte.speichern }}
        </button>
        <button mat-button type="button" [disabled]="speichert()" (click)="abbrechen.emit()">
          {{ texte.abbrechen }}
        </button>
        <button
          mat-button
          type="button"
          class="zuruecksetzen"
          [disabled]="speichert() || !online()"
          (click)="zuruecksetzen.emit()"
        >
          {{ texte.zuruecksetzen }}
        </button>
      </div>
      @if (layout().favoriten.length > 0) {
        <section class="abschnitt" aria-labelledby="startseite-favoriten">
          <h3 class="gruppe" id="startseite-favoriten">{{ texte.favoriten }}</h3>
          <ul class="kacheln">
            @for (kachel of layout().favoriten; track kachel.punkt.element) {
              <li>
                <ng-container
                  *ngTemplateOutlet="
                    karte;
                    context: { $implicit: kachel, erster: $first, letzter: $last }
                  "
                />
              </li>
            }
          </ul>
        </section>
      } @else {
        <section class="abschnitt" aria-labelledby="startseite-favoriten">
          <h3 class="gruppe" id="startseite-favoriten">{{ texte.favoriten }}</h3>
          <p class="leer">{{ texte.leerFavoriten }}</p>
        </section>
      }
      @for (abschnitt of layout().gruppen; track abschnitt.gruppe) {
        <section class="abschnitt" [attr.aria-labelledby]="'bearbeiten-' + abschnitt.gruppe">
          <h3 class="gruppe" [id]="'bearbeiten-' + abschnitt.gruppe">{{ abschnitt.titel }}</h3>
          <ul class="kacheln">
            @for (kachel of abschnitt.punkte; track kachel.punkt.element) {
              <li>
                <ng-container
                  *ngTemplateOutlet="
                    karte;
                    context: { $implicit: kachel, index: -1, favoritenAnzahl: 0 }
                  "
                />
              </li>
            }
          </ul>
        </section>
      }
      @if (layout().ausgeblendet.length > 0) {
        <section class="abschnitt" aria-labelledby="startseite-ausgeblendet">
          <h3 class="gruppe" id="startseite-ausgeblendet">{{ texte.ausgeblendet }}</h3>
          <ul class="kacheln">
            @for (kachel of layout().ausgeblendet; track kachel.punkt.element) {
              <li>
                <ng-container
                  *ngTemplateOutlet="
                    karte;
                    context: { $implicit: kachel, index: -1, favoritenAnzahl: 0 }
                  "
                />
              </li>
            }
          </ul>
        </section>
      }
      <ng-template #karte let-kachel let-erster="erster" let-letzter="letzter">
        <article
          class="karte funktion"
          [class.hervor]="kachel.punkt.eingangskorbZaehler && (anzahl() ?? 0) > 0"
        >
          <span class="symbol"><app-symbol [name]="kachel.punkt.symbol" /></span>
          <span class="text">
            <b>{{ kachel.punkt.text }}</b>
            <small>{{ beschreibung(kachel) }}</small>
            @if (kachel.neu) {
              <span class="pille info">{{ texte.neu }}</span>
            }
          </span>
          <div class="kachel-aktionen">
            <button
              mat-button
              type="button"
              class="steuerung"
              [disabled]="speichert() || !online()"
              [attr.aria-label]="texte.favoritSetzen(kachel.punkt.text)"
              [attr.title]="texte.favoritSetzen(kachel.punkt.text)"
              [attr.aria-pressed]="kachel.zustand === 'FAVORIT'"
              [attr.data-aktion]="'favorit'"
              [attr.data-element]="kachel.punkt.element"
              (click)="favorit.emit(kachel.punkt.element)"
            >
              <app-symbol [name]="kachel.zustand === 'FAVORIT' ? 'sternGefuellt' : 'stern'" />
            </button>
            @if (kachel.zustand === 'FAVORIT') {
              <button
                type="button"
                class="steuerung sortierung"
                [disabled]="speichert() || !online()"
                [attr.aria-label]="texte.nachOben(kachel.punkt.text)"
                [attr.title]="texte.nachOben(kachel.punkt.text)"
                [attr.aria-disabled]="erster ? 'true' : null"
                [attr.data-verschieben]="kachel.punkt.element"
                data-richtung="hoch"
                (click)="verschieben.emit({ id: kachel.punkt.element, richtung: -1 })"
              >
                <app-symbol name="pfeilHoch" />
              </button>
              <button
                type="button"
                class="steuerung sortierung"
                [disabled]="speichert() || !online()"
                [attr.aria-label]="texte.nachUnten(kachel.punkt.text)"
                [attr.title]="texte.nachUnten(kachel.punkt.text)"
                [attr.aria-disabled]="letzter ? 'true' : null"
                [attr.data-verschieben]="kachel.punkt.element"
                data-richtung="runter"
                (click)="verschieben.emit({ id: kachel.punkt.element, richtung: 1 })"
              >
                <app-symbol name="pfeilRunter" />
              </button>
            }
            @if (kachel.zustand === 'AUSGEBLENDET') {
              <button
                mat-button
                type="button"
                class="steuerung"
                [disabled]="speichert() || !online()"
                [attr.aria-label]="texte.einblenden(kachel.punkt.text)"
                [attr.title]="texte.einblenden(kachel.punkt.text)"
                [attr.data-aktion]="'einblenden'"
                [attr.data-element]="kachel.punkt.element"
                (click)="einblenden.emit(kachel.punkt.element)"
              >
                <app-symbol name="auge" />
              </button>
            } @else {
              <button
                mat-button
                type="button"
                class="steuerung"
                [disabled]="speichert() || !online()"
                [attr.aria-label]="texte.ausblenden(kachel.punkt.text)"
                [attr.title]="texte.ausblenden(kachel.punkt.text)"
                [attr.data-aktion]="'ausblenden'"
                [attr.data-element]="kachel.punkt.element"
                (click)="ausblenden.emit(kachel.punkt.element)"
              >
                <app-symbol name="augeAus" />
              </button>
            }
          </div>
        </article>
      </ng-template>
      <div class="aktionen">
        <button
          mat-flat-button
          type="button"
          [disabled]="speichert() || !online()"
          (click)="speichern.emit()"
        >
          {{ texte.speichern }}
        </button>
        <button mat-button type="button" [disabled]="speichert()" (click)="abbrechen.emit()">
          {{ texte.abbrechen }}
        </button>
        <button
          mat-button
          type="button"
          class="zuruecksetzen"
          [disabled]="speichert() || !online()"
          (click)="zuruecksetzen.emit()"
        >
          {{ texte.zuruecksetzen }}
        </button>
      </div>
    </section>
  `,
  styles: `
    .bearbeiten {
      display: grid;
      gap: 1rem;
    }
    h2 {
      font-size: 15px;
      font-weight: 600;
      margin: 0;
    }
    .status {
      min-height: 1.25rem;
      margin: 0;
    }
    .abschnitt {
      margin-bottom: 0.5rem;
    }
    .gruppe {
      font-size: 11px;
      font-weight: 600;
      letter-spacing: 0.09em;
      text-transform: uppercase;
      color: var(--text-gedaempft);
      margin: 0 0 0.625rem;
    }
    .kacheln {
      list-style: none;
      margin: 0;
      padding: 0;
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(min(100%, 240px), 1fr));
      gap: 14px;
    }
    .funktion {
      display: flex;
      flex-wrap: wrap;
      align-items: flex-start;
      gap: 12px;
      height: 100%;
      box-sizing: border-box;
    }
    .funktion.hervor {
      background: var(--text);
      color: var(--flaeche);
      border-color: var(--text);
      .text small {
        color: inherit;
        opacity: 0.75;
      }
      .symbol {
        background: var(--urinet-gelb);
        border-color: var(--urinet-gelb);
        color: var(--urinet-schwarz);
      }
    }
    .symbol {
      width: 34px;
      height: 34px;
      flex: none;
      display: grid;
      place-items: center;
      border-radius: 9px;
      border: 1px solid var(--linie);
      background: var(--karte-2);
    }
    .text {
      display: grid;
      grid-template-columns: minmax(0, 1fr);
      gap: 2px;
      min-width: 0;
      flex: 1;
      overflow-wrap: anywhere;
    }
    .text > * {
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .text b {
      font-weight: 600;
    }
    .text small {
      color: var(--text-gedaempft);
      font-size: 12.5px;
    }
    .kachel-aktionen {
      display: flex;
      flex-wrap: nowrap;
      gap: 0;
      flex-basis: 100%;
      margin-inline-start: -11px;
    }
    /* Bedienfläche bleibt 44 × 44 px (Spec 12), sichtbar ist nur das halb so grosse Feld. */
    .steuerung {
      box-sizing: border-box;
      display: grid;
      place-items: center;
      position: relative;
      isolation: isolate;
      flex: none;
      width: 44px;
      min-width: 44px;
      height: 44px;
      min-height: 44px;
      padding: 0;
      border: 0;
      background: transparent;
      color: var(--text);
      --symbol-groesse: 12px;
      --feld-rand: var(--linie);
      --feld-grund: var(--karte-2);
    }
    .steuerung::before {
      content: '';
      box-sizing: border-box;
      position: absolute;
      inset: 11px;
      z-index: -1;
      border: 1px solid var(--feld-rand);
      border-radius: var(--radius-klein);
      background: var(--feld-grund);
    }
    .steuerung[aria-disabled='true'] {
      color: var(--text-gedaempft);
    }
    .steuerung[aria-pressed='true'] {
      color: var(--akzent-text);
      --feld-rand: var(--akzent-text);
      --feld-grund: var(--akzent-weich);
    }
    .steuerung:hover:not(:disabled):not([aria-disabled='true']) {
      --feld-rand: var(--linie-stark);
      --feld-grund: var(--akzent-weich);
    }
    .steuerung:focus-visible {
      outline: 3px solid var(--urinet-gelb);
      outline-offset: 2px;
    }
    .aktionen {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      margin-block: 0.5rem 1rem;
    }
    .aktionen button {
      min-width: 44px;
      min-height: 44px;
    }
    .zuruecksetzen {
      color: var(--gefahr);
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StartseiteBearbeiten {
  readonly layout = input.required<StartseiteLayout>();
  readonly anzahl = input<number | null>(null);
  readonly online = input(true);
  readonly speichert = input(false);
  readonly meldung = input('');
  readonly fehler = input<string | null>(null);
  readonly favorit = output<StartseitenElementId>();
  readonly ausblenden = output<StartseitenElementId>();
  readonly einblenden = output<StartseitenElementId>();
  readonly verschieben = output<{ id: StartseitenElementId; richtung: -1 | 1 }>();
  readonly speichern = output<void>();
  readonly abbrechen = output<void>();
  readonly zuruecksetzen = output<void>();
  protected readonly texte = TEXTE.start.anpassen;

  protected beschreibung(kachel: StartseitenKachel): string {
    return kachel.punkt.eingangskorbZaehler && this.anzahl() !== null
      ? TEXTE.start.imEingangskorb(this.anzahl()!)
      : (TEXTE.start.beschreibung[kachel.punkt.pfad] ?? '');
  }
}
