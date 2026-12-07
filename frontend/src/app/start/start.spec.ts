import { computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { ONLINE } from '../gemeinsam/online';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { Start } from './start';
import { EinfuehrungVermerk } from '../hilfe/einfuehrung-vermerk';
import { HilfeLeiste } from '../hilfe/hilfe-leiste.service';
import { BrandingService, STANDARD_BRANDING } from '../gemeinsam/branding.service';
import { Aktion, darf } from '../gemeinsam/anmeldung/rechte';
import { StartseiteAnpassungService } from '../startseite/startseite-anpassung.service';
import { SteuerFunktion } from '../steuer/steuer-funktion';

describe('Start', () => {
  const online = signal(true);
  const startseite = {
    stand: signal(null),
    geladen: signal(true),
    verfuegbar: signal(false),
    ladefehler: signal(false),
    speichert: signal(false),
    bereit: () => false,
    erneutLaden: vi.fn(),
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
          { provide: EinfuehrungVermerk, useValue: { bekannt: signal(false), erneut: signal(false), schritt: signal(4) } },
          { provide: AnmeldungService, useValue: {
            angemeldet: () => true,
            benutzer: () => ({ id: 'test', name: 'Test', mandant: 'test', rolle: 'inhaber' }),
            darf: (aktion: Aktion) => darf('inhaber', aktion),
          } },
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
      expect(karte.textContent).toContain('PDF-Steuermappe anfordern und herunterladen');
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
