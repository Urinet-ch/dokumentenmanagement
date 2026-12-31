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
  seitenvermerke: [],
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

  it('aktualisiert später gefundene Dubletten und lädt dieselbe Dokument-ID erneut', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval'] });
    try {
      const fixture = await zeigen();
      http.expectOne('/api/v1/dubletten?dokumentId=d1').flush([]);
      await fixture.whenStable();
      expect((fixture.nativeElement as HTMLElement).querySelector('.vergleich')).toBeNull();
      await vi.advanceTimersByTimeAsync(30_000);
      http
        .expectOne('/api/v1/dubletten?dokumentId=d1')
        .flush([{ id: 't1', dokumentId: 'd1', kandidatId: 'd2', stufe: 'SICHER' }]);
      http.expectOne('/api/v1/dokumente/d2').flush({ ...DOKUMENT, id: 'd2', titel: 'Späte Kopie' });
      await fixture.whenStable();
      expect((fixture.nativeElement as HTMLElement).textContent).toContain('Späte Kopie');
      fixture.componentRef.setInput('dokument', { ...DOKUMENT });
      fixture.detectChanges();
      await fixture.whenStable();
      http.expectOne('/api/v1/dubletten?dokumentId=d1').flush([]);
      await fixture.whenStable();
      expect((fixture.nativeElement as HTMLElement).querySelector('.vergleich')).toBeNull();
      fixture.destroy();
      await vi.advanceTimersByTimeAsync(30_000);
      http.expectNone('/api/v1/dubletten?dokumentId=d1');
    } finally {
      vi.useRealTimers();
    }
  });
  it('zeigt bei unsichtbarem Gegenstück nur einen allgemeinen Hinweis', async () => {
    const fixture = await zeigen();
    http
      .expectOne('/api/v1/dubletten?dokumentId=d1')
      .flush([{ dokumentId: 'd1', hinweis: 'nicht sichtbar', stufe: 'SICHER' }]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('das Sie nicht sehen dürfen');
    expect(element.textContent).toContain('ziehen Sie den Inhaber bei');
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
      http
        .expectOne('/api/v1/dubletten?dokumentId=d1')
        .flush([{ id: 't1', dokumentId: 'd1', kandidatId: 'd2', stufe: 'SICHER' }]);
      http.expectOne('/api/v1/dokumente/d2').flush({
        ...DOKUMENT,
        id: 'd2',
        titel: 'Testkopie',
        seiten: 1,
      });
      await fixture.whenStable();
      http.expectOne('/api/v1/dokumente/d2/vorschau?seite=1').flush(new Blob(['bild']));
      await fixture.whenStable();
      expect(
        (fixture.nativeElement as HTMLElement)
          .querySelector('app-dubletten-vorschau img')
          ?.getAttribute('src'),
      ).toBe('blob:test');
      expect(revokeObjectURL).not.toHaveBeenCalled();
      fixture.destroy();
      expect(revokeObjectURL).toHaveBeenCalledWith('blob:test');
    } finally {
      vi.unstubAllGlobals();
    }
  });

  it('zeigt Entscheidrichtung und Vorschlag auch beim Blick vom Gegenstück und verlangt einen Grund', async () => {
    const fixture = await zeigen();
    fixture.componentRef.setInput('darfEntscheiden', true);
    http.expectOne('/api/v1/dubletten?dokumentId=d1').flush([
      {
        id: 't1',
        dokumentId: 'd1',
        kandidatId: 'd2',
        entscheidDokumentId: 'd2',
        entscheidKandidatId: 'd1',
        stufe: 'SICHER',
        vorschlag: 'HAUPTFASSUNG_WECHSELN',
      },
    ]);
    http.expectOne('/api/v1/dokumente/d2').flush({ ...DOKUMENT, id: 'd2', titel: 'Testkopie' });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(
      'Vorschlag nach Quellenrang: Hauptfassung wechseln (Gefundenes Dokument)',
    );
    const select = element.querySelector('select')!;
    select.value = 'HAUPTFASSUNG_WECHSELN';
    select.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    const grund = element.querySelector('textarea')!;
    expect(grund.getAttribute('aria-required')).toBe('true');
    const knopf = [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes('Entscheid speichern'),
    )!;
    knopf.click();
    await fixture.whenStable();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      'Bitte geben Sie einen Grund',
    );
    expect(grund.getAttribute('aria-invalid')).toBe('true');
    expect(grund.getAttribute('aria-describedby')).toBe('dublette-grund-fehler-d1-t1');
    http.expectNone('/api/v1/dubletten/t1/entscheiden');
    grund.value = 'Bessere Fassung';
    grund.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    const erledigt: string[] = [];
    fixture.componentInstance.erledigt.subscribe((meldung) => erledigt.push(meldung));
    knopf.click();
    const anfrage = http.expectOne('/api/v1/dubletten/t1/entscheiden');
    expect(anfrage.request.body).toEqual({
      aktion: 'HAUPTFASSUNG_WECHSELN',
      grund: 'Bessere Fassung',
    });
    anfrage.flush(null);
    expect(erledigt).toEqual(['Der Dublettenentscheid wurde gespeichert.']);
  });

  it('ignoriert die Antwort eines Dublettenentscheids nach dem Dokumentwechsel', async () => {
    const fixture = await zeigen();
    fixture.componentRef.setInput('darfEntscheiden', true);
    http.expectOne('/api/v1/dubletten?dokumentId=d1').flush([{
      id: 't1', dokumentId: 'd1', kandidatId: 'd2',
      entscheidDokumentId: 'd1', entscheidKandidatId: 'd2', stufe: 'SICHER',
    }]);
    http.expectOne('/api/v1/dokumente/d2').flush({ ...DOKUMENT, id: 'd2', titel: 'Testkopie' });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const select = element.querySelector('select')!;
    select.value = 'HAUPTFASSUNG_WECHSELN';
    select.dispatchEvent(new Event('change'));
    const grund = element.querySelector('textarea')!;
    grund.value = 'Bessere Fassung';
    grund.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    const erledigt: string[] = [];
    fixture.componentInstance.erledigt.subscribe((meldung) => erledigt.push(meldung));
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes('Entscheid speichern'))!.click();
    const entscheid = http.expectOne('/api/v1/dubletten/t1/entscheiden');

    fixture.componentRef.setInput('dokument', { ...DOKUMENT, id: 'd3' });
    fixture.detectChanges();
    expect(entscheid.cancelled).toBe(false);
    http.expectOne('/api/v1/dubletten?dokumentId=d3').flush([]);
    entscheid.flush(null);
    await fixture.whenStable();

    expect(erledigt).toEqual([]);
    expect(element.textContent).not.toContain('Der Dublettenentscheid wurde gespeichert.');
  });

  it('bietet Verwerfen nur mit Recht und verlangt eine ausdrückliche Bestätigung', async () => {
    const fixture = await zeigen();
    fixture.componentRef.setInput('darfVerwerfen', true);
    http.expectOne('/api/v1/dubletten?dokumentId=d1').flush([
      {
        id: 't1',
        dokumentId: 'd1',
        kandidatId: 'd2',
        entscheidDokumentId: 'd2',
        entscheidKandidatId: 'd1',
      },
    ]);
    http.expectOne('/api/v1/dokumente/d2').flush({ ...DOKUMENT, id: 'd2' });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const select = element.querySelector('select')!;
    expect([...select.options].map((o) => o.value)).toEqual(['', 'VERWERFEN']);
    select.value = 'VERWERFEN';
    select.dispatchEvent(new Event('change'));
    const grund = element.querySelector('textarea')!;
    grund.value = 'Doppelt erfasst';
    grund.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    const speichern = [...element.querySelectorAll('button')].find((b) =>
      b.textContent?.includes('Entscheid speichern'),
    )!;
    speichern.click();
    speichern.click();
    http.expectNone('/api/v1/dubletten/t1/entscheiden');
    fixture.detectChanges();
    await fixture.whenStable();
    expect(element.textContent).toContain('«Gefundenes Dokument» wirklich verwerfen?');
    expect(element.querySelector('[id="dublette-verwerfen-bestaetigen-d1-t1"]')).toBe(
      document.activeElement,
    );
    expect(
      [...element.querySelectorAll('button')].some((b) =>
        b.textContent?.includes('Entscheid speichern'),
      ),
    ).toBe(false);
    [...element.querySelectorAll('button')]
      .find((b) => b.textContent?.includes('Endgültig verwerfen'))!
      .click();
    http.expectOne('/api/v1/dubletten/t1/entscheiden').flush(null);
  });

  it.each(['FASSUNG', 'UNTERSCHRIEBEN', 'ANHANG', 'KEIN_DUPLIKAT'])(
    'übermittelt den Entscheid %s und meldet einen Fehler',
    async (aktion) => {
      const fixture = await zeigen();
      fixture.componentRef.setInput('darfEntscheiden', true);
      http.expectOne('/api/v1/dubletten?dokumentId=d1').flush([
        {
          id: 't1',
          dokumentId: 'd1',
          kandidatId: 'd2',
          entscheidDokumentId: 'd1',
          entscheidKandidatId: 'd2',
        },
      ]);
      http.expectOne('/api/v1/dokumente/d2').flush({ ...DOKUMENT, id: 'd2' });
      await fixture.whenStable();
      const element = fixture.nativeElement as HTMLElement;
      const select = element.querySelector('select')!;
      expect([...select.options].map((o) => o.value)).not.toContain('VERWERFEN');
      select.value = aktion;
      select.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      const grund = element.querySelector('textarea')!;
      expect(grund.hasAttribute('aria-required')).toBe(aktion !== 'KEIN_DUPLIKAT');
      expect(grund.hasAttribute('aria-invalid')).toBe(false);
      grund.value = aktion === 'KEIN_DUPLIKAT' ? '' : 'Begründung';
      grund.dispatchEvent(new Event('input'));
      await fixture.whenStable();
      [...element.querySelectorAll('button')]
        .find((b) => b.textContent?.includes('Entscheid speichern'))!
        .click();
      const request = http.expectOne('/api/v1/dubletten/t1/entscheiden');
      expect(request.request.body).toEqual({ aktion, grund: grund.value });
      request.flush(null, { status: 409, statusText: 'Konflikt' });
      await fixture.whenStable();
      expect(element.querySelector('[role=alert]')?.textContent).toContain(
        'konnte nicht gespeichert',
      );
    },
  );
});
