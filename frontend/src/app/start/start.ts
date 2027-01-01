import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterRenderEffect,
  computed,
  effect,
  inject,
  input,
  signal,
  untracked,
} from '@angular/core';
import { DOCUMENT, NgTemplateOutlet } from '@angular/common';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { BrandingService } from '../gemeinsam/branding.service';
import { EingangskorbZaehler } from '../gemeinsam/eingangskorb-zaehler';
import { MENUE, StartseitenElementId } from '../gemeinsam/navigation';
import { SteuerFunktion } from '../steuer/steuer-funktion';
import { Symbol } from '../gemeinsam/symbol';
import { ONLINE } from '../gemeinsam/online';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { einfuehrungSchritte } from '../hilfe/einfuehrung-schritte';
import { EinfuehrungVermerk } from '../hilfe/einfuehrung-vermerk';
import { HilfeLeiste } from '../hilfe/hilfe-leiste.service';
import { VermerkArt } from '../hilfe/einfuehrung-vermerk-speicher';
import {
  StartseiteAnpassungService,
  StartseiteElement,
  StartseitenZustand,
} from '../startseite/startseite-anpassung.service';
import { startseiteLayout } from '../startseite/startseite-layout';
import { StartseiteBearbeiten } from '../startseite/startseite-bearbeiten';
import { StartseiteZuruecksetzenDialog } from '../startseite/startseite-zuruecksetzen-dialog';

@Component({
  selector: 'app-start',
  imports: [MatButtonModule, NgTemplateOutlet, RouterLink, StartseiteBearbeiten, Symbol],
  template: `
    @if (anmeldung.angemeldet()) {
      <div class="seitenkopf">
        <p class="vorzeile">{{ branding.branding().name }}</p>
        <h1 tabindex="-1">{{ texte.start.gruss(vorname()) }}</h1>
        @if (sichtbareMenuepunkte().length > 0) {
          <p>{{ texte.start.untertitel }}</p>
        }
        @if (!bearbeitungsmodus() && layout().sichtbar.length > 0) {
          <button
            mat-stroked-button
            type="button"
            [disabled]="!online() || (!startseite.bereit() && !startseite.zeitueberschritten())"
            [attr.aria-describedby]="
              !online()
                ? 'startseite-offline'
                : startseite.zeitueberschritten()
                  ? 'startseite-zeitueberschritten'
                  : null
            "
            (click)="bearbeiten()"
          >
            {{ texte.start.anpassen.knopf }}
          </button>
          @if (!online()) {
            <p id="startseite-offline">{{ texte.start.anpassen.offline }}</p>
          }
          @if (startseite.zeitueberschritten()) {
            <p id="startseite-zeitueberschritten">
              {{ texte.start.anpassen.zeitueberschritten }}
            </p>
          }
        }
      </div>
      <div role="status">
        @if (meldung()) {
          <div class="hinweis ok">
            <p>{{ meldung() }}</p>
          </div>
        }
      </div>
      @if (startseite.geladen() && startseite.ladefehler()) {
        <div class="hinweis gefahr" role="alert">
          <app-symbol name="warnung" />
          <p>
            {{ texte.start.anpassen.ladeFehler }}
            <button mat-button type="button" (click)="startseite.erneutLaden()">
              {{ texte.start.anpassen.erneutLaden }}
            </button>
          </p>
        </div>
      }
      @if (!startseite.geladen() && !bearbeitungsmodus()) {
        <p role="status" aria-live="polite">{{ texte.start.anpassen.laden }}</p>
      }
      @if (
        !bearbeitungsmodus() &&
          (vermerk.bekannt() === false || vermerk.erneut()) &&
          schritte()[vermerk.schritt()];
        as schritt
      ) {
        <section class="karte einfuehrung" aria-labelledby="einfuehrung-titel">
          @if (branding.branding().logoUrl; as logoUrl) {
            <img class="einfuehrung-logo" [src]="logoUrl" alt="" />
          }
          <p>{{ texte.einfuehrung.fortschritt(vermerk.schritt() + 1, schritte().length) }}</p>
          <h2 id="einfuehrung-titel" tabindex="-1">{{ schritt.titel }}</h2>
          <p>{{ schritt.text }}</p>
          @if (schritt.bereiche; as bereiche) {
            <ul>
              @for (bereich of bereiche; track bereich.text) {
                <li>
                  <b>{{ bereich.text }}</b>: {{ bereich.beschreibung }}
                </li>
              }
            </ul>
          }
          <button mat-button type="button" (click)="anleitungOeffnen(schritt.anker, $event)">
            {{ texte.einfuehrung.anleitung }}
          </button>
          <div class="einfuehrung-aktionen">
            <button mat-button type="button" (click)="beenden('UEBERSPRUNGEN')">
              {{ texte.einfuehrung.ueberspringen }}
            </button>
            @if (vermerk.schritt() > 0) {
              <button mat-button type="button" (click)="wechseln(-1)">
                {{ texte.einfuehrung.zurueck }}
              </button>
            }
            @if (vermerk.schritt() + 1 < schritte().length) {
              <button mat-flat-button type="button" (click)="wechseln(1)">
                {{ texte.einfuehrung.weiter }}
              </button>
            } @else {
              <button mat-flat-button type="button" (click)="beenden('ABGESCHLOSSEN')">
                {{ texte.einfuehrung.fertig }}
              </button>
            }
          </div>
        </section>
      }
      @if (bearbeitungsmodus()) {
        <app-startseite-bearbeiten
          [layout]="bearbeitenLayout()"
          [anzahl]="anzahl()"
          [online]="online()"
          [speichert]="startseite.speichert()"
          [meldung]="bearbeitungsMeldung()"
          [fehler]="bearbeitungsFehler()"
          (favorit)="favoritUmschalten($event)"
          (ausblenden)="ausblenden($event)"
          (einblenden)="einblenden($event)"
          (verschieben)="favoritVerschieben($event.id, $event.richtung)"
          (speichern)="speichern()"
          (abbrechen)="abbrechen()"
          (zuruecksetzen)="zuruecksetzen()"
        />
      } @else if (startseite.geladen() && startseite.bereit() && layout().leer) {
        <section class="leer">
          <app-symbol name="archiv" />
          <p>{{ texte.start.anpassen.leerStartseite }}</p>
          <button mat-stroked-button type="button" (click)="bearbeiten()">
            {{ texte.start.anpassen.knopf }}
          </button>
        </section>
      } @else if (startseite.geladen() && layout().sichtbar.length > 0) {
        <h2 class="nur-screenreader">{{ texte.anmeldung.funktionen }}</h2>
        @if (layout().favoriten.length > 0) {
          <section class="abschnitt" aria-labelledby="startseite-favoriten">
            <h3 class="gruppe" id="startseite-favoriten">{{ texte.start.anpassen.favoriten }}</h3>
            <ul class="kacheln">
              @for (kachel of layout().favoriten; track kachel.punkt.element) {
                <li>
                  <ng-container
                    *ngTemplateOutlet="startseitenKachel; context: { $implicit: kachel }"
                  />
                </li>
              }
            </ul>
          </section>
        }
        @for (abschnitt of layout().gruppen; track abschnitt.gruppe) {
          <section class="abschnitt" [attr.aria-labelledby]="'abschnitt-' + abschnitt.gruppe">
            <h3 class="gruppe" [id]="'abschnitt-' + abschnitt.gruppe">{{ abschnitt.titel }}</h3>
            <ul class="kacheln">
              @for (kachel of abschnitt.punkte; track kachel.punkt.element) {
                <li>
                  <ng-container
                    *ngTemplateOutlet="startseitenKachel; context: { $implicit: kachel }"
                  />
                </li>
              }
            </ul>
          </section>
        }
      } @else if (startseite.geladen() && layout().sichtbar.length === 0) {
        <p role="alert">{{ texte.anmeldung.ohneZugang }}</p>
        <a
          #zugangHilfe
          href="/hilfe#probleme"
          (click)="$event.preventDefault(); hilfe.oeffnen('probleme', zugangHilfe)"
        >
          {{ texte.hilfe.soFunktioniertEs }}
        </a>
      }
      <ng-template #startseitenKachel let-kachel>
        <a
          class="karte funktion"
          [class.hervor]="kachel.punkt.eingangskorbZaehler && (anzahl() ?? 0) > 0"
          [routerLink]="kachel.punkt.pfad"
        >
          <span class="symbol"><app-symbol [name]="kachel.punkt.symbol" /></span>
          <span class="text">
            <b>{{ kachel.punkt.text }}</b>
            <small>
              @if (kachel.punkt.eingangskorbZaehler && anzahl() !== null) {
                {{ texte.start.imEingangskorb(anzahl()!) }}
              } @else {
                {{ texte.start.beschreibung[kachel.punkt.pfad] }}
              }
            </small>
            @if (kachel.zustand === 'FAVORIT') {
              <span class="favorit"
                ><app-symbol name="stern" />{{ texte.start.anpassen.favorit }}</span
              >
            }
            @if (kachel.neu) {
              <span class="pille info">{{ texte.start.anpassen.neu }}</span>
            }
          </span>
        </a>
      </ng-template>
    } @else {
      <div class="karte willkommen">
        <span class="zeichen"><app-symbol name="archiv" /></span>
        <h1>{{ branding.branding().name }}</h1>
        @switch (anmeldung.zustand()) {
          @case ('abgelaufen') {
            <p role="alert">{{ texte.anmeldung.abgelaufen }}</p>
          }
          @default {
            <p>{{ texte.anmeldung.hinweis }}</p>
          }
        }
        <button mat-flat-button type="button" (click)="anmelden()">
          {{ texte.anmeldung.anmelden }}
        </button>
        @if (!online()) {
          <p>
            <a routerLink="/erfassen">{{ texte.handy.offlineErfassen }}</a>
          </p>
          <a
            #offlineHilfe
            href="/hilfe#erfassen-offline"
            (click)="$event.preventDefault(); hilfe.oeffnen('erfassen-offline', offlineHilfe)"
          >
            {{ texte.hilfe.soFunktioniertEs }}
          </a>
        }
      </div>
    }
  `,
  styles: `
    .einfuehrung {
      margin-bottom: 1.5rem;
    }
    .einfuehrung-logo {
      max-width: 120px;
      max-height: 60px;
      object-fit: contain;
    }
    .einfuehrung-aktionen {
      display: flex;
      flex-wrap: wrap;
      gap: 0.5rem;
      margin-top: 1rem;
    }
    .abschnitt {
      margin-bottom: 1.5rem;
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
      align-items: flex-start;
      gap: 12px;
      height: 100%;
      box-sizing: border-box;
      color: var(--text);
      text-decoration: none;
      transition: border-color 0.15s;
      &:hover {
        border-color: var(--linie-stark);
      }
    }
    .funktion.hervor {
      background: var(--text);
      color: var(--flaeche);
      border-color: var(--text);
      small {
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
      > * {
        min-width: 0;
        overflow-wrap: anywhere;
      }
      b {
        font-weight: 600;
      }
      small {
        color: var(--text-gedaempft);
        font-size: 12.5px;
      }
    }
    .favorit {
      display: inline-flex;
      align-items: center;
      gap: 0.3rem;
      color: var(--akzent-text);
      font-size: 0.75rem;
      font-weight: 600;
      --symbol-groesse: 13px;
    }
    .willkommen {
      max-width: 420px;
      margin: 8vh auto 0;
      padding: 2rem 1.5rem;
      display: grid;
      justify-items: center;
      gap: 0.75rem;
      text-align: center;
      h1 {
        margin: 0;
        font-size: 24px;
      }
      p {
        margin: 0;
        color: var(--text-2);
      }
    }
    .zeichen {
      width: 52px;
      height: 52px;
      border-radius: 14px;
      display: grid;
      place-items: center;
      background: var(--brand-primary);
      color: var(--brand-text);
      --symbol-groesse: 28px;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Start {
  private readonly steuer = inject(SteuerFunktion);
  protected readonly anmeldung = inject(AnmeldungService);
  protected readonly startseite = inject(StartseiteAnpassungService);
  protected readonly texte = TEXTE;
  protected readonly branding = inject(BrandingService);
  protected readonly vermerk = inject(EinfuehrungVermerk);
  protected readonly hilfe = inject(HilfeLeiste);
  protected readonly meldung = signal('');
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly fokus = signal<{ ziel: string } | null>(null);
  private readonly wiederaufruf = signal(false);
  private readonly anpassenGefordert = signal(false);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);
  private readonly destroyRef = inject(DestroyRef);
  private readonly dokument = inject(DOCUMENT);
  private readonly entwurf = signal<StartseiteElement[] | null>(null);
  private readonly originalEntwurf = signal<StartseiteElement[] | null>(null);
  protected readonly bearbeitungsmodus = signal(false);
  protected readonly bearbeitungsMeldung = signal('');
  protected readonly bearbeitungsFehler = signal<string | null>(null);
  private readonly fokusNachAktion = signal<
    | { id: StartseitenElementId; aktion: 'verschieben'; richtung: 'hoch' | 'runter' }
    | { id: StartseitenElementId; aktion: 'favorit' | 'ausblenden' | 'einblenden' }
    | null
  >(null);
  private readonly vorUnload = (ereignis: BeforeUnloadEvent): void => {
    if (!this.ungespeichert()) return;
    ereignis.preventDefault();
    ereignis.returnValue = '';
  };
  /** Ohne Verbindung ist keine Anmeldung möglich; «Erfassen» nimmt dann Aufnahmen in die Warteschlange (Req 4.4). */
  protected readonly online = inject(ONLINE);
  /** Ziel nach der Anmeldung (vom Guard gesetzt). */
  readonly ziel = input<string>();

  protected readonly sichtbareMenuepunkte = computed(() =>
    MENUE.filter(
      (punkt) =>
        this.anmeldung.darf(punkt.aktion) && (punkt.pfad !== '/steuer' || this.steuer.verfuegbar()),
    ),
  );
  protected readonly layout = computed(() =>
    startseiteLayout(
      this.sichtbareMenuepunkte(),
      this.startseite.stand(),
      this.anmeldung.benutzer()?.rolle ?? null,
    ),
  );
  protected readonly bearbeitenLayout = computed(() => {
    const stand = this.startseite.stand();
    const entwurf = this.entwurf();
    const angepasst =
      entwurf === null || stand === null ? stand : { ...stand, angepasst: true, elemente: entwurf };
    return startseiteLayout(
      this.sichtbareMenuepunkte(),
      angepasst,
      this.anmeldung.benutzer()?.rolle ?? null,
    );
  });
  protected readonly ungespeichert = computed(() => {
    const entwurf = this.entwurf();
    return entwurf !== null && JSON.stringify(entwurf) !== JSON.stringify(this.originalEntwurf());
  });
  /** Anzahl im Eingangskorb, wo vorhanden (Req 8.6); fehlt sie, zeigt die Kachel ihre Beschreibung. */
  protected readonly anzahl = computed(() => this.zaehler?.anzahl() ?? null);
  protected readonly vorname = computed(
    () => this.anmeldung.benutzer()?.name.trim().split(/\s+/)[0] ?? '',
  );
  protected readonly schritte = computed(() => {
    const rolle = this.anmeldung.benutzer()?.rolle;
    return rolle
      ? einfuehrungSchritte(
          (aktion) => this.anmeldung.darf(aktion),
          this.branding.branding().name,
          this.texte.kopf.rollen[rolle],
          this.steuer.verfuegbar(),
          this.anmeldung.darf('A34'),
        )
      : [];
  });
  private readonly zaehler = inject(EingangskorbZaehler, { optional: true });

  constructor() {
    this.startseite.oeffnen();
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe((parameter) => {
      this.wiederaufruf.set(parameter.has('einfuehrung'));
      if (this.anpassenGefordert() && !parameter.has('anpassen') && this.bearbeitungsmodus()) {
        this.modusSchliessen();
      }
      this.anpassenGefordert.set(parameter.has('anpassen'));
    });
    let vorherigerBenutzer: string | null | undefined;
    effect(() => {
      const benutzer = this.anmeldung.benutzer();
      const schluessel =
        this.anmeldung.angemeldet() && benutzer?.mandant && benutzer.id
          ? `${benutzer.mandant}|${benutzer.id}`
          : null;
      if (vorherigerBenutzer !== undefined && vorherigerBenutzer !== schluessel) {
        untracked(() => {
          this.entwurf.set(null);
          this.originalEntwurf.set(null);
          this.bearbeitungsmodus.set(false);
          this.bearbeitungsMeldung.set('');
          this.bearbeitungsFehler.set(null);
        });
      }
      vorherigerBenutzer = schluessel;
    });
    effect(() => {
      if (
        this.anpassenGefordert() &&
        this.online() &&
        this.startseite.bereit() &&
        this.layout().sichtbar.length > 0 &&
        !this.bearbeitungsmodus()
      ) {
        untracked(() => this.modusStarten(false));
      }
    });
    effect(() => {
      const benutzer = this.anmeldung.benutzer();
      if (
        this.wiederaufruf() &&
        this.anmeldung.angemeldet() &&
        benutzer?.id &&
        benutzer.mandant &&
        benutzer.rolle
      ) {
        untracked(() => this.vermerk.wiederaufrufAuswerten());
        this.wiederaufruf.set(false);
      }
    });
    afterRenderEffect(() => {
      const fokus = this.fokus();
      if (fokus) {
        untracked(() => {
          this.host.nativeElement.querySelector<HTMLElement>(fokus.ziel)?.focus();
          this.fokus.set(null);
        });
      }
    });
    afterRenderEffect(() => {
      const fokus = this.fokusNachAktion();
      if (fokus) {
        untracked(() => {
          const selector =
            fokus.aktion === 'verschieben'
              ? `[data-verschieben="${fokus.id}"][data-richtung="${fokus.richtung}"]`
              : `[data-aktion="${fokus.aktion}"][data-element="${fokus.id}"]`;
          this.host.nativeElement.querySelector<HTMLElement>(selector)?.focus();
          this.fokusNachAktion.set(null);
        });
      }
    });
    const fenster = this.dokument.defaultView;
    fenster?.addEventListener('beforeunload', this.vorUnload);
    this.destroyRef.onDestroy(() => fenster?.removeEventListener('beforeunload', this.vorUnload));
  }

  protected bearbeiten(): void {
    if (!this.startseite.bereit() && this.startseite.zeitueberschritten()) {
      this.startseite.oeffnen();
      return;
    }
    this.modusStarten(true);
  }

  private modusStarten(urlAendern: boolean): void {
    const zustaende = this.layout()
      .sichtbar.filter((kachel) => kachel.zustand !== 'SICHTBAR')
      .map((kachel) => ({
        id: kachel.punkt.element,
        zustand: kachel.zustand as StartseitenZustand,
        position: kachel.position,
      }));
    this.entwurf.set(zustaende);
    this.originalEntwurf.set(zustaende.map((element) => ({ ...element })));
    this.bearbeitungsmodus.set(true);
    this.bearbeitungsMeldung.set('');
    this.bearbeitungsFehler.set(null);
    this.fokus.set({ ziel: '#startseite-bearbeiten-titel' });
    if (urlAendern) {
      void this.router.navigate([], {
        relativeTo: this.route,
        queryParams: { anpassen: '' },
        queryParamsHandling: 'merge',
      });
    }
  }

  protected favoritUmschalten(id: StartseitenElementId): void {
    const entwurf = this.entwurf() ?? [];
    const bestehend = entwurf.find((element) => element.id === id);
    const favoriten = entwurf
      .filter((element) => element.zustand === 'FAVORIT')
      .sort(
        (a, b) => (a.position ?? Number.MAX_SAFE_INTEGER) - (b.position ?? Number.MAX_SAFE_INTEGER),
      );
    let aktualisiert: StartseiteElement[];
    if (bestehend?.zustand === 'FAVORIT') {
      aktualisiert = entwurf.filter((element) => element.id !== id);
      this.bearbeitungsMeldung.set(this.texte.start.anpassen.favoritEntfernen(this.textZu(id)));
      this.fokusNachAktion.set({ id, aktion: 'favorit' });
    } else {
      aktualisiert = entwurf.filter((element) => element.id !== id);
      aktualisiert.push({ id, zustand: 'FAVORIT', position: favoriten.length + 1 });
      this.bearbeitungsMeldung.set(
        this.texte.start.anpassen.statusFavorit(
          this.textZu(id),
          favoriten.length + 1,
          favoriten.length + 1,
        ),
      );
      this.fokusNachAktion.set({ id, aktion: 'verschieben', richtung: 'hoch' });
    }
    this.entwurf.set(normalisierePositionen(aktualisiert));
    this.bearbeitungsFehler.set(null);
  }

  protected ausblenden(id: StartseitenElementId): void {
    this.entwurf.set(
      normalisierePositionen([
        ...(this.entwurf() ?? []).filter((element) => element.id !== id),
        { id, zustand: 'AUSGEBLENDET', position: null },
      ]),
    );
    this.bearbeitungsMeldung.set(this.texte.start.anpassen.statusAusgeblendet(this.textZu(id)));
    this.fokusNachAktion.set({ id, aktion: 'einblenden' });
  }

  protected einblenden(id: StartseitenElementId): void {
    this.entwurf.set(
      normalisierePositionen((this.entwurf() ?? []).filter((element) => element.id !== id)),
    );
    this.bearbeitungsMeldung.set(this.texte.start.anpassen.statusEingeblendet(this.textZu(id)));
    this.fokusNachAktion.set({ id, aktion: 'ausblenden' });
  }

  protected favoritVerschieben(id: StartseitenElementId, richtung: -1 | 1): void {
    const entwurf = this.entwurf() ?? [];
    const favoriten = entwurf
      .filter((element) => element.zustand === 'FAVORIT')
      .sort(
        (a, b) => (a.position ?? Number.MAX_SAFE_INTEGER) - (b.position ?? Number.MAX_SAFE_INTEGER),
      );
    const index = favoriten.findIndex((element) => element.id === id);
    const ziel = index + richtung;
    if (index < 0) return;
    if (ziel < 0 || ziel >= favoriten.length) {
      this.bearbeitungsMeldung.set(
        this.texte.start.anpassen.statusFavorit(this.textZu(id), index + 1, favoriten.length),
      );
      return;
    }
    [favoriten[index], favoriten[ziel]] = [favoriten[ziel], favoriten[index]];
    const positions = new Map(favoriten.map((element, position) => [element.id, position + 1]));
    this.entwurf.set(
      normalisierePositionen(
        entwurf.map((element) =>
          element.zustand === 'FAVORIT'
            ? { ...element, position: positions.get(element.id)! }
            : element,
        ),
      ),
    );
    this.bearbeitungsMeldung.set(
      this.texte.start.anpassen.statusFavorit(this.textZu(id), ziel + 1, favoriten.length),
    );
    this.fokusNachAktion.set({
      id,
      aktion: 'verschieben',
      richtung: richtung < 0 ? 'hoch' : 'runter',
    });
  }

  protected async speichern(): Promise<void> {
    const erlaubteIds = new Set(this.layout().sichtbar.map((kachel) => kachel.punkt.element));
    const elemente = (this.entwurf() ?? []).filter((element) => erlaubteIds.has(element.id));
    const ergebnis = await this.startseite.speichern(normalisierePositionen(elemente));
    if (ergebnis === 'gespeichert') {
      this.entwurf.set(null);
      this.originalEntwurf.set(null);
      this.bearbeitungsmodus.set(false);
      this.meldung.set(this.texte.start.anpassen.gespeichert);
      this.fokus.set({ ziel: '.seitenkopf h1' });
      this.modusUrlEntfernen();
      return;
    }
    if (ergebnis === 'konflikt') {
      this.modusStarten(false);
    }
    this.ergebnisMelden(ergebnis);
  }

  protected abbrechen(): void {
    this.modusSchliessen();
    this.modusUrlEntfernen();
  }

  private modusSchliessen(): void {
    this.entwurf.set(null);
    this.originalEntwurf.set(null);
    this.bearbeitungsmodus.set(false);
    this.bearbeitungsMeldung.set('');
    this.bearbeitungsFehler.set(null);
    this.fokus.set({ ziel: '.seitenkopf h1' });
  }

  protected zuruecksetzen(): void {
    this.dialog
      .open(StartseiteZuruecksetzenDialog, { autoFocus: 'first-tabbable' })
      .afterClosed()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(async (bestaetigt) => {
        if (!bestaetigt) return;
        const ergebnis = await this.startseite.zuruecksetzen();
        if (ergebnis === 'gespeichert') {
          this.abbrechen();
          this.meldung.set(this.texte.start.anpassen.gespeichert);
        } else {
          if (ergebnis === 'konflikt') this.modusStarten(false);
          this.ergebnisMelden(ergebnis);
        }
      });
  }

  darfVerlassen(): boolean {
    return (
      !this.ungespeichert() ||
      (this.dokument.defaultView?.confirm(this.texte.start.anpassen.ungespeichert) ?? false)
    );
  }

  private ergebnisMelden(ergebnis: string): void {
    this.bearbeitungsMeldung.set('');
    this.bearbeitungsFehler.set(
      ergebnis === 'konflikt'
        ? this.texte.start.anpassen.konflikt
        : ergebnis === 'rechte'
          ? this.texte.start.anpassen.rechteFehler
          : this.texte.start.anpassen.speicherFehler,
    );
  }

  private modusUrlEntfernen(): void {
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { anpassen: null },
      queryParamsHandling: 'merge',
    });
  }

  private textZu(id: StartseitenElementId): string {
    return MENUE.find((punkt) => punkt.element === id)?.text ?? id;
  }

  protected wechseln(richtung: number): void {
    this.vermerk.schrittSetzen(this.vermerk.schritt() + richtung);
    this.fokus.set({ ziel: '#einfuehrung-titel' });
  }

  protected anleitungOeffnen(anker: string, ereignis: MouseEvent): void {
    if (ereignis.currentTarget instanceof HTMLElement)
      this.hilfe.oeffnen(anker, ereignis.currentTarget);
  }

  protected beenden(art: VermerkArt): void {
    void this.vermerk.ablegen(art);
    this.meldung.set(
      art === 'ABGESCHLOSSEN'
        ? this.texte.einfuehrung.abgeschlossen
        : this.texte.einfuehrung.uebersprungen,
    );
    this.fokus.set({ ziel: '.seitenkopf h1' });
  }

  protected anmelden(): void {
    const ziel = this.route.snapshot.queryParamMap.has('einfuehrung') ? '/?einfuehrung=' : '/';
    void this.anmeldung.anmelden(this.ziel() ?? ziel);
  }
}

function normalisierePositionen(elemente: StartseiteElement[]): StartseiteElement[] {
  const favoriten = elemente
    .filter((element) => element.zustand === 'FAVORIT')
    .sort(
      (a, b) => (a.position ?? Number.MAX_SAFE_INTEGER) - (b.position ?? Number.MAX_SAFE_INTEGER),
    );
  const positionen = new Map(favoriten.map((element, position) => [element.id, position + 1]));
  return elemente.map((element) =>
    element.zustand === 'FAVORIT'
      ? { ...element, position: positionen.get(element.id)! }
      : { ...element, position: null },
  );
}
