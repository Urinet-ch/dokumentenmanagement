import { Component, computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { SwUpdate } from '@angular/service-worker';
import { Subject } from 'rxjs';
import { App, SEITE_NEU_LADEN } from './app';
import {
  UnzugeordnetFrage,
  WarteschlangeService,
} from './erfassen/handy/warteschlange/warteschlange.service';
import { EingangskorbEntwurfSpeicher } from './eingangskorb/entwurf-speicher';
import { Entwurf } from './eingangskorb/entwurf';
import { BrandingService, STANDARD_BRANDING } from './gemeinsam/branding.service';
import { MandantFunktionen } from './gemeinsam/mandant-funktionen';
import {
  AnmeldungService,
  Benutzer,
  Sitzungszustand,
} from './gemeinsam/anmeldung/anmeldung.service';
import { Aktion, Rolle, WISSEN_AKTIONEN, darf } from './gemeinsam/anmeldung/rechte';
import { EingangskorbZaehler } from './gemeinsam/eingangskorb-zaehler';
import { ONLINE } from './gemeinsam/online';
import { TEXTE } from './gemeinsam/texte.de-CH';
import { WissenEntwurfZaehler } from './wissen/wissen-entwurf-zaehler';
import { UploadFortschritt, UploadFortschrittEintrag } from './erfassen/upload-fortschritt';

class AnmeldungAttrappe {
  readonly zustand = signal<Sitzungszustand>('abgemeldet');
  readonly angemeldet = computed(() => this.zustand() === 'angemeldet');
  readonly benutzer = signal<Benutzer | null>(null);
  readonly abmelden = vi.fn();
  readonly anmelden = vi.fn();
  /** Wie `AnmeldungService`: A15–A19 nur bei freigeschaltetem Wissen; Testdaten schalten es ein (Spec 04, Req 22.5). */
  readonly wissen = signal(true);
  darf(aktion: Aktion) {
    const benutzer = this.benutzer();
    return (
      this.angemeldet() &&
      !!benutzer?.mandant &&
      darf(benutzer.rolle, aktion) &&
      (this.wissen() || !WISSEN_AKTIONEN.has(aktion))
    );
  }
  als(rolle: Rolle | null, mandant: string | null = 'urinet') {
    this.benutzer.set({
      id: 'u',
      name: 'Test Benutzer',
      mandant,
      rolle,
      benutzername: 'tbenutzer',
    });
    this.zustand.set('angemeldet');
  }
}

class ZaehlerAttrappe extends EingangskorbZaehler {
  readonly anzahl = signal<number | null>(null);
}

@Component({ template: '' })
class Leer {}

describe('App (Req 2.6, 8.6)', () => {
  const LEERER_ENTWURF: Entwurf = {
    art: '',
    titel: '',
    datum: '',
    partnerId: '',
    partnerName: '',
    projekt: '',
    belegnummer: '',
    richtung: '',
    betrag: '',
    waehrung: '',
    faelligkeit: '',
    qrReferenz: '',
    gueltigAb: '',
    gueltigBis: '',
    vertraulichkeit: '',
    tags: [],
  };
  let anmeldung: AnmeldungAttrappe;
  let zaehler: ZaehlerAttrappe;
  let warteschlangeGestartet: boolean;
  let online: ReturnType<typeof signal<boolean>>;
  let versionUpdates: Subject<{ type: string }>;
  let activateUpdate: ReturnType<typeof vi.fn<() => Promise<boolean>>>;
  let seiteNeuLaden: ReturnType<typeof vi.fn<() => void>>;
  let uploadEintraege: ReturnType<typeof signal<readonly UploadFortschrittEintrag[]>>;
  let unzugeordnet: ReturnType<typeof signal<UnzugeordnetFrage | null>>;

  beforeEach(() => {
    anmeldung = new AnmeldungAttrappe();
    zaehler = new ZaehlerAttrappe();
    warteschlangeGestartet = false;
    online = signal(true);
    versionUpdates = new Subject<{ type: string }>();
    activateUpdate = vi.fn<() => Promise<boolean>>();
    seiteNeuLaden = vi.fn<() => void>();
    uploadEintraege = signal<readonly UploadFortschrittEintrag[]>([]);
    unzugeordnet = signal<UnzugeordnetFrage | null>(null);
    TestBed.configureTestingModule({
      imports: [App],
      providers: [
        provideRouter([
          { path: '', component: Leer },
          { path: 'erfassen', component: Leer },
          { path: 'suche', component: Leer },
          { path: 'chat', component: Leer },
          { path: 'wissen', component: Leer },
          { path: 'wissen/entwuerfe', component: Leer },
          { path: 'konto', component: Leer },
        ]),
        {
          provide: WarteschlangeService,
          useFactory: () => {
            warteschlangeGestartet = true;
            return {
              bereinigungAbwarten: vi.fn(async () => undefined),
              eigeneIds: vi.fn(() => []),
              eigeneLoeschen: vi.fn(async () => undefined),
              unzugeordnetFrage: unzugeordnet,
              unzugeordnetUebernehmen: vi.fn(async () => {
                unzugeordnet.set(null);
                return 1;
              }),
              unzugeordnetAblehnen: vi.fn(async () => {
                unzugeordnet.set(null);
                return 1;
              }),
            };
          },
        },
        { provide: AnmeldungService, useValue: anmeldung },
        { provide: BrandingService, useValue: { branding: signal(STANDARD_BRANDING) } },
        { provide: EingangskorbZaehler, useValue: zaehler },
        {
          provide: UploadFortschritt,
          useValue: {
            benutzerWechsel: vi.fn(),
            eintraege: uploadEintraege,
            speicherFehler: signal(false),
            aktiv: vi.fn(() => false),
            entfernen: vi.fn(),
            erneutAbfragen: vi.fn(),
          },
        },
        {
          provide: WissenEntwurfZaehler,
          useValue: { anzahl: signal(3), fehler: signal(null), auffrischen: vi.fn() },
        },
        { provide: ONLINE, useValue: online },
        {
          provide: SwUpdate,
          useValue: { isEnabled: true, versionUpdates, activateUpdate },
        },
        { provide: SEITE_NEU_LADEN, useValue: seiteNeuLaden },
      ],
    });
  });

  async function zeigen(): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  async function fixtureZeigen() {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    await vi.waitFor(() => expect(warteschlangeGestartet).toBe(true));
    return fixture;
  }

  const menue = (element: HTMLElement) =>
    [...element.querySelectorAll('nav a')].map((a) =>
      a.querySelector('.punkt')?.childNodes[0]?.textContent?.trim(),
    );

  it('startet die Warteschlange der Handy-Erfassung mit der App (Req 4.5)', async () => {
    await zeigen();
    await vi.waitFor(() => expect(warteschlangeGestartet).toBe(true));
  });

  it('fragt nach der Anmeldung auch auf der Startseite nach Aufnahmen ohne Zuordnung', async () => {
    const fixture = await fixtureZeigen();
    unzugeordnet.set({ anzahl: 1, aufgenommen: [new Date().toISOString()], ids: ['aufnahme'] });
    anmeldung.als('inhaber');
    fixture.detectChanges();
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(
        fixture.nativeElement.querySelector('[data-test=unzugeordnet-frage]')?.textContent,
      ).toContain(TEXTE.handy.unzugeordnetFrage(1));
    });
    fixture.nativeElement.querySelector('[data-test=unzugeordnet-ablehnen]').click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-test=unzugeordnet-frage]')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain(TEXTE.handy.unzugeordnetAbgelehnt);
  });

  it('zeigt den Titel und ohne Anmeldung kein Menü', async () => {
    const element = await zeigen();
    expect(element.querySelector('.titel')?.textContent).toContain(STANDARD_BRANDING.name);
    expect(element.querySelector('nav')).toBeNull();
    expect(element.textContent).not.toContain(TEXTE.anmeldung.abmelden);
  });

  it('bietet «Hilfe» auch ohne Anmeldung an', async () => {
    const element = await zeigen();
    const knopf = element.querySelector<HTMLButtonElement>('[aria-controls="hilfe-leiste"]');
    expect(knopf?.getAttribute('aria-label')).toBe(TEXTE.hilfe.titel);
    expect(knopf?.getAttribute('aria-expanded')).toBe('false');
    expect(knopf?.querySelector('app-symbol')?.getAttribute('name')).toBe('hilfe');
  });

  it('sagt laufende Upload-Statuswechsel mit einer Live-Region an', async () => {
    const fixture = await fixtureZeigen();
    const eintrag: UploadFortschrittEintrag = {
      schluessel: 'upload-1',
      id: 'dokument-1',
      datei: 'scan.pdf',
      status: 'NEU',
      abfrageFehler: false,
    };
    uploadEintraege.set([eintrag]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.upload-status')?.textContent?.trim()).toBe(
      'Wartet',
    );

    uploadEintraege.set([{ ...eintrag, status: 'VERARBEITUNG' }]);
    fixture.detectChanges();
    const status = fixture.nativeElement.querySelector('.upload-status');
    expect(status?.textContent?.trim()).toBe('Wird verarbeitet');
    expect(status?.getAttribute('role')).toBe('status');
    expect(status?.getAttribute('aria-live')).toBe('polite');
  });

  it('zeigt den Übertragungsfortschritt auch nach einem Seitenwechsel', async () => {
    const fixture = await fixtureZeigen();
    uploadEintraege.set([
      {
        schluessel: 'upload-1',
        datei: 'scan.pdf',
        status: 'UEBERTRAGUNG',
        prozent: 40,
        abfrageFehler: false,
      },
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.upload-status')?.textContent).toContain('40 %');
    await TestBed.inject(Router).navigateByUrl('/suche');
    uploadEintraege.set([
      {
        schluessel: 'upload-1',
        datei: 'scan.pdf',
        status: 'UEBERTRAGUNG',
        prozent: 65,
        abfrageFehler: false,
      },
    ]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.upload-status')?.textContent).toContain('65 %');
    expect(fixture.nativeElement.querySelector('.upload-status')?.getAttribute('aria-live')).toBe(
      'polite',
    );
  });

  it.each<[Rolle, string[]]>([
    [
      'inhaber',
      [
        TEXTE.menue.uebersicht,
        TEXTE.menue.eingangskorb,
        TEXTE.menue.erfassen,
        TEXTE.menue.suche,
        TEXTE.menue.chat,
        TEXTE.menue.trennblaetter,
        TEXTE.menue.stapel,
        TEXTE.menue.kontakte,
        TEXTE.menue.wissen,
        TEXTE.wissen.entwuerfe.titel,
        TEXTE.menue.importe,
        TEXTE.steuer.titel,
        TEXTE.menue.vollstaendigkeit,
        TEXTE.menue.export,
        TEXTE.menue.einstellungen,
        TEXTE.menue.benutzer,
        TEXTE.menue.dokumentarten,
        TEXTE.menue.protokoll,
        TEXTE.chat.auswertung.titel,
        TEXTE.menue.apiTokens,
        TEXTE.menue.quellen,
      ],
    ],
    [
      'mitarbeiter',
      [
        TEXTE.menue.uebersicht,
        TEXTE.menue.eingangskorb,
        TEXTE.menue.erfassen,
        TEXTE.menue.suche,
        TEXTE.menue.chat,
        TEXTE.menue.trennblaetter,
        TEXTE.menue.wissen,
      ],
    ],
    [
      'geschaeftsstelle',
      [
        TEXTE.menue.uebersicht,
        TEXTE.menue.eingangskorb,
        TEXTE.menue.erfassen,
        TEXTE.menue.suche,
        TEXTE.menue.chat,
        TEXTE.menue.trennblaetter,
        TEXTE.menue.stapel,
        TEXTE.menue.kontakte,
        TEXTE.menue.wissen,
        TEXTE.wissen.entwuerfe.titel,
        TEXTE.menue.vollstaendigkeit,
        TEXTE.menue.quellen,
      ],
    ],
    [
      'treuhaender',
      [
        TEXTE.menue.uebersicht,
        TEXTE.menue.eingangskorb,
        TEXTE.menue.suche,
        TEXTE.menue.chat,
        TEXTE.menue.stapel,
        TEXTE.menue.wissen,
        TEXTE.steuer.titel,
        TEXTE.menue.vollstaendigkeit,
        TEXTE.menue.export,
        TEXTE.menue.quellen,
      ],
    ],
  ])('zeigt der Rolle %s nur die erlaubten Menüpunkte', async (rolle, erwartet) => {
    anmeldung.als(rolle);
    TestBed.inject(MandantFunktionen).uebernehmen({
      finanzVerfuegbar: false,
      wissenVerfuegbar: false,
      steuerVerfuegbar: true,
      steuerjahrExportVerfuegbar: false,
      betreiberMandant: false,
    });
    const element = await zeigen();
    expect(menue(element)).toEqual(erwartet);
    expect(element.querySelector('[data-test=benutzer]')?.textContent).toContain('urinet');
  });

  it.each([true, false])(
    'zeigt Treuhändern die Steuerübersicht nur bei aktiver Steuerfunktion (%s)',
    async (steuerVerfuegbar) => {
      anmeldung.als('treuhaender');
      TestBed.inject(MandantFunktionen).uebernehmen({
        finanzVerfuegbar: false,
        wissenVerfuegbar: false,
        steuerVerfuegbar,
        steuerjahrExportVerfuegbar: false,
        betreiberMandant: false,
      });
      const element = await zeigen();
      expect(menue(element).includes(TEXTE.steuer.titel)).toBe(steuerVerfuegbar);
    },
  );

  it('zeigt ohne Mandant kein Menü', async () => {
    anmeldung.als('inhaber', null);
    expect((await zeigen()).querySelector('nav')).toBeNull();
  });

  it('zeigt die Anzahl im Eingangskorb neben dem Menüpunkt (Req 8.6)', async () => {
    anmeldung.als('inhaber');
    zaehler.anzahl.set(3);
    const element = await zeigen();
    expect(element.querySelector('[data-test=eingangskorb-zaehler]')?.textContent).toBe('3');
    expect(element.querySelector('nav .nur-screenreader')?.textContent).toContain(
      TEXTE.eingangskorbAnzahl(3),
    );
  });

  it('zeigt keinen Zähler und keinen Fehler, solange die Anzahl fehlt', async () => {
    anmeldung.als('inhaber');
    const element = await zeigen();
    expect(element.querySelector('[data-test=eingangskorb-zaehler]')).toBeNull();
    expect(element.querySelector('[role=alert]')).toBeNull();
  });

  it('zeigt den Offline-Hinweis global und entfernt ihn nach der Wiederverbindung', async () => {
    online.set(false);
    const fixture = await fixtureZeigen();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-test=offline-hinweis]')?.textContent).toContain(
      TEXTE.offlineHinweis,
    );

    online.set(true);
    fixture.detectChanges();
    expect(element.querySelector('[data-test=offline-hinweis]')).toBeNull();
  });

  it('zeigt ein bereitstehendes Service-Worker-Update und lädt nach Aktivierung neu', async () => {
    activateUpdate.mockResolvedValue(true);
    const fixture = await fixtureZeigen();
    const element = fixture.nativeElement as HTMLElement;
    versionUpdates.next({ type: 'VERSION_READY' });
    fixture.detectChanges();
    expect(element.querySelector('[data-test=update-hinweis]')?.textContent).toContain(
      TEXTE.updateBereit,
    );

    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.updateJetzt)!
      .click();
    await fixture.whenStable();
    expect(activateUpdate).toHaveBeenCalledOnce();
    expect(seiteNeuLaden).toHaveBeenCalledOnce();
  });

  it('lädt bei einem nicht aktivierten Service-Worker-Update nicht neu und zeigt einen Fehler', async () => {
    activateUpdate.mockResolvedValue(false);
    const fixture = await fixtureZeigen();
    const element = fixture.nativeElement as HTMLElement;
    versionUpdates.next({ type: 'VERSION_READY' });
    fixture.detectChanges();

    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.updateJetzt)!
      .click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(activateUpdate).toHaveBeenCalledOnce();
    expect(seiteNeuLaden).not.toHaveBeenCalled();
    expect(element.querySelector('[data-test=update-fehler]')?.textContent).toContain(
      TEXTE.updateFehler,
    );
  });

  it('zeigt einen Fehler, wenn das Service-Worker-Update nicht aktiviert werden kann', async () => {
    activateUpdate.mockRejectedValue(new Error('synthetischer Fehler'));
    const fixture = await fixtureZeigen();
    const element = fixture.nativeElement as HTMLElement;
    versionUpdates.next({ type: 'VERSION_READY' });
    fixture.detectChanges();
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.updateJetzt)!
      .click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('[data-test=update-fehler]')?.textContent).toContain(
      TEXTE.updateFehler,
    );
  });

  it('zeigt angemeldet rechts nur «Hilfe» und das Benutzerelement als Link zu «Mein Konto» (Spec 06, Req 11.1, 11.2)', async () => {
    anmeldung.als('mitarbeiter');
    const element = await zeigen();
    const link = element.querySelector<HTMLAnchorElement>('a[data-test=benutzer]');
    expect(link?.getAttribute('href')).toBe('/konto');
    // Zugänglicher Name ohne aria-label: «Mein Konto: » für Screenreader, dann der sichtbare Name (WCAG 2.5.3)
    expect(link?.hasAttribute('aria-label')).toBe(false);
    expect(link?.querySelector('.nur-screenreader')?.textContent).toBe(
      TEXTE.kopf.kontoName('tbenutzer'),
    );
    expect(TEXTE.kopf.kontoName('tbenutzer')).toBe('Mein Konto (tbenutzer): ');
    expect(link?.querySelector('.wer')?.textContent).toContain('Test Benutzer');
    expect(link?.querySelector('.avatar')?.getAttribute('aria-hidden')).toBe('true');
    expect(link?.querySelector('.avatar')?.textContent?.trim()).toBe('TB');
    expect(element.querySelector('[data-test=farbschema]')).toBeNull();
    expect(element.querySelector('[data-test=passkey-einrichten]')).toBeNull();
    expect(element.querySelector('header a[target=_blank]')).toBeNull();
    expect(
      [...element.querySelectorAll('header button')].map((b) => b.textContent?.trim()),
    ).not.toContain(TEXTE.anmeldung.abmelden);
    expect(element.querySelector('[aria-controls="hilfe-leiste"]')).not.toBeNull();
  });

  it('zeigt das Benutzerelement auch ohne Mandant oder Rolle (Req 11.1)', async () => {
    anmeldung.als(null, null);
    const element = await zeigen();
    expect(element.querySelector('a[data-test=benutzer]')?.getAttribute('href')).toBe('/konto');
  });

  it('markiert das Benutzerelement auf «Mein Konto» als aktuelle Seite (Req 11.1)', async () => {
    anmeldung.als('inhaber');
    const fixture = TestBed.createComponent(App);
    await TestBed.inject(Router).navigateByUrl('/konto');
    await fixture.whenStable();
    fixture.detectChanges();
    const link = (fixture.nativeElement as HTMLElement).querySelector('a[data-test=benutzer]');
    expect(link?.getAttribute('aria-current')).toBe('page');
  });

  it('zeigt ohne Anmeldung den Farbschema-Knopf und kein Benutzerelement (Req 11.2)', async () => {
    const element = await zeigen();
    expect(element.querySelector('[data-test=farbschema]')).not.toBeNull();
    expect(element.querySelector('[data-test=benutzer]')).toBeNull();
  });

  it('schreibt bei der Anmeldung ohne Entwurf nichts in den sessionStorage', async () => {
    window.sessionStorage.clear();
    anmeldung.als('inhaber');
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    fixture.detectChanges();
    const eingangskorbEintraege = Object.keys(window.sessionStorage).filter((k) =>
      k.startsWith('archiv.eingangskorb.'),
    );
    expect(eingangskorbEintraege).toEqual([]);
  });

  it('löscht Eingangskorb-Entwürfe beim Wechsel des angemeldeten Benutzers', async () => {
    window.sessionStorage.clear();
    anmeldung.als('inhaber');
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const entwurfSpeicher = TestBed.inject(EingangskorbEntwurfSpeicher);
    entwurfSpeicher.speichern('u', 'd1', LEERER_ENTWURF, {});
    expect(window.sessionStorage.getItem('archiv.eingangskorb.entwurf.v1:u:d1')).not.toBeNull();

    anmeldung.benutzer.set({
      id: 'u2',
      name: 'Anderer Benutzer',
      mandant: 'urinet',
      rolle: 'inhaber',
    });
    fixture.detectChanges();
    await fixture.whenStable();
    expect(window.sessionStorage.getItem('archiv.eingangskorb.entwurf.v1:u:d1')).toBeNull();
  });

  it('bietet «Abmelden» auch nach Ablauf der Sitzung an (Keycloak-Sitzung beenden, Req 11.2)', async () => {
    anmeldung.zustand.set('abgelaufen');
    const element = await zeigen();
    window.sessionStorage.clear();
    TestBed.inject(EingangskorbEntwurfSpeicher).speichern('u', 'd1', LEERER_ENTWURF, {});
    const abmelden = [...element.querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === TEXTE.anmeldung.abmelden,
    );
    abmelden!.click();
    await vi.waitFor(() => expect(anmeldung.abmelden).toHaveBeenCalledOnce());
    expect(window.sessionStorage.getItem('archiv.eingangskorb.entwurf.v1:u:d1')).toBeNull();
  });

  it('führt bei abgelaufener Sitzung zur Startseite und merkt sich die Seite als Ziel', async () => {
    anmeldung.als('mitarbeiter');
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/suche');
    await fixture.whenStable();
    anmeldung.zustand.set('abgelaufen');
    await fixture.whenStable();
    expect(router.url).toBe('/?ziel=%2Fsuche');
  });

  it('bleibt bei abgelaufener Sitzung offline auf «Mein Konto» und geht online zur Anmeldung (Spec 06, Req 11.11)', async () => {
    anmeldung.als('mitarbeiter');
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/konto');
    await fixture.whenStable();
    online.set(false);
    anmeldung.zustand.set('abgelaufen');
    await fixture.whenStable();
    expect(router.url).toBe('/konto');
    online.set(true);
    await fixture.whenStable();
    expect(router.url).toBe('/?ziel=%2Fkonto');
  });

  it('bleibt bei abgelaufener Sitzung auf «Erfassen», damit aufgenommene Seiten nicht verloren gehen', async () => {
    anmeldung.als('mitarbeiter');
    const fixture = TestBed.createComponent(App);
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/erfassen');
    await fixture.whenStable();
    anmeldung.zustand.set('abgelaufen');
    await fixture.whenStable();
    expect(router.url).toBe('/erfassen');
  });

  it('führt mit der Suche in der Kopfzeile zur Seite «Suche» mit dem Begriff', async () => {
    anmeldung.als('inhaber');
    const element = await zeigen();
    const feld = element.querySelector<HTMLInputElement>('.kopfsuche input')!;
    feld.value = ' Hostpoint ';
    feld.form!.dispatchEvent(new Event('submit', { cancelable: true }));
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/suche?q=Hostpoint'));
  });

  it('bietet die Suche in der Kopfzeile nur mit Recht A2 und Menü an', async () => {
    expect((await zeigen()).querySelector('.kopfsuche')).toBeNull();
  });

  it('wechselt das Farbschema und merkt es sich', async () => {
    window.localStorage.removeItem('archiv.farbschema');
    const element = await zeigen();
    const knopf = element.querySelector<HTMLButtonElement>('[data-test=farbschema]')!;
    const vorher = document.documentElement.dataset['farbschema'];
    knopf.click();
    const nachher = document.documentElement.dataset['farbschema'];
    expect(nachher === 'hell' || nachher === 'dunkel').toBe(true);
    expect(nachher).not.toBe(vorher);
    expect(window.localStorage.getItem('archiv.farbschema')).toBe(nachher);
    window.localStorage.removeItem('archiv.farbschema');
    delete document.documentElement.dataset['farbschema'];
  });

  it('hebt nur den genauesten Menüpunkt hervor', async () => {
    anmeldung.als('inhaber');
    const fixture = TestBed.createComponent(App);
    await TestBed.inject(Router).navigateByUrl('/wissen/entwuerfe');
    await fixture.whenStable();
    fixture.detectChanges();
    const aktiv = [
      ...(fixture.nativeElement as HTMLElement).querySelectorAll('nav a[aria-current=page]'),
    ].map((a) => a.getAttribute('href'));
    expect(aktiv).toEqual(['/wissen/entwuerfe']);
  });

  it('zeigt ohne freigeschaltetes Wissen weder «Wissen» noch «Entwürfe» samt Zähler (Spec 04, Req 22.5)', async () => {
    anmeldung.als('inhaber');
    anmeldung.wissen.set(false);
    const element = await zeigen();
    const pfade = [...element.querySelectorAll('nav a')].map((a) => a.getAttribute('href'));
    expect(pfade).toContain('/suche');
    expect(pfade.filter((pfad) => pfad?.startsWith('/wissen'))).toEqual([]);
    expect(element.querySelector('nav .zaehler')).toBeNull();
  });

  it('zeigt unten Version und Build der App, auch ohne Anmeldung', async () => {
    const element = await zeigen();
    expect(element.querySelector('[data-test=stand-version]')?.textContent).toContain(
      'Version Entwicklung',
    );
    expect(element.querySelector('[data-test=stand-build]')?.textContent).toContain('Build lokal');
    expect(element.querySelector('footer.stand')?.getAttribute('aria-label')).toBe(
      TEXTE.stand.beschriftung,
    );
  });
});
