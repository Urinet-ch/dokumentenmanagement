import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { of, Subject, throwError } from 'rxjs';
import {
  SteuerMarkierung,
  SteuerNachlaufResourceService,
  SteuerunterlagenService,
  UnvollstaendigesErgebnis,
} from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { SteuerNachlaufVorschlaege } from './steuer-nachlauf-vorschlaege';

describe('SteuerNachlaufVorschlaege', () => {
  let fixture: ComponentFixture<SteuerNachlaufVorschlaege>;
  let ergebnisse: UnvollstaendigesErgebnis[];
  let markierungen: SteuerMarkierung[];
  const darfPruefen = signal(true);
  const nachlauf = {
    apiV1SteuerNachlaeufeDokumenteIdVorschlaegeGet: vi.fn(),
    apiV1SteuerNachlaeufeDokumenteIdVorschlaegeAuftragIdPositionKorrigierenPost: vi.fn(),
  };
  const steuer = {
    apiV1DokumenteIdSteuerMarkierungenGet: vi.fn(),
    apiV1DokumenteIdSteuerMarkierungenMarkierungIdBestaetigenPost: vi.fn(),
    apiV1DokumenteIdSteuerMarkierungenMarkierungIdAblehnenPost: vi.fn(),
  };

  beforeEach(async () => {
    vi.resetAllMocks();
    darfPruefen.set(true);
    ergebnisse = [{ auftragId: 42, vorschlaege: [{
      position: 0, vorschlag: { steuerjahr: '2026', betrag: 12.35, bittePruefen: true },
    }] }];
    markierungen = [];
    nachlauf.apiV1SteuerNachlaeufeDokumenteIdVorschlaegeGet.mockImplementation(() => of(ergebnisse));
    steuer.apiV1DokumenteIdSteuerMarkierungenGet.mockImplementation(() => of(markierungen));
    TestBed.configureTestingModule({
      imports: [SteuerNachlaufVorschlaege],
      providers: [
        { provide: SteuerNachlaufResourceService, useValue: nachlauf },
        { provide: SteuerunterlagenService, useValue: steuer },
        { provide: AnmeldungService, useValue: { darf: () => darfPruefen() } },
      ],
    });
    fixture = TestBed.createComponent(SteuerNachlaufVorschlaege);
    fixture.componentRef.setInput('dokumentId', 'd1');
    await fixture.whenStable();
  });

  function knopf(text: string): HTMLButtonElement {
    const knopf = Array.from(fixture.nativeElement.querySelectorAll('button') as NodeListOf<HTMLButtonElement>)
      .find((element) => element.textContent?.trim() === text);
    if (!knopf) throw new Error(`Knopf fehlt: ${text}`);
    return knopf;
  }

  it('zeigt fehlende Werte und speichert eine Korrektur nur einmal als unbestätigten Vorschlag', async () => {
    expect(fixture.nativeElement.textContent).toContain(TEXTE.eingangskorb.steuerkategorieFehlt);
    expect(fixture.nativeElement.textContent).toContain('2026');
    expect(fixture.nativeElement.textContent).toContain('12.35');
    expect(fixture.nativeElement.textContent).toContain(TEXTE.dokument.steuerNachlaufWaehrungFehlt);
    const felder = fixture.nativeElement.querySelectorAll('fieldset input') as NodeListOf<HTMLInputElement>;
    for (const [index, wert] of [[1, 'AUFWAND'], [3, 'CHF'], [4, 'Beleg geprüft']] as const) {
      felder[index].value = wert;
      felder[index].dispatchEvent(new Event('input'));
    }
    nachlauf.apiV1SteuerNachlaeufeDokumenteIdVorschlaegeAuftragIdPositionKorrigierenPost.mockImplementation(() => {
      ergebnisse = [{ auftragId: 42, vorschlaege: [{
        position: 0, vorschlag: { steuerjahr: '2026', betrag: 12.35, bittePruefen: true },
        markierungId: 'm1',
      }] }];
      markierungen = [{ id: 'm1', version: 1, steuerjahr: 2026, kategorieCode: 'AUFWAND',
        betrag: 12.35, waehrung: 'CHF', status: 'VORGESCHLAGEN' }];
      return of({ markierungId: 'm1' });
    });
    await fixture.whenStable();
    knopf(TEXTE.eingangskorb.steuerKorrekturSpeichern).click();
    await fixture.whenStable();

    expect(nachlauf.apiV1SteuerNachlaeufeDokumenteIdVorschlaegeAuftragIdPositionKorrigierenPost)
      .toHaveBeenCalledWith(42, 'd1', 0, {
        steuerjahr: 2026, kategorieCode: 'AUFWAND', betrag: 12.35, waehrung: 'CHF',
        begruendung: 'Beleg geprüft',
      });
    expect(fixture.nativeElement.querySelector('fieldset')).toBeNull();
    expect(fixture.nativeElement.textContent).toContain('VORGESCHLAGEN');
    expect(fixture.nativeElement.textContent).toContain(TEXTE.dokument.steuerNachlaufKorrigiert);

    steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdBestaetigenPost.mockImplementation(() => {
      markierungen = [{ ...markierungen[0], version: 2, status: 'BESTAETIGT' }];
      return of(markierungen[0]);
    });
    knopf(TEXTE.dokument.steuerNachlaufBestaetigen).click();
    await fixture.whenStable();
    expect(steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdBestaetigenPost)
      .toHaveBeenCalledWith('d1', 'm1', '"1"');
    expect(fixture.nativeElement.textContent).toContain('BESTAETIGT');
  });

  it('zeigt Lade- und Versionsfehler und ermöglicht eine erneute Abfrage', async () => {
    nachlauf.apiV1SteuerNachlaeufeDokumenteIdVorschlaegeGet
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 500 })));
    fixture.componentRef.setInput('fortschritt', 1);
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('[data-test=steuer-vorschlaege-fehler]')).not.toBeNull();
    knopf(TEXTE.eingangskorb.neuLaden).click();
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('[data-test=steuer-unvollstaendig]')).not.toBeNull();

    ergebnisse = [];
    markierungen = [{ id: 'm1', version: 1, status: 'VORGESCHLAGEN' }];
    steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdBestaetigenPost
      .mockReturnValue(throwError(() => new HttpErrorResponse({ status: 412 })));
    fixture.componentRef.setInput('fortschritt', 2);
    await fixture.whenStable();
    knopf(TEXTE.dokument.steuerNachlaufBestaetigen).click();
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain(TEXTE.httpFehler.versionKonflikt);
  });

  it('bietet die Prüfung ohne Bestätigungsrecht nicht an', async () => {
    darfPruefen.set(false);
    ergebnisse = [];
    markierungen = [{ id: 'm1', version: 1, status: 'VORGESCHLAGEN' }];
    fixture.componentRef.setInput('fortschritt', 1);
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).not.toContain(TEXTE.dokument.steuerNachlaufBestaetigen);
    expect(fixture.nativeElement.textContent).not.toContain(TEXTE.dokument.steuerNachlaufAblehnen);
  });

  it('lehnt einen Vorschlag erst nach ausdrücklicher Rückfrage ab', async () => {
    ergebnisse = [];
    markierungen = [{ id: 'm1', version: 3, status: 'VORGESCHLAGEN' }];
    steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdAblehnenPost.mockReturnValue(of({}));
    fixture.componentRef.setInput('fortschritt', 1);
    await fixture.whenStable();
    knopf(TEXTE.dokument.steuerNachlaufAblehnen).click();
    await fixture.whenStable();
    expect(steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdAblehnenPost).not.toHaveBeenCalled();
    knopf(TEXTE.dokument.steuerNachlaufAblehnen).click();
    await fixture.whenStable();
    expect(steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdAblehnenPost)
      .toHaveBeenCalledWith('d1', 'm1', '"3"');
  });

  it('zeigt ungültige Antworten als Fehler statt als leere Vorschlagsliste', async () => {
    nachlauf.apiV1SteuerNachlaeufeDokumenteIdVorschlaegeGet.mockReturnValue(of([{ auftragId: 42 }]));
    fixture.componentRef.setInput('fortschritt', 1);
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('[data-test=steuer-vorschlaege-fehler]')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('[data-test=steuer-nachlauf-vorschlaege]')).toBeNull();
  });

  it('übernimmt Eingaben nicht für eine gleich nummerierte Position eines anderen Dokuments', async () => {
    const kategorie = fixture.nativeElement.querySelectorAll('fieldset input')[1] as HTMLInputElement;
    kategorie.value = 'AUFWAND';
    kategorie.dispatchEvent(new Event('input'));
    fixture.componentRef.setInput('dokumentId', 'd2');
    await fixture.whenStable();
    expect((fixture.nativeElement.querySelectorAll('fieldset input')[1] as HTMLInputElement).value).toBe('');
  });

  it('zeigt die verspätete Antwort einer Prüfung nicht beim nächsten Dokument', async () => {
    ergebnisse = [];
    markierungen = [{ id: 'm1', version: 1, status: 'VORGESCHLAGEN' }];
    const antwort = new Subject<SteuerMarkierung>();
    steuer.apiV1DokumenteIdSteuerMarkierungenMarkierungIdBestaetigenPost.mockReturnValue(antwort);
    fixture.componentRef.setInput('fortschritt', 1);
    await fixture.whenStable();
    knopf(TEXTE.dokument.steuerNachlaufBestaetigen).click();
    fixture.componentRef.setInput('dokumentId', 'd2');
    await fixture.whenStable();
    fixture.componentRef.setInput('dokumentId', 'd1');
    await fixture.whenStable();
    antwort.next({ id: 'm1', version: 2, status: 'BESTAETIGT' });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).not.toContain(TEXTE.dokument.steuerNachlaufGeprueft);
    expect(knopf(TEXTE.dokument.steuerNachlaufBestaetigen).disabled).toBe(false);
  });
});
