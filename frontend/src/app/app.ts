import { BreakpointObserver } from '@angular/cdk/layout';
import {
  ChangeDetectionStrategy,
  Component,
  DOCUMENT,
  Injector,
  InjectionToken,
  afterNextRender,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatSidenavModule } from '@angular/material/sidenav';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { SwUpdate } from '@angular/service-worker';
import { filter, map } from 'rxjs';
import { AnmeldungService } from './gemeinsam/anmeldung/anmeldung.service';
import { BrandingService } from './gemeinsam/branding.service';
import { EingangskorbZaehler } from './gemeinsam/eingangskorb-zaehler';
import { EingangskorbEntwurfSpeicher } from './eingangskorb/entwurf-speicher';
import { BUILD_INFO, gebautAm } from './gemeinsam/build-info';
import { FarbschemaService } from './gemeinsam/farbschema';
import { MandantFunktionen } from './gemeinsam/mandant-funktionen';
import { MENUE, abschnitte, aktiverPfad } from './gemeinsam/navigation';
import { Symbol } from './gemeinsam/symbol';
import { ONLINE } from './gemeinsam/online';
import { TEXTE } from './gemeinsam/texte.de-CH';
import { WissenEntwurfZaehler } from './wissen/wissen-entwurf-zaehler';
import { HILFE_EINTRAEGE } from './hilfe/hilfe-sichtbar';
import { HilfeLeisteAnsicht } from './hilfe/hilfe-leiste';
import { HilfeLeiste } from './hilfe/hilfe-leiste.service';
import { Abmeldung } from './konto/abmeldung';
import { hilfeKontext } from './hilfe/hilfe-kontext';
import { SteuerFunktion } from './steuer/steuer-funktion';
import {
  UploadFortschritt,
  UploadFortschrittEintrag,
  uploadInhaber,
} from './erfassen/upload-fortschritt';
import { UnzugeordnetFrage } from './erfassen/handy/unzugeordnet-frage';

export const SEITE_NEU_LADEN = new InjectionToken<() => void>('SEITE_NEU_LADEN', {
  providedIn: 'root',
  factory: () => {
    const fenster = inject(DOCUMENT).defaultView;
    return () => {
      if (!fenster) {
        throw new Error('Die Seite kann in dieser Umgebung nicht neu geladen werden.');
      }
      fenster.location.reload();
    };
  },
});

@Component({
  imports: [
    HilfeLeisteAnsicht,
    MatButtonModule,
    MatSidenavModule,
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    Symbol,
    UnzugeordnetFrage,
  ],
  selector: 'app-root',
  styleUrl: './app.scss',
  templateUrl: './app.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {
  protected readonly texte = TEXTE;
  protected readonly anmeldung = inject(AnmeldungService);
  protected readonly branding = inject(BrandingService);
  protected readonly zaehler = inject(EingangskorbZaehler);
  protected readonly wissensentwurfZaehler = inject(WissenEntwurfZaehler);
  protected readonly hilfe = inject(HilfeLeiste);
  private readonly entwurfSpeicher = inject(EingangskorbEntwurfSpeicher);
  private readonly injector = inject(Injector);
  protected readonly abmeldung = inject(Abmeldung);
  protected readonly online = inject(ONLINE);
  protected readonly updateBereit = signal(false);
  protected readonly updateFehler = signal(false);
  private readonly router = inject(Router);
  private readonly swUpdate = inject(SwUpdate);
  private readonly seiteNeuLaden = inject(SEITE_NEU_LADEN);
  private readonly hilfeKatalog = inject(HILFE_EINTRAEGE);
  private readonly funktionen = inject(MandantFunktionen);
  private readonly steuer = inject(SteuerFunktion);
  protected readonly uploadFortschritt = inject(UploadFortschritt);

  protected readonly mobil = toSignal(
    inject(BreakpointObserver)
      .observe('(max-width: 959.98px)')
      .pipe(map((zustand) => zustand.matches)),
    { initialValue: true },
  );
  protected readonly menue = computed(() =>
    MENUE.filter(
      (punkt) =>
        this.anmeldung.darf(punkt.aktion) && (punkt.pfad !== '/steuer' || this.steuer.verfuegbar()),
    ),
  );
  private readonly url = toSignal(
    this.router.events.pipe(
      filter((ereignis) => ereignis instanceof NavigationEnd),
      map(() => this.router.url),
    ),
    { initialValue: this.router.url },
  );
  /** Nur der genaueste Menüpunkt ist aktiv: auf /wissen/entwuerfe «Wissensentwürfe», nicht zusätzlich «Wissen». */
  protected readonly aktiverPfad = computed(() =>
    aktiverPfad(
      this.url(),
      this.menue().map((punkt) => punkt.pfad),
    ),
  );
  protected readonly aufErfassen = computed(() => this.url().split('?')[0] === '/erfassen');
  protected readonly abschnitte = computed(() => abschnitte(this.menue()));
  protected readonly darfSuchen = computed(
    () => this.menue().length > 0 && this.anmeldung.darf('A2'),
  );
  private readonly hilfeAnker = computed(() =>
    hilfeKontext(
      this.url(),
      this.hilfe.rolle(),
      this.hilfeKatalog,
      !this.anmeldung.angemeldet() && !this.online(),
      this.funktionen.wissenVerfuegbar(),
      this.hilfe.darfZugang(),
    ),
  );
  protected readonly farbschema = inject(FarbschemaService);
  /** Das Benutzerelement führt zu «Mein Konto» und ist dort die aktuelle Seite (Spec 06, Req 11.1). */
  protected readonly aufKonto = computed(() => aktiverPfad(this.url(), ['/konto']) === '/konto');
  protected readonly stand = { ...BUILD_INFO, gebaut: gebautAm(BUILD_INFO.gebaut) };

  constructor() {
    effect(() => {
      const benutzer = this.anmeldung.angemeldet() ? this.anmeldung.benutzer() : null;
      untracked(() => this.uploadFortschritt.benutzerWechsel(uploadInhaber(benutzer)));
    });

    effect(() => {
      const benutzerId = this.anmeldung.benutzer()?.id;
      if (benutzerId) {
        this.entwurfSpeicher.benutzerWechsel(benutzerId);
      }
    });

    if (this.swUpdate.isEnabled) {
      this.swUpdate.versionUpdates
        .pipe(
          filter((ereignis) => ereignis.type === 'VERSION_READY'),
          takeUntilDestroyed(),
        )
        .subscribe(() => {
          this.updateFehler.set(false);
          this.updateBereit.set(true);
        });
    }

    this.router.events
      .pipe(
        filter((ereignis) => ereignis instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => {
        if (this.hilfe.offen()) this.hilfe.schliessen();
      });

    // Die Warteschlange der Handy-Erfassung lädt ab dem Start der App hoch, nicht erst auf «Erfassen» (Req 4.5);
    // nachgeladen, damit IndexedDB und Upload nicht im ersten Bundle liegen
    afterNextRender(
      () =>
        void import('./erfassen/handy/warteschlange/warteschlange.service').then((m) =>
          this.injector.get(m.WarteschlangeService),
        ),
    );
    // Abgelaufene Sitzung: zurück zur Startseite, dort stehen der Hinweis und «Anmelden»; die Seite bleibt als Ziel.
    // «Erfassen» zeigt beides selbst und sichert vor der Anmeldung die aufgenommenen Seiten (Req 4.4).
    // «Mein Konto» bleibt offline stehen (Spec 06, Req 11.11: Darstellung, «Dieses Gerät», «Abmelden»), ohne Angaben;
    // sobald das Gerät wieder online ist, geht es wie bei den übrigen Seiten zur Anmeldung.
    effect(() => {
      if (this.anmeldung.zustand() === 'abgelaufen') {
        const ziel = untracked(() => this.router.url);
        if (ziel === '/erfassen' || ziel.startsWith('/erfassen?')) {
          return;
        }
        if (aktiverPfad(ziel, ['/konto']) && !this.online()) {
          return;
        }
        const queryParams = ziel.startsWith('/?') || ziel === '/' ? {} : { ziel };
        void this.router.navigate(['/'], { queryParams });
      }
    });
  }

  /** Suche aus der Kopfzeile: führt zur Seite «Suche» mit dem Begriff (`?q=`). */
  protected suchen(ereignis: Event, feld: HTMLInputElement): void {
    ereignis.preventDefault();
    const q = feld.value.trim();
    void this.router.navigate(['/suche'], { queryParams: q ? { q } : {} });
    feld.value = '';
  }

  protected initialen(name: string): string {
    const teile = name.trim().split(/\s+/).filter(Boolean);
    return (
      teile.length > 1 ? teile[0][0] + teile[teile.length - 1][0] : (teile[0] ?? '?').slice(0, 2)
    ).toUpperCase();
  }

  protected uploadStatus(eintrag: UploadFortschrittEintrag): string {
    if (eintrag.status === 'UEBERTRAGUNG') {
      return TEXTE.upload.fortschrittDatei(eintrag.prozent ?? 0);
    }
    if (eintrag.abfrageFehler) {
      return TEXTE.upload.fortschrittAbfrageFehler;
    }
    return TEXTE.upload.fortschrittStatus[eintrag.status] ?? TEXTE.upload.fortschrittAbfrageFehler;
  }

  protected zumInhalt(inhalt: HTMLElement): void {
    inhalt.focus();
  }

  protected hilfeUmschalten(ausloeser: HTMLElement): void {
    if (this.hilfe.offen()) {
      this.hilfe.schliessen();
    } else {
      this.hilfe.oeffnen(this.hilfeAnker(), ausloeser);
    }
  }

  /** Nur noch ohne gültige Sitzung in der Kopfzeile (abgelaufen); angemeldet auf «Mein Konto» (Req 11.2, 11.10). */
  protected async abmelden(): Promise<void> {
    const warteschlange = await import('./erfassen/handy/warteschlange/warteschlange.service');
    await this.abmeldung.anfragen(this.injector.get(warteschlange.WarteschlangeService));
  }

  protected async aktualisieren(): Promise<void> {
    this.updateFehler.set(false);
    try {
      if (!(await this.swUpdate.activateUpdate())) {
        this.updateFehler.set(true);
        return;
      }
      this.seiteNeuLaden();
    } catch {
      this.updateFehler.set(true);
    }
  }
}
