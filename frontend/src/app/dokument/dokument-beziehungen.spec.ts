import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideApi } from '../gemeinsam/api';
import { DokumentBeziehungen } from './dokument-beziehungen';

describe('DokumentBeziehungen', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [DokumentBeziehungen],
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

  it('zeigt sichtbare Fassungen und Anhänge mit verlinkten Dokumenten', async () => {
    const fixture = TestBed.createComponent(DokumentBeziehungen);
    fixture.componentRef.setInput('dokumentId', 'd1');
    fixture.detectChanges();
    await fixture.whenStable();
    http.expectOne('/api/v1/dubletten/beziehungen?dokumentId=d1').flush([
      { vonId: 'd2', zuId: 'd1', typ: 'FASSUNG' },
      { vonId: 'd3', zuId: 'd1', typ: 'ANHANG' },
    ]);
    http.expectOne('/api/v1/dokumente/d2').flush({ id: 'd2', titel: 'Fassung' });
    http.expectOne('/api/v1/dokumente/d1').flush({ id: 'd1', titel: 'Hauptdokument' });
    http.expectOne('/api/v1/dokumente/d3').flush({ id: 'd3', titel: 'Anhang' });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Fassung von');
    expect(element.textContent).toContain('Anhang zu');
    expect([...element.querySelectorAll('a')].map((a) => a.getAttribute('href'))).toEqual([
      '/dokument/d2',
      '/dokument/d1',
      '/dokument/d3',
      '/dokument/d1',
    ]);
  });

  it('meldet einen Ladefehler statt eine leere Liste vorzutäuschen', async () => {
    const fixture = TestBed.createComponent(DokumentBeziehungen);
    fixture.componentRef.setInput('dokumentId', 'd1');
    fixture.detectChanges();
    await fixture.whenStable();
    http
      .expectOne('/api/v1/dubletten/beziehungen?dokumentId=d1')
      .flush(null, { status: 500, statusText: 'Fehler' });
    await fixture.whenStable();
    expect(
      (fixture.nativeElement as HTMLElement).querySelector('[role=alert]')?.textContent,
    ).toContain('konnten nicht geladen werden');
  });
});
