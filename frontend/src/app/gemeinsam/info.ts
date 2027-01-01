import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { Symbol } from './symbol';
import { TEXTE } from './texte.de-CH';

let naechsteNummer = 0;
/** Es ist höchstens ein Tooltip offen: Der nächste schliesst den vorherigen. */
let offenes: Info | null = null;

/** Abstand der Blase zum Knopf und zum Fensterrand (px). */
const ABSTAND = 6;
const RAND = 8;
/** Frist, in der der Mauszeiger vom Knopf auf die Blase wechseln kann (WCAG 1.4.13, «hoverable»). */
const SCHLIESSEN_NACH_MS = 200;

/**
 * Info-Symbol mit Tooltip (docs/oberflaeche/README.md, Baustein «Info»): versteckt einen Hilfetext, der zum Bedienen
 * nicht nötig ist. Öffnet bei Fokus, beim Überfahren mit der Maus und beim Tippen oder Klicken. Fokus, Mauszeiger und
 * Anheften (Tippen) werden getrennt verfolgt: Der Tooltip bleibt offen, solange einer davon besteht, und schliesst erst,
 * wenn alle weg sind. Escape, ein Klick auf das offene Symbol und ein Tippen daneben schliessen ihn immer (WCAG 1.4.13). Der Text steht immer im DOM (`role="tooltip"`), der Knopf
 * verweist mit `aria-describedby` darauf; ein Eingabefeld kann über `kennung` auf denselben Text verweisen.
 * Der Name des Knopfs («Hinweis zu …») steht als Text im Knopf, nicht in `aria-label`: So bleibt das Feld daneben das
 * einzige Element, das seine Beschriftung als Label trägt.
 * Die Blase liegt als Popover in der obersten Ebene des Browsers, damit kein Rahmen mit `overflow` sie abschneidet.
 * Pflichthinweise, Fehlermeldungen, Rückfragen und Hinweise zum Rechtsstatus gehören NICHT hinein, sie bleiben sichtbar.
 */
@Component({
  selector: 'app-info',
  imports: [Symbol],
  template: `<button
      #knopf
      type="button"
      class="knopf"
      [attr.aria-describedby]="id()"
      (click)="klick($event)"
      (keydown.escape)="escape($event)"
    >
      <app-symbol name="info" /><span class="nur-screenreader">{{ name() }}</span></button
    ><span
      #blase
      class="blase"
      role="tooltip"
      popover="manual"
      [id]="id()"
      [class.offen]="offen()"
      >{{ text() }}</span
    >`,
  styles: `
    :host {
      display: inline-flex;
      vertical-align: middle;
    }
    .knopf {
      position: relative;
      display: inline-grid;
      place-items: center;
      width: 1.75rem;
      height: 1.75rem;
      padding: 0;
      border: 0;
      border-radius: 99px;
      background: transparent;
      color: var(--text-gedaempft);
      cursor: pointer;
      --symbol-groesse: 17px;
    }
    .knopf:hover,
    .knopf:focus-visible,
    :host(.offen) .knopf {
      background-color: var(--karte-2);
      color: var(--akzent-text);
    }
    /* Handy und Tablet: 44 px Bedienfläche, der sichtbare Kreis und der Platz in der Zeile bleiben gleich */
    @media (max-width: 959.98px) {
      .knopf {
        width: 2.75rem;
        height: 2.75rem;
        margin: -0.5rem;
        padding: 0.5rem;
        background-clip: content-box;
      }
    }
    .blase {
      position: fixed;
      inset: auto;
      z-index: 1100;
      width: max-content;
      box-sizing: border-box;
      margin: 0;
      overflow: visible;
      max-width: min(20rem, calc(100vw - 1rem));
      padding: 0.5rem 0.625rem;
      border: 1px solid var(--linie-stark);
      border-radius: var(--radius-klein);
      background: var(--karte);
      box-shadow: var(--schatten);
      color: var(--text-2);
      font-size: 13px;
      font-weight: 400;
      line-height: 1.4;
      letter-spacing: normal;
      text-align: left;
      text-transform: none;
      white-space: normal;
    }
    /* Ohne Popover-Unterstützung des Browsers bleibt die Blase an Ort und ist nur unsichtbar */
    .blase:not(.offen) {
      visibility: hidden;
    }
  `,
  host: {
    '[class.offen]': 'offen()',
    '(pointerenter)': 'zeiger($event, true)',
    '(pointerleave)': 'zeiger($event, false)',
    '(focusin)': 'fokusRein()',
    '(focusout)': 'fokusRaus($event)',
  },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Info {
  /** Der Hilfetext. */
  readonly text = input.required<string>();
  /** Wozu der Hinweis gehört (Beschriftung des Felds oder Abschnitts); ergibt den Namen «Hinweis zu …». */
  readonly zu = input<string>();
  /** Feste ID der Blase, damit ein Eingabefeld mit `aria-describedby` darauf verweisen kann. */
  readonly kennung = input<string>();

  private readonly nummer = ++naechsteNummer;
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly knopf = viewChild.required<ElementRef<HTMLElement>>('knopf');
  private readonly blase = viewChild.required<ElementRef<HTMLElement>>('blase');
  private abhoeren: (() => void) | null = null;
  private frist: ReturnType<typeof setTimeout> | null = null;
  /** Durch Klick oder Tippen geöffnet: bleibt offen, auch wenn der Mauszeiger weggeht. */
  private angeheftet = false;
  /** Mauszeiger über Symbol oder Blase. */
  private hover = false;
  /** Fokus im Symbol. */
  private fokus = false;

  protected readonly offen = signal(false);
  protected readonly id = computed(() => this.kennung() || `info-${this.nummer}`);
  protected readonly name = computed(() => {
    const zu = this.zu();
    return zu ? TEXTE.info.zu(zu) : TEXTE.info.name;
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.schliessen());
  }

  protected klick(ereignis: Event): void {
    // In einem Formular oder einer anklickbaren Zeile löst das Info-Symbol nichts anderes aus
    ereignis.preventDefault();
    ereignis.stopPropagation();
    // Ein offener Tooltip schliesst beim Klick ausdrücklich, auch wenn Fokus oder Mauszeiger noch da sind
    if (this.offen()) {
      this.schliessen();
    } else {
      this.angeheftet = true;
      this.oeffnen();
    }
  }

  protected fokusRein(): void {
    this.fokus = true;
    this.oeffnen();
  }

  protected fokusRaus(ereignis: FocusEvent): void {
    if (this.host.nativeElement.contains(ereignis.relatedTarget as Node | null)) {
      return;
    }
    this.fokus = false;
    // Wer mit der Tastatur weitergeht, hat einen angehefteten Tooltip hinter sich gelassen
    this.angeheftet = false;
    this.schliessenWennFrei();
  }

  /** Schliesst nur, wenn weder Mauszeiger noch Fokus noch Anheften den Tooltip halten. */
  private schliessenWennFrei(): void {
    if (!this.hover && !this.fokus && !this.angeheftet) {
      this.schliessen();
    }
  }

  protected escape(ereignis: Event): void {
    if (this.offen()) {
      // Escape schliesst nur den Tooltip, nicht auch einen Dialog darum herum
      ereignis.stopPropagation();
      this.schliessen();
    }
  }

  protected zeiger(ereignis: PointerEvent, drin: boolean): void {
    // Nur die Maus «überfährt»; Finger und Stift öffnen mit dem Tippen (click)
    if (ereignis.pointerType !== 'mouse') {
      return;
    }
    this.fristLoeschen();
    this.hover = drin;
    if (drin) {
      this.oeffnen();
    } else {
      this.frist = setTimeout(() => this.schliessenWennFrei(), SCHLIESSEN_NACH_MS);
    }
  }

  protected oeffnen(): void {
    this.fristLoeschen();
    if (this.offen()) {
      this.platzieren();
      return;
    }
    if (offenes !== this) {
      offenes?.schliessen();
      offenes = this;
    }
    this.offen.set(true);
    this.popover(true);
    this.platzieren();
    const ausserhalb = (ereignis: Event) => {
      if (!this.host.nativeElement.contains(ereignis.target as Node)) {
        this.schliessen();
      }
    };
    const taste = (ereignis: KeyboardEvent) => {
      if (ereignis.key === 'Escape') {
        this.schliessen();
      }
    };
    const neuPlatzieren = () => this.platzieren();
    document.addEventListener('pointerdown', ausserhalb, true);
    document.addEventListener('keydown', taste);
    window.addEventListener('scroll', neuPlatzieren, { capture: true, passive: true });
    window.addEventListener('resize', neuPlatzieren, { passive: true });
    this.abhoeren = () => {
      document.removeEventListener('pointerdown', ausserhalb, true);
      document.removeEventListener('keydown', taste);
      window.removeEventListener('scroll', neuPlatzieren, { capture: true });
      window.removeEventListener('resize', neuPlatzieren);
    };
  }

  /** Schliesst ausdrücklich (Escape, Klick, Tippen daneben, ein anderer Tooltip): setzt alle Gründe zurück. */
  protected schliessen(): void {
    this.fristLoeschen();
    this.angeheftet = false;
    this.hover = false;
    this.fokus = false;
    this.abhoeren?.();
    this.abhoeren = null;
    if (offenes === this) {
      offenes = null;
    }
    if (this.offen()) {
      this.offen.set(false);
      this.popover(false);
    }
  }

  /** Oberste Ebene des Browsers (Popover-API); fehlt sie (ältere Browser, Tests), genügt die Klasse `offen`. */
  private popover(zeigen: boolean): void {
    const blase = this.blase().nativeElement;
    try {
      if (zeigen) {
        blase.showPopover?.();
      } else {
        blase.hidePopover?.();
      }
    } catch {
      // schon im gewünschten Zustand oder nicht mehr im Dokument
    }
  }

  private fristLoeschen(): void {
    if (this.frist !== null) {
      clearTimeout(this.frist);
      this.frist = null;
    }
  }

  /** Blase unter den Knopf (oder darüber, wenn unten der Platz fehlt), waagrecht im Fenster gehalten. */
  private platzieren(): void {
    const knopf = this.knopf().nativeElement.getBoundingClientRect();
    const blase = this.blase().nativeElement;
    // Wo landet «fixed 0/0»? Ohne Popover-API und mit einem Vorfahren mit transform ist es nicht die Fensterecke.
    blase.style.left = '0px';
    blase.style.top = '0px';
    const ursprung = blase.getBoundingClientRect();
    const breite = ursprung.width;
    const hoehe = ursprung.height;
    const fensterBreite = document.documentElement.clientWidth;
    const fensterHoehe = document.documentElement.clientHeight;
    const mitte = knopf.left + knopf.width / 2 - breite / 2;
    const links = Math.max(RAND, Math.min(mitte, fensterBreite - breite - RAND));
    const unten = knopf.bottom + ABSTAND;
    const wunsch =
      unten + hoehe > fensterHoehe - RAND && knopf.top - ABSTAND - hoehe >= RAND
        ? knopf.top - ABSTAND - hoehe
        : unten;
    // auch senkrecht im Fenster, wenn der Knopf am Rand oder halb ausserhalb liegt
    const oben = Math.max(RAND, Math.min(wunsch, fensterHoehe - hoehe - RAND));
    blase.style.left = `${links - ursprung.left}px`;
    blase.style.top = `${oben - ursprung.top}px`;
  }
}
