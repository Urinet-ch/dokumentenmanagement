import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { BenutzerStatusAktion, BenutzerStatusdialog } from './benutzer-statusdialog';

describe('Bestätigung von Benutzeraktionen', () => {
  const schliessen = vi.fn();

  function starten(aktion: BenutzerStatusAktion, gesperrt = false) {
    schliessen.mockReset();
    TestBed.configureTestingModule({
      imports: [BenutzerStatusdialog],
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: { aktion, benutzername: 'alex', gesperrt } },
        { provide: MatDialogRef, useValue: { close: schliessen } },
      ],
    });
    const fixture = TestBed.createComponent(BenutzerStatusdialog);
    fixture.detectChanges();
    return fixture;
  }

  it('erfordert beim Deaktivieren einen kategorisierten Grund', () => {
    const fixture = starten('deaktivieren');
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(TEXTE.benutzerStatusdialog.aktionen.deaktivieren.wirkung);
    const bestaetigen = [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === TEXTE.benutzerStatusdialog.bestaetigen)!;
    expect(bestaetigen.disabled).toBe(true);
    const grund = element.querySelector<HTMLSelectElement>('#status-grund')!;
    grund.value = 'AUSTRITT';
    grund.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(bestaetigen.disabled).toBe(false);
    bestaetigen.click();
    expect(schliessen).toHaveBeenCalledWith({ grund: 'AUSTRITT' });
  });

  it('erklärt den E-Mail-Versand und verlangt beim Zugang zurücksetzen keinen Grund', () => {
    const fixture = starten('zugangZuruecksetzen');
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(TEXTE.benutzerStatusdialog.aktionen.zugangZuruecksetzen.wirkung);
    expect(element.querySelector('#status-grund')).toBeNull();
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === TEXTE.benutzerStatusdialog.bestaetigen)!.click();
    expect(schliessen).toHaveBeenCalledWith({});
  });

  it('erklärt, dass beim Zugang zurücksetzen alle bisherigen Anmeldemittel entfernt werden', () => {
    const element = starten('zugangZuruecksetzen').nativeElement as HTMLElement;
    expect(element.querySelector('input[name=passkeys]')).toBeNull();
    expect(element.textContent).toContain('Passwörter, Zwei-Faktor-Geräte, Passkeys');
    expect(element.textContent).toContain('angemeldete Sitzungen');
  });

  it('nennt beim gesperrten Konto Aufhebung, Empfängeradresse und gesichertes Postfach (Req 3.19)', () => {
    const hinweis = (starten('zugangZuruecksetzen', true).nativeElement as HTMLElement)
      .querySelector('[data-test=sperrhinweis]')?.textContent;
    expect(hinweis).toContain('wird die Sperre aufgehoben');
    expect(hinweis).toContain('hinterlegte E-Mail-Adresse');
    expect(hinweis).toContain('Postfach muss vorher gesichert sein');
  });

  it('zeigt den Sperrhinweis nur beim Zurücksetzen eines gesperrten Kontos (Req 3.19)', () => {
    for (const [aktion, gesperrt] of [['zugangZuruecksetzen', false], ['entsperren', true]] as const) {
      TestBed.resetTestingModule();
      const element = starten(aktion, gesperrt).nativeElement as HTMLElement;
      expect(element.querySelector('[data-test=sperrhinweis]')).toBeNull();
    }
  });

  it('zeigt die Option bei anderen Aktionen nie', () => {
    const element = starten('sperren').nativeElement as HTMLElement;
    expect(element.querySelector('input[name=passkeys]')).toBeNull();
  });

  it('übernimmt beim Abbrechen keine Aktion', () => {
    const fixture = starten('sperren');
    const element = fixture.nativeElement as HTMLElement;
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === TEXTE.benutzerStatusdialog.abbrechen)!.click();
    expect(schliessen).toHaveBeenCalledWith(null);
  });
});
