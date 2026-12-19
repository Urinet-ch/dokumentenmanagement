import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { anmeldungInterceptor } from './anmeldung.interceptor';
import { AnmeldungService } from './anmeldung.service';

describe('anmeldungInterceptor (Req 2.1)', () => {
  let http: HttpClient;
  let kontrolle: HttpTestingController;
  const anmeldung = { gueltigesAccessToken: async () => 'token-1', sitzungAbgelaufen: vi.fn() };
  const tokenAbwarten = () => new Promise((fertig) => setTimeout(fertig));

  beforeEach(() => {
    anmeldung.sitzungAbgelaufen.mockReset();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([anmeldungInterceptor])),
        provideHttpClientTesting(),
        { provide: AnmeldungService, useValue: anmeldung },
      ],
    });
    http = TestBed.inject(HttpClient);
    kontrolle = TestBed.inject(HttpTestingController);
  });

  afterEach(() => kontrolle.verify());

  it('sendet das Token nur an die eigene API', async () => {
    http.get('/api/v1/dokumente').subscribe();
    http.get('https://archiv-auth.apps.urinet.ch/realms/x').subscribe();
    http.get('https://fremd.test/api/v1/x').subscribe();
    await tokenAbwarten();
    expect(kontrolle.expectOne('/api/v1/dokumente').request.headers.get('Authorization')).toBe('Bearer token-1');
    expect(kontrolle.expectOne('https://archiv-auth.apps.urinet.ch/realms/x').request.headers.has('Authorization')).toBe(
      false,
    );
    expect(kontrolle.expectOne('https://fremd.test/api/v1/x').request.headers.has('Authorization')).toBe(false);
  });

  it('beendet die Sitzung bei 401, nicht bei 403', async () => {
    http.get('/api/v1/a').subscribe({ error: () => undefined });
    http.get('/api/v1/b').subscribe({ error: () => undefined });
    await tokenAbwarten();
    kontrolle.expectOne('/api/v1/a').flush(null, { status: 403, statusText: 'Forbidden' });
    expect(anmeldung.sitzungAbgelaufen).not.toHaveBeenCalled();
    kontrolle.expectOne('/api/v1/b').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(anmeldung.sitzungAbgelaufen).toHaveBeenCalledOnce();
  });

  it('behält die Sitzung bei einem 502 der Benutzerverwaltung', async () => {
    let status: number | undefined;
    http.post('/api/v1/benutzer', {}).subscribe({ error: (fehler) => status = fehler.status });
    await tokenAbwarten();
    kontrolle.expectOne('/api/v1/benutzer').flush(
      { fehlercode: 'IDENTITAETSDIENST_FEHLER' }, { status: 502, statusText: 'Bad Gateway' },
    );
    expect(status).toBe(502);
    expect(anmeldung.sitzungAbgelaufen).not.toHaveBeenCalled();
  });

  it('verwirft die Sitzung bei einer Step-up-Aufforderung nicht', async () => {
    http.patch('/api/v1/mandant/einstellungen', {}).subscribe({ error: () => undefined });
    await tokenAbwarten();
    kontrolle.expectOne('/api/v1/mandant/einstellungen').flush(
      { fehlercode: 'STEP_UP_NOETIG' }, { status: 401, statusText: 'Unauthorized' },
    );
    expect(anmeldung.sitzungAbgelaufen).not.toHaveBeenCalled();
  });

  it('verwirft die Sitzung bei einer Step-up-Aufforderung im Blob nicht', async () => {
    http.get('/api/v1/chat/auswertung/export', { responseType: 'blob' }).subscribe({ error: () => undefined });
    await tokenAbwarten();
    kontrolle.expectOne('/api/v1/chat/auswertung/export').flush(
      new Blob(['{"fehlercode":"STEP_UP_NOETIG"}'], { type: 'application/problem+json' }),
      { status: 401, statusText: 'Unauthorized' },
    );
    await tokenAbwarten();
    expect(anmeldung.sitzungAbgelaufen).not.toHaveBeenCalled();
  });

  it('beendet die Sitzung bei einem anderen 401 im Blob', async () => {
    http.get('/api/v1/chat/auswertung/export', { responseType: 'blob' }).subscribe({ error: () => undefined });
    await tokenAbwarten();
    kontrolle.expectOne('/api/v1/chat/auswertung/export').flush(
      new Blob(['{"fehlercode":"NICHT_ANGEMELDET"}'], { type: 'application/problem+json' }),
      { status: 401, statusText: 'Unauthorized' },
    );
    await tokenAbwarten();
    expect(anmeldung.sitzungAbgelaufen).toHaveBeenCalledOnce();
  });
});
