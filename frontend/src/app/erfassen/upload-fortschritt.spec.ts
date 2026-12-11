import { HttpClient, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { DokumenteService } from '../gemeinsam/api';
import { UploadErgebnis } from './upload-port';
import { UploadFortschritt } from './upload-fortschritt';

describe('UploadFortschritt', () => {
  let http: HttpTestingController;
  let fortschritt: UploadFortschritt;

  beforeEach(() => {
    window.sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        UploadFortschritt,
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: DokumenteService,
          useValue: {
            apiV1DokumenteIdGet: (id: string) => TestBed.inject(HttpClient).get(`/api/v1/dokumente/${id}`),
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fortschritt = TestBed.inject(UploadFortschritt);
  });

  afterEach(() => {
    http.verify();
    window.sessionStorage.clear();
    vi.useRealTimers();
  });

  it('behält laufende Uploads für denselben Benutzer und Mandanten und stoppt nach Abschluss', async () => {
    vi.useFakeTimers();
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([angenommen()]);
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({ status: 'VERARBEITUNG', fehler: null });
    expect(fortschritt.eintraege()[0].status).toBe('VERARBEITUNG');

    fortschritt.benutzerWechsel(null);
    expect(fortschritt.eintraege()).toEqual([]);
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    expect(fortschritt.eintraege()[0].status).toBe('VERARBEITUNG');
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({ status: 'EINGANGSKORB', fehler: null });
    expect(fortschritt.eintraege()[0].status).toBe('EINGANGSKORB');

    await vi.advanceTimersByTimeAsync(9_000);
    http.expectNone('/api/v1/dokumente/dokument-1');
  });

  it('trennt Einträge zwischen Benutzern und Mandanten', () => {
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([angenommen()]);
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-2', mandant: 'urinet' });
    expect(fortschritt.eintraege()).toEqual([]);
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'vhf-gsk' });
    expect(fortschritt.eintraege()).toEqual([]);
    http.expectNone('/api/v1/dokumente/dokument-1');
  });

  it('zeigt Ablehnungen und Dubletten ohne Statusabfrage', () => {
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([
      { datei: 'abgelehnt.pdf', status: 'ABGELEHNT' },
      { datei: 'vorhanden.pdf', status: 'DUBLETTE' },
    ]);

    expect(fortschritt.eintraege().map((eintrag) => eintrag.status)).toEqual(['ABGELEHNT', 'DUBLETTE']);
    http.expectNone((anfrage) => anfrage.url.startsWith('/api/v1/dokumente/'));
  });

  it('macht einen fehlgeschlagenen Statusabruf sichtbar und bietet erneutes Abfragen an', async () => {
    vi.useFakeTimers();
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([angenommen()]);
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({}, { status: 401, statusText: 'Unauthorized' });

    expect(fortschritt.eintraege()[0].abfrageFehler).toBe(true);
    fortschritt.erneutAbfragen('dokument-1');
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({ status: 'EINGANGSKORB', fehler: null });
    expect(fortschritt.eintraege()[0].status).toBe('EINGANGSKORB');
  });

  it('entfernt ein Dokument, das für diesen Benutzer nicht sichtbar ist', async () => {
    vi.useFakeTimers();
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([angenommen()]);
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({}, { status: 404, statusText: 'Not Found' });

    expect(fortschritt.eintraege()).toEqual([]);
    await vi.advanceTimersByTimeAsync(9_000);
    http.expectNone('/api/v1/dokumente/dokument-1');
  });
});

function angenommen(): UploadErgebnis {
  return { id: 'dokument-1', datei: 'scan.pdf', status: 'NEU' };
}
