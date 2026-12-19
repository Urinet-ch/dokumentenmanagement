import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { Ecken } from './scanner/ecken';
import { Zuschnitt } from './zuschnitt';

const ECKEN: Ecken = {
  obenLinks: { x: 10, y: 10 },
  obenRechts: { x: 90, y: 10 },
  untenRechts: { x: 90, y: 190 },
  untenLinks: { x: 10, y: 190 },
};

describe('Zuschnitt', () => {
  let fixture: ComponentFixture<Zuschnitt>;
  let element: HTMLElement;
  let uebernommen: (Ecken | null)[];
  let abgebrochen: number;

  beforeEach(() => {
    uebernommen = [];
    abgebrochen = 0;
    TestBed.configureTestingModule({ imports: [Zuschnitt] });
    fixture = TestBed.createComponent(Zuschnitt);
    fixture.componentRef.setInput('bild', 'blob:testbild');
    fixture.componentRef.setInput('breite', 100);
    fixture.componentRef.setInput('hoehe', 200);
    fixture.componentRef.setInput('ecken', ECKEN);
    fixture.componentInstance.uebernehmen.subscribe((ecken) => uebernommen.push(ecken));
    fixture.componentInstance.abbrechen.subscribe(() => abgebrochen++);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  function knopf(text: string): HTMLButtonElement {
    const treffer = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (button) => button.textContent?.trim() === text,
    );
    if (!treffer) {
      throw new Error(`Knopf «${text}» fehlt`);
    }
    return treffer;
  }

  it('verschiebt eine Ecke per Pfeiltaste und übernimmt die bearbeitete Auswahl', () => {
    element
      .querySelector<SVGCircleElement>('[data-ecke="obenLinks"]')!
      .dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true }));
    fixture.detectChanges();

    expect(element.querySelector('polygon')?.getAttribute('points')).toBe(
      '12,10 90,10 90,190 10,190',
    );
    knopf(TEXTE.handy.uebernehmen).click();

    expect(uebernommen).toEqual([{ ...ECKEN, obenLinks: { x: 12, y: 10 } }]);
  });

  it('verhindert gekreuzte Ecken und bietet Ganzbild sowie Abbrechen an', () => {
    fixture.componentRef.setInput('ecken', {
      obenLinks: { x: 10, y: 10 },
      obenRechts: { x: 90, y: 90 },
      untenRechts: { x: 90, y: 10 },
      untenLinks: { x: 10, y: 90 },
    });
    fixture.detectChanges();

    expect(knopf(TEXTE.handy.uebernehmen).disabled).toBe(true);
    knopf(TEXTE.handy.uebernehmen).click();
    expect(uebernommen).toEqual([]);

    knopf(TEXTE.handy.ganzesBildVerwenden).click();
    knopf(TEXTE.handy.abbrechen).click();
    expect(uebernommen).toEqual([null]);
    expect(abgebrochen).toBe(1);
  });
});
