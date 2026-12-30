import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  Router,
  RouterStateSnapshot,
  UrlTree,
  provideRouter,
} from '@angular/router';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { MandantFunktionen } from '../../gemeinsam/mandant-funktionen';
import { zugangGuard } from './zugang.guard';

describe('zugangGuard', () => {
  const anmeldung = {
    angemeldet: vi.fn(),
    benutzer: vi.fn(),
  };
  const funktionen = {
    fuer: vi.fn(),
    bereit: vi.fn().mockResolvedValue(undefined),
    darfZugang: vi.fn(),
  };

  async function pruefen(): Promise<boolean | UrlTree> {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AnmeldungService, useValue: anmeldung },
        { provide: MandantFunktionen, useValue: funktionen },
      ],
    });
    return (await TestBed.runInInjectionContext(() =>
      zugangGuard(
        {} as ActivatedRouteSnapshot,
        { url: '/verwaltung/einstellungen/zugang' } as RouterStateSnapshot,
      ),
    )) as boolean | UrlTree;
  }

  beforeEach(() => {
    anmeldung.angemeldet.mockReset();
    anmeldung.benutzer.mockReset();
    funktionen.darfZugang.mockReset();
    funktionen.bereit.mockReset().mockResolvedValue(undefined);
  });

  it('führt abgemeldete Personen zur Anmeldung mit Rücksprungziel', async () => {
    anmeldung.angemeldet.mockReturnValue(false);
    const ziel = await pruefen();
    expect(TestBed.inject(Router).serializeUrl(ziel as UrlTree)).toBe(
      '/?ziel=%2Fverwaltung%2Feinstellungen%2Fzugang',
    );
  });

  it('erlaubt nur den Inhaber des Betreiber-Mandanten', async () => {
    anmeldung.angemeldet.mockReturnValue(true);
    anmeldung.benutzer.mockReturnValue({ id: '1', rolle: 'inhaber', mandant: 'anderer' });
    funktionen.darfZugang.mockReturnValue(true);
    expect(await pruefen()).toBe(true);

    TestBed.resetTestingModule();
    anmeldung.benutzer.mockReturnValue({ id: '1', rolle: 'inhaber', mandant: 'urinet' });
    funktionen.darfZugang.mockReturnValue(false);
    const anderesMandant = await pruefen();
    expect(TestBed.inject(Router).serializeUrl(anderesMandant as UrlTree)).toBe('/nicht-gefunden');

    TestBed.resetTestingModule();
    anmeldung.benutzer.mockReturnValue({ id: '1', rolle: 'mitarbeiter', mandant: 'anderer' });
    const andereRolle = await pruefen();
    expect(TestBed.inject(Router).serializeUrl(andereRolle as UrlTree)).toBe('/nicht-gefunden');
  });

  it('verwirft den Funktionsstand, wenn während des Ladens der Mandant wechselt', async () => {
    let fertig!: () => void;
    funktionen.bereit.mockReturnValue(new Promise<void>((resolve) => { fertig = resolve; }));
    anmeldung.angemeldet.mockReturnValue(true);
    anmeldung.benutzer.mockReturnValue({ id: '1', rolle: 'inhaber', mandant: 'erster' });
    funktionen.darfZugang.mockReturnValue(true);
    const pruefung = pruefen();
    anmeldung.benutzer.mockReturnValue({ id: '1', rolle: 'inhaber', mandant: 'zweiter' });
    fertig();
    const ziel = await pruefung;
    expect(TestBed.inject(Router).serializeUrl(ziel as UrlTree)).toBe('/nicht-gefunden');
  });
});
