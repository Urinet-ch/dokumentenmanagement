import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import axe from 'axe-core';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { SteuerUebersicht } from './steuer-uebersicht';

describe('Steuerübersicht', () => {
  it('besteht die axe-Prüfung mit Auswahl und Summen', async () => {
    TestBed.configureTestingModule({
      imports: [SteuerUebersicht],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
      kategorieSumme: '12.34', jahresSumme: '12.34',
    }]);
    fixture.detectChanges();
    const ergebnis = await axe.run(fixture.nativeElement as HTMLElement, {
      runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
    });
    expect(ergebnis.violations).toEqual([]);
    http.verify();
  });

  it('zeigt SQL-Summen präzise und verlinkt auf das Quelldokument', () => {
    TestBed.configureTestingModule({
      imports: [SteuerUebersicht],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
      kategorieSumme: '12345678901234567.89', jahresSumme: '12345678901234567.89',
    }]);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain("CHF 12'345'678'901'234'567.89");
    expect(element.textContent).toContain('03.01.2026');
    expect(element.querySelector('a')?.getAttribute('href')).toBe('/dokument/d1');
    http.verify();
  });

  it('zeigt bei fehlerhaftem Vertrag keine scheinbar gültige Summe', () => {
    TestBed.configureTestingModule({
      imports: [SteuerUebersicht],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, kategorieCode: 'TEST', kategorieName: 'Test',
      betrag: '12.34', waehrung: 'CHF', kategorieSumme: 'invalid', jahresSumme: '12.34',
    }]);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.steuer.ladeFehler);
    expect(element.textContent).not.toContain('CHF 12.34');
    http.verify();
  });

  it('sendet ausgewählte Markierungen mit ihren Versionen und zeigt Konflikte', () => {
    TestBed.configureTestingModule({
      imports: [SteuerUebersicht],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const laden = http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    const url = laden.request.url;
    laden.flush([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
      kategorieSumme: '12.34', jahresSumme: '12.34',
    }]);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const checkbox = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    checkbox.checked = true;
    checkbox.dispatchEvent(new Event('change'));
    const kategorie = element.querySelector<HTMLInputElement>('#neue-steuerkategorie')!;
    kategorie.value = 'NEU';
    kategorie.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const button = [...element.querySelectorAll('button')]
      .find(b => b.textContent?.trim() === TEXTE.steuer.gemeinsamAendern)!;
    button.click();
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.steuer.begruendungFehlt);
    http.expectNone(`${url}/mehrfach`);
    const begruendung = element.querySelector<HTMLInputElement>('#steuer-begruendung')!;
    begruendung.value = 'Jahreskorrektur';
    begruendung.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button.click();
    const aendern = http.expectOne(`${url}/mehrfach`);
    expect(aendern.request.method).toBe('PATCH');
    expect(aendern.request.body).toEqual({
      markierungen: [{ dokumentId: 'd1', markierungId: 'm1', etag: '"2"' }],
      steuerjahr: null, kategorieCode: 'NEU', begruendung: 'Jahreskorrektur',
    });
    aendern.flush(null, { status: 412, statusText: 'Konflikt' });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.steuer.aendernFehler);
    expect(checkbox.checked).toBe(true);
    http.verify();
  });

  it('verlangt eine Begründung vor der gemeinsamen Änderung', () => {
    TestBed.configureTestingModule({
      imports: [SteuerUebersicht],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const laden = http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    const url = laden.request.url;
    laden.flush([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
      kategorieSumme: '12.34', jahresSumme: '12.34',
    }]);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const checkbox = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    checkbox.checked = true;
    checkbox.dispatchEvent(new Event('change'));
    const kategorie = element.querySelector<HTMLInputElement>('#neue-steuerkategorie')!;
    kategorie.value = 'NEU';
    kategorie.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    [...element.querySelectorAll('button')]
      .find(b => b.textContent?.trim() === TEXTE.steuer.gemeinsamAendern)!.click();
    fixture.detectChanges();
    http.expectNone(`${url}/mehrfach`);
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.steuer.begruendungFehlt);
    http.verify();
  });
});
