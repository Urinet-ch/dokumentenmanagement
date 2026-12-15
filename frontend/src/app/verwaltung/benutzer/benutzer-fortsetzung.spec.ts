import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { AnmeldungService, FENSTER } from '../../gemeinsam/anmeldung/anmeldung.service';
import { BenutzerFortsetzen, istStepUp } from './benutzer-fortsetzung';

describe('Fortsetzung nach Step-up (Spec 06, Req 8.5)', () => {
  const daten = new Map<string, string>();
  const speicher = {
    getItem: (schluessel: string) => daten.get(schluessel) ?? null,
    setItem: (schluessel: string, wert: string) => void daten.set(schluessel, wert),
    removeItem: (schluessel: string) => void daten.delete(schluessel),
  };
  const anmelden = vi.fn();
  const entnehmen = vi.fn();
  let benutzer: { id: string; mandant: string } | null;

  beforeEach(() => {
    daten.clear();
    benutzer = { id: 'akteur-1', mandant: 'urinet' };
    anmelden.mockReset().mockResolvedValue(undefined);
    entnehmen.mockReset().mockReturnValue(null);
    TestBed.configureTestingModule({
      providers: [
        {
          provide: FENSTER,
          useValue: { sessionStorage: speicher, location: { origin: 'x', assign: vi.fn() } },
        },
        {
          provide: AnmeldungService,
          useValue: { benutzer: () => benutzer, anmelden, fortsetzungEntnehmen: entnehmen },
        },
      ],
    });
  });

  it('erkennt nur 401 STEP_UP_NOETIG', () => {
    expect(
      istStepUp(new HttpErrorResponse({ status: 401, error: { fehlercode: 'STEP_UP_NOETIG' } })),
    ).toBe(true);
    expect(istStepUp(new HttpErrorResponse({ status: 401 }))).toBe(false);
    expect(
      istStepUp(new HttpErrorResponse({ status: 409, error: { fehlercode: 'STEP_UP_NOETIG' } })),
    ).toBe(false);
  });

  it('speichert für Statusaktionen nur Aktion, Kennungen und Codes und meldet frisch an', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    expect(fortsetzen.starten({ aktion: 'sperren', ziel: 'ziel-1', grund: 'AUSTRITT' })).toBe(true);
    const gespeichert = JSON.parse([...daten.values()][0]);
    expect(Object.keys(gespeichert).sort()).toEqual([
      'aktion',
      'benutzer',
      'erstellt',
      'grund',
      'id',
      'mandant',
      'ziel',
    ]);
    expect(anmelden).toHaveBeenCalledExactlyOnceWith(
      '/verwaltung/benutzer/ziel-1',
      true,
      gespeichert.id,
    );
  });

  it('hält Einladungsfelder nur kurzzeitig und einmalig für den geprüften Rückruf fest', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    const einladung = {
      benutzername: 'alex',
      email: 'alex@example.invalid',
      vorname: 'Alex',
      nachname: 'Beispiel',
      rolle: 'inhaber',
    };
    expect(fortsetzen.starten({ aktion: 'einladen', ziel: '' }, undefined, einladung)).toBe(true);
    const gespeichert = JSON.parse([...daten.values()][0]);
    expect(gespeichert.einladung).toEqual(einladung);
    entnehmen.mockReturnValue(gespeichert.id);
    expect(fortsetzen.uebernehmen()).toMatchObject({ aktion: 'einladen', einladung });
    expect(daten.size).toBe(0);
    entnehmen.mockReturnValue(null);
    expect(fortsetzen.uebernehmen()).toBeNull();
  });

  it('speichert keine ungültigen oder einer anderen Aktion zugeordneten Einladungsfelder', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    const einladung = {
      benutzername: 'alex',
      email: 'ungültig',
      vorname: 'Alex',
      nachname: 'Beispiel',
      rolle: 'inhaber',
    };
    expect(fortsetzen.starten({ aktion: 'einladen', ziel: '' }, undefined, einladung)).toBe(false);
    expect(fortsetzen.starten({ aktion: 'sperren', ziel: 'ziel-1' }, undefined, einladung)).toBe(
      false,
    );
    expect(daten.size).toBe(0);
    expect(anmelden).not.toHaveBeenCalled();
  });

  it('verwirft Einladungsfelder bei abgelaufener Fortsetzung sowie fremdem Akteur oder Mandant', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    const einladung = {
      benutzername: 'alex',
      email: 'alex@example.invalid',
      vorname: 'Alex',
      nachname: 'Beispiel',
      rolle: 'inhaber',
    };
    const neueKennung = () => {
      daten.clear();
      expect(fortsetzen.starten({ aktion: 'einladen', ziel: '' }, undefined, einladung)).toBe(true);
      return JSON.parse([...daten.values()][0]).id as string;
    };

    entnehmen.mockReturnValue(neueKennung());
    benutzer = { id: 'anderer', mandant: 'urinet' };
    expect(fortsetzen.uebernehmen()).toBe('ungueltig');
    expect(daten.size).toBe(0);

    benutzer = { id: 'akteur-1', mandant: 'urinet' };
    entnehmen.mockReturnValue(neueKennung());
    benutzer = { id: 'akteur-1', mandant: 'andere-firma' };
    expect(fortsetzen.uebernehmen()).toBe('ungueltig');
    expect(daten.size).toBe(0);

    benutzer = { id: 'akteur-1', mandant: 'urinet' };
    entnehmen.mockReturnValue(neueKennung());
    expect(fortsetzen.uebernehmen(Date.now() + 10 * 60 * 1000 + 1)).toBe('ungueltig');
    expect(daten.size).toBe(0);
  });

  it('verwirft alte Fortsetzungen mit der inzwischen entfernten Passkey-Option', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    expect(fortsetzen.starten({ aktion: 'zugangZuruecksetzen', ziel: 'ziel-1' })).toBe(true);
    expect(JSON.parse([...daten.values()][0]).aktion).toBe('zugangZuruecksetzen');
    daten.clear();
    daten.set(
      'archiv.benutzer.fortsetzung',
      JSON.stringify({
        id: 'f',
        benutzer: 'akteur',
        mandant: 'urinet',
        aktion: 'zugangZuruecksetzen',
        ziel: 'ziel-1',
        passkeys: true,
        erstellt: Date.now(),
      }),
    );
    entnehmen.mockReturnValue('f');
    expect(fortsetzen.uebernehmen()).toBe('ungueltig');
    expect(daten.size).toBe(0);
  });

  it('meldet einen asynchronen Fehler beim Start der Anmeldung zurück und verwirft die Fortsetzung', async () => {
    anmelden.mockRejectedValue(new Error('Anmeldung nicht möglich'));
    const beiFehler = vi.fn();
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    expect(
      fortsetzen.starten({ aktion: 'sperren', ziel: 'ziel-1', grund: 'AUSTRITT' }, beiFehler),
    ).toBe(true);
    expect(daten.size).toBe(1);
    await vi.waitFor(() => expect(beiFehler).toHaveBeenCalledTimes(1));
    expect(daten.size).toBe(0);
  });

  it('lehnt unzulässige Inhalte ab, statt sie zu speichern', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    expect(fortsetzen.starten({ aktion: 'sperren', ziel: 'x@example.org' })).toBe(false);
    expect(
      fortsetzen.starten({ aktion: 'sperren', ziel: 'ziel-1', grund: 'Max Muster, privat' }),
    ).toBe(false);
    expect(fortsetzen.starten({ aktion: 'rolle', ziel: 'ziel-1' })).toBe(false);
    expect(daten.size).toBe(0);
    expect(anmelden).not.toHaveBeenCalled();
  });

  it('übernimmt nur nach dem Rückruf mit passender Kennung, einmalig', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    fortsetzen.starten({
      aktion: 'rolle',
      ziel: 'ziel-1',
      etag: 'a'.repeat(64),
      rolle: 'mitarbeiter',
    });
    const id = JSON.parse([...daten.values()][0]).id;
    entnehmen.mockReturnValue(id);
    expect(fortsetzen.uebernehmen()).toMatchObject({
      aktion: 'rolle',
      ziel: 'ziel-1',
      rolle: 'mitarbeiter',
    });
    expect(daten.size).toBe(0);
    entnehmen.mockReturnValue(id);
    expect(fortsetzen.uebernehmen()).toBe('ungueltig');
  });

  it('ohne erfolgreichen Rückruf gibt es keine Fortsetzung, auch nicht beim Neuladen', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    fortsetzen.starten({ aktion: 'sperren', ziel: 'ziel-1' });
    expect(fortsetzen.uebernehmen()).toBeNull();
    expect(daten.size).toBe(0);
  });

  it('verwirft Fortsetzungen anderer Kennung, anderer Sitzung, anderen Mandanten und nach zehn Minuten', () => {
    const fortsetzen = TestBed.inject(BenutzerFortsetzen);
    const neu = () => {
      daten.clear();
      fortsetzen.starten({ aktion: 'entsperren', ziel: 'ziel-1' });
      return JSON.parse([...daten.values()][0]).id as string;
    };
    entnehmen.mockReturnValue('fremd');
    neu();
    expect(fortsetzen.uebernehmen()).toBe('ungueltig');
    entnehmen.mockReturnValue(neu());
    benutzer = { id: 'anderer', mandant: 'urinet' };
    expect(fortsetzen.uebernehmen()).toBe('ungueltig');
    benutzer = { id: 'akteur-1', mandant: 'urinet' };
    entnehmen.mockReturnValue(neu());
    benutzer = { id: 'akteur-1', mandant: 'andere-firma' };
    expect(fortsetzen.uebernehmen()).toBe('ungueltig');
    benutzer = { id: 'akteur-1', mandant: 'urinet' };
    entnehmen.mockReturnValue(neu());
    expect(fortsetzen.uebernehmen(Date.now() + 10 * 60 * 1000 + 1000)).toBe('ungueltig');
    entnehmen.mockReturnValue(neu());
    daten.set([...daten.keys()][0], '{kaputt');
    expect(fortsetzen.uebernehmen()).toBe('ungueltig');
  });
});
