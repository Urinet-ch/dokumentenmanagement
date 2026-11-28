import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Dokument, provideApi } from '../gemeinsam/api';
import { DublettenVergleich } from './dubletten-vergleich';

const DOKUMENT: Dokument = {
  id: 'd1',
  titel: 'Testbeleg',
  eingang: '2026-11-28T10:00:00Z',
  quelle: 'SCAN',
  tags: [],
  vertraulichkeit: 'NORMAL',
  status: 'EINGANGSKORB',
  fristAbgelaufen: false,
  version: 1,
  warnungen: [],
  pdfaFehlt: false,
  unsicher: [],
  versionen: [],
  klassifikationen: {},
  klassifikationenUngueltig: [],
};

describe('DublettenVergleich', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DublettenVergleich],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideApi(''),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function zeigen() {
    const fixture = TestBed.createComponent(DublettenVergleich);
    fixture.componentRef.setInput('dokument', DOKUMENT);
    fixture.detectChanges();
    await fixture.whenStable();
    return fixture;
  }

  it('zeigt sichtbare Dokumente und die Trefferstufe im Vergleich', async () => {
    const fixture = await zeigen();
    http
      .expectOne('/api/v1/dubletten?dokumentId=d1')
      .flush([{ id: 't1', dokumentId: 'd1', kandidatId: 'd2', stufe: 'SICHER' }]);
    http.expectOne('/api/v1/dokumente/d2').flush({
      ...DOKUMENT,
      id: 'd2',
      titel: 'Testkopie',
      quelle: 'GENERATOR',
      finanz: { betrag: 1234.5, waehrung: 'CHF' },
    });
    await fixture.whenStable();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).toContain('sicher');
    expect(text).toContain('Testbeleg');
    expect(text).toContain('Testkopie');
    expect(text).toContain('Generator');
    expect(text).toContain("CHF 1'234.50");
    expect((fixture.nativeElement as HTMLElement).querySelector('a')?.getAttribute('href')).toBe(
      '/dokument/d2',
    );
  });

  it('zeigt bei unsichtbarem Gegenstück nur einen allgemeinen Hinweis', async () => {
    const fixture = await zeigen();
    http
      .expectOne('/api/v1/dubletten?dokumentId=d1')
      .flush([{ dokumentId: 'd1', hinweis: 'nicht sichtbar', stufe: 'SICHER' }]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('das Sie nicht sehen dürfen');
    expect(element.textContent).not.toContain('sicher');
    expect(element.querySelector('a')).toBeNull();
    http.expectNone('/api/v1/dokumente/d2');
  });

  it('meldet Fehler beim Laden des Gegenstücks statt einen unvollständigen Vergleich zu zeigen', async () => {
    const fixture = await zeigen();
    http
      .expectOne('/api/v1/dubletten?dokumentId=d1')
      .flush([{ id: 't1', dokumentId: 'd1', kandidatId: 'd2', stufe: 'SICHER' }]);
    http.expectOne('/api/v1/dokumente/d2').flush(null, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[role=alert]')?.textContent).toContain('konnte nicht geladen');
    expect(element.querySelector('a')).toBeNull();
  });

  it('zeigt die Vorschau des Gegenstücks und gibt ihre Adresse beim Entfernen frei', async () => {
    const createObjectURL = vi.fn(() => 'blob:test');
    const revokeObjectURL = vi.fn();
    const OriginalURL = URL;
    vi.stubGlobal(
      'URL',
      Object.assign(class extends OriginalURL {}, { createObjectURL, revokeObjectURL }),
    );
    try {
      const fixture = await zeigen();
      http.expectOne('/api/v1/dubletten?dokumentId=d1').flush([
        { id: 't1', dokumentId: 'd1', kandidatId: 'd2', stufe: 'SICHER' },
      ]);
      http.expectOne('/api/v1/dokumente/d2').flush({
        ...DOKUMENT, id: 'd2', titel: 'Testkopie', seiten: 1,
      });
      await fixture.whenStable();
      http.expectOne('/api/v1/dokumente/d2/vorschau?seite=1').flush(new Blob(['bild']));
      await fixture.whenStable();
      expect((fixture.nativeElement as HTMLElement).querySelector('app-dubletten-vorschau img')
        ?.getAttribute('src')).toBe('blob:test');
      expect(revokeObjectURL).not.toHaveBeenCalled();
      fixture.destroy();
      expect(revokeObjectURL).toHaveBeenCalledWith('blob:test');
    } finally {
      vi.unstubAllGlobals();
    }
  });
});
