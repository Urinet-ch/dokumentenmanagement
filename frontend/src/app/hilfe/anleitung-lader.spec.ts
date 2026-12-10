import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AnleitungLader } from './anleitung-lader';
import { HILFE_KATALOG } from './hilfe-katalog';

describe('AnleitungLader', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        AnleitungLader,
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lädt einen Abschnitt einmal und behält seinen geparsten Zustand', () => {
    const lader = TestBed.inject(AnleitungLader);
    const eintrag = HILFE_KATALOG[0];
    const zustand = lader.zustand(eintrag);

    expect(zustand()).toEqual({ art: 'laedt' });
    expect(lader.zustand(eintrag)).toBe(zustand);

    const anfrage = http.expectOne(eintrag.datei);
    expect(anfrage.request.responseType).toBe('text');
    anfrage.flush('## Willkommen\n\nEin kurzer Abschnitt.');

    const geladen = zustand();
    expect(geladen.art).toBe('fertig');
    if (geladen.art !== 'fertig') throw new Error('Anleitung nicht geladen');
    expect(geladen.anleitung.befunde).toEqual([]);
    expect(geladen.anleitung.teile[0]).toMatchObject({
      art: 'h2',
      anker: `${eintrag.anker}-willkommen`,
    });
    expect(http.match(eintrag.datei)).toHaveLength(0);
  });

  it('zeigt Fehler bei HTML-Fallback und lädt erst nach erneutem Versuch neu', () => {
    const lader = TestBed.inject(AnleitungLader);
    const eintrag = HILFE_KATALOG[0];
    const zustand = lader.zustand(eintrag);
    http.expectOne(eintrag.datei).flush('<html>App</html>', {
      headers: { 'Content-Type': 'text/html; charset=utf-8' },
    });
    expect(zustand()).toEqual({ art: 'fehler' });

    lader.erneut(eintrag);
    expect(zustand()).toEqual({ art: 'laedt' });
    http.expectOne(eintrag.datei).flush('## Wieder verfügbar');
    expect(zustand().art).toBe('fertig');

    lader.erneut(eintrag);
    expect(http.match(eintrag.datei)).toHaveLength(0);
  });

  it('hält Fehler und Wiederholung für verschiedene Abschnitte getrennt', () => {
    const lader = TestBed.inject(AnleitungLader);
    const [erster, zweiter] = HILFE_KATALOG;
    const ersterZustand = lader.zustand(erster);
    const zweiterZustand = lader.zustand(zweiter);

    http.expectOne(erster.datei).error(new ProgressEvent('offline'));
    http.expectOne(zweiter.datei).flush('## Zweiter Abschnitt');
    expect(ersterZustand()).toEqual({ art: 'fehler' });
    expect(zweiterZustand().art).toBe('fertig');

    lader.erneut(erster);
    http.expectOne(erster.datei).flush('## Erster Abschnitt');
    expect(ersterZustand().art).toBe('fertig');
    expect(zweiterZustand().art).toBe('fertig');
  });
});
