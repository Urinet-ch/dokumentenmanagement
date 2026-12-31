import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { Subject } from 'rxjs';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { DokumenteService } from '../gemeinsam/api';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { HilfeLeiste } from '../hilfe/hilfe-leiste.service';
import { Upload } from './upload';
import { UploadEreignis, UploadPort } from './upload-port';
import { UploadFortschritt } from './upload-fortschritt';

class UploadAttrappe extends UploadPort {
  aufrufe: { namen: string[]; zusammenfassen: boolean }[] = [];
  antwort = new Subject<UploadEreignis>();
  hochladen(dateien: readonly File[], zusammenfassen: boolean) {
    this.aufrufe.push({ namen: dateien.map((d) => d.name), zusammenfassen });
    return this.antwort;
  }
}

const bild = (name: string) => new File(['x'], name, { type: 'image/jpeg' });
const pdf = (name: string) => new File(['%PDF'], name, { type: 'application/pdf' });

describe('Upload (Req 3.1, 3.3–3.8)', () => {
  let fixture: ComponentFixture<Upload>;
  let port: UploadAttrappe;
  let element: HTMLElement;

  beforeEach(async () => {
    port = new UploadAttrappe();
    TestBed.configureTestingModule({
      imports: [Upload],
      providers: [
        provideRouter([]),
        { provide: UploadPort, useValue: port },
        {
          provide: AnmeldungService,
          useValue: { benutzer: () => ({ id: 'benutzer-1', mandant: 'urinet' }) },
        },
        {
          provide: UploadFortschritt,
          useValue: { benutzerWechsel: vi.fn(), verfolgen: vi.fn((_dateien, quelle) => quelle) },
        },
      ],
    });
    fixture = TestBed.createComponent(Upload);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  });

  async function waehlen(...dateien: File[]) {
    const eingabe = element.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(eingabe, 'files', { value: dateien, configurable: true });
    eingabe.dispatchEvent(new Event('change'));
    await fixture.whenStable();
  }

  function knopf(text: string): HTMLButtonElement {
    const treffer = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => b.textContent?.trim() === text || b.getAttribute('aria-label') === text,
    );
    if (!treffer) {
      throw new Error(`Knopf «${text}» fehlt`);
    }
    return treffer;
  }

  const namen = () =>
    [...element.querySelectorAll('.datei-name')].map((e) => e.textContent?.trim());
  const ergebnisse = () =>
    [...element.querySelectorAll('[data-test=ergebnis]')].map((e) =>
      e.textContent?.replace(/\s+/g, ' ').trim(),
    );
  const checkbox = () => element.querySelector<HTMLInputElement>('input[type=checkbox]')!;

  async function senden(...ereignisse: UploadEreignis[]) {
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) =>
        new Set<string>([TEXTE.upload.hochladen, TEXTE.upload.erneutHochladen]).has(
          button.textContent?.trim() ?? '',
        ),
      )!
      .click();
    await fixture.whenStable();
    for (const ereignis of ereignisse) {
      port.antwort.next(ereignis);
      await fixture.whenStable();
    }
  }

  it('nimmt mehrere Dateien über die Auswahl an und lädt sie in einem Vorgang hoch', async () => {
    expect(element.querySelector('input[type=file]')!.hasAttribute('multiple')).toBe(true);
    await waehlen(pdf('a.pdf'), pdf('b.pdf'));
    expect(namen()).toEqual(['a.pdf', 'b.pdf']);
    await senden();
    expect(port.aufrufe).toEqual([{ namen: ['a.pdf', 'b.pdf'], zusammenfassen: false }]);
  });

  it('nimmt Dateien per Drag & Drop an', async () => {
    const zone = element.querySelector<HTMLElement>('[data-test=ablage]')!;
    const ziehen = new Event('dragover', { cancelable: true });
    zone.dispatchEvent(ziehen);
    await fixture.whenStable();
    expect(ziehen.defaultPrevented).toBe(true);
    expect(zone.classList).toContain('ziehen');
    const ablegen = Object.assign(new Event('drop', { cancelable: true }), {
      dataTransfer: { files: [bild('c.jpg')] },
    });
    zone.dispatchEvent(ablegen);
    await fixture.whenStable();
    expect(namen()).toEqual(['c.jpg']);
    expect(zone.classList).not.toContain('ziehen');
  });

  it('fasst mehrere Bilder in der gewählten Reihenfolge zu einem Dokument zusammen (Req 3.4)', async () => {
    await waehlen(bild('seite-1.jpg'), bild('seite-2.jpg'), bild('seite-3.jpg'));
    const nachUnten = knopf(TEXTE.upload.nachUnten('seite-1.jpg'));
    expect(nachUnten.textContent?.trim()).toBe('');
    expect(nachUnten.title).toBe(TEXTE.upload.nachUnten('seite-1.jpg'));
    expect(nachUnten.querySelector('app-symbol[name="pfeilRunter"]')).not.toBeNull();
    nachUnten.click();
    await fixture.whenStable();
    knopf(TEXTE.upload.entfernen('seite-3.jpg')).click();
    await fixture.whenStable();
    expect(namen()).toEqual(['seite-2.jpg', 'seite-1.jpg']);
    expect(checkbox().disabled).toBe(false);
    checkbox().click();
    await fixture.whenStable();
    await senden();
    expect(port.aufrufe[0]).toEqual({
      namen: ['seite-2.jpg', 'seite-1.jpg'],
      zusammenfassen: true,
    });
  });

  it('erlaubt «als ein Dokument» nicht für ein PDF oder ein einzelnes Bild', async () => {
    await waehlen(bild('a.jpg'));
    expect(checkbox().disabled).toBe(true);
    await waehlen(pdf('b.pdf'));
    expect(checkbox().disabled).toBe(true);
  });

  it('zeigt den Fortschritt und danach das Ergebnis je Datei (Req 3.5–3.7)', async () => {
    const fortschritt = TestBed.inject(UploadFortschritt);
    await waehlen(
      pdf('neu.pdf'),
      pdf('doppelt.pdf'),
      pdf('gross.pdf'),
      pdf('kaputt.pdf'),
      pdf('text.txt'),
    );
    await senden({ typ: 'fortschritt', prozent: 40 });
    expect(fortschritt.verfolgen).toHaveBeenCalledOnce();
    expect(element.querySelector('mat-progress-bar')?.getAttribute('aria-valuenow')).toBe('40');
    expect(element.querySelector('[role=status]')?.textContent).toContain('40 % übertragen');
    expect(knopf(TEXTE.upload.hochladen).disabled).toBe(true);

    port.antwort.next({
      typ: 'fertig',
      ergebnisse: [
        { datei: 'neu.pdf', status: 'NEU', id: 'd-1' },
        { datei: 'doppelt.pdf', status: 'DUBLETTE', vorhandenId: 'd-0' },
        {
          datei: 'gross.pdf',
          status: 'ABGELEHNT',
          fehler: { status: 413, fehlercode: 'DATEI_ZU_GROSS' },
        },
        {
          datei: 'kaputt.pdf',
          status: 'ABGELEHNT',
          fehler: {
            status: 422,
            fehlercode: 'DATEI_UNGUELTIG',
            detail: 'Die Datei ist beschädigt.',
          },
        },
        {
          datei: 'text.txt',
          status: 'ABGELEHNT',
          fehler: { status: 415, fehlercode: 'DATEITYP_UNBEKANNT' },
        },
      ],
    });

    await fixture.whenStable();
    expect(fortschritt.benutzerWechsel).toHaveBeenCalledWith({
      benutzer: 'benutzer-1',
      mandant: 'urinet',
    });

    expect(element.querySelector('mat-progress-bar')).toBeNull();
    expect(ergebnisse()).toEqual([
      `✓ ${TEXTE.upload.angenommen}`,
      `= ${TEXTE.upload.bereitsVorhanden} – ${TEXTE.upload.zumVorhandenen}`,
      `! ${TEXTE.upload.abgelehnt}: ${TEXTE.upload.fehlercode['DATEI_ZU_GROSS']} (DATEI_ZU_GROSS)`,
      `! ${TEXTE.upload.abgelehnt}: Die Datei ist beschädigt. (DATEI_UNGUELTIG)`,
      `! ${TEXTE.upload.abgelehnt}: ${TEXTE.upload.fehlercode['DATEITYP_UNBEKANNT']} (DATEITYP_UNBEKANNT)`,
    ]);
    expect(element.querySelector('a')?.getAttribute('href')).toBe('/dokument/d-0');
    expect(document.activeElement?.id).toBe('liste-titel');
    expect(document.activeElement?.textContent).toContain(TEXTE.upload.ergebnisse);
  });

  it('meldet «bereits vorhanden» auch ohne sichtbares Dokument, ohne Link', async () => {
    await waehlen(pdf('doppelt.pdf'));
    await senden({ typ: 'fertig', ergebnisse: [{ datei: 'doppelt.pdf', status: 'DUBLETTE' }] });
    expect(ergebnisse()).toEqual([`= ${TEXTE.upload.bereitsVorhanden}`]);
    expect(element.querySelector('a')).toBeNull();
  });

  it('zeigt Gesamtfehler als Meldung und behält die Dateien', async () => {
    await waehlen(pdf('a.pdf'));
    await senden({ typ: 'fehler', fehler: { status: 413, fehlercode: 'DATEI_ZU_GROSS' } });
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.upload.fehlerAnfrageZuGross,
    );
    expect(namen()).toEqual(['a.pdf']);
    expect(knopf(TEXTE.upload.erneutHochladen).disabled).toBe(false);

    port.antwort = new Subject();
    await senden({ typ: 'fehler', fehler: { status: 0 } });
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.httpFehler.verbindung,
    );
  });

  it('behält bei HTTP 422 Fehlercode und verständliche Upload-Meldung', async () => {
    await waehlen(pdf('ungueltig.pdf'));
    await senden();
    port.antwort.error(
      new HttpErrorResponse({
        status: 422,
        error: { fehlercode: 'DATEI_UNGUELTIG', detail: 'Die Datei konnte nicht gelesen werden.' },
      }),
    );
    await fixture.whenStable();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      'Die Datei konnte nicht gelesen werden. (DATEI_UNGUELTIG)',
    );
    expect(namen()).toEqual(['ungueltig.pdf']);
  });

  it('öffnet bei einem Uploadfehler die Hilfe und behält die Auswahl', async () => {
    await waehlen(pdf('a.pdf'));
    await senden({ typ: 'fehler', fehler: { status: 0 } });
    element.querySelector<HTMLAnchorElement>('a[href="/hilfe#erfassen-offline"]')!.click();
    expect(TestBed.inject(HilfeLeiste).anker()).toBe('erfassen-offline');
    expect(TestBed.inject(HilfeLeiste).offen()).toBe(true);
    expect(namen()).toEqual(['a.pdf']);
  });

  it('bietet die Hilfe auch bei einem abgelehnten Einzelergebnis an', async () => {
    await waehlen(pdf('a.pdf'));
    await senden({
      typ: 'fertig',
      ergebnisse: [{ datei: 'a.pdf', status: 'ABGELEHNT', fehler: { status: 422 } }],
    });
    const link = element.querySelector<HTMLAnchorElement>('a[href="/hilfe#erfassen-offline"]')!;
    link.click();
    expect(TestBed.inject(HilfeLeiste).anker()).toBe('erfassen-offline');
    expect(namen()).toEqual(['a.pdf']);
  });

  it.each([
    [0, TEXTE.httpFehler.verbindung, null],
    [401, TEXTE.anmeldung.abgelaufen, null],
    [403, TEXTE.httpFehler.keinZugriff, null],
    [404, TEXTE.httpFehler.nichtGefunden, null],
    [409, TEXTE.httpFehler.konflikt, null],
    [412, TEXTE.httpFehler.versionKonflikt, null],
    [422, TEXTE.httpFehler.eingabenUngueltig, null],
    [503, TEXTE.httpFehler.server, null],
  ])(
    'zeigt bei HTTP %s eine verständliche Meldung und behält die Datei',
    async (status, erwartet, retryAfter) => {
      await waehlen(pdf('wiederholen.pdf'));
      await senden({
        typ: 'fehler',
        fehler: { status, ...(retryAfter === null ? {} : { retryAfter }) },
      });

      expect(element.querySelector('[role=alert]')?.textContent).toContain(erwartet);
      expect(namen()).toEqual(['wiederholen.pdf']);
      expect(knopf(TEXTE.upload.erneutHochladen).disabled).toBe(false);
      knopf(TEXTE.upload.erneutHochladen).click();
      await fixture.whenStable();
      expect(port.aufrufe).toHaveLength(2);
      expect(element.querySelector('[role=alert]')).toBeNull();
    },
  );

  it('behält mehrere Dateien nach 401 und löst keinen zweiten Upload aus', async () => {
    await waehlen(pdf('a.pdf'), pdf('b.pdf'));

    await senden({ typ: 'fehler', fehler: { status: 401 } });

    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.anmeldung.abgelaufen,
    );
    expect(namen()).toEqual(['a.pdf', 'b.pdf']);
    expect(port.aufrufe).toHaveLength(1);
    expect(knopf(TEXTE.upload.erneutHochladen).disabled).toBe(false);
  });

  it('wartet bei HTTP 429 die vorgegebene Retry-After-Zeit ab und behält die Datei', async () => {
    await waehlen(pdf('warten.pdf'));
    knopf(TEXTE.upload.hochladen).click();
    vi.useFakeTimers();
    try {
      port.antwort.next({ typ: 'fehler', fehler: { status: 429, retryAfter: 2 } });
      fixture.detectChanges();

      const erneut = knopf(TEXTE.upload.erneutHochladen);
      expect(erneut.disabled).toBe(true);
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(
        TEXTE.httpFehler.zuVieleBeginn,
      );
      expect(element.querySelector('[data-test="429-countdown"]')?.textContent).toContain(
        TEXTE.httpFehler.warteCountdown(2),
      );
      expect(
        element.querySelector('[data-test="429-countdown"]')?.getAttribute('aria-hidden'),
      ).toBe('true');
      expect(
        element.querySelector('[data-test="429-countdown"]')?.closest('[role=alert]'),
      ).toBeNull();
      expect(namen()).toEqual(['warten.pdf']);
      erneut.click();
      expect(port.aufrufe).toHaveLength(1);

      await vi.advanceTimersByTimeAsync(1_000);
      fixture.detectChanges();
      expect(erneut.disabled).toBe(true);
      await vi.advanceTimersByTimeAsync(1_000);
      fixture.detectChanges();
      expect(erneut.disabled).toBe(false);
      expect(element.querySelector('[data-test="429-countdown"]')).toBeNull();
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(
        TEXTE.httpFehler.zuVieleEnde,
      );

      port.antwort = new Subject();
      erneut.click();
      port.antwort.next({
        typ: 'fertig',
        ergebnisse: [{ datei: 'warten.pdf', status: 'NEU', id: 'd-2' }],
      });
      fixture.detectChanges();
      expect(port.aufrufe).toHaveLength(2);
      expect(element.querySelector('[data-test="429-meldung"]')).toBeNull();
      expect(ergebnisse()).toEqual([`✓ ${TEXTE.upload.angenommen}`]);
    } finally {
      vi.useRealTimers();
    }
  });

  it('zeigt nach abgelaufener 429-Sperre einen späteren Serverfehler', async () => {
    await waehlen(pdf('warten.pdf'));
    knopf(TEXTE.upload.hochladen).click();
    vi.useFakeTimers();
    try {
      port.antwort.next({ typ: 'fehler', fehler: { status: 429, retryAfter: 1 } });
      await vi.advanceTimersByTimeAsync(1_000);
      fixture.detectChanges();
      port.antwort = new Subject();
      knopf(TEXTE.upload.erneutHochladen).click();
      port.antwort.next({ typ: 'fehler', fehler: { status: 503 } });
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-meldung"]')).toBeNull();
      expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.httpFehler.server);
    } finally {
      vi.useRealTimers();
    }
  });

  it('sperrt einen HTTP-429-Retry kurz, auch ohne Retry-After', async () => {
    await waehlen(pdf('warten.pdf'));
    knopf(TEXTE.upload.hochladen).click();
    vi.useFakeTimers();
    try {
      port.antwort.next({ typ: 'fehler', fehler: { status: 429 } });
      fixture.detectChanges();

      const erneut = knopf(TEXTE.upload.erneutHochladen);
      expect(erneut.disabled).toBe(true);
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(
        TEXTE.httpFehler.zuVieleBeginn,
      );
      expect(element.querySelector('[data-test="429-countdown"]')?.textContent).toContain(
        TEXTE.httpFehler.warteCountdown(1),
      );
      expect(namen()).toEqual(['warten.pdf']);

      await vi.advanceTimersByTimeAsync(1_000);
      fixture.detectChanges();
      expect(erneut.disabled).toBe(false);
    } finally {
      vi.useRealTimers();
    }
  });

  it('beginnt mit «Weitere Dateien erfassen» eine neue Liste', async () => {
    await waehlen(pdf('a.pdf'));
    await senden({ typ: 'fertig', ergebnisse: [{ datei: 'a.pdf', status: 'NEU', id: 'd-1' }] });
    knopf(TEXTE.upload.neu).click();
    await fixture.whenStable();
    expect(namen()).toEqual([]);
    expect(element.textContent).toContain(TEXTE.upload.keineDateien);
  });

  it('ordnet Ergebnisse bei gleichen Dateinamen nicht über den Namen zu', async () => {
    await waehlen(bild('image.jpg'), bild('image.jpg'));
    await senden({
      typ: 'fertig',
      ergebnisse: [
        {
          datei: 'image.jpg',
          status: 'ABGELEHNT',
          fehler: { status: 422, fehlercode: 'DATEI_UNGUELTIG' },
        },
      ],
    });
    expect(ergebnisse()).toEqual([
      `! ${TEXTE.upload.abgelehnt}: ${TEXTE.upload.fehlercode['DATEI_UNGUELTIG']} (DATEI_UNGUELTIG)`,
      `! ${TEXTE.upload.abgelehnt}: ${TEXTE.upload.fehlerUnbekannt}`,
    ]);
  });

  it('ordnet über den Namen zu, wenn die Antwort die Reihenfolge nicht einhält und der Name eindeutig ist', async () => {
    await waehlen(pdf('a.pdf'), pdf('b.pdf'));
    await senden({
      typ: 'fertig',
      ergebnisse: [
        { datei: 'b.pdf', status: 'DUBLETTE' },
        { datei: 'a.pdf', status: 'NEU', id: 'd-1' },
      ],
    });
    expect(ergebnisse()).toEqual([
      `✓ ${TEXTE.upload.angenommen}`,
      `= ${TEXTE.upload.bereitsVorhanden}`,
    ]);
  });
});

describe('Upload bei Seitenwechsel', () => {
  it('führt die laufende Übertragung nach Zerstörung der Seite im rootweiten Dienst fort', async () => {
    window.sessionStorage.clear();
    const port = new UploadAttrappe();
    TestBed.configureTestingModule({
      imports: [Upload],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: UploadPort, useValue: port },
        { provide: DokumenteService, useValue: {} },
        {
          provide: AnmeldungService,
          useValue: { benutzer: () => ({ id: 'benutzer-1', mandant: 'urinet' }) },
        },
      ],
    });
    const fixture = TestBed.createComponent(Upload);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const eingabe = element.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(eingabe, 'files', { value: [pdf('a.pdf')], configurable: true });
    eingabe.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.upload.hochladen)!
      .click();
    port.antwort.next({ typ: 'fortschritt', prozent: 40 });
    fixture.destroy();
    port.antwort.next({ typ: 'fortschritt', prozent: 70 });
    const fortschritt = TestBed.inject(UploadFortschritt);
    expect(fortschritt.eintraege()[0]).toMatchObject({
      datei: 'a.pdf',
      status: 'UEBERTRAGUNG',
      prozent: 70,
    });
    port.antwort.next({ typ: 'fertig', ergebnisse: [{ datei: 'a.pdf', status: 'DUBLETTE' }] });
    expect(fortschritt.eintraege()[0].status).toBe('DUBLETTE');
    fortschritt.benutzerWechsel(null);
    window.sessionStorage.clear();
  });
});
