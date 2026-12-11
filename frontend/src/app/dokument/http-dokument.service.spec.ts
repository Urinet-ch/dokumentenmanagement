import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideApi } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { HttpDokumentService } from './http-dokument.service';
import { firstValueFrom } from 'rxjs';

describe('HttpDokumentService (Req 14.6)', () => {
  let dienst: HttpDokumentService;
  let http: HttpTestingController;
  const anmeldung = { benutzer: vi.fn((): { rolle: 'inhaber' | 'treuhaender' } => ({ rolle: 'inhaber' })) };

  beforeEach(() => {
    anmeldung.benutzer.mockReturnValue({ rolle: 'inhaber' });
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideApi(''),
        HttpDokumentService,
        { provide: AnmeldungService, useValue: anmeldung },
      ],
    });
    dienst = TestBed.inject(HttpDokumentService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  afterEach(() => vi.restoreAllMocks());

  it('fragt die PDF/A-Adresse als JSON an, damit das Archiv nicht umleitet', () => {
    dienst.adresse('d1', 'pdfa', 'vorschau').subscribe();
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    expect(anfrage.request.headers.get('Accept')).toBe('application/json');
    expect(anfrage.request.params.get('variante')).toBe('pdfa');
    expect(anfrage.request.params.get('ansicht')).toBe('vorschau');
    expect(anfrage.request.params.has('nr')).toBe(false);
    anfrage.flush({ url: 'https://s3.example/x', gueltigBis: '2026-11-08T10:05:00Z' });
  });

  it('holt beim Original die erste Datei', () => {
    dienst.adresse('d1', 'original', 'download').subscribe();
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    expect(anfrage.request.params.get('variante')).toBe('original');
    expect(anfrage.request.params.get('nr')).toBe('1');
    expect(anfrage.request.params.get('ansicht')).toBe('download');
    anfrage.flush({ url: 'https://s3.example/x', gueltigBis: '2026-11-08T10:05:00Z' });
  });

  it.each(['inhaber', 'treuhaender'] as const)('holt für %s eine gewählte Originaldatei', (rolle) => {
    anmeldung.benutzer.mockReturnValue({ rolle });
    dienst.adresse('d1', 'original', 'vorschau', 2).subscribe();
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    expect(anfrage.request.params.get('nr')).toBe('2');
    expect(anfrage.request.params.get('ansicht')).toBe('vorschau');
    if (rolle === 'treuhaender') {
      vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:http://localhost/datei');
      anfrage.flush(new Blob(['synthetisch'], { type: 'application/pdf' }));
    } else {
      anfrage.flush({ url: 'https://s3.example/x', gueltigBis: '2026-11-08T10:05:00Z' });
    }
  });

  it('holt Treuhänderdateien als geschützten API-Stream statt als Object-Storage-Link', () => {
    anmeldung.benutzer.mockReturnValue({ rolle: 'treuhaender' });
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:http://localhost/datei');
    let adresse: string | undefined;
    dienst.adresse('d1', 'original', 'download').subscribe((wert) => (adresse = wert.url));
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    expect(anfrage.request.responseType).toBe('blob');
    expect(anfrage.request.params.get('variante')).toBe('original');
    expect(anfrage.request.params.get('nr')).toBe('1');
    expect(anfrage.request.params.get('ansicht')).toBe('download');
    anfrage.flush(new Blob(['synthetisch'], { type: 'application/pdf' }));
    expect(adresse).toBe('blob:http://localhost/datei');
  });

  it('übernimmt den RFC-5987-Dateinamen aus Content-Disposition für Treuhänder-Downloads', async () => {
    anmeldung.benutzer.mockReturnValue({ rolle: 'treuhaender' });
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:http://localhost/datei');
    const ergebnis = firstValueFrom(dienst.adresse('d1', 'original', 'download'));
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    anfrage.flush(new Blob(['synthetisch'], { type: 'application/pdf' }), {
      headers: {
        'Content-Disposition': 'attachment; filename="fallback.pdf"; filename*=UTF-8\'\'Rechnung%20%C3%A4.pdf',
      },
    });
    expect(await ergebnis).toMatchObject({ dateiname: 'Rechnung ä.pdf' });
  });

  it('übernimmt filename aus Content-Disposition, wenn filename* fehlt', async () => {
    anmeldung.benutzer.mockReturnValue({ rolle: 'treuhaender' });
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:http://localhost/datei');
    const ergebnis = firstValueFrom(dienst.adresse('d1', 'original', 'download'));
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    anfrage.flush(new Blob(['synthetisch'], { type: 'application/pdf' }), {
      headers: { 'Content-Disposition': 'attachment; filename="original.pdf"' },
    });
    expect(await ergebnis).toMatchObject({ dateiname: 'original.pdf' });
  });

  it('ersetzt Pfadtrenner und entfernt führende Punkte im Dateinamen', async () => {
    anmeldung.benutzer.mockReturnValue({ rolle: 'treuhaender' });
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:http://localhost/datei');
    const ergebnis = firstValueFrom(dienst.adresse('d1', 'original', 'download'));
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    anfrage.flush(new Blob(['synthetisch'], { type: 'application/pdf' }), {
      headers: { 'Content-Disposition': 'attachment; filename="../../Ordner\\\\Rechnung.pdf"' },
    });
    expect(await ergebnis).toMatchObject({ dateiname: '_.._Ordner_Rechnung.pdf' });
  });

  it('lässt ohne gültigen Content-Disposition-Dateinamen den bisherigen Rückfall zu', async () => {
    anmeldung.benutzer.mockReturnValue({ rolle: 'treuhaender' });
    vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:http://localhost/datei');
    const ergebnis = firstValueFrom(dienst.adresse('d1', 'original', 'download'));
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    anfrage.flush(new Blob(['synthetisch'], { type: 'application/pdf' }));
    expect(await ergebnis).not.toHaveProperty('dateiname');
  });

  it('übernimmt für Treuhänder im Firmenmandanten die JSON-Download-Adresse', async () => {
    anmeldung.benutzer.mockReturnValue({ rolle: 'treuhaender' });
    const objectUrl = vi.spyOn(URL, 'createObjectURL');
    const ergebnis = firstValueFrom(dienst.adresse('d1', 'pdfa', 'vorschau'));
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/datei');
    expect(anfrage.request.headers.get('Accept')).toBe('application/json');
    expect(anfrage.request.params.get('ansicht')).toBe('vorschau');
    const adresse = { url: '/datei', gueltigBis: '2026-11-08T10:05:00Z' };
    anfrage.flush(new Blob([JSON.stringify(adresse)], { type: 'application/json' }), {
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
    });
    expect(await ergebnis).toEqual(adresse);
    expect(objectUrl).not.toHaveBeenCalled();
  });

  it('ändert mit If-Match aus der Version (Req 10.1)', () => {
    dienst.aendern('d1', 3, { titel: 'Neu', grund: 'Tippfehler' }).subscribe();
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1');
    expect(anfrage.request.method).toBe('PATCH');
    expect(anfrage.request.headers.get('If-Match')).toBe('"3"');
    expect(anfrage.request.body).toEqual({ titel: 'Neu', grund: 'Tippfehler' });
    anfrage.flush({});
  });

  it('holt das Vorschaubild der Seite als Blob', () => {
    dienst.vorschau('d1', 1).subscribe();
    const anfrage = http.expectOne((r) => r.url === '/api/v1/dokumente/d1/vorschau');
    expect(anfrage.request.params.get('seite')).toBe('1');
    expect(anfrage.request.responseType).toBe('blob');
    anfrage.flush(new Blob(['png']));
  });

  it('sucht Partner über die Kontakte', () => {
    dienst.kontakte('FC').subscribe();
    const anfrage = http.expectOne((r) => r.url === '/api/v1/kontakte');
    expect(anfrage.request.params.get('q')).toBe('FC');
    anfrage.flush([]);
  });
});
