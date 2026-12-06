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
  let http: HttpTestingController;
  let dienst: StartseiteAnpassungService;

  const dto: StartseiteDto = {
    angepasst: false,
    geaendertAm: null,
    elemente: [],
    katalog: MENUE.map((punkt) => ({ id: punkt.element, eingefuehrt: 'Bestand' })),
  };

  beforeEach(() => {
    benutzer.set({ id: 'u1', name: 'Test', mandant: 'm1', rolle: 'inhaber' });
    online.set(true);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ONLINE, useValue: online },
        {
          provide: AnmeldungService,
          useValue: { angemeldet: computed(() => true), benutzer: benutzer.asReadonly() },
        },
      ],
    });
    dienst = TestBed.inject(StartseiteAnpassungService);
    http = TestBed.inject(HttpTestingController);
    TestBed.tick();
  });

  afterEach(() => http.verify());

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

  it('behandelt 404 als stillen Standardlayout-Fallback', () => {
    const anfrage = http.expectOne((request) => request.url.endsWith('/api/v1/ich/startseite'));
    anfrage.flush({}, { status: 404, statusText: 'Not Found' });
    expect(dienst.geladen()).toBe(true);
    expect(dienst.ladefehler()).toBe(false);
    expect(dienst.bereit()).toBe(false);
    expect(dienst.stand()).toBeNull();
  });

  it('speichert ausschliesslich mit If-Match und übernimmt den neuen Stand', async () => {
    laden();
    const aenderung: StartseiteElement[] = [{ id: 'suche', zustand: 'FAVORIT', position: 0 }];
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

  it.each([412, 428])('meldet Status %s als Konflikt und lädt den Stand neu', async (status) => {
    laden();
    const ergebnis = dienst.speichern([]);
    http
      .expectOne((request) => request.url.endsWith('/api/v1/ich/startseite'))
      .flush({}, { status, statusText: 'Conflict' });
    await expect(ergebnis).resolves.toBe('konflikt');
    const neu = { ...dto, angepasst: true };
    const nachladen = http.expectOne(
      (request) => request.method === 'GET' && request.url.endsWith('/api/v1/ich/startseite'),
    );
    nachladen.flush(neu, { headers: { ETag: '"2"' } });
    expect(dienst.etag()).toBe('"2"');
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
