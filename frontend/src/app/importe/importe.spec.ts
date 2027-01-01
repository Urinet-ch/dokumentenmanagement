import { HttpErrorResponse, HttpEventType, HttpResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Observable, Subject, of } from 'rxjs';
import { ImporteService } from '../gemeinsam/api';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { Importe } from './importe';
import { MAX_GROESSE } from './import-logik';

describe('Importe: Upload und Liste (Aufgabe 4.4)', () => {
  let fixture: ComponentFixture<Importe>;
  let element: HTMLElement;
  let upload: Subject<unknown>;
  const service = {
    apiV1ImporteGet: vi.fn(),
    apiV1ImporteCrmPost: vi.fn(),
  };

  beforeEach(() => {
    upload = new Subject();
    service.apiV1ImporteGet.mockReset().mockReturnValue(
      of({
        eintraege: [
          {
            id: 'l1',
            art: 'kontakt',
            vollexport: true,
            dateiname: 'kontakte.csv',
            zeilen: 1234,
            status: 'VORSCHAU',
            erstellt: '2026-11-11T08:00:00Z',
          },
        ],
        gesamt: 1,
      }),
    );
    service.apiV1ImporteCrmPost.mockReset().mockReturnValue(upload);
    TestBed.configureTestingModule({
      imports: [Importe],
      providers: [provideRouter([]), { provide: ImporteService, useValue: service }],
    });
  });

  async function starten(liste?: Observable<unknown>) {
    if (liste) service.apiV1ImporteGet.mockReturnValue(liste);
    fixture = TestBed.createComponent(Importe);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  async function waehlen(datei: File) {
    const eingabe = element.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(eingabe, 'files', { value: [datei], configurable: true });
    eingabe.dispatchEvent(new Event('change'));
    await fixture.whenStable();
  }

  const knopf = (text: string) =>
    [...element.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === text)!;

  it('zeigt Laden, Berechtigungsfehler, Wiederholen und danach den Leerzustand', async () => {
    const liste = new Subject<unknown>();
    await starten(liste);
    expect(element.textContent).toContain(TEXTE.importe.laden);
    const status = element.querySelector<HTMLElement>('[data-test=listen-status]')!;
    expect(status.getAttribute('role')).toBe('status');
    expect(status.getAttribute('aria-live')).toBe('polite');
    const art = element.querySelector<HTMLSelectElement>('[data-test=art]')!;
    art.focus();
    expect(status.textContent?.trim()).toBe(TEXTE.importe.laden);

    liste.error(new HttpErrorResponse({ status: 403 }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.httpFehler.keinZugriff,
    );
    expect(element.querySelector('[data-test=listen-status]')).toBe(status);
    expect(status.textContent?.trim()).toBe('');
    expect(document.activeElement).toBe(art);

    const erneut = new Subject<unknown>();
    service.apiV1ImporteGet.mockReturnValue(erneut);
    element.querySelector<HTMLButtonElement>('[data-test=importe-neu-laden]')!.click();
    art.focus();
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.importe.laden);
    expect(status.textContent?.trim()).toBe(TEXTE.importe.laden);

    erneut.next({ eintraege: [], gesamt: 0 });
    erneut.complete();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.importe.keineLaeufe);
    expect(element.querySelector('[data-test=listen-status]')).toBe(status);
    expect(status.textContent?.trim()).toBe(TEXTE.importe.keineLaeufe);
    expect(
      [...element.querySelectorAll('[role=status]')].filter(
        (meldung) => meldung.textContent?.trim() === TEXTE.importe.keineLaeufe,
      ),
    ).toHaveLength(1);
    expect(document.activeElement).toBe(art);
    expect(element.querySelector('[role=alert]')).toBeNull();
  });

  it('verwirft eine verspätete Antwort der vorherigen Listenauswahl', async () => {
    const eintrag = (id: string) => ({
      id,
      art: 'kontakt',
      dateiname: `${id}.csv`,
      zeilen: 1,
      status: 'VORSCHAU',
      erstellt: '2026-11-11T08:00:00Z',
    });
    await starten(
      of({
        eintraege: Array.from({ length: 20 }, (_, nr) => eintrag(`seite-${nr}`)),
        gesamt: 21,
      }),
    );

    const alt = new Subject<unknown>();
    const neu = new Subject<unknown>();
    service.apiV1ImporteGet.mockReset().mockReturnValueOnce(alt).mockReturnValueOnce(neu);
    const weiter = knopf(TEXTE.importe.weiter);
    weiter.click();
    weiter.click();
    fixture.detectChanges();

    neu.next({ eintraege: [eintrag('neu')], gesamt: 21 });
    neu.complete();
    await fixture.whenStable();
    fixture.detectChanges();
    alt.next({ eintraege: [eintrag('alt')], gesamt: 21 });
    alt.complete();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.textContent).toContain('neu.csv');
    expect(element.textContent).not.toContain('alt.csv');
  });

  it('behält beim Blättern Liste und Knopf und wiederholt nach einem Fehler die gewünschte Seite', async () => {
    const eintraege = Array.from({ length: 20 }, (_, nr) => ({
      id: `l${nr}`,
      art: 'kontakt',
      dateiname: `l${nr}.csv`,
      zeilen: 1,
      status: 'VORSCHAU',
      erstellt: '2026-11-11T08:00:00Z',
    }));
    await starten(of({ eintraege, gesamt: 21 }));
    const zweite = new Subject<unknown>();
    service.apiV1ImporteGet.mockReset().mockReturnValue(zweite);
    const weiter = knopf(TEXTE.importe.weiter);
    weiter.click();
    fixture.detectChanges();
    expect(weiter.isConnected).toBe(true);

    zweite.error(new HttpErrorResponse({ status: 503 }));
    fixture.detectChanges();
    element.querySelector<HTMLButtonElement>('[data-test=importe-neu-laden]')!.click();
    expect(service.apiV1ImporteGet).toHaveBeenLastCalledWith(20, 1);
  });

  it('lässt den CRM-Import nach dem Verlassen der Seite fertig laufen, ohne zu navigieren', async () => {
    await starten();
    await waehlen(new File(['Name\nBeispiel'], 'kontakte.csv', { type: 'text/csv' }));
    const navigieren = vi.spyOn(TestBed.inject(Router), 'navigate');
    knopf(TEXTE.importe.hochladen).click();

    fixture.destroy();
    expect(upload.observed).toBe(true);
    upload.next(new HttpResponse({ status: 202, body: { lauf: { id: 'lauf-1' } } }));
    upload.complete();

    expect(navigieren).not.toHaveBeenCalled();
  });

  it('zeigt die bisherigen Läufe mit Status und Zählern', async () => {
    await starten();
    const lauf = element.querySelector('[data-test=lauf]')!;
    expect(lauf.querySelector('a')!.getAttribute('href')).toBe('/importe/l1');
    expect(lauf.textContent).toContain(TEXTE.importe.status['VORSCHAU']);
    expect(lauf.textContent).toContain("1'234");
    expect(lauf.textContent).toContain(TEXTE.importe.vollexportMarke);
  });

  it('kennzeichnet einen Uploadfehler als Alarm', async () => {
    await starten();
    await waehlen(new File(['Name\nBeispiel'], 'kontakte.csv', { type: 'text/csv' }));
    knopf(TEXTE.importe.hochladen).click();
    fixture.detectChanges();

    upload.error(new HttpErrorResponse({ status: 503 }));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=alert]')?.textContent?.trim()).toBeTruthy();
  });

  it('sendet einen CRM-Import bei Doppelklick einmal und erlaubt nach Fehler den erneuten Versuch', async () => {
    await starten();
    await waehlen(new File(['Name\nBeispiel'], 'kontakte.csv', { type: 'text/csv' }));
    const hochladen = knopf(TEXTE.importe.hochladen);
    const klick = () => hochladen.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    klick();
    klick();
    expect(service.apiV1ImporteCrmPost).toHaveBeenCalledTimes(1);
    fixture.detectChanges();
    expect(hochladen.disabled).toBe(true);

    upload.error(new HttpErrorResponse({ status: 503 }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(hochladen.disabled).toBe(false);

    upload = new Subject();
    service.apiV1ImporteCrmPost.mockReturnValue(upload);
    klick();
    expect(service.apiV1ImporteCrmPost).toHaveBeenCalledTimes(2);
    expect(service.apiV1ImporteCrmPost.mock.calls[1][2])
      .toBe(service.apiV1ImporteCrmPost.mock.calls[0][2]);
    fixture.detectChanges();
    expect(hochladen.disabled).toBe(true);
    upload.error(new HttpErrorResponse({ status: 503 }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(hochladen.disabled).toBe(false);
  });

  it('beginnt nach geänderter Datei oder Vollexport-Auswahl einen neuen Versuch', async () => {
    await starten();
    await waehlen(new File(['Name\nBeispiel'], 'kontakte.csv'));
    const hochladen = knopf(TEXTE.importe.hochladen);
    hochladen.click();
    const erster = service.apiV1ImporteCrmPost.mock.calls[0][2];
    upload.error(new HttpErrorResponse({ status: 0 }));
    fixture.detectChanges();

    await waehlen(new File(['Name\nAnders'], 'kontakte.csv'));
    upload = new Subject();
    service.apiV1ImporteCrmPost.mockReturnValue(upload);
    hochladen.click();
    const zweiter = service.apiV1ImporteCrmPost.mock.calls[1][2];
    expect(zweiter).not.toBe(erster);
    upload.error(new HttpErrorResponse({ status: 0 }));
    fixture.detectChanges();

    element.querySelector<HTMLElement>('[data-test=vollexport] input')!.click();
    fixture.detectChanges();
    upload = new Subject();
    service.apiV1ImporteCrmPost.mockReturnValue(upload);
    hochladen.click();
    expect(service.apiV1ImporteCrmPost.mock.calls[2][2]).not.toBe(zweiter);
  });

  it('lehnt Dateien über 5 MiB ab, ohne sie hochzuladen (Req 13.10)', async () => {
    await starten();
    const gross = new File(['x'], 'gross.csv', { type: 'text/csv' });
    Object.defineProperty(gross, 'size', { value: MAX_GROESSE + 1 });
    await waehlen(gross);
    expect(element.querySelector('[role=alert]')!.textContent).toContain('grösser als 5 MiB');
    expect(knopf(TEXTE.importe.hochladen).disabled).toBe(true);
    expect(service.apiV1ImporteCrmPost).not.toHaveBeenCalled();
  });

  it('lädt mit Importart und Vollexport hoch und öffnet danach den Lauf (Req 13.7)', async () => {
    await starten();
    const router = TestBed.inject(Router);
    const navigieren = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const datei = new File(['Name\nA'], 'kontakte.csv', { type: 'text/csv' });
    await waehlen(datei);
    element.querySelector<HTMLInputElement>('[data-test=vollexport] input')!.click();
    await fixture.whenStable();
    knopf(TEXTE.importe.hochladen).click();
    await fixture.whenStable();
    expect(service.apiV1ImporteCrmPost).toHaveBeenCalledWith('kontakt', 'true', expect.any(String), datei, 'events', true);

    upload.next({ type: HttpEventType.UploadProgress, loaded: 1, total: 2 });
    await fixture.whenStable();
    expect(element.querySelector('[role=status]')!.textContent).toContain('50 %');
    upload.next(new HttpResponse({ status: 202, body: { lauf: { id: 'neu' } } }));
    expect(navigieren).toHaveBeenCalledWith(['/importe', 'neu']);
  });

  it('kennt bei Verkaufschancen keinen Vollexport', async () => {
    await starten();
    const auswahl = element.querySelector<HTMLSelectElement>('[data-test=art]')!;
    auswahl.value = 'verkaufschance';
    auswahl.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    expect(element.querySelector('[data-test=vollexport]')).toBeNull();
    await waehlen(new File(['Titel\nA'], 'chancen.csv'));
    knopf(TEXTE.importe.hochladen).click();
    expect(service.apiV1ImporteCrmPost).toHaveBeenCalledWith('verkaufschance', 'false', expect.any(String), expect.any(File), 'events', true);
  });
});
