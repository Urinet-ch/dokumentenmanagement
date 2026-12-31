import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Subject, of, throwError } from 'rxjs';
import { BenutzerverwaltungService } from '../../gemeinsam/api';
import { AnmeldungService, FENSTER } from '../../gemeinsam/anmeldung/anmeldung.service';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { BenutzerFortsetzen, BenutzerFortsetzung } from './benutzer-fortsetzung';
import { BenutzerEinladen } from './benutzer-einladen';

describe('Benutzer einladen', () => {
  const api = { apiV1BenutzerPost: vi.fn() };
  const fortsetzen = { starten: vi.fn() };

  beforeEach(() => {
    api.apiV1BenutzerPost.mockReset().mockReturnValue(of({ id: 'neuer-benutzer' }));
    fortsetzen.starten.mockReset().mockReturnValue(false);
    TestBed.configureTestingModule({
      imports: [BenutzerEinladen],
      providers: [
        { provide: BenutzerverwaltungService, useValue: api },
        { provide: BenutzerFortsetzen, useValue: fortsetzen },
      ],
    });
  });

  function starten(fortsetzung: BenutzerFortsetzung | null = null) {
    const fixture = TestBed.createComponent(BenutzerEinladen);
    fixture.componentRef.setInput('rollen', [
      { code: 'mitarbeiter', beschreibung: 'Mitarbeiter', rechte: [] },
    ]);
    fixture.componentRef.setInput('fortsetzung', fortsetzung);
    fixture.detectChanges();
    return { fixture, element: fixture.nativeElement as HTMLElement };
  }

  function ausfuellen(element: HTMLElement) {
    for (const [feld, wert] of Object.entries({
      benutzername: 'alex',
      email: 'alex@example.invalid',
      vorname: 'Alex',
      nachname: 'Beispiel',
    })) {
      const eingabe = element.querySelector<HTMLInputElement>('#einladung-' + feld)!;
      eingabe.value = wert;
      eingabe.dispatchEvent(new Event('input'));
    }
    const rolle = element.querySelector<HTMLSelectElement>('#einladung-rolle')!;
    rolle.value = 'mitarbeiter';
    rolle.dispatchEvent(new Event('change'));
  }

  it('zeigt ungültige Eingaben am Feld und sendet nichts', () => {
    const { fixture, element } = starten();
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
    expect(api.apiV1BenutzerPost).not.toHaveBeenCalled();
    expect(element.querySelector('#einladung-benutzername')?.getAttribute('aria-invalid')).toBe(
      'true',
    );
    expect(element.querySelector('#einladung-fehler-email')?.textContent).toContain(
      TEXTE.benutzerEinladen.ungueltig.email,
    );
  });

  it('sendet gültige Angaben und unterscheidet einen Vier-Augen-Antrag', () => {
    api.apiV1BenutzerPost.mockReturnValue(of({ id: 'neuer-benutzer', antragId: 'antrag' }));
    const { fixture, element } = starten();
    const ergebnis = vi.fn();
    fixture.componentInstance.abgeschlossen.subscribe(ergebnis);
    ausfuellen(element);
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    expect(api.apiV1BenutzerPost).toHaveBeenCalledExactlyOnceWith({
      benutzername: 'alex',
      email: 'alex@example.invalid',
      vorname: 'Alex',
      nachname: 'Beispiel',
      rolle: 'mitarbeiter',
    });
    expect(ergebnis).toHaveBeenCalledWith({ id: 'neuer-benutzer', antrag: true });
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.benutzerEinladen.antrag);
    expect(element.querySelector<HTMLInputElement>('#einladung-email')!.value).toBe('');
  });

  it('bestätigt die E-Mail-Einladung ohne Passwort oder Einladungslink anzuzeigen', () => {
    api.apiV1BenutzerPost.mockReturnValue(of({ id: 'neuer-benutzer' }));
    const { fixture, element } = starten();
    ausfuellen(element);
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.benutzerEinladen.erfolg);
    expect(element.querySelector('input[type="password"], a[href]')).toBeNull();
  });

  it('lässt die Einladung nach dem Verlassen der Seite fertig laufen', () => {
    const antwort = new Subject<{ id: string }>();
    api.apiV1BenutzerPost.mockReturnValue(antwort);
    const { fixture, element } = starten();
    const ergebnis = vi.fn();
    fixture.componentInstance.abgeschlossen.subscribe(ergebnis);
    ausfuellen(element);
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));

    fixture.destroy();
    expect(antwort.observed).toBe(true);
    antwort.next({ id: 'neuer-benutzer' });
    antwort.complete();
    expect(ergebnis).not.toHaveBeenCalled();
  });

  it('zeigt Befunde vom Server am Feld und erhält die Eingaben', () => {
    api.apiV1BenutzerPost.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 422,
            error: { befunde: [{ pfad: 'email', meldung: 'E-Mail-Adresse prüfen.' }] },
          }),
      ),
    );
    const { fixture, element } = starten();
    ausfuellen(element);
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
    expect(element.querySelector('#einladung-fehler-email')?.textContent).toContain(
      'E-Mail-Adresse prüfen.',
    );
    expect(element.querySelector<HTMLInputElement>('#einladung-email')!.value).toBe(
      'alex@example.invalid',
    );
  });

  it('übergibt die gültigen Formulardaten für den Step-up-Rücksprung', () => {
    api.apiV1BenutzerPost.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 401,
            error: { fehlercode: 'STEP_UP_NOETIG' },
          }),
      ),
    );
    fortsetzen.starten.mockReturnValue(true);
    const { fixture, element } = starten();
    ausfuellen(element);
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));

    expect(fortsetzen.starten).toHaveBeenCalledExactlyOnceWith(
      { aktion: 'einladen', ziel: '' },
      expect.any(Function),
      {
        benutzername: 'alex',
        email: 'alex@example.invalid',
        vorname: 'Alex',
        nachname: 'Beispiel',
        rolle: 'mitarbeiter',
      },
    );
    expect(api.apiV1BenutzerPost).toHaveBeenCalledOnce();
    fixture.destroy();
  });

  it('stellt die Einladungsfelder nach geprüftem Step-up wieder her, ohne selbst zu senden', async () => {
    const einladung = {
      benutzername: 'alex',
      email: 'alex@example.invalid',
      vorname: 'Alex',
      nachname: 'Beispiel',
      rolle: 'mitarbeiter',
    };
    const { fixture, element } = starten({
      id: 'fortsetzung-1',
      benutzer: 'akteur-1',
      mandant: 'urinet',
      aktion: 'einladen',
      ziel: '',
      erstellt: Date.now(),
      einladung,
    });
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector<HTMLInputElement>('#einladung-benutzername')!.value).toBe('alex');
    expect(element.querySelector<HTMLInputElement>('#einladung-email')!.value).toBe(
      'alex@example.invalid',
    );
    expect(element.querySelector<HTMLInputElement>('#einladung-vorname')!.value).toBe('Alex');
    expect(element.querySelector<HTMLInputElement>('#einladung-nachname')!.value).toBe('Beispiel');
    expect(element.querySelector<HTMLSelectElement>('#einladung-rolle')!.value).toBe('mitarbeiter');
    expect(element.textContent).toContain(TEXTE.benutzerFortsetzung.einladungFortgesetzt);
    expect(api.apiV1BenutzerPost).not.toHaveBeenCalled();
  });

  it('führt den Step-up-Rundlauf mit echtem Fortsetzungsdienst aus und sendet nach Rückkehr nicht automatisch', async () => {
    const daten = new Map<string, string>();
    let rueckrufKennung: string | null = null;
    const fenster = {
      sessionStorage: {
        getItem: (key: string) => daten.get(key) ?? null,
        setItem: (key: string, value: string) => void daten.set(key, value),
        removeItem: (key: string) => void daten.delete(key),
      },
      location: { origin: 'https://archiv.test', assign: vi.fn() },
    };
    const anmeldung = {
      benutzer: () => ({ id: 'akteur-1', mandant: 'urinet' }),
      anmelden: vi.fn((_ziel: string, _neu: boolean, id: string) => {
        rueckrufKennung = id;
        return Promise.resolve();
      }),
      fortsetzungEntnehmen: vi.fn(() => rueckrufKennung),
    };
    TestBed.overrideProvider(FENSTER, { useValue: fenster });
    TestBed.overrideProvider(AnmeldungService, { useValue: anmeldung });
    TestBed.overrideProvider(BenutzerFortsetzen, {
      useFactory: () => new BenutzerFortsetzen(),
    });
    api.apiV1BenutzerPost.mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 401, error: { fehlercode: 'STEP_UP_NOETIG' } })),
    );

    const fortsetzungDienst = TestBed.inject(BenutzerFortsetzen);
    const { fixture, element } = starten();
    ausfuellen(element);
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));

    expect(daten.has('archiv.benutzer.fortsetzung')).toBe(true);
    expect(anmeldung.anmelden).toHaveBeenCalledOnce();
    const fortsetzung = fortsetzungDienst.uebernehmen();
    expect(fortsetzung).toMatchObject({
      aktion: 'einladen',
      einladung: {
        benutzername: 'alex',
        email: 'alex@example.invalid',
        vorname: 'Alex',
        nachname: 'Beispiel',
        rolle: 'mitarbeiter',
      },
    });
    expect(daten.has('archiv.benutzer.fortsetzung')).toBe(false);

    fixture.componentRef.setInput('fortsetzung', fortsetzung);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector<HTMLInputElement>('#einladung-email')!.value).toBe('alex@example.invalid');
    expect(element.querySelector<HTMLSelectElement>('#einladung-rolle')!.value).toBe('mitarbeiter');
    expect(api.apiV1BenutzerPost).toHaveBeenCalledOnce();
    fixture.destroy();
  });

  it('zeigt bei 502 und unklarem Einladungsergebnis den Prüfhinweis statt eines stillen Rücksprungs', () => {
    api.apiV1BenutzerPost.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 502,
            error: { fehlercode: 'IDENTITAETSDIENST_FEHLER' },
          }),
      ),
    );
    const { fixture, element } = starten();
    ausfuellen(element);
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(
      TEXTE.benutzerAktionsfehler.identitaetsdienstFehler,
    );
    expect(fortsetzen.starten).not.toHaveBeenCalled();
  });
});
