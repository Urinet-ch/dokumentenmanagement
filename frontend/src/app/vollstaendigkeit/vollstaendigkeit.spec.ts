import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { BASE_PATH } from '../gemeinsam/api/variables';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { VollstaendigkeitSeite } from './vollstaendigkeit';

const SCHLUESSEL = 'a'.repeat(64);
const BERICHT = {
  geschaeftsjahr: 2026,
  bestand: { quellenOffen: 1, eingangskorbSichtbar: 0, eingangskorbVollstaendigEinsehbar: true, stapelAngehalten: 0 },
  vollstaendig: false,
  nichtVollstaendigGeprueft: false,
  kategorien: [{
    regel: 'testregel', art: 'TEST', luecken: [
      { schluessel: SCHLUESSEL, gruppe: null, wert: '2026-01', begruendung: null },
    ],
  }],
};

describe('Vollständigkeitsseite', () => {
  let fixture: ComponentFixture<VollstaendigkeitSeite>;
  let http: HttpTestingController;
  let element: HTMLElement;

  beforeEach(() => {
    vi.useFakeTimers({ now: new Date('2026-11-14T10:00:00Z'), toFake: ['Date'] });
  });

  function starten(rolle: 'inhaber' | 'treuhaender', erwartetesJahr?: string): void {
    TestBed.configureTestingModule({
      imports: [VollstaendigkeitSeite],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: BASE_PATH, useValue: '' },
        { provide: AnmeldungService, useValue: { darf: () => rolle === 'inhaber' } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(VollstaendigkeitSeite);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    const anfrage = http.expectOne((req) => req.url === '/api/v1/vollstaendigkeit');
    if (erwartetesJahr) {
      expect(anfrage.request.params.get('geschaeftsjahr')).toBe(erwartetesJahr);
    }
    anfrage.flush(BERICHT);
    fixture.detectChanges();
  }

  function knopf(text: string): HTMLButtonElement {
    const gefunden = [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === text);
    expect(gefunden).toBeDefined();
    return gefunden!;
  }

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  it('zeigt Laden, Leer, Fehler und ermöglicht den erneuten Abruf', () => {
    TestBed.configureTestingModule({
      imports: [VollstaendigkeitSeite],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: BASE_PATH, useValue: '' },
        { provide: AnmeldungService, useValue: { darf: () => true } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(VollstaendigkeitSeite);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    expect(element.querySelector(`mat-progress-bar[aria-label="${TEXTE.vollstaendigkeit.laden}"]`)).not.toBeNull();
    http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit')
      .flush({ ...BERICHT, kategorien: [] });
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.vollstaendigkeit.keineRegeln);

    knopf(TEXTE.vollstaendigkeit.anzeigen).click();
    http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.vollstaendigkeit.ladeFehler);

    knopf(TEXTE.vollstaendigkeit.anzeigen).click();
    http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit')
      .flush({ ...BERICHT, kategorien: [] });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')).toBeNull();
    expect(element.textContent).toContain(TEXTE.vollstaendigkeit.keineRegeln);
  });

  it('verwirft eine vorherige Anfrage, wenn ein anderes Geschäftsjahr geladen wird', () => {
    TestBed.configureTestingModule({
      imports: [VollstaendigkeitSeite],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: BASE_PATH, useValue: '' },
        { provide: AnmeldungService, useValue: { darf: () => true } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(VollstaendigkeitSeite);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    const vorher = http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit');

    const jahr = element.querySelector<HTMLInputElement>('#geschaeftsjahr')!;
    jahr.value = '2025';
    jahr.dispatchEvent(new Event('input'));
    knopf(TEXTE.vollstaendigkeit.anzeigen).click();
    expect(vorher.cancelled).toBe(true);
    http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit')
      .flush({
        ...BERICHT,
        geschaeftsjahr: 2025,
        kategorien: [{
          ...BERICHT.kategorien[0],
          luecken: [{ ...BERICHT.kategorien[0].luecken[0], wert: '2025-01' }],
        }],
      });
    fixture.detectChanges();
    expect(element.querySelector<HTMLInputElement>('#geschaeftsjahr')?.value).toBe('2025');
    expect(element.textContent).toContain('2025-01');
    expect(element.textContent).not.toContain('2026-01');
  });

  it.each([
    ['2026-12-31T22:30:00Z', '2026'],
    ['2026-12-31T23:30:00Z', '2027'],
    ['2027-01-01T00:30:00Z', '2027'],
  ])('setzt das Geschäftsjahr zur Zürcher Zeit (%s)', (zeitpunkt, jahr) => {
    vi.useFakeTimers({ now: new Date(zeitpunkt), toFake: ['Date'] });
    try {
      starten('inhaber', jahr);
    } finally {
      vi.useRealTimers();
    }
  });

  it('zeigt den Bericht lesend ohne Bearbeitungsaktionen', () => {
    starten('treuhaender');
    expect(element.textContent).toContain('2026-01');
    expect(element.textContent).toContain(TEXTE.vollstaendigkeit.unvollstaendig);
    expect(element.textContent).not.toContain(TEXTE.vollstaendigkeit.begruenden);
  });

  it('speichert eine Begründung und lädt den Bericht neu', () => {
    starten('inhaber');
    knopf(TEXTE.vollstaendigkeit.begruenden).click();
    fixture.detectChanges();
    const text = element.querySelector('textarea')!;
    text.value = 'Synthetischer Grund';
    text.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    knopf(TEXTE.vollstaendigkeit.speichern).click();
    const schreiben = http.expectOne(`/api/v1/vollstaendigkeit/testregel/2026/luecken/${SCHLUESSEL}`);
    expect(schreiben.request.method).toBe('PUT');
    expect(schreiben.request.body).toEqual({ text: 'Synthetischer Grund' });
    schreiben.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit').flush(BERICHT);
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.vollstaendigkeit.gespeichert);
  });

  it('lässt eine Begründung nach dem Verlassen fertig speichern, ohne die neue Ansicht zu ändern', () => {
    starten('inhaber');
    knopf(TEXTE.vollstaendigkeit.begruenden).click();
    fixture.detectChanges();
    const text = element.querySelector('textarea')!;
    text.value = 'Synthetischer Grund';
    text.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    knopf(TEXTE.vollstaendigkeit.speichern).click();
    const schreiben = http.expectOne(`/api/v1/vollstaendigkeit/testregel/2026/luecken/${SCHLUESSEL}`);

    fixture.destroy();
    expect(schreiben.cancelled).toBe(false);
    fixture = TestBed.createComponent(VollstaendigkeitSeite);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit').flush(BERICHT);
    schreiben.flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();

    expect(element.textContent).not.toContain(TEXTE.vollstaendigkeit.gespeichert);
  });

  it('zieht eine Begründung erst nach Bestätigung zurück', () => {
    starten('inhaber');
    knopf(TEXTE.vollstaendigkeit.anzeigen).click();
    const begruendet = structuredClone(BERICHT);
    const luecke = begruendet.kategorien[0].luecken[0] as {
      schluessel: string; gruppe: null; wert: string; begruendung: { text: string; benutzer: string; zeit: string } | null;
    };
    luecke.begruendung = { text: 'Grund', benutzer: 'test', zeit: '2026-01-01T00:00:00Z' };
    http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit').flush(begruendet);
    fixture.detectChanges();
    knopf(TEXTE.vollstaendigkeit.zurueckziehen).click();
    fixture.detectChanges();
    http.expectNone(`/api/v1/vollstaendigkeit/testregel/2026/luecken/${SCHLUESSEL}`);
    knopf(TEXTE.vollstaendigkeit.bestaetigen).click();
    const loeschen = http.expectOne(`/api/v1/vollstaendigkeit/testregel/2026/luecken/${SCHLUESSEL}`);
    expect(loeschen.request.method).toBe('DELETE');
    loeschen.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit').flush(BERICHT);
  });

  it('fragt das gewählte Jahr ab und meldet Ladefehler', () => {
    starten('inhaber');
    const jahr = element.querySelector<HTMLInputElement>('#geschaeftsjahr')!;
    jahr.value = '2003';
    jahr.dispatchEvent(new Event('input'));
    knopf(TEXTE.vollstaendigkeit.anzeigen).click();
    const anfrage = http.expectOne((req) => req.url === '/api/v1/vollstaendigkeit');
    expect(anfrage.request.params.get('geschaeftsjahr')).toBe('2003');
    anfrage.flush(null, { status: 500, statusText: 'Fehler' });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.vollstaendigkeit.ladeFehler);
    expect(element.textContent).not.toContain('2026-01');
  });

  it('zeigt die API-Obergrenze an und sendet kein späteres Geschäftsjahr', () => {
    starten('inhaber');
    const jahr = element.querySelector<HTMLInputElement>('#geschaeftsjahr')!;
    const maximum = Number(new Intl.DateTimeFormat('en', {
      timeZone: 'Europe/Zurich', year: 'numeric',
    }).format(new Date())) + 1;
    expect(jahr.max).toBe(String(maximum));
    jahr.value = String(maximum + 1);
    jahr.dispatchEvent(new Event('input'));
    knopf(TEXTE.vollstaendigkeit.anzeigen).click();
    fixture.detectChanges();
    http.expectNone((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit');
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.vollstaendigkeit.jahrFehler,
    );
    expect(jahr.getAttribute('aria-invalid')).toBe('true');
    expect(jahr.getAttribute('aria-describedby')).toBe('vollstaendigkeit-jahr-fehler');
    expect(jahr.value).toBe(String(maximum + 1));
  });

  it('nimmt nach dem Jahreswechsel das neue Folgejahr an, ohne die Seite neu zu öffnen', () => {
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-31T12:00:00Z') });
    try {
      starten('inhaber');
      const jahr = element.querySelector<HTMLInputElement>('#geschaeftsjahr')!;
      expect(jahr.max).toBe('2027');
      vi.setSystemTime(new Date('2027-01-01T12:00:00Z'));
      jahr.value = '2028';
      jahr.dispatchEvent(new Event('input'));
      knopf(TEXTE.vollstaendigkeit.anzeigen).click();
      fixture.detectChanges();
      expect(jahr.getAttribute('aria-invalid')).toBeNull();
      expect(jahr.max).toBe('2028');
      http.expectOne((anfrage) => anfrage.url === '/api/v1/vollstaendigkeit');
    } finally {
      vi.useRealTimers();
    }
  });

  it('meldet einen unvollständigen API-Bericht statt einen vollständigen Stand anzuzeigen', () => {
    starten('inhaber');
    knopf(TEXTE.vollstaendigkeit.anzeigen).click();
    http.expectOne((req) => req.url === '/api/v1/vollstaendigkeit').flush({ geschaeftsjahr: 2026 });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.vollstaendigkeit.ladeFehler);
    expect(element.querySelector('h2')).toBeNull();
  });

  it('zeigt Schreibfehler und bewahrt die Eingabe', () => {
    starten('inhaber');
    knopf(TEXTE.vollstaendigkeit.begruenden).click();
    fixture.detectChanges();
    const text = element.querySelector('textarea')!;
    text.value = 'Grund';
    text.dispatchEvent(new Event('input'));
    knopf(TEXTE.vollstaendigkeit.speichern).click();
    http.expectOne(`/api/v1/vollstaendigkeit/testregel/2026/luecken/${SCHLUESSEL}`)
      .flush(null, { status: 409, statusText: 'Konflikt' });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.vollstaendigkeit.aktionFehler);
    expect(element.querySelector('textarea')?.value).toBe('Grund');
  });
});
