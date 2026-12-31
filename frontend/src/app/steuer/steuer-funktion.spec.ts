import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Mandantenfunktionen } from '../gemeinsam/api';
import { MandantFunktionen } from '../gemeinsam/mandant-funktionen';
import { SteuerFunktion } from './steuer-funktion';

function funktionen(steuerVerfuegbar: boolean): Mandantenfunktionen {
  return {
    finanzVerfuegbar: false,
    wissenVerfuegbar: false,
    steuerVerfuegbar,
    steuerjahrExportVerfuegbar: false,
    betreiberMandant: false,
  };
}

describe('Steuerfunktion', () => {
  it('übernimmt den Funktionsstand je Anmeldung und verwirft veraltete Antworten', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const mandantFunktionen = TestBed.inject(MandantFunktionen);
    const steuer = TestBed.inject(SteuerFunktion);

    mandantFunktionen.fuer('erster|a');
    expect(steuer.verfuegbar()).toBe(false);
    const erste = http.expectOne('/api/v1/mandant/funktionen');
    mandantFunktionen.fuer('zweiter|b');
    expect(erste.cancelled).toBe(true);
    http.expectOne('/api/v1/mandant/funktionen').flush(funktionen(true));
    expect(steuer.verfuegbar()).toBe(true);
    mandantFunktionen.zuruecksetzen();
    expect(steuer.verfuegbar()).toBe(false);
    http.verify();
  });

  it('liest den Steuerfunktionsstand über den für Treuhänder verfügbaren Mandanten-Endpunkt', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const mandantFunktionen = TestBed.inject(MandantFunktionen);
    const steuer = TestBed.inject(SteuerFunktion);

    mandantFunktionen.fuer('privat|treuhand');
    http.expectOne('/api/v1/mandant/funktionen').flush(funktionen(true));
    expect(steuer.verfuegbar()).toBe(true);
    http.expectNone('/api/v1/steuer/uebersicht/verfuegbar');
    http.verify();
  });
});
