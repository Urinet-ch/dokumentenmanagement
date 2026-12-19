import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { DokumenteService } from '../gemeinsam/api';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { DublettenVorschau } from './dubletten-vorschau';

describe('DublettenVorschau', () => {
  const api = { apiV1DokumenteIdVorschauGet: vi.fn() };
  let createUrl: ReturnType<typeof vi.fn>;
  let revokeUrl: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    api.apiV1DokumenteIdVorschauGet.mockReset();
    createUrl = vi.fn(() => 'blob:synthetische-vorschau');
    revokeUrl = vi.fn();
    const OriginalURL = URL;
    vi.stubGlobal(
      'URL',
      Object.assign(class extends OriginalURL {}, {
        createObjectURL: createUrl,
        revokeObjectURL: revokeUrl,
      }),
    );
    TestBed.configureTestingModule({
      imports: [DublettenVorschau],
      providers: [{ provide: DokumenteService, useValue: api }],
    });
  });

  afterEach(() => vi.unstubAllGlobals());

  function fixture(seiten: number | null | undefined) {
    const ergebnis = TestBed.createComponent(DublettenVorschau);
    ergebnis.componentRef.setInput('id', 'dokument-1');
    ergebnis.componentRef.setInput('titel', 'Synthetischer Beleg');
    ergebnis.componentRef.setInput('seiten', seiten);
    ergebnis.detectChanges();
    return ergebnis;
  }

  it('fordert ohne Seitenzahl keine Vorschau an', async () => {
    const ergebnis = fixture(0);
    await ergebnis.whenStable();
    ergebnis.detectChanges();

    expect(api.apiV1DokumenteIdVorschauGet).not.toHaveBeenCalled();
    expect(ergebnis.nativeElement.textContent).toContain(
      TEXTE.eingangskorb.dubletten.vorschauFehlt,
    );
    ergebnis.destroy();
  });

  it('zeigt die erste Vorschauseite mit zugänglichem Alternativtext', async () => {
    const vorschau = new Blob(['bild']);
    api.apiV1DokumenteIdVorschauGet.mockReturnValue(of(vorschau));
    const ergebnis = fixture(2);
    await ergebnis.whenStable();
    ergebnis.detectChanges();

    expect(api.apiV1DokumenteIdVorschauGet).toHaveBeenCalledExactlyOnceWith('dokument-1', 1);
    expect(createUrl).toHaveBeenCalledExactlyOnceWith(vorschau);
    const bild = ergebnis.nativeElement.querySelector('img') as HTMLImageElement;
    expect(bild.getAttribute('src')).toBe('blob:synthetische-vorschau');
    expect(bild.alt).toBe(TEXTE.eingangskorb.dubletten.vorschau('Synthetischer Beleg'));

    ergebnis.componentRef.setInput('seiten', null);
    ergebnis.detectChanges();
    await ergebnis.whenStable();
    ergebnis.detectChanges();
    expect(revokeUrl).toHaveBeenCalledExactlyOnceWith('blob:synthetische-vorschau');
    expect(ergebnis.nativeElement.querySelector('img')).toBeNull();
    ergebnis.destroy();
  });

  it('zeigt einen Fehlerzustand, wenn die Vorschau nicht geladen werden kann', async () => {
    api.apiV1DokumenteIdVorschauGet.mockReturnValue(
      throwError(() => new Error('Vorschau nicht verfügbar')),
    );
    const ergebnis = fixture(1);
    await ergebnis.whenStable();
    ergebnis.detectChanges();

    expect(ergebnis.nativeElement.querySelector('[role=status]')?.textContent).toContain(
      TEXTE.eingangskorb.dubletten.vorschauFehler,
    );
    expect(ergebnis.nativeElement.querySelector('img')).toBeNull();
    ergebnis.destroy();
  });
});
