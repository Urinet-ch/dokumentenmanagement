import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Subject, of, throwError } from 'rxjs';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import {
  AktiveJahresfreigabeDto,
  BenutzerAnsicht,
  BenutzerverwaltungService,
  SteuerunterlagenService,
} from '../../gemeinsam/api';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { Jahresfreigaben } from './jahresfreigaben';

const TREUHAENDER: BenutzerAnsicht = {
  id: 'treu-1',
  vorname: 'Aline',
  nachname: 'Muster',
  rollen: new Set(['TREUHAENDER']),
  status: 'AKTIV',
};
const EINLADUNG: BenutzerAnsicht = {
  id: 'treu-einladung',
  vorname: 'Beni',
  nachname: 'Beispiel',
  rollen: new Set(['TREUHAENDER']),
  status: 'EINGELADEN',
};
const MITARBEITER: BenutzerAnsicht = {
  id: 'frueher-treu',
  vorname: 'Alex',
  nachname: 'Beispiel',
  rollen: new Set(['MITARBEITER']),
  status: 'AKTIV',
};
const FREIGABE: AktiveJahresfreigabeDto = {
  treuhaenderId: 'treu-1',
  jahr: 2099,
  freigegebenAm: '2026-01-10T10:00:00Z',
};

const anmeldung = { darf: vi.fn() };
const benutzerApi = { apiV1BenutzerGet: vi.fn() };
const steuerApi = {
  apiV1SteuerJahresfreigabenGet: vi.fn(),
  apiV1SteuerJahresfreigabenPost: vi.fn(),
  apiV1SteuerJahresfreigabenJahrTreuhaenderIdWiderrufenPost: vi.fn(),
};

describe('Freigaben für den Treuhänder (Spec 11, Aufgabe 35.4)', () => {
  let fixture: ComponentFixture<Jahresfreigaben>;
  let element: HTMLElement;

  beforeEach(() => {
    anmeldung.darf.mockReset().mockReturnValue(true);
    benutzerApi.apiV1BenutzerGet.mockReset().mockReturnValue(of([TREUHAENDER, EINLADUNG]));
    steuerApi.apiV1SteuerJahresfreigabenGet.mockReset().mockReturnValue(of([]));
    steuerApi.apiV1SteuerJahresfreigabenPost.mockReset().mockReturnValue(of(undefined));
    steuerApi.apiV1SteuerJahresfreigabenJahrTreuhaenderIdWiderrufenPost
      .mockReset()
      .mockReturnValue(of(undefined));
    TestBed.configureTestingModule({
      imports: [Jahresfreigaben],
      providers: [
        { provide: AnmeldungService, useValue: anmeldung },
        { provide: BenutzerverwaltungService, useValue: benutzerApi },
        { provide: SteuerunterlagenService, useValue: steuerApi },
      ],
    });
  });

  afterEach(() => {
    TestBed.resetTestingModule();
    vi.restoreAllMocks();
  });

  async function starten(): Promise<void> {
    fixture = TestBed.createComponent(Jahresfreigaben);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function knopf(text: string): HTMLButtonElement {
    return [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (button) => button.textContent?.trim() === text,
    )!;
  }

  function jahrEingeben(wert: string): void {
    const feld = element.querySelector<HTMLInputElement>('#jahresfreigabe-jahr-treu-1')!;
    feld.value = wert;
    feld.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
  }

  it('fragt bei fehlendem A37 keine Benutzer ab und zeigt den Zustand ohne Berechtigung', async () => {
    anmeldung.darf.mockReturnValue(false);
    await starten();

    expect(benutzerApi.apiV1BenutzerGet).not.toHaveBeenCalled();
    expect(steuerApi.apiV1SteuerJahresfreigabenGet).not.toHaveBeenCalled();
    expect(element.textContent).toContain(TEXTE.jahresfreigaben.keineBerechtigung);
    expect(element.querySelector('section[aria-labelledby="jahresfreigaben-titel"]')).toBeNull();
  });

  it.each([
    ['inhaber', true],
    ['mitarbeiter', false],
    ['treuhaender', false],
    ['geschaeftsstelle', false],
  ])('zeigt die Karte für Rolle %s nur mit A37', async (_rolle, hatA37) => {
    anmeldung.darf.mockImplementation((recht: string) => recht === 'A37' && hatA37);
    await starten();

    expect(element.querySelector('section[aria-labelledby="jahresfreigaben-titel"]') !== null).toBe(
      hatA37,
    );
    expect(benutzerApi.apiV1BenutzerGet).toHaveBeenCalledTimes(hatA37 ? 1 : 0);
    expect(steuerApi.apiV1SteuerJahresfreigabenGet).toHaveBeenCalledTimes(hatA37 ? 1 : 0);
  });

  it('zeigt alle Treuhänder und lässt eine offene Einladung ohne Freigabemöglichkeit stehen', async () => {
    await starten();

    expect(benutzerApi.apiV1BenutzerGet).toHaveBeenCalledWith(
      50,
      undefined,
      undefined,
      0,
      'body',
      false,
      { transferCache: false },
    );
    expect(element.querySelector('[data-test=jahresfreigaben]')?.textContent).toContain(
      'Aline Muster',
    );
    expect(element.textContent).toContain('Beni Beispiel');
    expect(element.textContent).toContain(TEXTE.jahresfreigaben.einladungOffen);
    expect(element.textContent).toContain(TEXTE.jahresfreigaben.keineJahre);
    const einladung = [...element.querySelectorAll('li.karte')].find((karte) =>
      karte.textContent?.includes('Beni Beispiel'),
    )!;
    expect(einladung.querySelector('input')).toBeNull();
    expect(einladung.querySelector('button')).toBeNull();
    expect(element.textContent).not.toContain('werden hier nicht angezeigt');
  });

  it('lädt weitere Benutzerseiten, bevor die Treuhänderliste als leer gilt', async () => {
    benutzerApi.apiV1BenutzerGet
      .mockReturnValueOnce(
        of(
          Array.from({ length: 50 }, (_, index) => ({
            id: `mitarbeiter-${index}`,
            rollen: new Set(['MITARBEITER']),
            status: 'AKTIV',
          })),
        ),
      )
      .mockReturnValueOnce(of([TREUHAENDER]));
    await starten();

    expect(benutzerApi.apiV1BenutzerGet).toHaveBeenCalledTimes(2);
    expect(steuerApi.apiV1SteuerJahresfreigabenGet).toHaveBeenCalledOnce();
    expect(benutzerApi.apiV1BenutzerGet).toHaveBeenLastCalledWith(
      50,
      undefined,
      undefined,
      1,
      'body',
      false,
      { transferCache: false },
    );
    expect(element.textContent).toContain('Aline Muster');
  });

  it('zeigt einen getrennten Leerzustand, wenn keine Treuhänder vorhanden sind', async () => {
    benutzerApi.apiV1BenutzerGet.mockReturnValue(
      of([
        {
          id: 'mitarbeiter',
          rollen: new Set(['MITARBEITER']),
          status: 'AKTIV',
        },
      ]),
    );
    await starten();

    expect(element.querySelector('.leer')?.textContent).toContain(
      TEXTE.jahresfreigaben.keineTreuhaender,
    );
  });

  it('erteilt erst nach einer Rückfrage und lädt danach den Benutzerstand neu', async () => {
    const bestaetigen = vi.spyOn(window, 'confirm').mockReturnValue(true);
    await starten();
    jahrEingeben('2098');
    expect(knopf(TEXTE.jahresfreigaben.erteilen).disabled).toBe(false);
    knopf(TEXTE.jahresfreigaben.erteilen).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(bestaetigen).toHaveBeenCalledOnce();
    expect(bestaetigen.mock.calls[0][0]).toContain('Aline Muster');
    expect(bestaetigen.mock.calls[0][0]).toContain('2098');
    expect(bestaetigen.mock.calls[0][0]).toContain('keine Schreibrechte');
    expect(steuerApi.apiV1SteuerJahresfreigabenPost).toHaveBeenCalledOnce();
    expect(steuerApi.apiV1SteuerJahresfreigabenPost).toHaveBeenCalledWith({
      jahr: 2098,
      treuhaenderId: 'treu-1',
    });
    expect(benutzerApi.apiV1BenutzerGet).toHaveBeenCalledTimes(2);
    expect(steuerApi.apiV1SteuerJahresfreigabenGet).toHaveBeenCalledTimes(2);
    expect(element.textContent).toContain(
      TEXTE.jahresfreigaben.erfolgreich('erteilen', 'Aline Muster', 2098),
    );
  });

  it('widerruft nach eigener Rückfrage und nennt Person, Jahr und Folgen', async () => {
    const bestaetigen = vi.spyOn(window, 'confirm').mockReturnValue(true);
    steuerApi.apiV1SteuerJahresfreigabenGet
      .mockReturnValueOnce(of([FREIGABE]))
      .mockReturnValueOnce(of([]));
    await starten();
    knopf(TEXTE.jahresfreigaben.widerrufenJahr(2099)).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(bestaetigen.mock.calls[0][0]).toContain('Aline Muster');
    expect(bestaetigen.mock.calls[0][0]).toContain('2099');
    expect(bestaetigen.mock.calls[0][0]).toContain('verliert die Person den Zugriff');
    expect(
      steuerApi.apiV1SteuerJahresfreigabenJahrTreuhaenderIdWiderrufenPost,
    ).toHaveBeenCalledWith(2099, 'treu-1');
    expect(benutzerApi.apiV1BenutzerGet).toHaveBeenCalledTimes(2);
    expect(steuerApi.apiV1SteuerJahresfreigabenGet).toHaveBeenCalledTimes(2);
    expect(element.querySelector('.jahresfreigabe')).toBeNull();
  });

  it.each(['GESPERRT', 'DEAKTIVIERT'])(
    'erlaubt bei einem Treuhänder im Status %s nur den Widerruf',
    async (status) => {
      benutzerApi.apiV1BenutzerGet.mockReturnValue(of([{ ...TREUHAENDER, status }]));
      steuerApi.apiV1SteuerJahresfreigabenGet.mockReturnValue(of([FREIGABE]));
      vi.spyOn(window, 'confirm').mockReturnValue(true);
      await starten();

      expect(knopf(TEXTE.jahresfreigaben.erteilen)).toBeUndefined();
      expect(element.textContent).toContain(TEXTE.jahresfreigaben.nichtFreigabefaehig);
      knopf(TEXTE.jahresfreigaben.widerrufenJahr(2099)).click();
      await fixture.whenStable();

      expect(
        steuerApi.apiV1SteuerJahresfreigabenJahrTreuhaenderIdWiderrufenPost,
      ).toHaveBeenCalledWith(2099, 'treu-1');
      expect(steuerApi.apiV1SteuerJahresfreigabenPost).not.toHaveBeenCalled();
    },
  );

  it('bricht bei abgelehnter Rückfrage ohne Schreibanfrage ab', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(false);
    await starten();
    jahrEingeben('2098');
    knopf(TEXTE.jahresfreigaben.erteilen).click();
    fixture.detectChanges();

    expect(steuerApi.apiV1SteuerJahresfreigabenPost).not.toHaveBeenCalled();
    expect(benutzerApi.apiV1BenutzerGet).toHaveBeenCalledOnce();
  });

  it('meldet einen Serverfehler verständlich und erlaubt einen erneuten Versuch', async () => {
    steuerApi.apiV1SteuerJahresfreigabenPost.mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 503 })),
    );
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    await starten();
    jahrEingeben('2098');
    knopf(TEXTE.jahresfreigaben.erteilen).click();
    fixture.detectChanges();

    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.httpFehler.server);
    expect(knopf(TEXTE.jahresfreigaben.erneut).disabled).toBe(false);
    knopf(TEXTE.jahresfreigaben.erneut).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(knopf(TEXTE.jahresfreigaben.erteilen).disabled).toBe(false);
  });

  it('sperrt beide Aktionen während eines Schreibvorgangs und verhindert doppelte Anfragen', async () => {
    const schreibantwort = new Subject<void>();
    steuerApi.apiV1SteuerJahresfreigabenPost.mockReturnValue(schreibantwort);
    steuerApi.apiV1SteuerJahresfreigabenGet.mockReturnValue(of([FREIGABE]));
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    await starten();
    jahrEingeben('2098');
    knopf(TEXTE.jahresfreigaben.erteilen).click();
    fixture.detectChanges();

    expect(knopf(TEXTE.jahresfreigaben.erteilen).disabled).toBe(true);
    expect(knopf(TEXTE.jahresfreigaben.widerrufenJahr(2099)).disabled).toBe(true);
    expect(steuerApi.apiV1SteuerJahresfreigabenPost).toHaveBeenCalledOnce();
    schreibantwort.next();
    schreibantwort.complete();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(benutzerApi.apiV1BenutzerGet).toHaveBeenCalledTimes(2);
    expect(steuerApi.apiV1SteuerJahresfreigabenGet).toHaveBeenCalledTimes(2);
  });

  it('zeigt den Ladezustand, solange die Serverabfrage offen ist', async () => {
    benutzerApi.apiV1BenutzerGet.mockReturnValue(new Subject<BenutzerAnsicht[]>());
    await starten();

    expect(element.querySelector('mat-progress-bar')).not.toBeNull();
    expect(element.textContent).toContain(TEXTE.jahresfreigaben.laden);
  });

  it('zeigt Ladefehler getrennt vom Leerzustand und kann erneut laden', async () => {
    benutzerApi.apiV1BenutzerGet.mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 503 })),
    );
    await starten();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.httpFehler.server);
    expect(element.querySelector('.leer')).toBeNull();

    benutzerApi.apiV1BenutzerGet.mockReturnValueOnce(of([TREUHAENDER]));
    knopf(TEXTE.jahresfreigaben.erneut).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.textContent).toContain('Aline Muster');
  });

  it('zeigt aktive Jahre mit Freigabezeitpunkt und Widerruf für Personen ohne Treuhänderrolle', async () => {
    benutzerApi.apiV1BenutzerGet.mockReturnValue(of([MITARBEITER]));
    steuerApi.apiV1SteuerJahresfreigabenGet.mockReturnValue(
      of([{ ...FREIGABE, treuhaenderId: 'frueher-treu' }]),
    );
    await starten();

    const eintrag = element.querySelector('[data-test=jahresfreigaben] li.karte')!;
    expect(element.textContent).toContain('Alex Beispiel');
    expect(eintrag.querySelector('h3')?.textContent).toContain('ID: frueher-treu');
    expect(eintrag.textContent).toContain('Steuerjahr 2099');
    expect(eintrag.textContent).toContain('Freigegeben am 10.01.2026 11:00');
    expect(eintrag.querySelector('input')).toBeNull();
    expect(eintrag.querySelectorAll('button')).toHaveLength(1);
    expect(eintrag.querySelector('button')?.getAttribute('aria-label')).toBe(
      TEXTE.jahresfreigaben.widerrufenJahrZiel('Alex Beispiel (ID: frueher-treu)', 2099),
    );
    expect(eintrag.querySelector('button')?.getAttribute('aria-label')).toContain(
      TEXTE.jahresfreigaben.widerrufenJahr(2099),
    );
  });

  it('unterscheidet mehrere unbekannte Personen über die sichtbare ID und den Widerrufsnamen', async () => {
    benutzerApi.apiV1BenutzerGet.mockReturnValue(of([]));
    steuerApi.apiV1SteuerJahresfreigabenGet.mockReturnValue(
      of([
        { ...FREIGABE, treuhaenderId: 'unbekannt-1' },
        { ...FREIGABE, treuhaenderId: 'unbekannt-2' },
      ]),
    );
    await starten();

    expect(element.textContent).toContain(TEXTE.jahresfreigaben.unbekanntePerson);
    expect(element.textContent).toContain('ID: unbekannt-1');
    expect(element.textContent).toContain('ID: unbekannt-2');
    expect(element.textContent).toContain('Steuerjahr 2099');
    const widerrufNamen = [
      ...element.querySelectorAll<HTMLButtonElement>('.jahresfreigabe button'),
    ].map((button) => button.getAttribute('aria-label'));
    expect(widerrufNamen).toEqual([
      TEXTE.jahresfreigaben.widerrufenJahrZiel(
        'Nicht mehr zugeordnete Person (ID: unbekannt-1)',
        2099,
      ),
      TEXTE.jahresfreigaben.widerrufenJahrZiel(
        'Nicht mehr zugeordnete Person (ID: unbekannt-2)',
        2099,
      ),
    ]);
  });

  it('zeigt einen Fehler statt eines Leerzustands, wenn die Freigabeliste nicht lädt', async () => {
    benutzerApi.apiV1BenutzerGet.mockReturnValue(of([]));
    steuerApi.apiV1SteuerJahresfreigabenGet
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 503 })))
      .mockReturnValueOnce(of([]));
    await starten();

    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.httpFehler.server);
    expect(element.querySelector('.leer')).toBeNull();
    expect(element.querySelector('[data-test=jahresfreigaben]')).toBeNull();
    knopf(TEXTE.jahresfreigaben.erneut).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(steuerApi.apiV1SteuerJahresfreigabenGet).toHaveBeenCalledTimes(2);
    expect(element.querySelector('.leer')?.textContent).toContain(
      TEXTE.jahresfreigaben.keineTreuhaender,
    );
  });
});
