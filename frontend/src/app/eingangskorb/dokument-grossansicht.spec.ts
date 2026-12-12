import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Subject, of, throwError } from 'rxjs';
import { HttpDokumentService } from '../dokument/http-dokument.service';
import { DokumentGrossansicht } from './dokument-grossansicht';

describe('DokumentGrossansicht (Req 8.13)', () => {
  const adresse = {
    url: 'https://example.invalid/dokument.pdf',
    gueltigBis: '2099-01-01T00:00:00Z',
  };
  const port = {
    vorschau: vi.fn(),
    adresse: vi.fn(),
  };
  let freigeben: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    port.vorschau.mockReset().mockReturnValue(of(new Blob(['bild'])));
    port.adresse.mockReset().mockReturnValue(of(adresse));
    freigeben = vi.fn();
    const OriginalURL = URL;
    vi.stubGlobal(
      'URL',
      Object.assign(class extends OriginalURL {}, {
        createObjectURL: vi
          .fn()
          .mockReturnValueOnce('blob:seite1')
          .mockReturnValueOnce('blob:seite2'),
        revokeObjectURL: freigeben,
      }),
    );
    TestBed.configureTestingModule({
      imports: [DokumentGrossansicht],
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: { id: 'd1', titel: 'Testbeleg', seiten: 2 } },
        { provide: MatDialogRef, useValue: { close: vi.fn() } },
      ],
    }).overrideComponent(DokumentGrossansicht, {
      set: { providers: [{ provide: HttpDokumentService, useValue: port }] },
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('lädt jede gewählte Seite geschützt, vergrössert sie und gibt Bilder frei', async () => {
    const fixture = TestBed.createComponent(DokumentGrossansicht);
    await fixture.whenStable();
    expect(port.vorschau).toHaveBeenCalledWith('d1', 1);
    expect(port.adresse).toHaveBeenCalledWith('d1', 'pdfa', 'vorschau', 1);
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-test=seitenzahl]')?.textContent).toContain('Seite 1 von 2');
    element.querySelector<HTMLButtonElement>('[data-test=naechste-seite]')!.click();
    element.querySelector<HTMLButtonElement>('[data-test=vergroessern]')!.click();
    await fixture.whenStable();
    expect(port.vorschau).toHaveBeenLastCalledWith('d1', 2);
    expect(element.querySelector('[data-test=seitenzahl]')?.textContent).toContain('Seite 2 von 2');
    expect(element.querySelector<HTMLImageElement>('[data-test=grosses-bild]')?.style.width).toBe(
      '125%',
    );
    expect(freigeben).toHaveBeenCalledWith('blob:seite1');
    fixture.destroy();
    expect(freigeben).toHaveBeenCalledWith('blob:seite2');
  });

  it('verwendet bei fehlender PDF/A-Datei das Original, auch ohne Seitenbilder', async () => {
    TestBed.overrideProvider(MAT_DIALOG_DATA, {
      useValue: { id: 'd1', titel: 'Fehler', seiten: 0 },
    });
    port.adresse
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 404 })))
      .mockReturnValueOnce(of(adresse));
    const fixture = TestBed.createComponent(DokumentGrossansicht);
    await fixture.whenStable();
    expect(port.vorschau).not.toHaveBeenCalled();
    expect(port.adresse).toHaveBeenLastCalledWith('d1', 'original', 'vorschau', 1);
    expect(fixture.nativeElement.querySelector('[data-test=datei-oeffnen]')).not.toBeNull();
  });

  it('erlaubt weitere Originaldateien, meldet eine fehlende Datei und begrenzt das Blättern', async () => {
    TestBed.overrideProvider(MAT_DIALOG_DATA, {
      useValue: { id: 'd1', titel: 'Fehler', seiten: 0 },
    });
    port.adresse
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 404 })))
      .mockReturnValueOnce(of(adresse))
      .mockReturnValueOnce(of(adresse))
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 404 })));
    const fixture = TestBed.createComponent(DokumentGrossansicht);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector<HTMLButtonElement>('[data-test=naechstes-original]')!.click();
    await fixture.whenStable();
    expect(port.adresse).toHaveBeenLastCalledWith('d1', 'original', 'vorschau', 2);
    expect(element.textContent).toContain('Originaldatei 2');
    element.querySelector<HTMLButtonElement>('[data-test=naechstes-original]')!.click();
    await fixture.whenStable();
    expect(port.adresse).toHaveBeenLastCalledWith('d1', 'original', 'vorschau', 3);
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      'nicht verfügbar oder nicht sichtbar',
    );
    expect(element.querySelector('[data-test=datei-oeffnen]')).toBeNull();
    const naechstes = element.querySelector<HTMLButtonElement>('[data-test=naechstes-original]')!;
    expect(naechstes.disabled).toBe(true);
    naechstes.click();
    await fixture.whenStable();
    expect(port.adresse).toHaveBeenCalledTimes(4);
    fixture.destroy();
  });

  it('sperrt das Blättern, wenn schon Original 1 fehlt', async () => {
    TestBed.overrideProvider(MAT_DIALOG_DATA, {
      useValue: { id: 'd1', titel: 'Fehler', seiten: 0 },
    });
    port.adresse
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 404 })))
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 404 })));
    const fixture = TestBed.createComponent(DokumentGrossansicht);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      'nicht verfügbar oder nicht sichtbar',
    );
    expect(
      element.querySelector<HTMLButtonElement>('[data-test=naechstes-original]')?.disabled,
    ).toBe(true);
    expect(port.adresse).toHaveBeenCalledTimes(2);
    fixture.destroy();
  });

  it('sperrt den Originalwechsel während einer Linkerneuerung und schliesst ein unbeantwortetes Fenster', async () => {
    TestBed.overrideProvider(MAT_DIALOG_DATA, {
      useValue: { id: 'd1', titel: 'Fehler', seiten: 0 },
    });
    const ausstehend = new Subject<typeof adresse>();
    port.adresse
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 404 })))
      .mockReturnValueOnce(of({ ...adresse, gueltigBis: '2000-01-01T00:00:00Z' }))
      .mockReturnValueOnce(ausstehend);
    vi.spyOn(window, 'open').mockReturnValue(window);
    const schliessen = vi.spyOn(window, 'close').mockImplementation(() => undefined);
    const fixture = TestBed.createComponent(DokumentGrossansicht);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector<HTMLAnchorElement>('[data-test=datei-oeffnen]')!.click();
    await fixture.whenStable();
    expect(
      element.querySelector<HTMLButtonElement>('[data-test=naechstes-original]')?.disabled,
    ).toBe(true);
    fixture.destroy();
    expect(schliessen).toHaveBeenCalledOnce();
  });

  it('zeigt Fehler ausdrücklich und versucht sie auf Wunsch erneut', async () => {
    port.vorschau.mockReturnValueOnce(throwError(() => new Error('offline')));
    port.adresse.mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 403 })));
    const fixture = TestBed.createComponent(DokumentGrossansicht);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelectorAll('[role=alert]').length).toBe(2);
    expect(port.adresse).toHaveBeenCalledTimes(1);
    const knoepfe = [...element.querySelectorAll('button')].filter((b) =>
      b.textContent?.includes('Erneut laden'),
    );
    knoepfe.forEach((b) => b.click());
    await fixture.whenStable();
    expect(port.adresse).toHaveBeenCalledTimes(2);
    expect(port.vorschau).toHaveBeenCalledTimes(2);
    expect(element.querySelectorAll('[role=alert]').length).toBe(0);
  });
});
