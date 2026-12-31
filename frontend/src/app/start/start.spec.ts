import { computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { ONLINE } from '../gemeinsam/online';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { Start } from './start';
import { startseiteAenderungGuard } from './start-aenderung.guard';
import { EinfuehrungVermerk } from '../hilfe/einfuehrung-vermerk';
import { HilfeLeiste } from '../hilfe/hilfe-leiste.service';
import { BrandingService, STANDARD_BRANDING } from '../gemeinsam/branding.service';
import { Aktion, darf } from '../gemeinsam/anmeldung/rechte';
import {
  StartseiteAktionsergebnis,
  StartseiteAnpassungService,
} from '../startseite/startseite-anpassung.service';
import { SteuerFunktion } from '../steuer/steuer-funktion';
import { MENUE } from '../gemeinsam/navigation';
import { StartseiteDto, StartseiteElement } from '../startseite/startseite-anpassung.service';

describe('Start', () => {
  const online = signal(true);
  const startseite = {
    stand: signal(null),
    geladen: signal(true),
    verfuegbar: signal(false),
    ladefehler: signal(false),
    speichert: signal(false),
    bereit: () => false,
    zeitueberschritten: signal(false),
    erneutLaden: vi.fn(),
    oeffnen: vi.fn(),
    speichern: vi.fn(),
    zuruecksetzen: vi.fn(),
  };

  async function zeigen(): Promise<HTMLElement> {
    TestBed.configureTestingModule({
      imports: [Start],
      providers: [
        provideRouter([]),
        { provide: ONLINE, useValue: online },
        { provide: StartseiteAnpassungService, useValue: startseite },
        {
          provide: EinfuehrungVermerk,
          useValue: { bekannt: signal(null), erneut: signal(false), schritt: signal(0) },
        },
        {
          provide: AnmeldungService,
          useValue: {
            angemeldet: () => false,
            benutzer: () => null,
            zustand: () => 'abgemeldet',
            darf: () => false,
          },
        },
      ],
    });

    const fixture = TestBed.createComponent(Start);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  const link = (element: HTMLElement) =>
    [...element.querySelectorAll('a')].find(
      (a) => a.textContent?.trim() === TEXTE.handy.offlineErfassen,
    );

  it('führt ohne Verbindung und ohne Anmeldung zu «Erfassen» (Req 4.4)', async () => {
    online.set(false);
    const element = await zeigen();
    expect(link(element)?.getAttribute('href')).toBe('/erfassen');
    const hilfeLink = element.querySelector<HTMLAnchorElement>(
      'a[href="/hilfe#erfassen-offline"]',
    )!;
    hilfeLink.click();
    expect(TestBed.inject(HilfeLeiste).anker()).toBe('erfassen-offline');
    expect(TestBed.inject(HilfeLeiste).offen()).toBe(true);
  });

  describe('Einführung auf der Startseite', () => {
    it('ergänzt die Steuerübersicht bei verfügbarer Steuerfunktion in der Einführung', async () => {
      const verfuegbar = signal(false);
      TestBed.configureTestingModule({
        imports: [Start],
        providers: [
          provideRouter([]),
          { provide: ONLINE, useValue: signal(true) },
          { provide: SteuerFunktion, useValue: { verfuegbar } },
          {
            provide: EinfuehrungVermerk,
            useValue: { bekannt: signal(false), erneut: signal(false), schritt: signal(4) },
          },
          {
            provide: AnmeldungService,
            useValue: {
              angemeldet: () => true,
              benutzer: () => ({ id: 'test', name: 'Test', mandant: 'test', rolle: 'inhaber' }),
              darf: (aktion: Aktion) => darf('inhaber', aktion),
            },
          },
        ],
      });
      const fixture = TestBed.createComponent(Start);
      await fixture.whenStable();
      const karte = fixture.nativeElement.querySelector('.einfuehrung') as HTMLElement;
      expect(karte.textContent).not.toContain('Steuerübersicht');
      expect(karte.textContent).not.toContain('PDF-Steuermappe');
      verfuegbar.set(true);
      await fixture.whenStable();
      expect(karte.textContent).toContain('Steuerübersicht');
      expect(karte.textContent).toContain('PDF-Steuermappen anfordern und herunterladen');
    });

    it('zeigt sie nur für einen neuen Benutzer und behält die Kacheln', async () => {
      const bekannt = signal<boolean | null>(null);
      const rolle = signal<'inhaber' | null>('inhaber');
      TestBed.configureTestingModule({
        imports: [Start],
        providers: [
          provideRouter([]),
          { provide: ONLINE, useValue: signal(true) },
          { provide: StartseiteAnpassungService, useValue: startseite },
          {
            provide: EinfuehrungVermerk,
            useValue: { bekannt, erneut: signal(false), schritt: signal(0) },
          },
          {
            provide: BrandingService,
            useValue: {
              branding: signal({ ...STANDARD_BRANDING, name: 'Testarchiv', logoUrl: '/logo.png' }),
            },
          },
          {
            provide: AnmeldungService,
            useValue: {
              angemeldet: () => true,
              benutzer: computed(() => ({
                id: 'test',
                name: 'Test',
                mandant: 'test',
                rolle: rolle(),
              })),
              darf: (aktion: Aktion) => darf(rolle(), aktion),
            },
          },
        ],
      });
      const fixture = TestBed.createComponent(Start);
      await fixture.whenStable();
      const element = fixture.nativeElement as HTMLElement;
      expect(element.querySelector('.einfuehrung')).toBeNull();
      bekannt.set(false);
      await fixture.whenStable();
      expect(element.querySelector('.einfuehrung h2')?.textContent).toContain('Testarchiv');
      expect(element.querySelector('.einfuehrung img')?.getAttribute('src')).toBe('/logo.png');
      expect(element.querySelector('.kacheln a')).not.toBeNull();
      expect(element.querySelector('#startseite-favoriten')).not.toBeNull();
      expect(element.querySelectorAll('.abschnitt a[href="/erfassen"]')).toHaveLength(1);
      expect(
        element.querySelector('.abschnitt[aria-labelledby="startseite-favoriten"] .favorit')
          ?.textContent,
      ).toContain(TEXTE.start.anpassen.favorit);
      bekannt.set(true);
      await fixture.whenStable();
      expect(element.querySelector('.einfuehrung')).toBeNull();
      bekannt.set(null);
      rolle.set(null);
      await fixture.whenStable();
      expect(element.querySelector('.einfuehrung')).toBeNull();
      expect(element.querySelector('[role=alert]')?.textContent).toContain(
        TEXTE.anmeldung.ohneZugang,
      );
      element.querySelector<HTMLAnchorElement>('a[href="/hilfe#probleme"]')!.click();
      expect(TestBed.inject(HilfeLeiste).anker()).toBe('probleme');
      expect(TestBed.inject(HilfeLeiste).offen()).toBe(true);
    });
  });

  it('bietet den Weg online nicht an', async () => {
    online.set(true);
    const element = await zeigen();
    expect(link(element)).toBeUndefined();
    expect(element.querySelector('a[href="/hilfe#erfassen-offline"]')).toBeNull();
  });
});

describe('Startseitenbearbeitung', () => {
  const online = signal(true);
  const zeitueberschritten = signal(false);
  const geladen = signal(true);
  const ladefehler = signal(false);
  const einfuehrungBekannt = signal<boolean | null>(true);
  const stand = signal<StartseiteDto>({
    angepasst: false,
    geaendertAm: null,
    elemente: [],
    katalog: MENUE.map((punkt) => ({ id: punkt.element, eingefuehrt: 'Bestand' })),
  });
  const speichern = vi.fn<(elemente: StartseiteElement[]) => Promise<StartseiteAktionsergebnis>>();
  const zuruecksetzen = vi.fn<() => Promise<'gespeichert' | 'konflikt'>>();
  const oeffnen = vi.fn();
  const erneutLaden = vi.fn();

  beforeEach(() => {
    online.set(true);
    zeitueberschritten.set(false);
    geladen.set(true);
    ladefehler.set(false);
    einfuehrungBekannt.set(true);
    oeffnen.mockReset();
    erneutLaden.mockReset();
    stand.set({
      angepasst: false,
      geaendertAm: null,
      elemente: [],
      katalog: MENUE.map((punkt) => ({ id: punkt.element, eingefuehrt: 'Bestand' })),
    });
    speichern.mockReset().mockResolvedValue('gespeichert');
    zuruecksetzen.mockReset().mockResolvedValue('gespeichert');
    TestBed.configureTestingModule({
      imports: [Start],
      providers: [
        provideRouter([]),
        { provide: ONLINE, useValue: online },
        { provide: SteuerFunktion, useValue: { verfuegbar: signal(true) } },
        {
          provide: StartseiteAnpassungService,
          useValue: {
            stand,
            geladen,
            ladefehler,
            speichert: signal(false),
            bereit: () => !zeitueberschritten(),
            zeitueberschritten,
            oeffnen,
            erneutLaden,
            speichern,
            zuruecksetzen,
          },
        },
        { provide: MatDialog, useValue: { open: () => ({ afterClosed: () => of(true) }) } },
        {
          provide: EinfuehrungVermerk,
          useValue: { bekannt: einfuehrungBekannt, erneut: signal(false), schritt: signal(0) },
        },
        {
          provide: AnmeldungService,
          useValue: {
            angemeldet: () => true,
            benutzer: () => ({ id: 'test', name: 'Test', mandant: 'test', rolle: 'inhaber' }),
            darf: (aktion: Aktion) => darf('inhaber', aktion),
          },
        },
      ],
    });
  });

  async function vorbereiten() {
    const fixture = TestBed.createComponent(Start);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const knopf = (name: string) =>
      [...element.querySelectorAll('button')].find(
        (button) =>
          button.textContent?.trim() === name || button.getAttribute('aria-label') === name,
      )!;
    knopf('Startseite anpassen').click();
    await fixture.whenStable();
    return { fixture, element, knopf };
  }

  it('blendet die offene Einführung im Bearbeitungsmodus aus', async () => {
    einfuehrungBekannt.set(false);
    const fixture = TestBed.createComponent(Start);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('.einfuehrung')).not.toBeNull();
    const anpassen = [...element.querySelectorAll('button')].find((button) =>
      button.textContent?.includes(TEXTE.start.anpassen.knopf),
    )!;
    anpassen.click();
    await fixture.whenStable();
    expect(element.querySelector('.einfuehrung')).toBeNull();
  });

  it('zeigt Laden, den leeren Startseitenzustand und bietet beim Ladefehler eine Wiederholung an', async () => {
    geladen.set(false);
    const fixture = TestBed.createComponent(Start);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('p[role=status][aria-live=polite]')?.textContent).toContain(
      TEXTE.start.anpassen.laden,
    );

    stand.set({
      angepasst: true,
      geaendertAm: null,
      elemente: MENUE.map((punkt) => ({
        id: punkt.element,
        zustand: 'AUSGEBLENDET',
        position: null,
      })),
      katalog: MENUE.map((punkt) => ({ id: punkt.element, eingefuehrt: 'Bestand' })),
    });
    geladen.set(true);
    fixture.detectChanges();
    expect(element.querySelector('.leer')?.textContent).toContain(
      TEXTE.start.anpassen.leerStartseite,
    );

    ladefehler.set(true);
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.start.anpassen.ladeFehler,
    );
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.includes(TEXTE.start.anpassen.erneutLaden))!
      .click();
    expect(erneutLaden).toHaveBeenCalledOnce();
  });

  it('sendet lückenlose Positionen ab 1 nach Favorit setzen und nach unten', async () => {
    const { fixture, element, knopf } = await vorbereiten();
    knopf('Kontakte als Favorit').click();
    await fixture.whenStable();
    knopf('Eingangskorb nach unten').click();
    await fixture.whenStable();
    knopf('Speichern').click();
    await fixture.whenStable();
    expect(speichern).toHaveBeenCalledWith([
      { id: 'eingangskorb', zustand: 'FAVORIT', position: 2 },
      { id: 'erfassen', zustand: 'FAVORIT', position: 1 },
      { id: 'suche', zustand: 'FAVORIT', position: 3 },
      { id: 'kontakte', zustand: 'FAVORIT', position: 4 },
    ]);
    expect(document.activeElement).toBe(element.querySelector('.seitenkopf h1'));
  });

  it('verwirft nach 412 den Entwurf und verwendet den neu geladenen Stand', async () => {
    const { fixture, knopf } = await vorbereiten();
    knopf('Kontakte als Favorit').click();
    speichern.mockImplementationOnce(async () => {
      stand.set({
        ...stand(),
        angepasst: true,
        elemente: [{ id: 'chat', zustand: 'FAVORIT', position: 1 }],
      });
      return 'konflikt';
    });
    knopf('Speichern').click();
    await fixture.whenStable();
    expect(knopf('Chat als Favorit').getAttribute('aria-pressed')).toBe('true');
    expect(knopf('Kontakte als Favorit').getAttribute('aria-pressed')).toBe('false');
    knopf('Speichern').click();
    await fixture.whenStable();
    expect(speichern).toHaveBeenLastCalledWith([{ id: 'chat', zustand: 'FAVORIT', position: 1 }]);
  });

  it('übernimmt nach einem Zurücksetzen-Konflikt den neu geladenen Stand', async () => {
    const { fixture, knopf } = await vorbereiten();
    knopf('Kontakte als Favorit').click();
    zuruecksetzen.mockImplementationOnce(async () => {
      stand.set({
        ...stand(),
        angepasst: true,
        elemente: [{ id: 'chat', zustand: 'FAVORIT', position: 1 }],
      });
      return 'konflikt';
    });
    knopf('Auf Standard zurücksetzen').click();
    await fixture.whenStable();
    expect(knopf('Chat als Favorit').getAttribute('aria-pressed')).toBe('true');
    expect(knopf('Kontakte als Favorit').getAttribute('aria-pressed')).toBe('false');
  });

  it('sperrt den Offline-Einstieg mit zugänglicher Begründung', async () => {
    online.set(false);
    const fixture = TestBed.createComponent(Start);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const knopf = [...element.querySelectorAll('button')].find((button) =>
      button.textContent?.includes(TEXTE.start.anpassen.knopf),
    )!;
    expect(knopf.disabled).toBe(true);
    expect(knopf.getAttribute('aria-describedby')).toBe('startseite-offline');
    expect(element.querySelector('#startseite-offline')?.textContent).toContain(
      TEXTE.start.anpassen.offline,
    );
  });

  it('beschreibt den Timeout und lädt beim Klick erneut', async () => {
    zeitueberschritten.set(true);
    const fixture = TestBed.createComponent(Start);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const knopf = [...element.querySelectorAll('button')].find((button) =>
      button.textContent?.includes(TEXTE.start.anpassen.knopf),
    )!;
    oeffnen.mockClear();
    expect(knopf.disabled).toBe(false);
    expect(knopf.getAttribute('aria-describedby')).toBe('startseite-zeitueberschritten');
    expect(element.querySelector('#startseite-zeitueberschritten')?.textContent).toContain(
      TEXTE.start.anpassen.zeitueberschritten,
    );
    knopf.click();
    expect(oeffnen).toHaveBeenCalledOnce();
    expect(element.querySelector('app-startseite-bearbeiten')).toBeNull();
  });

  it('zeigt bei HTTP 403 die Rechte-Fehlermeldung im Bearbeitungsmodus', async () => {
    const { fixture, element, knopf } = await vorbereiten();
    speichern.mockResolvedValueOnce('rechte');
    knopf('Speichern').click();
    await fixture.whenStable();
    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      TEXTE.start.anpassen.rechteFehler,
    );
    expect(element.querySelector('app-startseite-bearbeiten')).not.toBeNull();
  });

  it('fragt beim Verlassen und Neuladen nur bei ungespeicherten Änderungen', async () => {
    const { fixture, knopf } = await vorbereiten();
    const bestaetigen = vi.spyOn(window, 'confirm').mockReturnValue(false);
    expect(
      startseiteAenderungGuard(fixture.componentInstance, {} as never, {} as never, {} as never),
    ).toBe(true);
    knopf('Kontakte als Favorit').click();
    await fixture.whenStable();
    expect(
      startseiteAenderungGuard(fixture.componentInstance, {} as never, {} as never, {} as never),
    ).toBe(false);
    const ereignis = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(ereignis);
    expect(ereignis.defaultPrevented).toBe(true);
    bestaetigen.mockRestore();
  });
});
