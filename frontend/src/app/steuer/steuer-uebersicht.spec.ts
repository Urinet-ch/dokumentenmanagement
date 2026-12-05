import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import axe from 'axe-core';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { Aktion } from '../gemeinsam/anmeldung/rechte';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { SteuerUebersicht } from './steuer-uebersicht';

const SCHREIBRECHTE: readonly Aktion[] = ['A30', 'A6', 'A32', 'A2', 'A3', 'A4'];

function konfigurieren(rechte: ReadonlySet<Aktion> = new Set(SCHREIBRECHTE)): void {
  TestBed.configureTestingModule({
    imports: [SteuerUebersicht],
    providers: [
      provideHttpClient(), provideHttpClientTesting(), provideRouter([]),
      { provide: AnmeldungService, useValue: { darf: (aktion: Aktion) => rechte.has(aktion) } },
    ],
  });
}

function antwort<T extends {
  kategorieCode: string; kategorieName: string; waehrung: string; kategorieSumme: string; jahresSumme: string;
}>(zeilen: T[], seite = 0, weitere = false) {
  return { zeilen, summen: zeilen, seite, weitere };
}

describe('Steuerübersicht', () => {
  it('besteht die axe-Prüfung mit Auswahl und Summen', async () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
      kategorieSumme: '12.34', jahresSumme: '12.34',
    }]));
    fixture.detectChanges();
    const ergebnis = await axe.run(fixture.nativeElement as HTMLElement, {
      runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
    });
    expect(ergebnis.violations).toEqual([]);
    http.verify();
  });

  it('zeigt SQL-Summen präzise und verlinkt auf das Quelldokument', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
      kategorieSumme: '12345678901234567.89', jahresSumme: '12345678901234567.89',
    }]));
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain("CHF 12'345'678'901'234'567.89");
    expect(element.textContent).toContain('03.01.2026');
    expect(element.querySelector('a')?.getAttribute('href')).toBe('/dokument/d1');
    http.verify();
  });

  it('zeigt bei fehlerhaftem Vertrag keine scheinbar gültige Summe', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, kategorieCode: 'TEST', kategorieName: 'Test',
      betrag: '12.34', waehrung: 'CHF', kategorieSumme: 'invalid', jahresSumme: '12.34',
    }]));
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.steuer.ladeFehler);
    expect(element.textContent).not.toContain('CHF 12.34');
    http.verify();
  });

  it('zeigt vollständige Summen und wechselt die Seite ohne alte Auswahl', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const erste = {
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'A', kategorieName: 'Kategorie A', betrag: '1.00', waehrung: 'CHF',
      kategorieSumme: '5000.00', jahresSumme: '5001.00',
    };
    const zweite = { ...erste, markierungId: 'm2', dokumentId: 'd2', kategorieCode: 'B',
      kategorieName: 'Kategorie B', kategorieSumme: '1.00' };
    const laden = http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    expect(laden.request.params.get('seite')).toBe('0');
    laden.flush({ zeilen: [erste], summen: [erste, zweite], seite: 0, weitere: true });
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain("CHF 5'001.00");
    expect(element.textContent).toContain('Kategorie B');
    const checkbox = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    checkbox.checked = true;
    checkbox.dispatchEvent(new Event('change'));
    [...element.querySelectorAll('button')]
      .find(button => button.textContent?.trim() === TEXTE.steuer.naechsteSeite)!.click();
    const naechste = http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    expect(naechste.request.params.get('seite')).toBe('1');
    naechste.flush({ zeilen: [zweite], summen: [erste, zweite], seite: 1, weitere: false });
    fixture.detectChanges();
    expect(element.textContent).toContain('Seite 2');
    expect(element.querySelector<HTMLInputElement>('input[type=checkbox]')?.checked).toBe(false);
    expect(element.textContent).toContain("CHF 5'001.00");
    http.verify();
  });

  it('sendet ausgewählte Markierungen mit ihren Versionen und zeigt Konflikte', () => {
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const laden = http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    const url = laden.request.url;
    laden.flush(antwort([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
      kategorieSumme: '12.34', jahresSumme: '12.34',
    }]));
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
    konfigurieren();
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(SteuerUebersicht);
    fixture.detectChanges();
    const laden = http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/'));
    const url = laden.request.url;
    laden.flush(antwort([{
      markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
      kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
      kategorieSumme: '12.34', jahresSumme: '12.34',
    }]));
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

  it('zeigt Mehrfachauswahl und gemeinsame Änderung nur mit allen Änderungs- und Leserechten', () => {
    for (const fehlend of SCHREIBRECHTE) {
      const rechte = new Set(SCHREIBRECHTE.filter(aktion => aktion !== fehlend));
      konfigurieren(rechte);
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(SteuerUebersicht);
      fixture.detectChanges();
      http.expectOne(req => req.url.startsWith('/api/v1/steuer/uebersicht/')).flush(antwort([{
        markierungId: 'm1', dokumentId: 'd1', version: 2, datum: '2026-01-03', partner: 'Partner A',
        kategorieCode: 'TEST', kategorieName: 'Test', betrag: '12.34', waehrung: 'CHF',
        kategorieSumme: '12.34', jahresSumme: '12.34',
      }]));
      fixture.detectChanges();
      const element = fixture.nativeElement as HTMLElement;
      expect(element.querySelector('input[type=checkbox]')).toBeNull();
      expect(element.querySelector('#neues-steuerjahr')).toBeNull();
      expect(element.textContent).not.toContain(TEXTE.steuer.mehrfach);
      http.verify();
      fixture.destroy();
      TestBed.resetTestingModule();
    }
  });
});
