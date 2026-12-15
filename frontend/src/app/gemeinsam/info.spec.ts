import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import axe from 'axe-core';
import { mitFehlendemCanvas } from '../../../test/axe-testhilfe';
import { Info } from './info';

@Component({
  imports: [Info],
  template: `
    <label for="feld">Tags</label>
    <app-info text="Mehrere Tags mit Komma trennen." zu="Tags" kennung="tags-hinweis" />
    <input id="feld" aria-describedby="tags-hinweis" />
    <app-info text="Ohne Bezug." />
    <button type="button" id="daneben">Daneben</button>
  `,
})
class Probe {}

describe('Info', () => {
  let fixture: ComponentFixture<Probe>;
  let element: HTMLElement;
  let knopf: HTMLButtonElement;
  let blase: HTMLElement;

  const zeiger = (ziel: Element, typ: string, pointerType: string) => {
    const ereignis = new Event(typ, { bubbles: typ === 'pointerdown' });
    Object.defineProperty(ereignis, 'pointerType', { value: pointerType });
    ziel.dispatchEvent(ereignis);
    fixture.detectChanges();
  };
  const offen = () => blase.classList.contains('offen');

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [Probe] });
    fixture = TestBed.createComponent(Probe);
    document.body.appendChild(fixture.nativeElement);
    fixture.detectChanges();
    element = fixture.nativeElement as HTMLElement;
    knopf = element.querySelector('app-info button')!;
    blase = element.querySelector('#tags-hinweis')!;
  });

  afterEach(() => {
    vi.useRealTimers();
    fixture.destroy();
    (fixture.nativeElement as HTMLElement).remove();
  });

  it('nennt den Knopf nach seinem Bezug und beschreibt ihn mit dem Tooltip, der immer im DOM steht', () => {
    expect(knopf.textContent?.trim()).toBe('Hinweis zu «Tags»');
    expect(knopf.hasAttribute('aria-label')).toBe(false);
    expect(knopf.getAttribute('aria-describedby')).toBe('tags-hinweis');
    expect(blase.getAttribute('role')).toBe('tooltip');
    expect(blase.textContent).toBe('Mehrere Tags mit Komma trennen.');
    expect(offen()).toBe(false);

    const ohneBezug = element.querySelectorAll<HTMLButtonElement>('app-info button')[1];
    expect(ohneBezug.textContent?.trim()).toBe('Hinweis');
    const eigeneId = ohneBezug.getAttribute('aria-describedby')!;
    expect(eigeneId).toMatch(/^info-\d+$/);
    expect(element.querySelector('#' + eigeneId)!.textContent).toBe('Ohne Bezug.');
  });

  it('öffnet mit dem Tastaturfokus und schliesst beim Verlassen und mit Escape', () => {
    knopf.focus();
    fixture.detectChanges();
    expect(offen()).toBe(true);

    knopf.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    expect(offen()).toBe(false);
    expect(document.activeElement).toBe(knopf);

    knopf.blur();
    knopf.focus();
    fixture.detectChanges();
    expect(offen()).toBe(true);
    element.querySelector<HTMLElement>('#daneben')!.focus();
    fixture.detectChanges();
    expect(offen()).toBe(false);
  });

  it('öffnet beim Tippen ohne Hover, bleibt offen und schliesst beim zweiten Tippen oder beim Tippen daneben', () => {
    // Finger: pointerenter öffnet nichts, erst der Klick
    zeiger(knopf.parentElement!, 'pointerenter', 'touch');
    expect(offen()).toBe(false);
    knopf.click();
    fixture.detectChanges();
    expect(offen()).toBe(true);
    zeiger(knopf.parentElement!, 'pointerleave', 'touch');
    expect(offen()).toBe(true);

    knopf.click();
    fixture.detectChanges();
    expect(offen()).toBe(false);

    knopf.click();
    fixture.detectChanges();
    expect(offen()).toBe(true);
    zeiger(element.querySelector('#daneben')!, 'pointerdown', 'touch');
    expect(offen()).toBe(false);
  });

  it('öffnet beim Überfahren mit der Maus und lässt Zeit, auf die Blase zu wechseln', () => {
    vi.useFakeTimers();
    const host = knopf.parentElement!;
    zeiger(host, 'pointerenter', 'mouse');
    expect(offen()).toBe(true);

    zeiger(host, 'pointerleave', 'mouse');
    expect(offen()).toBe(true);
    zeiger(host, 'pointerenter', 'mouse');
    vi.advanceTimersByTime(1000);
    fixture.detectChanges();
    expect(offen()).toBe(true);

    zeiger(host, 'pointerleave', 'mouse');
    vi.advanceTimersByTime(1000);
    fixture.detectChanges();
    expect(offen()).toBe(false);
  });

  describe('Fokus und Mauszeiger getrennt (WCAG 1.4.13)', () => {
    const host = () => knopf.parentElement!;
    const fokusWeg = () => {
      element.querySelector<HTMLElement>('#daneben')!.focus();
      fixture.detectChanges();
    };

    it('bleibt beim Fokusverlust offen, solange der Mauszeiger darauf steht; schliesst, wenn auch er geht', () => {
      vi.useFakeTimers();
      knopf.focus();
      zeiger(host(), 'pointerenter', 'mouse');
      fokusWeg();
      expect(offen()).toBe(true);
      vi.advanceTimersByTime(1000);
      fixture.detectChanges();
      expect(offen()).toBe(true);

      zeiger(host(), 'pointerleave', 'mouse');
      vi.advanceTimersByTime(1000);
      fixture.detectChanges();
      expect(offen()).toBe(false);
    });

    it('bleibt beim Verlassen mit der Maus offen, solange der Fokus darauf liegt; schliesst, wenn auch er geht', () => {
      vi.useFakeTimers();
      zeiger(host(), 'pointerenter', 'mouse');
      knopf.focus();
      fixture.detectChanges();
      zeiger(host(), 'pointerleave', 'mouse');
      vi.advanceTimersByTime(1000);
      fixture.detectChanges();
      expect(offen()).toBe(true);

      fokusWeg();
      expect(offen()).toBe(false);
    });

    it('schliesst mit Escape immer, auch mit Fokus und Mauszeiger darauf', () => {
      knopf.focus();
      zeiger(host(), 'pointerenter', 'mouse');
      expect(offen()).toBe(true);
      knopf.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      fixture.detectChanges();
      expect(offen()).toBe(false);
      // weder der verbleibende Fokus noch ein späterer Fokusverlust öffnen ihn wieder
      fokusWeg();
      expect(offen()).toBe(false);
    });

    it('schliesst bei Fokus allein, sobald der Fokus geht', () => {
      knopf.focus();
      fixture.detectChanges();
      expect(offen()).toBe(true);
      fokusWeg();
      expect(offen()).toBe(false);
    });

    it('schliesst beim Klick auf das offene Symbol, auch wenn der Mauszeiger darauf steht', () => {
      zeiger(host(), 'pointerenter', 'mouse');
      expect(offen()).toBe(true);
      knopf.click();
      fixture.detectChanges();
      expect(offen()).toBe(false);
    });
  });

  it('zeigt höchstens einen Tooltip: der nächste schliesst den vorherigen', () => {
    const zweiter = element.querySelectorAll<HTMLButtonElement>('app-info button')[1];
    const zweiteBlase = element.querySelector('#' + zweiter.getAttribute('aria-describedby'))!;
    knopf.click();
    fixture.detectChanges();
    expect(offen()).toBe(true);
    zeiger(zweiter.parentElement!, 'pointerenter', 'mouse');
    expect(offen()).toBe(false);
    expect(zweiteBlase.classList.contains('offen')).toBe(true);
  });

  it('legt die Blase als Popover in die oberste Ebene, wo der Browser das kann', () => {
    expect(blase.getAttribute('popover')).toBe('manual');
    const aufrufe: string[] = [];
    blase.showPopover = () => aufrufe.push('zeigen');
    blase.hidePopover = () => aufrufe.push('verbergen');
    knopf.click();
    knopf.click();
    expect(aufrufe).toEqual(['zeigen', 'verbergen']);
  });

  it('löst als Knopf in einem Formular nichts aus', () => {
    const formular = document.createElement('form');
    let gesendet = false;
    formular.addEventListener('submit', (ereignis) => {
      gesendet = true;
      ereignis.preventDefault();
    });
    element.parentElement!.insertBefore(formular, element);
    formular.appendChild(element);
    knopf.click();
    expect(gesendet).toBe(false);
    formular.parentElement!.insertBefore(element, formular);
    formular.remove();
  });

  it('ist geschlossen und geöffnet ohne axe-Befund', async () => {
    const pruefen = async () =>
      (await mitFehlendemCanvas(() => axe.run(element, { rules: { region: { enabled: false } } }))).violations;
    expect(await pruefen()).toEqual([]);
    knopf.click();
    fixture.detectChanges();
    expect(await pruefen()).toEqual([]);
  });
});
