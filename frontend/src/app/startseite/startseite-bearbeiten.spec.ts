import axe from 'axe-core';
import { mitFehlendemCanvas } from '../../../test/axe-testhilfe';
import { TestBed } from '@angular/core/testing';
import { MENUE } from '../gemeinsam/navigation';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { StartseiteDto } from './startseite-anpassung.service';
import { StartseiteBearbeiten } from './startseite-bearbeiten';
import { startseiteLayout } from './startseite-layout';

describe('StartseiteBearbeiten', () => {
  const punkt = (id: string) => MENUE.find((eintrag) => eintrag.element === id)!;
  const stand: StartseiteDto = {
    angepasst: true,
    geaendertAm: '2026-12-01T12:00:00Z',
    elemente: [{ id: 'suche', zustand: 'FAVORIT', position: 1 }],
    katalog: [
      { id: 'suche', eingefuehrt: 'Bestand' },
      { id: 'erfassen', eingefuehrt: 'Bestand' },
    ],
  };

  it('zeigt den Leerzustand, wenn keine Kachel als Favorit gesetzt ist', async () => {
    TestBed.configureTestingModule({ imports: [StartseiteBearbeiten] });
    const fixture = TestBed.createComponent(StartseiteBearbeiten);
    fixture.componentRef.setInput(
      'layout',
      startseiteLayout(
        [punkt('suche'), punkt('erfassen')],
        { ...stand, elemente: [] },
        'inhaber',
      ),
    );
    fixture.detectChanges();
    await fixture.whenStable();

    expect(fixture.nativeElement.querySelector('.leer')?.textContent).toContain(
      TEXTE.start.anpassen.leerFavoriten,
    );
  });

  it('bietet Favorit, Ausblenden und Tastaturknöpfe zum Sortieren samt Fokusziel', async () => {
    TestBed.configureTestingModule({ imports: [StartseiteBearbeiten] });
    const fixture = TestBed.createComponent(StartseiteBearbeiten);
    fixture.componentRef.setInput(
      'layout',
      startseiteLayout([punkt('suche'), punkt('erfassen')], stand, 'inhaber'),
    );
    fixture.detectChanges();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const favorit = element.querySelector<HTMLButtonElement>('[aria-label="Suche als Favorit"]')!;
    expect(favorit.getAttribute('aria-pressed')).toBe('true');
    expect(favorit.getAttribute('data-aktion')).toBe('favorit');
    expect(
      element.querySelector('[aria-label="Suche nach oben"]')?.getAttribute('aria-disabled'),
    ).toBe('true');
    expect(
      element.querySelector('[aria-label="Suche nach unten"]')?.getAttribute('data-verschieben'),
    ).toBe('suche');
    expect(
      element.querySelector('[aria-label="Suche nach oben"]')?.getAttribute('data-richtung'),
    ).toBe('hoch');
    expect(
      element.querySelector('[aria-label="Suche nach unten"]')?.getAttribute('data-richtung'),
    ).toBe('runter');
    expect(element.querySelector('[aria-label="Suche ausblenden"]')).not.toBeNull();
    expect(
      element.querySelector('[aria-label="Suche ausblenden"]')?.getAttribute('data-aktion'),
    ).toBe('ausblenden');
    expect(element.querySelector('[aria-live="polite"]')).not.toBeNull();
  });

  it('zeigt Icon-Knöpfe ohne sichtbaren Text mit zugänglichem Namen und Tooltip', async () => {
    TestBed.configureTestingModule({ imports: [StartseiteBearbeiten] });
    const fixture = TestBed.createComponent(StartseiteBearbeiten);
    fixture.componentRef.setInput(
      'layout',
      startseiteLayout([punkt('suche'), punkt('erfassen')], stand, 'inhaber'),
    );
    fixture.detectChanges();
    await fixture.whenStable();

    const element = fixture.nativeElement as HTMLElement;
    const knoepfe = [...element.querySelectorAll<HTMLButtonElement>('.kachel-aktionen button')];
    expect(knoepfe.length).toBeGreaterThan(0);
    for (const knopf of knoepfe) {
      const name = knopf.getAttribute('aria-label');
      expect(knopf.textContent?.trim()).toBe('');
      expect(name).toBeTruthy();
      expect(knopf.title).toBe(name);
      expect(knopf.querySelector('app-symbol')).not.toBeNull();
    }

    expect(
      element
        .querySelector<HTMLButtonElement>('[aria-label="Suche als Favorit"]')
        ?.querySelector('app-symbol svg')
        ?.classList.contains('gefuellt'),
    ).toBe(true);
    expect(
      element.querySelector('[aria-label="Suche nach oben"] app-symbol[name="pfeilHoch"]'),
    ).not.toBeNull();
    expect(
      element.querySelector('[aria-label="Suche nach unten"] app-symbol[name="pfeilRunter"]'),
    ).not.toBeNull();
    expect(
      element.querySelector('[aria-label="Suche ausblenden"] app-symbol[name="augeAus"]'),
    ).not.toBeNull();
    expect(
      element.querySelector('[aria-label="Erfassen ausblenden"] app-symbol[name="augeAus"]'),
    ).not.toBeNull();
  });

  it('zeigt für ausgeblendete Elemente ein textloses Einblenden-Icon', async () => {
    TestBed.configureTestingModule({ imports: [StartseiteBearbeiten] });
    const fixture = TestBed.createComponent(StartseiteBearbeiten);
    fixture.componentRef.setInput(
      'layout',
      startseiteLayout(
        [punkt('suche'), punkt('erfassen')],
        { ...stand, elemente: [{ id: 'erfassen', zustand: 'AUSGEBLENDET', position: null }] },
        'inhaber',
      ),
    );
    fixture.detectChanges();
    await fixture.whenStable();

    const einblenden = (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
      '[aria-label="Erfassen einblenden"]',
    )!;
    expect(einblenden.textContent?.trim()).toBe('');
    expect(einblenden.title).toBe('Erfassen einblenden');
    expect(einblenden.querySelector('app-symbol[name="auge"]')).not.toBeNull();
  });

  it('meldet Statusaktionen und Ausblenden über Tastaturbedienbare Knöpfe', async () => {
    TestBed.configureTestingModule({ imports: [StartseiteBearbeiten] });
    const fixture = TestBed.createComponent(StartseiteBearbeiten);
    fixture.componentRef.setInput(
      'layout',
      startseiteLayout([punkt('suche'), punkt('erfassen')], stand, 'inhaber'),
    );
    fixture.detectChanges();
    await fixture.whenStable();
    const component = fixture.componentInstance;
    const favorit = vi.fn();
    const ausblenden = vi.fn();
    component.favorit.subscribe(favorit);
    component.ausblenden.subscribe(ausblenden);
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector<HTMLButtonElement>('[aria-label="Erfassen als Favorit"]')!.click();
    element.querySelector<HTMLButtonElement>('[aria-label="Suche ausblenden"]')!.click();
    expect(favorit).toHaveBeenCalledWith('erfassen');
    expect(ausblenden).toHaveBeenCalledWith('suche');
  });

  it('sperrt nur die jeweiligen Ränder bei mehreren Favoriten', async () => {
    TestBed.configureTestingModule({ imports: [StartseiteBearbeiten] });
    const fixture = TestBed.createComponent(StartseiteBearbeiten);
    fixture.componentRef.setInput(
      'layout',
      startseiteLayout(
        MENUE,
        {
          ...stand,
          katalog: MENUE.map((eintrag) => ({ id: eintrag.element, eingefuehrt: 'Bestand' })),
          elemente: [
            { id: 'suche', zustand: 'FAVORIT', position: 1 },
            { id: 'erfassen', zustand: 'FAVORIT', position: 2 },
            { id: 'kontakte', zustand: 'FAVORIT', position: 3 },
          ],
        },
        'inhaber',
      ),
    );
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const gesperrt = (name: string) =>
      element.querySelector(`[aria-label="${name}"]`)?.getAttribute('aria-disabled') === 'true';
    expect(gesperrt('Suche nach oben')).toBe(true);
    expect(gesperrt('Suche nach unten')).toBe(false);
    expect(gesperrt('Erfassen nach unten')).toBe(false);
    expect(gesperrt('Kontakte nach unten')).toBe(true);
  });

  it('hat in der Bearbeitungsansicht keine axe-Befunde', async () => {
    TestBed.configureTestingModule({ imports: [StartseiteBearbeiten] });
    const fixture = TestBed.createComponent(StartseiteBearbeiten);
    fixture.componentRef.setInput(
      'layout',
      startseiteLayout([punkt('suche'), punkt('erfassen')], stand, 'inhaber'),
    );
    fixture.detectChanges();
    await fixture.whenStable();
    const ergebnis = await mitFehlendemCanvas(() => axe.run(fixture.nativeElement as HTMLElement, {
      rules: { region: { enabled: false } },
    }));
    expect(ergebnis.violations).toEqual([]);
  });
});
