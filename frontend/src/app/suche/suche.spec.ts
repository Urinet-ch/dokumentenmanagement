import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { BreakpointObserver } from '@angular/cdk/layout';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { Observable, Subject, of } from 'rxjs';
import {
  Dokumentart,
  Kontakt,
  Suchergebnis,
  Suchtreffer,
  WissensSuchergebnis,
} from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { Suche } from './suche';
import { Modus, Suchanfrage, SuchePort } from './suche-port';

class SucheAttrappe extends SuchePort {
  anfragen: Suchanfrage[] = [];
  antworten: Subject<Suchergebnis>[] = [];
  kontaktAnfragen: string[] = [];
  kontaktListe: Kontakt[] = [];
  wissensAnfragen: { q: string; modus: Modus }[] = [];
  wissensAntworten: Subject<WissensSuchergebnis>[] = [];
  wissenManuell = false;
  wissen(q: string, modus: Modus): Observable<WissensSuchergebnis> {
    this.wissensAnfragen.push({ q, modus });
    const antwort = new Subject<WissensSuchergebnis>();
    this.wissensAntworten.push(antwort);
    return this.wissenManuell ? antwort : of({ treffer: [], degradiert: false });
  }
  suchen(anfrage: Suchanfrage): Observable<Suchergebnis> {
    this.anfragen.push(anfrage);
    const antwort = new Subject<Suchergebnis>();
    this.antworten.push(antwort);
    return antwort;
  }
  dokumentarten(): Observable<Dokumentart[]> {
    return of([{ code: 'AUSGANGSRECHNUNG', name: 'Ausgangsrechnung' } as Dokumentart]);
  }
  kontakte(q: string): Observable<Kontakt[]> {
    this.kontaktAnfragen.push(q);
    return of(this.kontaktListe);
  }
}

const treffer = (werte: Partial<Suchtreffer>): Suchtreffer => ({
  id: 'd1',
  eingang: '2026-11-08T08:00:00Z',
  status: 'ARCHIVIERT',
  vertraulichkeit: 'NORMAL',
  tags: [],
  auszug: [],
  ...werte,
});

const ergebnis = (...liste: Suchtreffer[]): Suchergebnis => ({ treffer: liste, facetten: [], gesamt: liste.length, seite: 0, groesse: 20 });

describe('Suche (Req 14.1, 14.2, 14.4, 14.7)', () => {
  let fixture: ComponentFixture<Suche>;
  let port: SucheAttrappe;
  let element: HTMLElement;
  const benutzer = signal({ id: 'u1', name: 'Joel', mandant: 'urinet', rolle: 'mitarbeiter' });
  // Testdaten: Wissen ist freigeschaltet (Spec 04, Req 22.5); einzelne Tests schalten es aus
  const wissen = signal(true);

  async function oeffnen() {
    fixture = TestBed.createComponent(Suche);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  beforeEach(async () => {
    port = new SucheAttrappe();
    benutzer.set({ id: 'u1', name: 'Joel', mandant: 'urinet', rolle: 'mitarbeiter' });
    wissen.set(true);
    TestBed.overrideComponent(Suche, { set: { providers: [] } });
    TestBed.configureTestingModule({
      imports: [Suche],
      providers: [
        provideRouter([]),
        { provide: SuchePort, useValue: port },
        {
          provide: AnmeldungService,
          useValue: {
            benutzer,
            darf: (aktion: string) => (aktion === 'A15' ? wissen() : aktion === 'A6' && benutzer().rolle === 'inhaber'),
          },
        },
      ],
    });
    await oeffnen();
  });

  async function antworten(e: Suchergebnis) {
    port.antworten.at(-1)!.next(e);
    await fixture.whenStable();
  }

  function eingeben(name: string, wert: string, ereignis = 'input') {
    const feld = element.querySelector<HTMLInputElement | HTMLSelectElement>(`[name=${name}]`)!;
    feld.value = wert;
    feld.dispatchEvent(new Event(ereignis));
  }

  function schalter(): HTMLInputElement | null {
    return element.querySelector<HTMLInputElement>('[name=volltext]');
  }

  async function umschalten(an: boolean) {
    const feld = schalter()!;
    feld.checked = an;
    feld.dispatchEvent(new Event('change'));
    await fixture.whenStable();
  }

  async function absenden() {
    element.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
  }

  it('sucht beim Öffnen ohne Filter und zeigt die Treffer', async () => {
    expect(port.wissensAnfragen).toEqual([]);
    expect(port.anfragen).toEqual([{ modus: 'volltext', seite: 0, groesse: 20 }]);
    await antworten(
      ergebnis(
        treffer({ titel: 'Rechnung', art: 'AUSGANGSRECHNUNG', belegnummer: '2026-003', betrag: 1234.5, waehrung: 'CHF' }),
      ),
    );
    const eintrag = element.querySelector('[data-test=treffer]')!;
    expect(eintrag.textContent).toContain('Ausgangsrechnung');
    expect(eintrag.textContent).toContain("CHF 1'234.50");
    expect(eintrag.querySelector('[data-test=belegnummer]')!.textContent).toBe('2026-003');
    expect(eintrag.querySelector('a')!.getAttribute('href')).toBe('/dokument/d1');
  });

  it('zeigt den Ladezustand und verwirft Treffer einer veralteten Dokumentensuche', async () => {
    expect(element.querySelector('[aria-busy=true]')).not.toBeNull();
    expect(element.querySelector('mat-progress-bar')).not.toBeNull();

    eingeben('q', 'neu');
    await absenden();
    await antworten(ergebnis(treffer({ titel: 'Neuer Treffer' })));
    port.antworten[0].next(ergebnis(treffer({ titel: 'Veralteter Treffer' })));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-test=treffer]')?.textContent).toContain('Neuer Treffer');
    expect(element.textContent).not.toContain('Veralteter Treffer');
  });

  it('blendet alte Treffer aus, wenn die Suche wegen fehlender Berechtigung abgelehnt wird', async () => {
    await antworten(ergebnis(treffer({ titel: 'Vorher sichtbarer Treffer' })));
    eingeben('q', 'nicht erlaubt');
    await absenden();
    port.antworten.at(-1)!.error(new HttpErrorResponse({ status: 403 }));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-test=fehler]')?.textContent).toBe(
      TEXTE.httpFehler.keinZugriff,
    );
    expect(element.querySelector('[data-test=treffer]')).toBeNull();
    expect(element.textContent).not.toContain('Vorher sichtbarer Treffer');
    expect(element.querySelector('[data-test=wiederholen]')).toBeNull();
  });

  it('zeigt Wissensseiten über Dokumenten und verwirft Antworten der vorherigen Suche', async () => {
    port.wissenManuell = true;
    eingeben('q', 'Miete');
    await absenden();
    const alt = port.wissensAntworten.at(-1)!;
    eingeben('q', 'Vertrag');
    await absenden();
    alt.next({ treffer: [{ id: 'alt', titel: 'Nicht mehr passend' }], degradiert: false });
    port.wissensAntworten.at(-1)!.next({
      treffer: [
        {
          id: 'w1',
          pfad: 'konzepte/vertrag',
          titel: 'Vertragswissen',
          typ: 'Konzept',
          beschreibung: 'Fristen',
        },
      ],
      degradiert: false,
    });
    await antworten(ergebnis(treffer({ titel: 'Dokument' })));
    const wissen = element.querySelector<HTMLElement>('[data-test=wissen]')!;
    expect(wissen.textContent).toContain('Vertragswissen');
    expect(wissen.textContent).toContain('Konzept');
    expect(wissen.textContent).toContain('Fristen');
    expect(wissen.textContent).not.toContain('Nicht mehr passend');
    expect(wissen.querySelector('a')!.getAttribute('href')).toBe('/wissen/konzepte/vertrag');
    expect(
      wissen.compareDocumentPosition(
        element.querySelector('section[aria-labelledby=treffer-titel]')!,
      ),
    ).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    expect(port.wissensAnfragen.at(-1)).toEqual({ q: 'Vertrag', modus: 'hybrid' });
  });

  it('fragt ohne freigeschaltetes Wissen keine Wissensseiten ab und zeigt keinen Bereich (Spec 04, Req 22.5)', async () => {
    wissen.set(false);
    port.wissenManuell = true;
    const vorher = port.wissensAnfragen.length;
    eingeben('q', 'Vertrag');
    await absenden();
    await antworten(ergebnis(treffer({ titel: 'Dokument' })));
    expect(port.wissensAnfragen.length).toBe(vorher);
    expect(element.querySelector('[data-test=wissen]')).toBeNull();
  });

  it('holt die Wissenssuche nach, sobald die Freischaltung geladen ist (Spec 04, Req 22.5)', async () => {
    wissen.set(false);
    port.wissenManuell = true;
    eingeben('q', 'Vertrag');
    await absenden();
    await antworten(ergebnis(treffer({ titel: 'Dokument' })));
    const vorher = port.wissensAnfragen.length;
    wissen.set(true);
    await fixture.whenStable();
    expect(port.wissensAnfragen.length).toBe(vorher + 1);
    expect(port.wissensAnfragen.at(-1)).toEqual({ q: 'Vertrag', modus: 'hybrid' });
    expect(element.querySelector('[data-test=wissen]')).not.toBeNull();
  });

  it('zeigt Wissensfehler unabhängig von Dokumenten und wiederholt nur die Wissenssuche', async () => {
    port.wissenManuell = true;
    eingeben('q', 'Miete');
    await absenden();
    port.wissensAntworten.at(-1)!.error(new HttpErrorResponse({ status: 503 }));
    await antworten(ergebnis(treffer({ titel: 'Dokument bleibt sichtbar' })));
    const wissen = element.querySelector<HTMLElement>('[data-test=wissen]')!;
    expect(wissen.querySelector('[role=alert]')!.textContent).toContain(TEXTE.suche.wissenFehler);
    expect(element.textContent).toContain('Dokument bleibt sichtbar');
    const dokumentAnfragen = port.anfragen.length;
    wissen.querySelector<HTMLButtonElement>('button')!.click();
    await fixture.whenStable();
    expect(port.anfragen.length).toBe(dokumentAnfragen);
    port.wissensAntworten.at(-1)!.next({ treffer: [], degradiert: true });
    await fixture.whenStable();
    expect(wissen.querySelector('[role=status]')!.textContent).toContain(TEXTE.suche.nurVolltext);
    expect(wissen.querySelector('[role=alert]')).toBeNull();
  });

  it('hebt die Fundstelle als <mark> hervor, ohne HTML aus dem Text zu übernehmen (Req 14.1)', async () => {
    await antworten(
      ergebnis(treffer({ auszug: [{ text: 'Miete <b>Mai</b> ', treffer: false }, { text: 'Seedorf', treffer: true }] })),
    );
    const auszug = element.querySelector('[data-test=auszug]')!;
    expect([...auszug.querySelectorAll('mark')].map((m) => m.textContent)).toEqual(['Seedorf']);
    expect(auszug.querySelector('b')).toBeNull();
    expect(auszug.textContent).toContain('<b>Mai</b>');
  });

  it('sendet Suchbegriff, Filter und Belegnummer an das Archiv (Req 14.2, 14.7)', async () => {
    await antworten(ergebnis());
    eingeben('q', 'Rechnung');
    eingeben('art', 'AUSGANGSRECHNUNG', 'change');
    eingeben('betragVon', "1'000");
    eingeben('belegnummer', '2026-003');
    await absenden();
    expect(port.anfragen.at(-1)).toEqual({
      modus: 'hybrid',
      q: 'Rechnung',
      art: 'AUSGANGSRECHNUNG',
      betragVon: '1000',
      belegnummer: '2026-003',
    });
  });

  it('klappt die seltenen Filter ein; ein gesetzter Filter hält «Weitere Filter» offen (Entscheid Fabian 29.11.2026)', async () => {
    await oeffnen();
    const bereich = element.querySelector<HTMLElement>('#weitere-filter')!;
    const knopf = [...element.querySelectorAll<HTMLButtonElement>('#filterleiste button')].find(
      (b) => b.getAttribute('aria-controls') === 'weitere-filter',
    )!;
    for (const name of ['betragVon', 'betragBis', 'richtung', 'geschaeftsjahr', 'belegnummer']) {
      expect(bereich.querySelector(`[name=${name}]`)).not.toBeNull();
    }
    for (const name of ['art', 'datumVon', 'datumBis', 'status', 'tags']) {
      expect(bereich.querySelector(`[name=${name}]`)).toBeNull();
    }
    expect(bereich.hidden).toBe(true);
    expect(knopf.getAttribute('aria-expanded')).toBe('false');
    expect(knopf.disabled).toBe(false);

    knopf.click();
    fixture.detectChanges();
    expect(bereich.hidden).toBe(false);
    knopf.click();
    fixture.detectChanges();
    expect(bereich.hidden).toBe(true);

    knopf.click();
    eingeben('geschaeftsjahr', '2025');
    fixture.detectChanges();
    expect(bereich.hidden).toBe(false);
    expect(knopf.getAttribute('aria-expanded')).toBe('true');
    expect(knopf.disabled).toBe(true);
    expect(knopf.textContent).toContain(TEXTE.suche.weitereAnzahl(1));

    eingeben('geschaeftsjahr', '');
    fixture.detectChanges();
    expect(knopf.disabled).toBe(false);
    expect(bereich.hidden).toBe(false);
  });

  it.each([false, true])('behält bei Rückkehr und Leeren den Fokus und die offenen Filter (mobil: %s)', async (mobil) => {
    await antworten(ergebnis());
    eingeben('belegnummer', '2026-003');
    fixture.destroy();
    vi.spyOn(TestBed.inject(BreakpointObserver), 'observe').mockReturnValue(
      of({ matches: mobil, breakpoints: { '(max-width: 959.98px)': mobil } }),
    );
    await oeffnen();
    document.body.appendChild(element);
    const leiste = element.querySelector<HTMLElement>('#filterleiste')!;
    const bereich = element.querySelector<HTMLElement>('#weitere-filter')!;
    const feld = element.querySelector<HTMLInputElement>('[name=belegnummer]')!;
    expect(leiste.hidden).toBe(false);
    expect(bereich.hidden).toBe(false);
    feld.focus();
    eingeben('belegnummer', '');
    await fixture.whenStable();
    expect(leiste.hidden).toBe(false);
    expect(bereich.hidden).toBe(false);
    expect(document.activeElement).toBe(feld);

    eingeben('belegnummer', '2026-003');
    await fixture.whenStable();
    const reset = element.querySelectorAll<HTMLButtonElement>('.filter-aktionen button')[1];
    reset.focus();
    reset.click();
    await fixture.whenStable();
    expect(reset.getAttribute('aria-disabled')).toBe('true');
    expect(document.activeElement).toBe(reset);
    const anfragen = port.anfragen.length;
    reset.click();
    expect(port.anfragen.length).toBe(anfragen);
    await antworten(ergebnis());
    expect(leiste.hidden).toBe(false);
    expect(bereich.hidden).toBe(false);
    expect(document.activeElement).toBe(reset);
    element.remove();
  });

  it('übernimmt den Begriff aus der Suche in der Kopfzeile (?q=) und sucht sofort', async () => {
    await antworten(ergebnis());
    await TestBed.inject(Router).navigateByUrl('/?q=Hostpoint');
    await fixture.whenStable();
    expect(port.anfragen.at(-1)).toEqual({ modus: 'hybrid', q: 'Hostpoint' });
    expect((element.querySelector('[name=q]') as HTMLInputElement).value).toBe('Hostpoint');
  });

  it('startet beim Öffnen mit Kopfzeilenbegriff keine zweite Wissenssuche mit altem Zustand', async () => {
    await antworten(ergebnis());
    fixture.destroy();
    await TestBed.inject(Router).navigateByUrl('/?q=Vertrag');
    await oeffnen();
    expect(port.wissensAnfragen).toEqual([{ q: 'Vertrag', modus: 'hybrid' }]);
  });

  it('meldet ungültige Eingaben, ohne das Archiv zu fragen', async () => {
    await antworten(ergebnis());
    eingeben('geschaeftsjahr', '26');
    await absenden();
    expect(port.anfragen.length).toBe(1);
    expect(element.querySelector('[data-test=pruefung]')!.textContent).toBe(TEXTE.suche.pruefung['geschaeftsjahr']);
  });

  it('meldet eine abgelehnte Anfrage verständlich', async () => {
    port.antworten[0].error(new HttpErrorResponse({ status: 400 }));
    await fixture.whenStable();
    expect(element.querySelector('[data-test=fehler]')!.textContent).toBe(TEXTE.suche.fehlerAnfrage);
  });

  it('filtert ohne Recht A6 über den Partner eines Treffers, ohne Kontakte abzufragen (Req 14.2)', async () => {
    await antworten(ergebnis(treffer({ partnerId: 'k1', partnerName: 'FC Schattdorf' })));
    expect(element.querySelector('[name=partner]')).toBeNull();
    element.querySelector<HTMLButtonElement>('.nach-partner')!.click();
    await fixture.whenStable();
    expect(port.anfragen.at(-1)).toMatchObject({ partner: 'k1' });
    expect(element.querySelector('[data-test=partnerfilter]')!.textContent).toContain('FC Schattdorf');
    expect(port.kontaktAnfragen).toEqual([]);
  });

  it('blättert in der zuletzt gesendeten Suche, nicht in noch nicht abgeschickten Filtern', async () => {
    await antworten(ergebnis());
    eingeben('q', 'Miete');
    await fixture.whenStable();
    await umschalten(true);
    await absenden();
    await antworten({ ...ergebnis(treffer({})), gesamt: 45 });
    eingeben('belegnummer', '2026-003');
    eingeben('q', 'Lohn');
    element.querySelector<HTMLButtonElement>('nav.blaettern button:last-of-type')!.click();
    await fixture.whenStable();
    expect(port.anfragen.at(-1)).toEqual({ modus: 'volltext', seite: 1, groesse: 20, q: 'Miete', sortierung: 'RELEVANZ' });
  });

  it('zeigt den gewählten Partner mit vollem Namen und Ort wie in den Vorschlägen (A6)', async () => {
    benutzer.set({ id: 'u2', name: 'Fabian', mandant: 'urinet', rolle: 'inhaber' });
    fixture.destroy();
    await oeffnen();
    await antworten(ergebnis());
    port.kontaktListe = [{ id: 'k7', typ: 'PERSON', vorname: 'Anna', name: 'Muster', ort: 'Altdorf' }];
    vi.useFakeTimers();
    try {
      eingeben('partner', 'Mus');
      await vi.advanceTimersByTimeAsync(300);
    } finally {
      vi.useRealTimers();
    }
    fixture.detectChanges();
    [...element.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('Anna Muster'))!.click();
    fixture.detectChanges();
    expect(port.anfragen.at(-1)).toMatchObject({ partner: 'k7' });
    expect(element.querySelector('[data-test=partnerfilter]')!.textContent).toContain('Anna Muster, Altdorf');
  });

  it('behält die letzte Suche für «Zurück», verwirft sie aber für einen anderen Benutzer', async () => {
    eingeben('q', 'Miete');
    await antworten(ergebnis(treffer({ titel: 'Mietvertrag' })));
    fixture.destroy();
    await oeffnen();
    expect(port.anfragen.length).toBe(1);
    expect(element.querySelector<HTMLInputElement>('[name=q]')!.value).toBe('Miete');
    expect(element.querySelector('[data-test=treffer]')!.textContent).toContain('Mietvertrag');

    fixture.destroy();
    benutzer.set({ id: 'u2', name: 'Fabian', mandant: 'urinet', rolle: 'inhaber' });
    await oeffnen();
    expect(element.querySelector<HTMLInputElement>('[name=q]')!.value).toBe('');
    expect(port.anfragen.length).toBe(2);
  });

  it('legt Suchbegriffe weder in die Adresse noch in den Browser-Speicher', async () => {
    eingeben('q', 'Lohn');
    await absenden();
    await antworten(ergebnis());
    expect(location.href).not.toContain('Lohn');
    expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toContain('Lohn');
  });

  describe('Modus hybrid und Volltext (Spec 02, Req 2.7)', () => {
    const dreissigUndMehr = (n: number) =>
      Array.from({ length: n }, (_, i) => treffer({ id: `d${i}`, titel: `Treffer ${String(n - i).padStart(2, '0')}` }));
    const hybridAntwort = (n: number, mehr: Partial<Suchergebnis> = {}): Suchergebnis => ({
      treffer: dreissigUndMehr(n),
      facetten: [],
      gesamt: n,
      seite: 0,
      groesse: 30,
      modus: 'hybrid',
      ...mehr,
    });

    async function hybridSuchen(n = 3, mehr: Partial<Suchergebnis> = {}) {
      await antworten(ergebnis());
      eingeben('q', 'Miete');
      await absenden();
      await antworten(hybridAntwort(n, mehr));
    }

    it('zeigt den Umschalter nur mit Suchbegriff und sendet beim Öffnen ausdrücklich Volltext', async () => {
      expect(port.anfragen[0].modus).toBe('volltext');
      await antworten(ergebnis());
      expect(schalter()).toBeNull();
      eingeben('q', '  ');
      await fixture.whenStable();
      expect(schalter()).toBeNull();
      eingeben('q', 'Miete');
      await fixture.whenStable();
      expect(schalter()!.checked).toBe(false);
      expect(element.querySelector('label:has([name=volltext])')!.textContent).toContain('Volltext');
    });

    it('zeigt im Modus hybrid die Treffer in gelieferter Reihenfolge, ohne Gesamtzahl und ohne Blättern', async () => {
      await hybridSuchen(30);
      expect(port.anfragen.at(-1)).toEqual({ modus: 'hybrid', q: 'Miete' });
      const titel = [...element.querySelectorAll('[data-test=treffer] a.titel')].map((a) => a.textContent!.trim());
      expect(titel.length).toBe(30);
      expect(titel[0]).toBe('Treffer 30');
      expect(titel.at(-1)).toBe('Treffer 01');
      expect(element.querySelector('[data-test=anzahl]')!.textContent).toContain(TEXTE.suche.besteTreffer);
      expect(element.querySelector('h2')!.textContent).not.toMatch(/\d/);
      expect(element.querySelector('.nur-screenreader[aria-live]')!.textContent!.trim()).toBe(TEXTE.suche.besteTreffer);
      expect(element.querySelector('nav.blaettern')).toBeNull();
      expect(element.querySelector('[data-test=nur-volltext]')).toBeNull();
    });

    it('zeigt bei ausbleibenden Treffern weiter «keine Treffer»', async () => {
      await hybridSuchen(0);
      expect(element.querySelector('[data-test=keine-treffer]')!.textContent).toBe(TEXTE.suche.keineTreffer);
    });

    it('bleibt im Volltext bei Anzahl und Blättern wie bisher', async () => {
      await antworten(ergebnis());
      eingeben('q', 'Miete');
      await fixture.whenStable();
      await umschalten(true);
      await absenden();
      await antworten({ ...ergebnis(treffer({})), gesamt: 45 });
      expect(element.querySelector('[data-test=anzahl]')!.textContent).toContain('45 Treffer');
      expect(element.querySelector('nav.blaettern')).not.toBeNull();
    });

    it('weist bei degradiert auf den Volltext hin, und der Knopf sucht im Volltext ab Seite 0', async () => {
      await hybridSuchen(3, { degradiert: true });
      const hinweis = element.querySelector('[data-test=nur-volltext]')!;
      expect(hinweis.getAttribute('role')).toBe('status');
      expect(hinweis.textContent).toContain(TEXTE.suche.nurVolltext);
      expect(element.querySelector('[data-test=anzahl]')!.textContent).not.toMatch(/\d/);
      hinweis.querySelector<HTMLButtonElement>('button')!.click();
      await fixture.whenStable();
      expect(port.anfragen.at(-1)).toEqual({ modus: 'volltext', seite: 0, groesse: 20, q: 'Miete', sortierung: 'RELEVANZ' });
      expect(schalter()!.checked).toBe(true);
      await antworten({ ...ergebnis(treffer({})), gesamt: 45 });
      expect(element.querySelector('[data-test=nur-volltext]')).toBeNull();
      expect(element.querySelector('[data-test=anzahl]')!.textContent).toContain('45 Treffer');
    });

    it('zeigt keinen Hinweis bei degradiert false', async () => {
      await hybridSuchen(3, { degradiert: false });
      expect(element.querySelector('[data-test=nur-volltext]')).toBeNull();
    });

    it.each([
      [0, TEXTE.httpFehler.verbindung],
      [503, TEXTE.httpFehler.server],
    ] as const)('zeigt HTTP %s verständlich an und erlaubt das Wiederholen', async (status, erwartet) => {
      eingeben('q', 'Miete');
      await absenden();
      const index = port.antworten.length - 1;
      port.antworten[index].error(new HttpErrorResponse({ status }));
      await fixture.whenStable();
      expect(element.querySelector('[data-test=fehler]')!.textContent).toBe(erwartet);
      expect(element.querySelector('[aria-busy=true]')).toBeNull();
      const fehlgeschlageneAnfrage = port.anfragen[index];
      element.querySelector<HTMLButtonElement>('[data-test=wiederholen]')!.click();
      await fixture.whenStable();
      expect(port.anfragen.at(-1)).toEqual(fehlgeschlageneAnfrage);
    });

    it.each([
      [400, TEXTE.suche.fehlerAnfrage],
      [401, TEXTE.anmeldung.abgelaufen],
      [403, TEXTE.httpFehler.keinZugriff],
      [404, TEXTE.httpFehler.nichtGefunden],
      [409, TEXTE.httpFehler.konflikt],
      [412, TEXTE.httpFehler.versionKonflikt],
      [422, TEXTE.httpFehler.eingabenUngueltig],
    ] as const)('zeigt HTTP %s verständlich an, ohne «Erneut versuchen» (derselbe Request scheitert wieder)', async (status, erwartet) => {
      eingeben('q', 'Miete');
      await absenden();
      port.antworten.at(-1)!.error(new HttpErrorResponse({ status }));
      await fixture.whenStable();
      expect(element.querySelector('[data-test=fehler]')!.textContent).toBe(erwartet);
      expect(element.querySelector('[data-test=wiederholen]')).toBeNull();
    });

    it('behält Suchfilter und wartet bei HTTP 429 vor dem erneuten Senden', async () => {
      eingeben('q', 'Miete');
      await absenden();
      const anfragenVorher = port.anfragen.length;
      vi.useFakeTimers();
      try {
        port.antworten.at(-1)!.error(
          new HttpErrorResponse({
            status: 429,
            headers: new HttpHeaders({ 'Retry-After': '1' }),
          }),
        );
        fixture.detectChanges();

        const erneut = element.querySelector<HTMLButtonElement>('[data-test=wiederholen]')!;
        expect(element.querySelector<HTMLInputElement>('[name=q]')!.value).toBe('Miete');
        expect(element.querySelector('[data-test="429-meldung"]')!.textContent).toBe(
          TEXTE.httpFehler.zuVieleBeginn,
        );
        expect(element.querySelector('[data-test="429-countdown"]')?.textContent).toContain(
          TEXTE.httpFehler.warteCountdown(1),
        );
        expect(element.querySelector('[data-test="429-countdown"]')?.closest('[role=alert]')).toBeNull();
        expect(erneut.disabled).toBe(true);
        erneut.click();
        expect(port.anfragen).toHaveLength(anfragenVorher);

        await vi.advanceTimersByTimeAsync(1_000);
        fixture.detectChanges();
        expect(erneut.disabled).toBe(false);
        expect(element.querySelector('[data-test="429-countdown"]')).toBeNull();
        expect(element.querySelector('[data-test="429-meldung"]')!.textContent).toBe(
          TEXTE.httpFehler.zuVieleEnde,
        );

        vi.useRealTimers();
        erneut.click();
        await fixture.whenStable();
        expect(port.anfragen).toHaveLength(anfragenVorher + 1);
        expect(port.anfragen.at(-1)).toMatchObject({ q: 'Miete' });
        await antworten(ergebnis(treffer({ titel: 'Mietvertrag' })));
        expect(element.querySelector('[data-test="429-meldung"]')).toBeNull();
        expect(element.querySelector('[data-test=treffer]')?.textContent).toContain('Mietvertrag');
      } finally {
        vi.useRealTimers();
      }
    });

    it('sperrt eine 429-Wiederholung kurz, auch ohne Retry-After', async () => {
      eingeben('q', 'Miete');
      await absenden();
      vi.useFakeTimers();
      try {
        port.antworten.at(-1)!.error(new HttpErrorResponse({ status: 429 }));
        fixture.detectChanges();

        const erneut = element.querySelector<HTMLButtonElement>('[data-test=wiederholen]')!;
        expect(element.querySelector<HTMLInputElement>('[name=q]')!.value).toBe('Miete');
        expect(erneut.disabled).toBe(true);
        expect(element.querySelector('[data-test="429-meldung"]')!.textContent).toBe(
          TEXTE.httpFehler.zuVieleBeginn,
        );
        expect(element.querySelector('[data-test="429-countdown"]')?.textContent).toContain(
          TEXTE.httpFehler.warteCountdown(1),
        );

        await vi.advanceTimersByTimeAsync(1_000);
        fixture.detectChanges();
        expect(erneut.disabled).toBe(false);
      } finally {
        vi.useRealTimers();
      }
    });

    it('merkt Blättern während der Sperre und sendet die letzte Seite genau einmal danach', async () => {
      eingeben('q', 'Miete');
      await absenden();
      await antworten({ ...ergebnis(treffer({ titel: 'Miete' })), gesamt: 45 });
      await umschalten(true);
      await antworten({ ...ergebnis(treffer({ titel: 'Miete' })), gesamt: 45 });
      element.querySelector<HTMLButtonElement>('nav.blaettern button:last-of-type')!.click();
      vi.useFakeTimers();
      try {
        port.antworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '2' }),
        }));
        fixture.detectChanges();
        const vorher = port.anfragen.length;

        element.querySelector<HTMLButtonElement>('nav.blaettern button:last-of-type')!.click();
        expect(port.anfragen).toHaveLength(vorher);
        await vi.advanceTimersByTimeAsync(2_000);
        fixture.detectChanges();
        expect(port.anfragen).toHaveLength(vorher + 1);
        expect(port.anfragen.at(-1)).toMatchObject({ q: 'Miete', seite: 1 });
      } finally {
        vi.useRealTimers();
      }
    });

    it('merkt den Moduswechsel «Volltext» während der Sperre', async () => {
      eingeben('q', 'Miete');
      await absenden();
      await antworten(ergebnis(treffer({ titel: 'Miete' })));
      await umschalten(true);
      vi.useFakeTimers();
      try {
        port.antworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '2' }),
        }));
        const vorher = port.anfragen.length;

        schalter()!.click();
        fixture.detectChanges();
        expect(port.anfragen).toHaveLength(vorher);
        await vi.advanceTimersByTimeAsync(2_000);
        fixture.detectChanges();
        expect(port.anfragen).toHaveLength(vorher + 1);
        expect(port.anfragen.at(-1)).toMatchObject({ q: 'Miete', modus: 'hybrid' });
      } finally {
        vi.useRealTimers();
      }
    });

    it('merkt die neue Partnerauswahl während der Sperre', async () => {
      eingeben('q', 'Miete');
      await absenden();
      await antworten(ergebnis(
          treffer({ id: 'd1', partnerId: 'k1', partnerName: 'Erster Partner' }),
          treffer({ id: 'd2', partnerId: 'k2', partnerName: 'Zweiter Partner' }),
        ));
      element.querySelectorAll<HTMLButtonElement>('.nach-partner')[0].click();
      vi.useFakeTimers();
      try {
        port.antworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '2' }),
        }));
        const vorher = port.anfragen.length;

        element.querySelectorAll<HTMLButtonElement>('.nach-partner')[1].click();
        expect(port.anfragen).toHaveLength(vorher);
        await vi.advanceTimersByTimeAsync(2_000);
        fixture.detectChanges();
        expect(port.anfragen).toHaveLength(vorher + 1);
        expect(port.anfragen.at(-1)).toMatchObject({ partner: 'k2' });
      } finally {
        vi.useRealTimers();
      }
    });

    it('merkt «Zurücksetzen» während der Sperre und sucht danach mit den zurückgesetzten Filtern', async () => {
      eingeben('q', 'Miete');
      eingeben('art', 'AUSGANGSRECHNUNG', 'change');
      await absenden();
      vi.useFakeTimers();
      try {
        port.antworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '2' }),
        }));
        const vorher = port.anfragen.length;

        element.querySelector<HTMLButtonElement>('.filter-aktionen button:last-of-type')!.click();
        expect(port.anfragen).toHaveLength(vorher);
        await vi.advanceTimersByTimeAsync(2_000);
        fixture.detectChanges();
        expect(port.anfragen).toHaveLength(vorher + 1);
        expect(port.anfragen.at(-1)).toMatchObject({ q: 'Miete' });
        expect(port.anfragen.at(-1)).not.toHaveProperty('art');
      } finally {
        vi.useRealTimers();
      }
    });

    it('merkt die Suche aus der Kopfzeile während der Sperre', async () => {
      eingeben('q', 'Vorheriger Begriff');
      await absenden();
      vi.useFakeTimers();
      try {
        port.antworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '2' }),
        }));
        const vorher = port.anfragen.length;

        await TestBed.inject(Router).navigateByUrl('/?q=Kopfzeile');
        fixture.detectChanges();
        expect((element.querySelector('[name=q]') as HTMLInputElement).value).toBe('Kopfzeile');
        expect(port.anfragen).toHaveLength(vorher);
        await vi.advanceTimersByTimeAsync(2_000);
        fixture.detectChanges();
        expect(port.anfragen).toHaveLength(vorher + 1);
        expect(port.anfragen.at(-1)).toMatchObject({ q: 'Kopfzeile' });
      } finally {
        vi.useRealTimers();
      }
    });

    it('stoppt die ausstehende Suche beim Verlassen der Seite', async () => {
      eingeben('q', 'Miete');
      await absenden();
      vi.useFakeTimers();
      try {
        port.antworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '2' }),
        }));
        const vorher = port.anfragen.length;
        fixture.destroy();
        await vi.advanceTimersByTimeAsync(2_000);
        expect(port.anfragen).toHaveLength(vorher);
      } finally {
        vi.useRealTimers();
      }
    });

    it('zeigt nach abgelaufener Wissenssperre wieder erfolgreiche Treffer', async () => {
      port.wissenManuell = true;
      eingeben('q', 'Miete');
      await absenden();
      vi.useFakeTimers();
      try {
        port.wissensAntworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '1' }),
        }));
        await vi.advanceTimersByTimeAsync(1_000);
        fixture.detectChanges();
        element.querySelector<HTMLElement>('[data-test="wissen-429-meldung"]')!
          .parentElement!.querySelector<HTMLButtonElement>('button')!.click();
        port.wissensAntworten.at(-1)!.next({
          treffer: [{ id: 'w1', pfad: 'miete', titel: 'Mietwissen' }],
          degradiert: false,
        });
        fixture.detectChanges();
        expect(element.querySelector('[data-test="wissen-429-meldung"]')).toBeNull();
        expect(element.querySelector('[data-test=wissens-treffer]')?.textContent).toContain('Mietwissen');
      } finally {
        vi.useRealTimers();
      }
    });

    it('hält Wissens- und Dokumentsperren getrennt und beendet ihre Meldungen je einzeln', async () => {
      port.wissenManuell = true;
      eingeben('q', 'Miete');
      await absenden();
      vi.useFakeTimers();
      try {
        port.wissensAntworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '4' }),
        }));
        port.antworten.at(-1)!.error(new HttpErrorResponse({
          status: 429,
          headers: new HttpHeaders({ 'Retry-After': '2' }),
        }));
        fixture.detectChanges();
        expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(
          TEXTE.httpFehler.zuVieleBeginn,
        );
        expect(element.querySelector('[data-test="wissen-429-meldung"]')?.textContent).toBe(
          `${TEXTE.suche.wissenFehler} ${TEXTE.httpFehler.zuVieleBeginn}`,
        );

        await vi.advanceTimersByTimeAsync(2_000);
        fixture.detectChanges();
        expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(
          TEXTE.httpFehler.zuVieleEnde,
        );
        expect(element.querySelector('[data-test="429-countdown"]')).toBeNull();
        expect(element.querySelector('[data-test="wissen-429-meldung"]')?.textContent).toBe(
          `${TEXTE.suche.wissenFehler} ${TEXTE.httpFehler.zuVieleBeginn}`,
        );
        expect(element.querySelector('[data-test="wissen-429-countdown"]')?.textContent).toContain(
          TEXTE.httpFehler.warteCountdown(2),
        );

        await vi.advanceTimersByTimeAsync(2_000);
        fixture.detectChanges();
        expect(element.querySelector('[data-test="wissen-429-meldung"]')?.textContent).toBe(
          `${TEXTE.suche.wissenFehler} ${TEXTE.httpFehler.zuVieleEnde}`,
        );
        expect(element.querySelector('[data-test="wissen-429-countdown"]')).toBeNull();
      } finally {
        vi.useRealTimers();
      }
    });

    it('sendet beim Umschalten die zuletzt gesendete Anfrage im neuen Modus ab Seite 0', async () => {
      await hybridSuchen();
      eingeben('belegnummer', '2026-003');
      await umschalten(true);
      expect(port.anfragen.at(-1)).toEqual({ modus: 'volltext', seite: 0, groesse: 20, q: 'Miete', sortierung: 'RELEVANZ' });
      await antworten({ ...ergebnis(treffer({})), gesamt: 45 });
      await umschalten(false);
      expect(port.anfragen.at(-1)).toEqual({ modus: 'hybrid', q: 'Miete' });
    });

    it('koppelt Datum und Umschalter: Datum schaltet Volltext ein, Ausschalten setzt Relevanz', async () => {
      await hybridSuchen();
      eingeben('sortierung', 'DATUM', 'change');
      await fixture.whenStable();
      expect(schalter()!.checked).toBe(true);
      await absenden();
      expect(port.anfragen.at(-1)).toEqual({ modus: 'volltext', seite: 0, groesse: 20, q: 'Miete', sortierung: 'DATUM' });
      await antworten({ ...ergebnis(), gesamt: 2 });
      await umschalten(false);
      expect(element.querySelector<HTMLSelectElement>('[name=sortierung]')!.value).toBe('RELEVANZ');
      expect(port.anfragen.at(-1)).toEqual({ modus: 'hybrid', q: 'Miete' });
    });

    it('lässt Umschalter, Suchbegriff und Sortierung beim Zurücksetzen der Filter stehen', async () => {
      await hybridSuchen();
      await umschalten(true);
      await antworten(ergebnis());
      eingeben('belegnummer', '2026-003');
      element.querySelectorAll<HTMLButtonElement>('.filter-aktionen button')[1].click();
      await fixture.whenStable();
      expect(port.anfragen.at(-1)).toEqual({ modus: 'volltext', seite: 0, groesse: 20, q: 'Miete', sortierung: 'RELEVANZ' });
      expect(schalter()!.checked).toBe(true);
    });

    it('behält den Modus für «Zurück» und setzt ihn für einen anderen Benutzer zurück, ohne Speicher', async () => {
      await hybridSuchen();
      await umschalten(true);
      await antworten({ ...ergebnis(treffer({ titel: 'Mietvertrag' })), gesamt: 45 });
      fixture.destroy();
      await oeffnen();
      expect(schalter()!.checked).toBe(true);
      expect(element.querySelector('[data-test=anzahl]')!.textContent).toContain('45 Treffer');
      expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toContain('volltext');

      fixture.destroy();
      benutzer.set({ id: 'u2', name: 'Fabian', mandant: 'urinet', rolle: 'inhaber' });
      await oeffnen();
      expect(schalter()).toBeNull();
      eingeben('q', 'Miete');
      await fixture.whenStable();
      expect(schalter()!.checked).toBe(false);
    });
  });
});
