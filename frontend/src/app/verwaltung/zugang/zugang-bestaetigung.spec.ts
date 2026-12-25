import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA } from '@angular/material/dialog';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { ZugangBestaetigung, ZugangBestaetigungDaten } from './zugang-bestaetigung';

describe('ZugangBestaetigung', () => {
  function starten(daten: ZugangBestaetigungDaten) {
    TestBed.configureTestingModule({
      imports: [ZugangBestaetigung],
      providers: [{ provide: MAT_DIALOG_DATA, useValue: daten }],
    });
    const fixture = TestBed.createComponent(ZugangBestaetigung);
    fixture.detectChanges();
    return fixture.nativeElement.textContent as string;
  }

  afterEach(() => TestBed.resetTestingModule());

  it('nennt beim Einschalten die Folgen und den Ausnahmezustand', () => {
    const text = starten({
      aenderung: 'einschalten',
      ausnahmeWebseiten: true,
      ausnahmeGeaendert: false,
    });
    expect(text).toContain(TEXTE.zugang.einschaltenFolgen);
    expect(text).toContain(TEXTE.zugang.ausnahmeJa);
    expect(text).not.toContain(TEXTE.zugang.ausschaltenFolgen);
  });

  it('nennt beim Ausschalten die Folgen', () => {
    const text = starten({
      aenderung: 'ausschalten',
      ausnahmeWebseiten: true,
      ausnahmeGeaendert: false,
    });
    expect(text).toContain(TEXTE.zugang.ausschaltenFolgen);
    expect(text).not.toContain(TEXTE.zugang.einschaltenFolgen);
  });

  it('nennt bei alleiniger Änderung der Ausnahme deren Wirkung', () => {
    const text = starten({
      aenderung: 'ausnahme',
      ausnahmeWebseiten: false,
      ausnahmeGeaendert: true,
    });
    expect(text).toContain(TEXTE.zugang.ausnahmeGeaendertFolgen);
    expect(text).toContain(TEXTE.zugang.ausnahmeNein);
  });
});
