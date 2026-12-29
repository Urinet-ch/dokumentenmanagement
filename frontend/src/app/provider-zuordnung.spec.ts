import { BreakpointObserver } from '@angular/cdk/layout';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ProviderToken, Type, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { DokumentAnsicht } from './dokument/dokument-ansicht';
import { DokumentPort } from './dokument/dokument-port';
import { HttpDokumentService } from './dokument/http-dokument.service';
import { HandyErfassung } from './erfassen/handy/handy-erfassung';
import { ScannerPort } from './erfassen/handy/scanner/scanner.service';
import { WarteschlangeService } from './erfassen/handy/warteschlange/warteschlange.service';
import { HttpUploadService } from './erfassen/http-upload.service';
import { UploadPort } from './erfassen/upload-port';
import { AnmeldungService } from './gemeinsam/anmeldung/anmeldung.service';
import { provideApi } from './gemeinsam/api/provide-api';
import { KontaktDetailSeite } from './kontakte/kontakt-detail';
import { Kontakte } from './kontakte/kontakte';
import { HttpKontakteService } from './kontakte/http-kontakte.service';
import { KontaktePort } from './kontakte/kontakte-port';
import { SteuerFunktion } from './steuer/steuer-funktion';
import { HttpSucheService } from './suche/http-suche.service';
import { SuchePort } from './suche/suche-port';
import { Suche } from './suche/suche';

describe('Provider der Seitenkomponenten', () => {
  const zuordnungen: [string, Type<unknown>, ProviderToken<unknown>, Type<unknown>][] = [
    ['Dokumentansicht', DokumentAnsicht, DokumentPort, HttpDokumentService],
    ['Suche', Suche, SuchePort, HttpSucheService],
    ['Kontaktliste', Kontakte, KontaktePort, HttpKontakteService],
    ['Kontaktdetail', KontaktDetailSeite, KontaktePort, HttpKontakteService],
    ['Handyerfassung', HandyErfassung, UploadPort, HttpUploadService],
  ];

  it.each(zuordnungen)(
    '%s verwendet den eigenen HTTP-Adapter',
    (_name, komponente, port, adapter) => {
      TestBed.configureTestingModule({
        imports: [komponente],
        providers: [
          provideRouter([]),
          provideHttpClient(),
          provideHttpClientTesting(),
          provideApi(''),
          { provide: AnmeldungService, useValue: { benutzer: signal(null), darf: () => false } },
          { provide: BreakpointObserver, useValue: { observe: () => of({ matches: false }) } },
          { provide: SteuerFunktion, useValue: { verfuegbar: signal(false) } },
          { provide: ScannerPort, useValue: { vorbereiten: () => undefined } },
          { provide: WarteschlangeService, useValue: { fremdeFrage: signal(null) } },
        ],
      });
      const fixture = TestBed.createComponent(komponente);
      expect(fixture.debugElement.injector.get(port)).toBeInstanceOf(adapter);
    },
  );
});
