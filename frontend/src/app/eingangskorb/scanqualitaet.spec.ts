import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideApi } from '../gemeinsam/api';
import { Scanqualitaet } from './scanqualitaet';

describe('Scanqualitaet', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [Scanqualitaet],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideApi('')],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.unstubAllGlobals();
  });

  it('zeigt Gründe und lädt die Vorschau der gewählten Seite', async () => {
    const freigeben = vi.fn();
    vi.stubGlobal('URL', Object.assign(class extends URL {}, {
      createObjectURL: vi.fn(() => 'blob:test'),
      revokeObjectURL: freigeben,
    }));
    const fixture = TestBed.createComponent(Scanqualitaet);
    fixture.componentRef.setInput('dokumentId', 'd1');
    fixture.componentRef.setInput('vermerke', [
      { seite: 1, grund: 'AUFLOESUNG', wert: 150 },
      { seite: 2, grund: 'WENIG_ZEICHEN', wert: 2 },
    ]);
    fixture.detectChanges();
    await fixture.whenStable();
    http.expectOne('/api/v1/dokumente/d1/vorschau?seite=1').flush(new Blob(['bild']));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Geringe Auflösung');
    expect(element.querySelector('img')?.getAttribute('alt')).toContain('Seite 1');
    (element.querySelector('[data-seite="2"]') as HTMLButtonElement).click();
    fixture.detectChanges();
    await fixture.whenStable();
    http.expectOne('/api/v1/dokumente/d1/vorschau?seite=2').flush(new Blob(['bild']));
    await fixture.whenStable();
    expect(element.textContent).toContain('Wenige erkannte Zeichen');
    expect(element.querySelector('img')?.getAttribute('alt')).toContain('Seite 2');
    expect(freigeben).toHaveBeenCalledWith('blob:test');
    fixture.destroy();
  });

  it('meldet einen fehlgeschlagenen Vorschauladevorgang', async () => {
    const fixture = TestBed.createComponent(Scanqualitaet);
    fixture.componentRef.setInput('dokumentId', 'd1');
    fixture.componentRef.setInput('vermerke', [{ seite: 1, grund: 'AUFLOESUNG', wert: 150 }]);
    fixture.detectChanges();
    await fixture.whenStable();
    http.expectOne('/api/v1/dokumente/d1/vorschau?seite=1')
      .flush(null, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Vorschau konnte nicht geladen');
    fixture.destroy();
  });
});
