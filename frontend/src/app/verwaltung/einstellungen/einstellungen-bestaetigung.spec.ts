import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Auswirkung } from '../../gemeinsam/api';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { EinstellungenBestaetigung } from './einstellungen-bestaetigung';

describe('EinstellungenBestaetigung', () => {
  let fixture: ComponentFixture<EinstellungenBestaetigung>;
  let element: HTMLElement;
  let schliessen: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    schliessen = vi.fn();
    const auswirkungen: Auswirkung[] = [
      {
        schluessel: 'aufbewahrung',
        text: 'Neue Frist gilt für künftige Dokumente.',
        betroffeneDatensaetze: 4,
      },
    ];
    TestBed.configureTestingModule({
      imports: [EinstellungenBestaetigung],
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: auswirkungen },
        { provide: MatDialogRef, useValue: { close: schliessen } },
      ],
    });
    fixture = TestBed.createComponent(EinstellungenBestaetigung);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  it('zeigt die Auswirkung und gibt die Wahl zum Bestätigen oder Abbrechen zurück', () => {
    expect(element.textContent).toContain('Neue Frist gilt für künftige Dokumente.');

    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.einstellungen.abbrechen)!
      .click();
    expect(schliessen).toHaveBeenCalledWith(false);

    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.einstellungen.bestaetigen)!
      .click();
    expect(schliessen).toHaveBeenCalledWith(true);
  });
});
