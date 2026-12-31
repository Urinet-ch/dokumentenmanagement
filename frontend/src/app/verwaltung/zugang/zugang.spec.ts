import { HttpErrorResponse, HttpHeaders, HttpResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { VerwaltungService, ZugangEinstellung } from '../../gemeinsam/api';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { MandantFunktionen } from '../../gemeinsam/mandant-funktionen';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { Zugang } from './zugang';

describe('Zugang', () => {
  const stand: ZugangEinstellung = { nurTailnet: false, ausnahmeWebseiten: true };
  const etag = '"1"';
  const api = {
    apiV1VerwaltungZugangGet: vi.fn(),
    apiV1VerwaltungZugangPut: vi.fn(),
  };
  const anmeldung = {
    benutzer: vi.fn(() => ({ id: 'inhaber-id', mandant: 'urinet', rolle: 'inhaber' })),
    fortsetzungEntnehmen: vi.fn(),
    anmelden: vi.fn().mockResolvedValue(undefined),
  };
  const dialogs: Subject<boolean | undefined>[] = [];
  const dialog = {
    open: vi.fn((_component: unknown, _config?: { data?: unknown }) => {
      const ergebnis = new Subject<boolean | undefined>();
      dialogs.push(ergebnis);
      return { afterClosed: () => ergebnis.asObservable() };
    }),
  };

  function antwort(body: ZugangEinstellung = stand, antwortEtag = etag) {
    return new HttpResponse({ body, headers: new HttpHeaders({ ETag: antwortEtag }) });
  }

  function starten(fortsetzung: string | null = null) {
    anmeldung.fortsetzungEntnehmen.mockReturnValue(fortsetzung);
    TestBed.configureTestingModule({
      imports: [Zugang],
      providers: [
        provideRouter([]),
        { provide: VerwaltungService, useValue: api },
        { provide: AnmeldungService, useValue: anmeldung },
        { provide: MandantFunktionen, useValue: { darfZugang: () => true } },
        { provide: MatDialog, useValue: dialog },
      ],
    });
    TestBed.overrideProvider(MatDialog, { useValue: dialog });
    return TestBed.createComponent(Zugang);
  }

  function schalterKlicken(fixture: ReturnType<typeof starten>, index = 0) {
    const element = fixture.nativeElement as HTMLElement;
    element.querySelectorAll<HTMLInputElement>('mat-checkbox input')[index].click();
    fixture.detectChanges();
  }

  beforeEach(() => {
    api.apiV1VerwaltungZugangGet.mockReset().mockReturnValue(of(antwort()));
    api.apiV1VerwaltungZugangPut.mockReset();
    anmeldung.fortsetzungEntnehmen.mockReset().mockReturnValue(null);
    anmeldung.anmelden.mockReset().mockResolvedValue(undefined);
    anmeldung.benutzer.mockReturnValue({ id: 'inhaber-id', mandant: 'urinet', rolle: 'inhaber' });
    dialog.open.mockClear();
    dialogs.length = 0;
  });

  it('zeigt die Einschaltfolgen und lässt eine Änderung ohne Bestätigung unverändert', () => {
    const fixture = starten();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(TEXTE.zugang.ausgeschaltet);
    expect(element.textContent).toContain(TEXTE.zugang.ausnahmeWebseiten);

    schalterKlicken(fixture);
    element.querySelector<HTMLButtonElement>('button[mat-flat-button]')!.click();
    fixture.detectChanges();
    expect(dialog.open).toHaveBeenCalledOnce();
    expect(dialog.open.mock.calls[0][1]?.data).toEqual({
      aenderung: 'einschalten',
      ausnahmeWebseiten: true,
      ausnahmeGeaendert: false,
    });

    dialogs[0].next(false);
    expect(api.apiV1VerwaltungZugangPut).not.toHaveBeenCalled();
  });

  it('zeigt beim Ausschalten einen eigenen Bestätigungstext', () => {
    api.apiV1VerwaltungZugangGet.mockReturnValueOnce(
      of(antwort({ nurTailnet: true, ausnahmeWebseiten: true })),
    );
    const fixture = starten();
    fixture.detectChanges();
    schalterKlicken(fixture);
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLButtonElement>('button[mat-flat-button]')!
      .click();
    fixture.detectChanges();

    expect(dialog.open.mock.calls[0][1]?.data).toEqual({
      aenderung: 'ausschalten',
      ausnahmeWebseiten: true,
      ausnahmeGeaendert: false,
    });
  });

  it('lässt die bestätigte Zugangseinstellung nach dem Verlassen fertig speichern', () => {
    const ausstehend = new Subject<HttpResponse<ZugangEinstellung>>();
    api.apiV1VerwaltungZugangPut.mockReturnValue(ausstehend);
    const fixture = starten();
    fixture.detectChanges();
    schalterKlicken(fixture);
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLButtonElement>('button[mat-flat-button]')!
      .click();
    fixture.detectChanges();
    dialogs[0].next(true);

    fixture.destroy();
    expect(ausstehend.observed).toBe(true);
    ausstehend.next(antwort({ nurTailnet: true, ausnahmeWebseiten: true }, '"2"'));
    ausstehend.complete();
    expect(api.apiV1VerwaltungZugangGet).toHaveBeenCalledTimes(1);
  });

  it('zeigt bei alleiniger Änderung der Webseiten-Ausnahme deren Folgen', () => {
    const fixture = starten();
    fixture.detectChanges();
    schalterKlicken(fixture, 1);
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLButtonElement>('button[mat-flat-button]')!
      .click();
    fixture.detectChanges();

    expect(dialog.open.mock.calls[0][1]?.data).toEqual({
      aenderung: 'ausnahme',
      ausnahmeWebseiten: false,
      ausnahmeGeaendert: true,
    });
  });

  it('behält nach HTTP 412 die Versionsmeldung nach dem Neuladen bei', () => {
    api.apiV1VerwaltungZugangGet
      .mockReturnValueOnce(of(antwort()))
      .mockReturnValueOnce(of(antwort(stand, '"2"')));
    const fixture = starten();
    fixture.detectChanges();
    schalterKlicken(fixture);
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLButtonElement>('button[mat-flat-button]')!
      .click();
    fixture.detectChanges();
    api.apiV1VerwaltungZugangPut.mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 412 })),
    );

    dialogs[0].next(true);
    fixture.detectChanges();

    expect(api.apiV1VerwaltungZugangGet).toHaveBeenCalledTimes(2);
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      TEXTE.zugang.fehlerVersion,
    );
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      TEXTE.zugang.ausgeschaltet,
    );
  });

  it('zeigt für HTTP 428 die fehlende Versionsangabe', () => {
    const fixture = starten();
    fixture.detectChanges();
    schalterKlicken(fixture);
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLButtonElement>('button[mat-flat-button]')!
      .click();
    fixture.detectChanges();
    api.apiV1VerwaltungZugangPut.mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 428 })),
    );

    dialogs[0].next(true);
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      TEXTE.zugang.fehlerVersionFehlt,
    );
  });

  it('verlangt Step-up und öffnet die Bestätigung nach der Rückkehr mit unveränderter Auswahl erneut', () => {
    const erste = starten();
    erste.detectChanges();
    schalterKlicken(erste);
    (erste.nativeElement as HTMLElement)
      .querySelector<HTMLButtonElement>('button[mat-flat-button]')!
      .click();
    erste.detectChanges();
    api.apiV1VerwaltungZugangPut.mockReturnValueOnce(
      throwError(
        () =>
          new HttpErrorResponse({ status: 403, error: { fehlercode: 'ZWEITER_FAKTOR_NOETIG' } }),
      ),
    );
    dialogs[0].next(true);
    erste.detectChanges();
    expect(api.apiV1VerwaltungZugangPut).toHaveBeenCalledWith(
      { nurTailnet: true, ausnahmeWebseiten: true, bestaetigt: true },
      etag,
      'response',
      false,
      { transferCache: false },
    );
    expect(anmeldung.anmelden).toHaveBeenCalledOnce();
    expect(anmeldung.anmelden.mock.calls[0]).toMatchObject([
      '/verwaltung/einstellungen/zugang',
      true,
      expect.any(String),
      '2',
    ]);
    const fortsetzung = anmeldung.anmelden.mock.calls[0][2];
    if (typeof fortsetzung !== 'string') {
      throw new Error('Die Passkey-Anmeldung erhielt keine Fortsetzung.');
    }
    expect(JSON.parse(fortsetzung)).toMatchObject({
      typ: 'zugang',
      benutzer: 'inhaber-id',
      mandant: 'urinet',
      etag,
      nurTailnet: true,
      ausnahmeWebseiten: true,
    });

    erste.destroy();
    TestBed.resetTestingModule();
    const zweite = starten(fortsetzung);
    zweite.detectChanges();
    expect(dialogs).toHaveLength(2);
    expect(dialog.open.mock.calls[1][1]?.data).toEqual({
      aenderung: 'einschalten',
      ausnahmeWebseiten: true,
      ausnahmeGeaendert: false,
    });
    api.apiV1VerwaltungZugangPut.mockReturnValueOnce(
      of(antwort({ nurTailnet: true, ausnahmeWebseiten: true }, '"2"')),
    );
    dialogs[1].next(true);
    zweite.detectChanges();
    expect(api.apiV1VerwaltungZugangPut).toHaveBeenCalledTimes(2);
    expect(api.apiV1VerwaltungZugangPut.mock.calls[1][1]).toBe(etag);
  });

  it('speichert nach Step-up nicht, wenn sich die Einstellung zwischenzeitlich geändert hat', () => {
    const fortsetzung = JSON.stringify({
      typ: 'zugang',
      benutzer: 'inhaber-id',
      mandant: 'urinet',
      etag,
      nurTailnet: true,
      ausnahmeWebseiten: true,
      erstellt: Date.now(),
    });
    api.apiV1VerwaltungZugangGet.mockReturnValue(of(antwort(stand, '"2"')));
    const fixture = starten(fortsetzung);
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      TEXTE.zugang.fehlerVersion,
    );
    expect(dialog.open).not.toHaveBeenCalled();
    expect(api.apiV1VerwaltungZugangPut).not.toHaveBeenCalled();
  });
});
