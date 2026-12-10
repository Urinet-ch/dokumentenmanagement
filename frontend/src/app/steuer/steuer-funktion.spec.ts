import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { SteuerFunktion } from './steuer-funktion';

describe('Steuerfunktion', () => {
  it('zeigt die Funktion nur bei freigegebenem Mandanten und verwirft alte Anfragen', () => {
    const benutzer = signal<{ id: string; mandant: string } | null>({ id: 'a', mandant: 'erster' });
    const rechte = signal(new Set(['A32']));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: AnmeldungService, useValue: {
          benutzer, darf: (aktion: string) => benutzer() !== null && rechte().has(aktion),
        } },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const funktion = TestBed.inject(SteuerFunktion);
    TestBed.tick();
    http.expectNone('/api/v1/steuer/uebersicht/verfuegbar');
    rechte.set(new Set(['A32', 'A2']));
    TestBed.tick();
    const erste = http.expectOne('/api/v1/steuer/uebersicht/verfuegbar');
    expect(funktion.verfuegbar()).toBe(false);
    benutzer.set({ id: 'b', mandant: 'zweiter' });
    TestBed.tick();
    expect(erste.cancelled).toBe(true);
    http.expectOne('/api/v1/steuer/uebersicht/verfuegbar').flush({ aktiv: true });
    expect(funktion.verfuegbar()).toBe(true);
    benutzer.set(null);
    TestBed.tick();
    expect(funktion.verfuegbar()).toBe(false);
    http.verify();
  });
});
