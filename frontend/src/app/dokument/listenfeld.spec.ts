import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { ZusatzFeld } from './aenderung';
import { Listenfeld } from './listenfeld';

describe('Listenfeld', () => {
  let fixture: ComponentFixture<Listenfeld>;
  let element: HTMLElement;
  let geaenderteWerte: string[];

  beforeEach(() => {
    geaenderteWerte = [];
    TestBed.configureTestingModule({ imports: [Listenfeld] });
    fixture = TestBed.createComponent(Listenfeld);
    fixture.componentRef.setInput('kennung', 'zusatz-liste');
    fixture.componentRef.setInput('beschriftung', 'Kennungen');
    fixture.componentInstance.geaendert.subscribe((wert) => geaenderteWerte.push(wert));
    element = fixture.nativeElement as HTMLElement;
  });

  function hinzufuegenKnopf(): HTMLButtonElement {
    return [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (button) => button.textContent?.trim() === TEXTE.listenfeld.hinzufuegen,
    )!;
  }

  it('übernimmt getrimmte Listeneinträge und weist Duplikate zurück', () => {
    const feld: ZusatzFeld = {
      name: 'kennungen',
      typ: 'liste',
      optionen: [],
      pflicht: false,
      eindeutig: true,
    };
    fixture.componentRef.setInput('feld', feld);
    fixture.componentRef.setInput('wert', 'Bestehend');
    fixture.detectChanges();

    const eingabe = element.querySelector<HTMLInputElement>('input[type=text]')!;
    eingabe.value = '  Neuer Wert  ';
    hinzufuegenKnopf().click();
    expect(geaenderteWerte).toEqual(['Bestehend\nNeuer Wert']);
    expect(eingabe.value).toBe('');

    fixture.componentRef.setInput('wert', geaenderteWerte[0]);
    fixture.detectChanges();
    eingabe.value = 'Neuer Wert';
    hinzufuegenKnopf().click();
    fixture.detectChanges();
    expect(geaenderteWerte).toHaveLength(1);
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.listenfeld.schonVorhanden,
    );
  });

  it('ordnet Mehrfachauswahlen nach Schema und behält nicht mehr angebotene Werte', () => {
    const feld: ZusatzFeld = {
      name: 'status',
      typ: 'mehrfach',
      optionen: ['A', 'B'],
      beschriftungen: { A: 'Alpha' },
      pflicht: true,
    };
    fixture.componentRef.setInput('feld', feld);
    fixture.componentRef.setInput('wert', 'B\nAlt');
    fixture.detectChanges();

    const checkboxen = [...element.querySelectorAll<HTMLInputElement>('input[type=checkbox]')];
    expect(checkboxen.map((checkbox) => checkbox.value)).toEqual(['A', 'B', 'Alt']);
    expect(checkboxen[1].checked).toBe(true);
    expect(checkboxen[2].checked).toBe(true);
    expect(element.textContent).toContain('Alpha');

    checkboxen[0].checked = true;
    checkboxen[0].dispatchEvent(new Event('change', { bubbles: true }));
    expect(geaenderteWerte).toEqual(['A\nB\nAlt']);
  });
});
