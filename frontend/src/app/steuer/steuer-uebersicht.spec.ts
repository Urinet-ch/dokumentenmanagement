import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter, Router } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import axe from 'axe-core';
import { mitFehlendemCanvas } from '../../../test/axe-testhilfe';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { AKTIONEN, Aktion, darf } from '../gemeinsam/anmeldung/rechte';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { SteuerUebersicht } from './steuer-uebersicht';

const SCHREIBRECHTE: readonly Aktion[] = ['A30', 'A6', 'A32', 'A2', 'A3', 'A4'];

function konfigurieren(
  rechte: ReadonlySet<Aktion> = new Set(SCHREIBRECHTE),
  rolle = 'inhaber',
  parameter = new BehaviorSubject(convertToParamMap({})),
): void {
  TestBed.configureTestingModule({
    imports: [SteuerUebersicht],
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      {
        provide: AnmeldungService,
        useValue: { darf: (aktion: Aktion) => rechte.has(aktion), benutzer: () => ({ rolle }) },
      },
      { provide: ActivatedRoute, useValue: { queryParamMap: parameter } },
    ],
  });
}

function antwort<
  T extends {
    kategorieCode: string;
    kategorieName: string;
    waehrung: string;
    kategorieSumme: string;
    jahresSumme: string;
  },
>(zeilen: T[], seite = 0, weitere = false) {
  return { zeilen, summen: zeilen, seite, weitere };
}

describe('Steuerübersicht', () => {
  beforeEach(() => {
    vi.useFakeTimers({ now: new Date('2026-11-14T10:00:00Z'), toFake: ['Date'] });
  });

  afterEach(() => vi.useRealTimers());

  it('zeigt Laden, Leer, Fehler und ermöglicht den erneuten Abruf', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector(`mat-progress-bar[aria-label="${TEXTE.steuer.laden}"]`)).not.toBeNull();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.steuer.leer);

    element.querySelector<HTMLButtonElement>('button')!.click();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/'))
      .flush({}, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.steuer.ladeFehler);

    element.querySelector<HTMLButtonElement>('button')!.click();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')).toBeNull();
    expect(element.textContent).toContain(TEXTE.steuer.leer);
    http.verify();
  });

  it.each([
    ['2026-12-31T22:30:00Z', 2026],
    ['2026-12-31T23:30:00Z', 2027],
    ['2027-01-01T00:30:00Z', 2027],
  ])('setzt das Steuerjahr zur Zürcher Zeit (%s)', (zeitpunkt, jahr) => {
    vi.useFakeTimers({ now: new Date(zeitpunkt), toFake: ['Date'] });
    try {
      konfigurieren();
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(SteuerUebersicht);
      fixture.detectChanges();
      http.expectOne((req) => req.url === `/api/v1/steuer/uebersicht/${jahr}`).flush(antwort([]));
      http.verify();
      fixture.destroy();
    } finally {
      vi.useRealTimers();
    }
  });

  it('fordert eine Mappe an und öffnet den Statuslink samt authentifiziertem Download', async () => {
    const parameter = new BehaviorSubject(convertToParamMap({}));
    konfigurieren(new Set(['A32', 'A34']), 'inhaber', parameter);
    const navigation = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    const element = fixture.nativeElement as HTMLElement;
    const jahr = element.querySelector<HTMLInputElement>('#steuerjahr')!;
    jahr.value = '2025';
    jahr.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    [...element.querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === TEXTE.steuer.mappeAnfordern)!
      .click();
    const id = '288f8fb7-43dd-45d5-a040-9a9d8b8b8506';
    const post = http.expectOne('/api/v1/steuerjahre/2025/mappen');
    expect(post.request.method).toBe('POST');
    expect(post.request.headers.get('Idempotency-Key')).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
    );
    post.flush({ id });
    expect(navigation).toHaveBeenCalledWith(
      [],
      expect.objectContaining({ queryParams: { mappe: id } }),
    );
    parameter.next(convertToParamMap({ mappe: id }));
    const status = http.expectOne(`/api/v1/steuer-mappen/${id}`);
    status.flush({
      id,
      steuerjahr: 2025,
      status: 'OFFEN',
      fortschrittDokumente: 1,
      anzahlDokumente: 2,
    });
    fixture.detectChanges();
    expect(element.textContent).toContain('Steuermappe 2025: In Bearbeitung');
    expect(element.textContent).toContain('1 von 2');
    expect(element.textContent).not.toContain(TEXTE.steuer.mappeDownload);
    [...element.querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === TEXTE.steuer.mappeAktualisieren)!
      .click();
    http.expectOne(`/api/v1/steuer-mappen/${id}`).flush({ id, steuerjahr: 2025, status: 'FERTIG' });
    fixture.detectChanges();
    const erstellen = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:mappe');
    const freigeben = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => undefined);
    const klick = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => undefined);
    [...element.querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === TEXTE.steuer.mappeDownload)!
      .click();
    const download = http.expectOne(`/api/v1/steuerjahre/2025/mappen/${id}/download`);
    expect(download.request.responseType).toBe('blob');
    vi.useFakeTimers();
    try {
      download.flush(new Blob(['pdf'], { type: 'application/pdf' }));
      expect(erstellen).toHaveBeenCalled();
      expect(klick).toHaveBeenCalled();
      await vi.advanceTimersByTimeAsync(0);
      expect(freigeben).toHaveBeenCalledWith('blob:mappe');
      http.verify();
    } finally {
      vi.useRealTimers();
    }
  });

  it('verwendet den Schlüssel bei unklarem Fehler erneut und erneuert ihn nach Erfolg oder Jahreswechsel', () => {
    konfigurieren(new Set(['A32', 'A34']));
    const navigation = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    const element = fixture.nativeElement as HTMLElement;
    const anfordern = [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.steuer.mappeAnfordern)!;
    const klick = () => anfordern.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    klick();
    klick();

    const anfrage = http.expectOne((req) => req.url.endsWith('/mappen'));
    expect(anfrage.request.method).toBe('POST');
    const schluessel = anfrage.request.headers.get('Idempotency-Key');
    expect(schluessel).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
    );
    http.expectNone((req) => req.url.endsWith('/mappen'));
    fixture.detectChanges();
    expect(anfordern.disabled).toBe(true);
    anfrage.flush({ fehlercode: 'STATUS_KONFLIKT' }, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();
    expect(anfordern.disabled).toBe(false);

    klick();
    const erneut = http.expectOne((req) => req.url.endsWith('/mappen'));
    expect(erneut.request.headers.get('Idempotency-Key')).toBe(schluessel);
    const id = '288f8fb7-43dd-45d5-a040-9a9d8b8b8506';
    erneut.flush({ id });
    expect(navigation).toHaveBeenCalled();

    klick();
    const nachErfolg = http.expectOne((req) => req.url.endsWith('/mappen'));
    const neuerSchluessel = nachErfolg.request.headers.get('Idempotency-Key');
    expect(neuerSchluessel).not.toBe(schluessel);
    nachErfolg.flush({ id: '788f8fb7-43dd-45d5-a040-9a9d8b8b8506' });

    const jahr = element.querySelector<HTMLInputElement>('#steuerjahr')!;
    jahr.value = '2026';
    jahr.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    klick();
    const neuesJahr = http.expectOne('/api/v1/steuerjahre/2026/mappen');
    expect(neuesJahr.request.headers.get('Idempotency-Key')).not.toBe(neuerSchluessel);
    neuesJahr.flush({ id: '788f8fb7-43dd-45d5-a040-9a9d8b8b8506' });
    fixture.detectChanges();
    expect(anfordern.disabled).toBe(false);
    fixture.destroy();
  });

  it('sperrt die Mappenansicht, wenn A32 oder A34 fehlt', () => {
    for (const [rolle, rechte] of [
      ['inhaber', new Set<Aktion>(['A32'])],
      ['inhaber', new Set<Aktion>(['A34'])],
      ['treuhaender', new Set<Aktion>(['A32'])],
      ['treuhaender', new Set<Aktion>(['A34'])],
    ] as const) {
      const parameter = new BehaviorSubject(
        convertToParamMap({ mappe: '288f8fb7-43dd-45d5-a040-9a9d8b8b8506' }),
      );
      konfigurieren(rechte, rolle, parameter);
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(SteuerUebersicht);
      fixture.detectChanges();
      http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
      expect((fixture.nativeElement as HTMLElement).textContent).not.toContain(
        TEXTE.steuer.mappeTitel,
      );
      http.expectNone((req) => req.url.startsWith('/api/v1/steuer-mappen/'));
      http.verify();
      fixture.destroy();
      TestBed.resetTestingModule();
    }
  });

  it('bietet Treuhändern die Mappe an und lässt die Jahresfreigabe vom Endpunkt prüfen', () => {
    konfigurieren(new Set(['A32', 'A34']), 'treuhaender');
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));

    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(TEXTE.steuer.mappeTitel);
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === TEXTE.steuer.mappeAnfordern)!
      .click();

    const jahr = element.querySelector<HTMLInputElement>('#steuerjahr')!.valueAsNumber;
    const anfrage = http.expectOne(`/api/v1/steuerjahre/${jahr}/mappen`);
    expect(anfrage.request.method).toBe('POST');
    anfrage.flush({ fehlercode: 'NICHT_ERLAUBT' }, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.steuer.jahrNichtErlaubt);
    expect(element.textContent).not.toContain(TEXTE.steuer.mappeAnfordernFehler);
    http.verify();
    fixture.destroy();
  });

  it('erklärt Treuhändern ein Jahr ohne Freigabe, statt zum erneuten Versuch aufzufordern', () => {
    konfigurieren(new Set(['A32', 'A34']), 'treuhaender');
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http
      .expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'))
      .flush({ fehlercode: 'NICHT_ERLAUBT' }, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    const meldung = (fixture.nativeElement as HTMLElement).querySelector(
      '[role=alert]',
    )?.textContent;
    expect(meldung).toContain(TEXTE.steuer.jahrNichtErlaubt);
    expect(meldung).not.toContain(TEXTE.steuer.ladeFehler);
    http.verify();
    fixture.destroy();
  });

  it('zeigt Treuhändern nur freigegebene Jahre, ohne Schreibaktionen und nach Widerruf keine alten Werte', () => {
    konfigurieren(new Set(AKTIONEN.filter((aktion) => darf('treuhaender', aktion))), 'treuhaender');
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const jahrfeld = element.querySelector<HTMLInputElement>('#steuerjahr')!;
    const jahr = jahrfeld.valueAsNumber;
    const anfrage = (wert: number) => http.expectOne(`/api/v1/steuer/uebersicht/${wert}?seite=0`);
    const jahrWaehlen = (wert: number) => {
      jahrfeld.value = String(wert);
      jahrfeld.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };
    const anzeigen = () => {
      [...element.querySelectorAll('button')]
        .find((button) => button.textContent?.trim() === TEXTE.steuer.anzeigen)!
        .click();
      fixture.detectChanges();
    };
    const zeile = {
      markierungId: 'm1',
      dokumentId: 'd1',
      version: 2,
      datum: '2026-01-03',
      partner: 'Partner A',
      kategorieCode: 'TEST',
      kategorieName: 'Test',
      betrag: '12.34',
      waehrung: 'CHF',
      kategorieSumme: '12.34',
      jahresSumme: '12.34',
    };
    const erlaubt = (wert: number) => {
      anfrage(wert).flush(antwort([zeile]));
      fixture.detectChanges();
      expect(element.textContent).toContain('CHF 12.34');
      expect(element.querySelector('a[href="/dokument/d1"]')).not.toBeNull();
      expect(element.textContent).not.toContain(TEXTE.steuer.jahrNichtErlaubt);
    };
    const verweigert = (wert: number) => {
      anfrage(wert).flush(
        { fehlercode: 'NICHT_ERLAUBT' },
        { status: 403, statusText: 'Forbidden' },
      );
      fixture.detectChanges();
      expect(element.textContent).toContain(TEXTE.steuer.jahrNichtErlaubt);
      expect(element.textContent).not.toContain('CHF 12.34');
      expect(element.querySelector('table')).toBeNull();
    };

    erlaubt(jahr);
    expect(element.querySelector('input[type=checkbox]')).toBeNull();
    expect(element.querySelector('#neues-steuerjahr')).toBeNull();
    expect(element.textContent).not.toContain(TEXTE.steuer.mehrfach);
    expect(element.textContent).not.toContain(TEXTE.steuer.gemeinsamAendern);

    jahrWaehlen(jahr - 1);
    anzeigen();
    verweigert(jahr - 1);
    jahrWaehlen(jahr);
    anzeigen();
    erlaubt(jahr);
    // Der Inhaber widerruft die Freigabe, während die Übersicht offen ist.
    anzeigen();
    verweigert(jahr);
    http.verify();
    fixture.destroy();
  });

  it('bricht Laden und Blättern beim Jahreswechsel ab und sperrt das Jahr während der gemeinsamen Änderung', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const jahrfeld = element.querySelector<HTMLInputElement>('#steuerjahr')!;
    const jahr = jahrfeld.valueAsNumber;
    const knopf = (text: string) =>
      [...element.querySelectorAll('button')].find((b) => b.textContent?.trim() === text)!;
    const eingeben = (id: string, wert: string) => {
      const feld = element.querySelector<HTMLInputElement>(id)!;
      feld.value = wert;
      feld.dispatchEvent(new Event('input'));
      fixture.detectChanges();
    };
    const zeile = {
      markierungId: 'm1',
      dokumentId: 'd1',
      version: 2,
      datum: '2026-01-03',
      partner: 'Partner A',
      kategorieCode: 'TEST',
      kategorieName: 'Test',
      betrag: '12.34',
      waehrung: 'CHF',
      kategorieSumme: '12.34',
      jahresSumme: '12.34',
    };
    const abfrage = (wert: number, seite = 0) =>
      http.expectOne(`/api/v1/steuer/uebersicht/${wert}?seite=${seite}`);

    // Jahreswechsel während des ersten Ladens
    const alte = abfrage(jahr);
    expect(jahrfeld.disabled).toBe(false);
    eingeben('#steuerjahr', String(jahr - 1));
    expect(alte.cancelled).toBe(true);
    expect(element.querySelector('mat-progress-bar')).toBeNull();
    expect(knopf(TEXTE.steuer.anzeigen).disabled).toBe(false);
    knopf(TEXTE.steuer.anzeigen).click();
    abfrage(jahr - 1).flush(antwort([zeile], 0, true));
    fixture.detectChanges();
    expect(element.textContent).toContain('CHF 12.34');

    // Jahreswechsel während des Blätterns; danach beginnt das neue Jahr auf der ersten Seite
    knopf(TEXTE.steuer.naechsteSeite).click();
    fixture.detectChanges();
    const naechste = abfrage(jahr - 1, 1);
    eingeben('#steuerjahr', String(jahr));
    expect(naechste.cancelled).toBe(true);
    expect(element.textContent).not.toContain('CHF 12.34');
    knopf(TEXTE.steuer.anzeigen).click();
    abfrage(jahr).flush(antwort([zeile]));
    fixture.detectChanges();

    // Während der gemeinsamen Änderung bleibt das Jahr fest, danach lädt dasselbe Jahr neu
    const auswahl = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    auswahl.checked = true;
    auswahl.dispatchEvent(new Event('change'));
    eingeben('#neue-steuerkategorie', 'NEU');
    eingeben('#steuer-begruendung', 'Test');
    knopf(TEXTE.steuer.gemeinsamAendern).click();
    fixture.detectChanges();
    const aenderung = http.expectOne(`/api/v1/steuer/uebersicht/${jahr}/mehrfach`);
    expect(jahrfeld.disabled).toBe(true);
    eingeben('#steuerjahr', String(jahr - 1));
    expect(aenderung.cancelled).toBe(false);
    aenderung.flush(null, { status: 204, statusText: 'No Content' });
    abfrage(jahr).flush(antwort([zeile]));
    fixture.detectChanges();
    expect(jahrfeld.disabled).toBe(false);
    http.verify();
    fixture.destroy();
  });

  it('lässt die gemeinsame Änderung nach dem Verlassen fertig laufen, ohne die neue Übersicht zu ändern', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const alt = TestBed.createComponent(SteuerUebersicht);
    alt.detectChanges();
    const element = alt.nativeElement as HTMLElement;
    const jahr = element.querySelector<HTMLInputElement>('#steuerjahr')!.value;
    http.expectOne((req) => req.url.startsWith(`/api/v1/steuer/uebersicht/${jahr}`)).flush(antwort([{
      markierungId: 'm1',
      dokumentId: 'd1',
      version: 2,
      datum: '2026-01-03',
      partner: 'Partner A',
      kategorieCode: 'TEST',
      kategorieName: 'Test',
      betrag: '12.34',
      waehrung: 'CHF',
      kategorieSumme: '12.34',
      jahresSumme: '12.34',
    }]));
    alt.detectChanges();
    const checkbox = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    checkbox.checked = true;
    checkbox.dispatchEvent(new Event('change'));
    alt.detectChanges();
    const kategorie = element.querySelector<HTMLInputElement>('#neue-steuerkategorie')!;
    kategorie.value = 'NEU';
    kategorie.dispatchEvent(new Event('input'));
    alt.detectChanges();
    const begruendung = element.querySelector<HTMLInputElement>('#steuer-begruendung')!;
    begruendung.value = 'Prüfung';
    begruendung.dispatchEvent(new Event('input'));
    alt.detectChanges();
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === TEXTE.steuer.gemeinsamAendern)!
      .click();
    const aenderung = http.expectOne(`/api/v1/steuer/uebersicht/${jahr}/mehrfach`);

    alt.destroy();
    expect(aenderung.cancelled).toBe(false);
    const neu = TestBed.createComponent(SteuerUebersicht);
    neu.detectChanges();
    http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    aenderung.flush(null, { status: 204, statusText: 'No Content' });
    neu.detectChanges();
    const neuesElement = neu.nativeElement as HTMLElement;
    expect(neuesElement.querySelector<HTMLInputElement>('#steuerjahr')?.disabled).toBe(false);
    expect(neuesElement.querySelector('[role=alert]')).toBeNull();
    http.verify();
    neu.destroy();
  });

  it('zeigt Fehler beim Status und erlaubt keinen Download abgelaufener Mappen', () => {
    const id = '288f8fb7-43dd-45d5-a040-9a9d8b8b8506';
    const parameter = new BehaviorSubject(convertToParamMap({ mappe: id }));
    konfigurieren(new Set(['A32', 'A34']), 'inhaber', parameter);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    http
      .expectOne(`/api/v1/steuer-mappen/${id}`)
      .flush(null, { status: 404, statusText: 'Nicht gefunden' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      TEXTE.steuer.mappeStatusFehler,
    );
    parameter.next(convertToParamMap({ mappe: id }));
    http
      .expectOne(`/api/v1/steuer-mappen/${id}`)
      .flush({ id, steuerjahr: 2025, status: 'ABGELAUFEN' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain(
      TEXTE.steuer.mappeDownload,
    );
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'Steuermappe 2025: Abgelaufen',
    );
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      TEXTE.steuer.mappeAbgelaufen,
    );
    http.verify();
  });

  it.each([403, 404, 500])(
    'zeigt beim PDF-Download bei HTTP %i einen Fehler statt einer Datei',
    (status) => {
      const id = '288f8fb7-43dd-45d5-a040-9a9d8b8b8506';
      const parameter = new BehaviorSubject(convertToParamMap({ mappe: id }));
      konfigurieren(new Set(['A32', 'A34']), 'inhaber', parameter);
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(SteuerUebersicht);
      fixture.detectChanges();
      http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
      http.expectOne(`/api/v1/steuer-mappen/${id}`).flush({
        id,
        steuerjahr: 2025,
        status: 'FERTIG',
      });
      fixture.detectChanges();
      const element = fixture.nativeElement as HTMLElement;
      const objektUrl = vi.spyOn(URL, 'createObjectURL');
      const anklicken = vi.spyOn(HTMLAnchorElement.prototype, 'click');

      [...element.querySelectorAll('button')]
        .find((button) => button.textContent?.trim() === TEXTE.steuer.mappeDownload)!
        .click();
      http
        .expectOne('/api/v1/steuerjahre/2025/mappen/' + id + '/download')
        .flush(null, { status, statusText: 'Download fehlgeschlagen' });
      fixture.detectChanges();

      expect(element.querySelector('[role=alert]')?.textContent).toContain(
        TEXTE.steuer.mappeDownloadFehler,
      );
      expect(objektUrl).not.toHaveBeenCalled();
      expect(anklicken).not.toHaveBeenCalled();
      http.verify();
      fixture.destroy();
      objektUrl.mockRestore();
      anklicken.mockRestore();
    },
  );

  it('zeigt alle Mappenstatus auf Deutsch und den Fehlertext', () => {
    const id = '288f8fb7-43dd-45d5-a040-9a9d8b8b8506';
    const parameter = new BehaviorSubject(convertToParamMap({ mappe: id }));
    konfigurieren(new Set(['A32', 'A34']), 'inhaber', parameter);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    for (const [status, text] of [
      ['OFFEN', 'In Bearbeitung'],
      ['FERTIG', 'Bereit'],
      ['ABGELAUFEN', 'Abgelaufen'],
      ['FEHLER', 'Fehlgeschlagen'],
    ]) {
      http.expectOne(`/api/v1/steuer-mappen/${id}`).flush({
        id,
        steuerjahr: 2025,
        status,
        fehlermeldung: 'Belege einzeln herunterladen',
      });
      fixture.detectChanges();
      const element = fixture.nativeElement as HTMLElement;
      expect(element.textContent).toContain(`Steuermappe 2025: ${text}`);
      if (status === 'FEHLER')
        expect(element.textContent).toContain('Belege einzeln herunterladen');
      if (status !== 'FEHLER') parameter.next(convertToParamMap({ mappe: id }));
    }
    http.verify();
  });

  it('aktualisiert offene Mappen und beendet das Polling bei Endstatus und Seitenwechsel', () => {
    const id = '288f8fb7-43dd-45d5-a040-9a9d8b8b8506';
    const parameter = new BehaviorSubject(convertToParamMap({ mappe: id }));
    konfigurieren(new Set(['A32', 'A34']), 'inhaber', parameter);
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    vi.useFakeTimers();
    try {
      http
        .expectOne(`/api/v1/steuer-mappen/${id}`)
        .flush({ id, steuerjahr: 2025, status: 'OFFEN' });
      vi.advanceTimersByTime(4_999);
      http.expectNone(`/api/v1/steuer-mappen/${id}`);
      vi.advanceTimersByTime(1);
      http
        .expectOne(`/api/v1/steuer-mappen/${id}`)
        .flush({ id, steuerjahr: 2025, status: 'FERTIG' });
      vi.advanceTimersByTime(10_000);
      http.expectNone(`/api/v1/steuer-mappen/${id}`);
      parameter.next(convertToParamMap({ mappe: id }));
      http
        .expectOne(`/api/v1/steuer-mappen/${id}`)
        .flush({ id, steuerjahr: 2025, status: 'OFFEN' });
      fixture.destroy();
      vi.advanceTimersByTime(10_000);
      http.expectNone(`/api/v1/steuer-mappen/${id}`);
      http.verify();
    } finally {
      vi.useRealTimers();
    }
  });

  it('begrenzt das Polling und erlaubt danach eine manuelle Aktualisierung', () => {
    const id = '288f8fb7-43dd-45d5-a040-9a9d8b8b8506';
    konfigurieren(
      new Set(['A32', 'A34']),
      'inhaber',
      new BehaviorSubject(convertToParamMap({ mappe: id })),
    );
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([]));
    vi.useFakeTimers();
    try {
      const offen = {
        id,
        steuerjahr: 2025,
        status: 'OFFEN',
        fortschrittDokumente: 0,
        anzahlDokumente: 1,
      };
      http.expectOne(`/api/v1/steuer-mappen/${id}`).flush(offen);
      for (let i = 0; i < 60; i++) {
        vi.advanceTimersByTime(5_000);
        http.expectOne(`/api/v1/steuer-mappen/${id}`).flush(offen);
      }
      vi.advanceTimersByTime(10_000);
      http.expectNone(`/api/v1/steuer-mappen/${id}`);
      fixture.detectChanges();
      const element = fixture.nativeElement as HTMLElement;
      expect(element.textContent).toContain(TEXTE.steuer.mappePollingBeendet);
      [...element.querySelectorAll('button')]
        .find((b) => b.textContent?.trim() === TEXTE.steuer.mappeAktualisieren)!
        .click();
      http.expectOne(`/api/v1/steuer-mappen/${id}`).flush(offen);
      vi.advanceTimersByTime(5_000);
      http.expectOne(`/api/v1/steuer-mappen/${id}`).flush({ ...offen, status: 'FEHLER' });
      fixture.destroy();
      http.verify();
    } finally {
      vi.useRealTimers();
    }
  });

  it('besteht die axe-Prüfung mit Auswahl und Summen', async () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http
      .expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'))
      .flush(
        antwort([
          {
            markierungId: 'm1',
            dokumentId: 'd1',
            version: 2,
            datum: '2026-01-03',
            partner: 'Partner A',
            kategorieCode: 'TEST',
            kategorieName: 'Test',
            betrag: '12.34',
            waehrung: 'CHF',
            kategorieSumme: '12.34',
            jahresSumme: '12.34',
          },
        ]),
      );
    fixture.detectChanges();
    const ergebnis = await mitFehlendemCanvas(() =>
      axe.run(fixture.nativeElement as HTMLElement, {
        runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
      }),
    );
    expect(ergebnis.violations).toEqual([]);
    http.verify();
  });

  it('zeigt SQL-Summen präzise und verlinkt auf das Quelldokument', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http
      .expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'))
      .flush(
        antwort([
          {
            markierungId: 'm1',
            dokumentId: 'd1',
            version: 2,
            datum: '2026-01-03',
            partner: 'Partner A',
            kategorieCode: 'TEST',
            kategorieName: 'Test',
            betrag: '12.34',
            waehrung: 'CHF',
            kategorieSumme: '12345678901234567.89',
            jahresSumme: '12345678901234567.89',
          },
        ]),
      );
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain("CHF 12'345'678'901'234'567.89");
    expect(element.textContent).toContain('03.01.2026');
    expect(element.querySelector('a')?.getAttribute('href')).toBe('/dokument/d1');
    http.verify();
  });

  it('zeigt bei fehlerhaftem Vertrag keine scheinbar gültige Summe', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http
      .expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'))
      .flush(
        antwort([
          {
            markierungId: 'm1',
            dokumentId: 'd1',
            version: 2,
            kategorieCode: 'TEST',
            kategorieName: 'Test',
            betrag: '12.34',
            waehrung: 'CHF',
            kategorieSumme: 'invalid',
            jahresSumme: '12.34',
          },
        ]),
      );
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.steuer.ladeFehler);
    expect(element.textContent).not.toContain('CHF 12.34');
    http.verify();
  });

  it('zeigt bei STEUER_UEBERSICHT_ZU_GROSS einen eigenen Hinweis', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http
      .expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'))
      .flush(
        { fehlercode: 'STEUER_UEBERSICHT_ZU_GROSS' },
        { status: 413, statusText: 'Payload Too Large' },
      );
    fixture.detectChanges();
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent,
    ).toContain(TEXTE.steuer.uebersichtZuGross);
    http.verify();
  });

  it('zeigt bei einem anderen 413-Fehler weiterhin den allgemeinen Ladefehler', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http
      .expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'))
      .flush({ fehlercode: 'DATEI_ZU_GROSS' }, { status: 413, statusText: 'Payload Too Large' });
    fixture.detectChanges();
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent,
    ).toContain(TEXTE.steuer.ladeFehler);
    http.verify();
  });

  it('zeigt vollständige Summen und wechselt die Seite ohne alte Auswahl', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const erste = {
      markierungId: 'm1',
      dokumentId: 'd1',
      version: 2,
      datum: '2026-01-03',
      partner: 'Partner A',
      kategorieCode: 'A',
      kategorieName: 'Kategorie A',
      betrag: '1.00',
      waehrung: 'CHF',
      kategorieSumme: '5000.00',
      jahresSumme: '5001.00',
    };
    const zweite = {
      ...erste,
      markierungId: 'm2',
      dokumentId: 'd2',
      kategorieCode: 'B',
      kategorieName: 'Kategorie B',
      kategorieSumme: '1.00',
    };
    const laden = http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    expect(laden.request.params.get('seite')).toBe('0');
    laden.flush({ zeilen: [erste], summen: [erste, zweite], seite: 0, weitere: true });
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain("CHF 5'001.00");
    expect(element.textContent).toContain('Kategorie B');
    const checkbox = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    checkbox.checked = true;
    checkbox.dispatchEvent(new Event('change'));
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === TEXTE.steuer.naechsteSeite)!
      .click();
    const naechste = http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    expect(naechste.request.params.get('seite')).toBe('1');
    naechste.flush({ zeilen: [zweite], summen: [erste, zweite], seite: 1, weitere: false });
    fixture.detectChanges();
    expect(element.textContent).toContain('Seite 2');
    expect(element.querySelector<HTMLInputElement>('input[type=checkbox]')?.checked).toBe(false);
    expect(element.textContent).toContain("CHF 5'001.00");
    http.verify();
  });

  it('sendet ausgewählte Markierungen mit ihren Versionen und zeigt Konflikte', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const laden = http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    const url = laden.request.url;
    laden.flush(
      antwort([
        {
          markierungId: 'm1',
          dokumentId: 'd1',
          version: 2,
          datum: '2026-01-03',
          partner: 'Partner A',
          kategorieCode: 'TEST',
          kategorieName: 'Test',
          betrag: '12.34',
          waehrung: 'CHF',
          kategorieSumme: '12.34',
          jahresSumme: '12.34',
        },
      ]),
    );
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const checkbox = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    checkbox.checked = true;
    checkbox.dispatchEvent(new Event('change'));
    const kategorie = element.querySelector<HTMLInputElement>('#neue-steuerkategorie')!;
    kategorie.value = 'NEU';
    kategorie.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const button = [...element.querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === TEXTE.steuer.gemeinsamAendern,
    )!;
    button.click();
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.steuer.begruendungFehlt,
    );
    http.expectNone(`${url}/mehrfach`);
    const begruendung = element.querySelector<HTMLInputElement>('#steuer-begruendung')!;
    begruendung.value = 'Jahreskorrektur';
    begruendung.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button.click();
    const aendern = http.expectOne(`${url}/mehrfach`);
    expect(aendern.request.method).toBe('PATCH');
    expect(aendern.request.body).toEqual({
      markierungen: [{ dokumentId: 'd1', markierungId: 'm1', etag: '"2"' }],
      steuerjahr: null,
      kategorieCode: 'NEU',
      begruendung: 'Jahreskorrektur',
    });
    aendern.flush(null, { status: 412, statusText: 'Konflikt' });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.steuer.aendernFehler,
    );
    expect(checkbox.checked).toBe(true);
    http.verify();
  });

  it('verlangt eine Begründung vor der gemeinsamen Änderung', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const laden = http.expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    const url = laden.request.url;
    laden.flush(
      antwort([
        {
          markierungId: 'm1',
          dokumentId: 'd1',
          version: 2,
          datum: '2026-01-03',
          partner: 'Partner A',
          kategorieCode: 'TEST',
          kategorieName: 'Test',
          betrag: '12.34',
          waehrung: 'CHF',
          kategorieSumme: '12.34',
          jahresSumme: '12.34',
        },
      ]),
    );
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const checkbox = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    checkbox.checked = true;
    checkbox.dispatchEvent(new Event('change'));
    const kategorie = element.querySelector<HTMLInputElement>('#neue-steuerkategorie')!;
    kategorie.value = 'NEU';
    kategorie.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    [...element.querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === TEXTE.steuer.gemeinsamAendern)!
      .click();
    fixture.detectChanges();
    http.expectNone(`${url}/mehrfach`);
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.steuer.begruendungFehlt,
    );
    http.verify();
  });

  it('zeigt Mehrfachauswahl und gemeinsame Änderung nur mit allen Änderungs- und Leserechten', () => {
    for (const fehlend of SCHREIBRECHTE) {
      const rechte = new Set(SCHREIBRECHTE.filter((aktion) => aktion !== fehlend));
      konfigurieren(rechte);
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(SteuerUebersicht);
      fixture.detectChanges();
      http
        .expectOne((req) => req.url.startsWith('/api/v1/steuer/uebersicht/'))
        .flush(
          antwort([
            {
              markierungId: 'm1',
              dokumentId: 'd1',
              version: 2,
              datum: '2026-01-03',
              partner: 'Partner A',
              kategorieCode: 'TEST',
              kategorieName: 'Test',
              betrag: '12.34',
              waehrung: 'CHF',
              kategorieSumme: '12.34',
              jahresSumme: '12.34',
            },
          ]),
        );
      fixture.detectChanges();
      const element = fixture.nativeElement as HTMLElement;
      expect(element.querySelector('input[type=checkbox]')).toBeNull();
      expect(element.querySelector('#neues-steuerjahr')).toBeNull();
      expect(element.textContent).not.toContain(TEXTE.steuer.mehrfach);
      http.verify();
      fixture.destroy();
      TestBed.resetTestingModule();
    }
  });
});
