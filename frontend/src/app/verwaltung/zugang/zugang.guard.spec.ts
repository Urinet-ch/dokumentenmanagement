import { TestBed } from '@angular/core/testing';
import {
  ActivatedRouteSnapshot,
  Router,
  RouterStateSnapshot,
  UrlTree,
  provideRouter,
} from '@angular/router';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { zugangGuard } from './zugang.guard';

describe('zugangGuard', () => {
  const anmeldung = {
    angemeldet: vi.fn(),
    benutzer: vi.fn(),
  };

  function pruefen(): boolean | UrlTree {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: AnmeldungService, useValue: anmeldung }],
    });
    return TestBed.runInInjectionContext(() =>
      zugangGuard(
        {} as ActivatedRouteSnapshot,
        { url: '/verwaltung/einstellungen/zugang' } as RouterStateSnapshot,
      ),
    ) as boolean | UrlTree;
  }

  beforeEach(() => {
    anmeldung.angemeldet.mockReset();
    anmeldung.benutzer.mockReset();
  });

  it('führt abgemeldete Personen zur Anmeldung mit Rücksprungziel', () => {
    anmeldung.angemeldet.mockReturnValue(false);
    const ziel = pruefen();
    expect(TestBed.inject(Router).serializeUrl(ziel as UrlTree)).toBe(
      '/?ziel=%2Fverwaltung%2Feinstellungen%2Fzugang',
    );
  });

  it('erlaubt nur den Inhaber des Betreiber-Mandanten', () => {
    anmeldung.angemeldet.mockReturnValue(true);
    anmeldung.benutzer.mockReturnValue({ rolle: 'inhaber', mandant: 'urinet' });
    expect(pruefen()).toBe(true);

    TestBed.resetTestingModule();
    anmeldung.benutzer.mockReturnValue({ rolle: 'inhaber', mandant: 'vhf-gsk' });
    const anderesMandant = pruefen();
    expect(TestBed.inject(Router).serializeUrl(anderesMandant as UrlTree)).toBe('/nicht-gefunden');

    TestBed.resetTestingModule();
    anmeldung.benutzer.mockReturnValue({ rolle: 'mitarbeiter', mandant: 'urinet' });
    const andereRolle = pruefen();
    expect(TestBed.inject(Router).serializeUrl(andereRolle as UrlTree)).toBe('/nicht-gefunden');
  });
});
