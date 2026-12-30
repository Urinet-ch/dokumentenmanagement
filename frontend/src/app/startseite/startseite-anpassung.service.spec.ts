import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { AnmeldungService, Benutzer } from '../gemeinsam/anmeldung/anmeldung.service';
import { ONLINE } from '../gemeinsam/online';
import { MENUE } from '../gemeinsam/navigation';
import {
  StartseiteAnpassungService,
  StartseiteDto,
  StartseiteElement,
} from './startseite-anpassung.service';

describe('StartseiteAnpassungService (Req 6.1, 6.2, 6.4, 6.5)', () => {
  const benutzer = signal<Benutzer | null>({
    id: 'u1',
    name: 'Test',
    mandant: 'm1',
    rolle: 'inhaber',
  });
  const online = signal(true);
  const rechteAktualisieren = vi.fn<() => Promise<void>>().mockResolvedValue(undefined);
  let http: HttpTestingController;
  let dienst: StartseiteAnpassungService;

  const dto: StartseiteDto = {
    angepasst: false,
    geaendertAm: null,
    elemente: [],
    katalog: MENUE.map((punkt) => ({ id: punkt.element, eingefuehrt: 'Bestand' })),
  };

  beforeEach(() => {
    vi.useFakeTimers();
    benutzer.set({ id: 'u1', name: 'Test', mandant: 'm1', rolle: 'inhaber' });
    online.set(true);
    rechteAktualisieren.mockClear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ONLINE, useValue: online },
        {
          provide: AnmeldungService,
          useValue: {
            angemeldet: computed(() => true),
            benutzer: benutzer.asReadonly(),
            rechteAktualisieren,
          },
        },
      ],
    });
    dienst = TestBed.inject(StartseiteAnpassungService);
    http = TestBed.inject(HttpTestingController);
    TestBed.tick();
  });

  afterEach(() => {
    vi.clearAllTimers();
    vi.useRealTimers();
    http.verify();
  });

  function laden(etag = '"0"'): void {
    const anfrage = http.expectOne(
      (request) => request.method === 'GET' && request.url.endsWith('/api/v1/ich/startseite'),
    );
    anfrage.flush(dto, { headers: { ETag: etag } });
  }

  it('lädt pro Benutzer und bewahrt ETag im Arbeitsspeicher', () => {
    laden();
    expect(dienst.bereit()).toBe(true);
    expect(dienst.etag()).toBe('"0"');
    expect(dienst.stand()).toEqual(dto);
  });

  it('behält den geladenen Stand offline nur im Arbeitsspeicher', () => {
    const speichern = vi.spyOn(Storage.prototype, 'setItem');
    const stand: StartseiteDto = {
      ...dto,
      angepasst: true,
      elemente: [{ id: 'suche', zustand: 'AUSGEBLENDET', position: null }],
    };
    http
      .expectOne((request) => request.method === 'GET')
      .flush(stand, { headers: { ETag: '"1"' } });
    online.set(false);
    TestBed.tick();
    expect(dienst.stand()).toEqual(stand);
    expect(dienst.etag()).toBe('"1"');
    expect(speichern).not.toHaveBeenCalled();
    speichern.mockRestore();
  });

  it('meldet auch bei HTTP 404 den Ladefehler und sperrt die Bearbeitung', () => {
    const anfrage = http.expectOne((request) => request.url.endsWith('/api/v1/ich/startseite'));
    anfrage.flush({}, { status: 404, statusText: 'Not Found' });
    expect(dienst.geladen()).toBe(true);
    expect(dienst.ladefehler()).toBe(true);
    expect(dienst.bereit()).toBe(false);
    expect(dienst.stand()).toBeNull();
  });

  it('meldet eine Antwort ohne ETag als Ladefehler und sperrt die Bearbeitung', () => {
    http.expectOne((request) => request.method === 'GET').flush(dto);
    expect(dienst.geladen()).toBe(true);
    expect(dienst.ladefehler()).toBe(true);
    expect(dienst.bereit()).toBe(false);
  });

  it('bricht den laufenden Abruf beim Zerstören des Dienstes ab', () => {
    const anfrage = http.expectOne((request) => request.method === 'GET');
    TestBed.resetTestingModule();
    expect(anfrage.cancelled).toBe(true);
  });

  it('speichert ausschliesslich mit If-Match und übernimmt den neuen Stand', async () => {
    laden();
    const aenderung: StartseiteElement[] = [{ id: 'suche', zustand: 'FAVORIT', position: 1 }];
    const gespeichert: StartseiteDto = {
      ...dto,
      angepasst: true,
      geaendertAm: '2026-12-06T12:00:00Z',
      elemente: aenderung,
    };
    const ergebnis = dienst.speichern(aenderung);
    const anfrage = http.expectOne((request) => request.url.endsWith('/api/v1/ich/startseite'));
    expect(anfrage.request.method).toBe('PUT');
    expect(anfrage.request.headers.get('If-Match')).toBe('"0"');
    expect(anfrage.request.body).toEqual({ elemente: aenderung });
    anfrage.flush(gespeichert, { headers: { ETag: '"1"' } });
    await expect(ergebnis).resolves.toBe('gespeichert');
    expect(dienst.etag()).toBe('"1"');
    expect(dienst.stand()).toEqual(gespeichert);
  });

  it('übernimmt eine verspätete Speicherantwort nicht nach einem Benutzerwechsel', async () => {
    laden();
    const ergebnis = dienst.speichern([]);
    const speichern = http.expectOne((request) => request.method === 'PUT');
    benutzer.set({ id: 'u2', name: 'Zweit', mandant: 'm2', rolle: 'inhaber' });
    TestBed.tick();
    const neuerStand = { ...dto, angepasst: true };
    http.expectOne((request) => request.method === 'GET')
      .flush(neuerStand, { headers: { ETag: '"2"' } });

    speichern.flush(dto, { headers: { ETag: '"1"' } });
    await expect(ergebnis).resolves.toBe('nicht-verfuegbar');
    expect(dienst.stand()).toEqual(neuerStand);
    expect(dienst.etag()).toBe('"2"');
  });

  it('übernimmt ein verspätetes Zurücksetzen nicht nach einem Benutzerwechsel', async () => {
    laden();
    const ergebnis = dienst.zuruecksetzen();
    const zuruecksetzen = http.expectOne((request) => request.method === 'DELETE');
    benutzer.set({ id: 'u2', name: 'Zweit', mandant: 'm2', rolle: 'inhaber' });
    TestBed.tick();
    const neuerStand = { ...dto, angepasst: true };
    http.expectOne((request) => request.method === 'GET')
      .flush(neuerStand, { headers: { ETag: '"2"' } });

    zuruecksetzen.flush(null, { status: 204, statusText: 'No Content' });
    await expect(ergebnis).resolves.toBe('nicht-verfuegbar');
    expect(dienst.stand()).toEqual(neuerStand);
    expect(dienst.etag()).toBe('"2"');
  });

  it('ignoriert verspätete Fehler und behält den laufenden Speicherzustand des neuen Benutzers', async () => {
    laden();
    const alt = dienst.speichern([]);
    const alteAnfrage = http.expectOne((request) => request.method === 'PUT');
    benutzer.set({ id: 'u2', name: 'Zweit', mandant: 'm2', rolle: 'inhaber' });
    TestBed.tick();
    laden('"2"');
    const neu = dienst.speichern([]);
    const neueAnfrage = http.expectOne((request) => request.method === 'PUT');

    alteAnfrage.flush({}, { status: 412, statusText: 'Conflict' });
    await expect(alt).resolves.toBe('nicht-verfuegbar');
    expect(dienst.speichert()).toBe(true);
    http.expectNone((request) => request.method === 'GET');
    neueAnfrage.flush(dto, { headers: { ETag: '"3"' } });
    await expect(neu).resolves.toBe('gespeichert');
    expect(dienst.speichert()).toBe(false);
  });

  it('meldet 412 als Konflikt und lädt den Stand neu', async () => {
    laden();
    const ergebnis = dienst.speichern([]);
    http
      .expectOne((request) => request.url.endsWith('/api/v1/ich/startseite'))
      .flush({}, { status: 412, statusText: 'Conflict' });
    await Promise.resolve();
    const neu = { ...dto, angepasst: true };
    const nachladen = http.expectOne(
      (request) => request.method === 'GET' && request.url.endsWith('/api/v1/ich/startseite'),
    );
    nachladen.flush(neu, { headers: { ETag: '"2"' } });
    await expect(ergebnis).resolves.toBe('konflikt');
    expect(dienst.etag()).toBe('"2"');
  });

  it('meldet 428 als Fehler statt als Konflikt', async () => {
    const protokoll = vi.spyOn(console, 'error').mockImplementation(() => {});
    laden();
    const ergebnis = dienst.speichern([]);
    http
      .expectOne((request) => request.method === 'PUT')
      .flush({}, { status: 428, statusText: 'Precondition Required' });
    await expect(ergebnis).resolves.toBe('fehler');
    expect(protokoll).toHaveBeenCalledWith('Startseite: If-Match fehlt (HTTP 428).');
    protokoll.mockRestore();
  });

  it('beendet das Konflikt-Neuladen beim Benutzerwechsel ohne alten Stand zu übernehmen', async () => {
    laden();
    const ergebnis = dienst.speichern([]);
    http
      .expectOne((request) => request.method === 'PUT')
      .flush({}, { status: 412, statusText: 'Conflict' });
    await Promise.resolve();
    const alt = http.expectOne((request) => request.method === 'GET');
    benutzer.set({ id: 'u2', name: 'Zweit', mandant: 'm1', rolle: 'inhaber' });
    TestBed.tick();
    expect(alt.cancelled).toBe(true);
    await expect(ergebnis).resolves.toBe('fehler');
    laden('"0"');
  });

  it('meldet 403 und lädt den Stand erneut', async () => {
    laden();
    const ergebnis = dienst.speichern([]);
    http
      .expectOne((request) => request.method === 'PUT')
      .flush({}, { status: 403, statusText: 'Forbidden' });
    await expect(ergebnis).resolves.toBe('rechte');
    expect(rechteAktualisieren).toHaveBeenCalledOnce();
    laden('"2"');
  });

  it('startet nach verspäteter Rechteaktualisierung keinen zusätzlichen Abruf', async () => {
    let fertig!: () => void;
    rechteAktualisieren.mockImplementationOnce(() => new Promise<void>((resolve) => {
      fertig = resolve;
    }));
    laden();
    const ergebnis = dienst.speichern([]);
    http.expectOne((request) => request.method === 'PUT')
      .flush({}, { status: 403, statusText: 'Forbidden' });
    await Promise.resolve();
    benutzer.set({ id: 'u2', name: 'Zweit', mandant: 'm2', rolle: 'inhaber' });
    TestBed.tick();
    laden('"2"');
    fertig();
    await expect(ergebnis).resolves.toBe('nicht-verfuegbar');
    http.expectNone((request) => request.method === 'GET');
  });

  it('meldet einen Netzfehler beim Speichern', async () => {
    laden();
    const ergebnis = dienst.speichern([]);
    http.expectOne((request) => request.method === 'PUT').error(new ProgressEvent('error'));
    await expect(ergebnis).resolves.toBe('fehler');
  });

  it('lässt den GET nach Zeitüberschreitung weiterlaufen und übernimmt ihn beim nächsten Öffnen', () => {
    const anfrage = http.expectOne((request) => request.method === 'GET');
    vi.advanceTimersByTime(1500);
    expect(anfrage.cancelled).toBe(false);
    expect(dienst.geladen()).toBe(true);
    expect(dienst.ladefehler()).toBe(false);
    expect(dienst.stand()).toBeNull();
    const spaeter = { ...dto, angepasst: true };
    anfrage.flush(spaeter, { headers: { ETag: '"3"' } });
    expect(dienst.stand()).toBeNull();
    dienst.oeffnen();
    expect(dienst.stand()).toEqual(spaeter);
    expect(dienst.bereit()).toBe(true);
  });

  it('setzt mit If-Match zurück und zeigt das Standardlayout', async () => {
    laden('"2"');
    const ergebnis = dienst.zuruecksetzen();
    const anfrage = http.expectOne((request) => request.url.endsWith('/api/v1/ich/startseite'));
    expect(anfrage.request.method).toBe('DELETE');
    expect(anfrage.request.headers.get('If-Match')).toBe('"2"');
    anfrage.flush(null, { status: 204, statusText: 'No Content' });
    await expect(ergebnis).resolves.toBe('gespeichert');
    expect(dienst.stand()).toMatchObject({ angepasst: false, geaendertAm: null, elemente: [] });
    expect(dienst.etag()).toBe('"0"');
  });

  it('verwirft den Stand beim Benutzerwechsel und lädt für die neue Kennung', () => {
    laden();
    benutzer.set({ id: 'u2', name: 'Zweit', mandant: 'm1', rolle: 'inhaber' });
    TestBed.tick();
    expect(dienst.stand()).toBeNull();
    const anfrage = http.expectOne((request) => request.url.endsWith('/api/v1/ich/startseite'));
    anfrage.flush(dto, { headers: { ETag: '"0"' } });
    expect(dienst.bereit()).toBe(true);
  });
});
