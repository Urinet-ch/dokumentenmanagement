import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { provideApi } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { Aktion, Rolle, darf } from '../gemeinsam/anmeldung/rechte';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { WissenIndex } from './wissen-index';
import { WissenEinstellungenSeite } from './wissen-einstellungen';
import { WissenLog } from './wissen-log';
import { WissenSeite } from './wissen-seite';
import { WissenVerwendung } from './wissen-verwendung';
import { WissenQuellen } from './wissen-quellen';
import { wissenText } from './wissen-text';

describe('Wissensoberfläche', () => {
  let http: HttpTestingController;
  const rolle = { wert: 'inhaber' as Rolle };

  beforeEach(() => {
    rolle.wert = 'inhaber';
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]), provideHttpClient(), provideHttpClientTesting(), provideApi(''),
        {
          provide: AnmeldungService,
          useValue: { darf: (aktion: Aktion) => darf(rolle.wert, aktion) },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function webseitenstatus(freigegeben = false, freigabefaehig = true, stufe = 'oeffentlich'): void {
    http.expectOne('/api/v1/wissensseiten/s1/webseitenfreigabe').flush(
      { freigegeben, freigabefaehig, hoechsteZugriffsstufe: stufe }, { headers: { ETag: '"1-0"' } },
    );
  }

  it('speichert Einstellungen und setzt leere Felder auf den Startwert zurück', async () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({ budgetTokens: 123000 }, { headers: { ETag: '"1"' } });
    await fixture.whenStable();
    const eingabe = fixture.nativeElement.querySelector('#wissen-budget') as HTMLInputElement;
    eingabe.value = '456000';
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit', { cancelable: true }));
    const anfrage = http.expectOne('/api/v1/wissensbasis/einstellungen');
    expect(anfrage.request.method).toBe('PUT');
    expect(anfrage.request.headers.get('If-Match')).toBe('"1"');
    expect(anfrage.request.body).toEqual({
      budgetTokens: 456000, lintBudgetTokens: null, lintZeitplan: null, monatsbudgetTokens: null,
    });
    anfrage.flush(anfrage.request.body, { headers: { ETag: '"2"' } });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain(TEXTE.wissenEinstellungen.gespeichert);
  });

  it('lässt das Speichern der Einstellungen nach dem Verlassen fertig laufen', async () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({ budgetTokens: 123000 }, { headers: { ETag: '"1"' } });
    await fixture.whenStable();
    const eingabe = fixture.nativeElement.querySelector('#wissen-budget') as HTMLInputElement;
    eingabe.value = '456000';
    eingabe.dispatchEvent(new Event('input'));
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit', { cancelable: true }));
    const anfrage = http.expectOne('/api/v1/wissensbasis/einstellungen');

    fixture.destroy();
    expect(anfrage.cancelled).toBe(false);
    anfrage.flush(anfrage.request.body, { headers: { ETag: '"2"' } });
    http.expectNone('/api/v1/wissensbasis/einstellungen');
  });

  it('verlangt eine ausdrückliche Bestätigung und zeigt die Auswirkungen', async () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({}, { headers: { ETag: '"1"' } });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({
      fehlercode: 'BESTAETIGUNG_NOETIG', auswirkung: [{ text: 'Das Budget wird erhöht.' }],
    }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(element.textContent).toContain('Das Budget wird erhöht.');
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes(TEXTE.wissenEinstellungen.bestaetigen))!.click();
    const bestaetigt = http.expectOne((anfrage) => anfrage.url === '/api/v1/wissensbasis/einstellungen');
    expect(bestaetigt.request.params.get('bestaetigt')).toBe('true');
    expect(bestaetigt.request.headers.get('If-Match')).toBe('"1"');
    bestaetigt.flush({}, { headers: { ETag: '"2"' } });
    await fixture.whenStable();
    expect(element.textContent).toContain(TEXTE.wissenEinstellungen.gespeichert);
  });

  it('verwirft eine ausstehende Bestätigung bei Änderung der Eingabe', async () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({}, { headers: { ETag: '"1"' } });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const form = element.querySelector('form')!;
    const budget = element.querySelector<HTMLInputElement>('#wissen-budget')!;
    budget.value = '100';
    form.dispatchEvent(new Event('submit', { cancelable: true }));
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({
      fehlercode: 'BESTAETIGUNG_NOETIG', auswirkung: [{ text: 'Budget geändert' }],
    }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(element.textContent).toContain('Budget geändert');

    budget.value = '200';
    budget.dispatchEvent(new Event('input', { bubbles: true }));
    await fixture.whenStable();
    expect(element.textContent).not.toContain('Budget geändert');
    expect([...element.querySelectorAll('button')]
      .some((button) => button.textContent?.includes(TEXTE.wissenEinstellungen.bestaetigen))).toBe(false);
    form.dispatchEvent(new Event('submit', { cancelable: true }));
    const erneut = http.expectOne('/api/v1/wissensbasis/einstellungen');
    expect(erneut.request.params.has('bestaetigt')).toBe(false);
    expect(erneut.request.body.budgetTokens).toBe(200);
    erneut.flush({}, { headers: { ETag: '"2"' } });
  });

  it('verhindert Speichern ohne Version und bietet bei Konflikt erneutes Laden an', async () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({}, { headers: { ETag: '"1"' } });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({}, { status: 412, statusText: 'Precondition Failed' });
    await fixture.whenStable();
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    http.expectNone('/api/v1/wissensbasis/einstellungen');
    await fixture.whenStable();
    expect(element.textContent).toContain(TEXTE.wissenEinstellungen.versionFehlt);
  });

  it('sendet eine Einstellung bei doppeltem Submit einmal und erlaubt nach Fehler den erneuten Versuch', async () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({ budgetTokens: 123000 }, { headers: { ETag: '"1"' } });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const form = element.querySelector<HTMLFormElement>('form')!;
    const eingabe = element.querySelector<HTMLInputElement>('#wissen-budget')!;
    eingabe.value = '456000';
    form.dispatchEvent(new Event('submit', { cancelable: true }));
    form.dispatchEvent(new Event('submit', { cancelable: true }));

    const anfrage = http.expectOne('/api/v1/wissensbasis/einstellungen');
    expect(anfrage.request.method).toBe('PUT');
    http.expectNone('/api/v1/wissensbasis/einstellungen');
    fixture.detectChanges();
    const speichern = element.querySelector<HTMLButtonElement>('button[type=submit]')!;
    expect(speichern.disabled).toBe(true);

    anfrage.flush({ fehlercode: 'STATUS_KONFLIKT' }, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(speichern.disabled).toBe(false);

    form.dispatchEvent(new Event('submit', { cancelable: true }));
    const erneut = http.expectOne('/api/v1/wissensbasis/einstellungen');
    erneut.flush({ budgetTokens: 456000 }, { headers: { ETag: '"2"' } });
    await fixture.whenStable();
    expect(element.textContent).toContain(TEXTE.wissenEinstellungen.gespeichert);
  });

  it('bietet bei Step-up eine erneute Anmeldung an', async () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({}, { headers: { ETag: '"1"' } });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({ fehlercode: 'STEP_UP_NOETIG' },
      { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
    expect(element.textContent).toContain(TEXTE.wissenEinstellungen.frischAnmeldenHinweis);
    expect([...element.querySelectorAll('button')]
      .some((button) => button.textContent?.includes(TEXTE.wissenEinstellungen.frischAnmelden))).toBe(true);
  });

  it('fragt den Exportstatus ab und zeigt nach Abschluss Download und Prüfsumme', () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    try {
      const fixture = TestBed.createComponent(WissenEinstellungenSeite);
      http.expectOne('/api/v1/wissensbasis/einstellungen').flush({}, { headers: { ETag: '"1"' } });
      fixture.detectChanges();
      const element = fixture.nativeElement as HTMLElement;
      expect(element.textContent).toContain(TEXTE.wissen.import.cloudHinweis);
      const start = [...element.querySelectorAll('button')]
        .find((button) => button.textContent?.includes(TEXTE.wissenEinstellungen.exportStart))!;
      start.click();
      http.expectOne('/api/v1/wissensbasis/exporte').flush({ id: 'e1', status: 'OFFEN' });
      fixture.detectChanges();
      expect(start.disabled).toBe(true);
      vi.advanceTimersByTime(5000);
      http.expectOne('/api/v1/wissensbasis/exporte/e1').flush({
        id: 'e1', status: 'FERTIG', url: 'https://example.invalid/export', sha256: 'a'.repeat(64),
        gueltigBis: '2026-11-20T12:00:00Z',
      });
      fixture.detectChanges();
      expect(element.querySelector('a[href="https://example.invalid/export"]')).toBeTruthy();
      expect(element.textContent).toContain('a'.repeat(64));
      fixture.destroy();
    } finally {
      vi.useRealTimers();
    }
  });

  it('sendet den Wissensexport bei Doppelklick einmal und erlaubt nach Fehler den erneuten Versuch', () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({}, { headers: { ETag: '"1"' } });
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const start = [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.includes(TEXTE.wissenEinstellungen.exportStart))!;
    const klick = () => start.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    klick();
    klick();
    const anfrage = http.expectOne('/api/v1/wissensbasis/exporte');
    const schluessel = anfrage.request.headers.get('Idempotency-Key');
    expect(schluessel).toBeTruthy();
    http.expectNone('/api/v1/wissensbasis/exporte');
    fixture.detectChanges();
    expect(start.disabled).toBe(true);
    anfrage.flush({ fehlercode: 'STATUS_KONFLIKT' }, { status: 503, statusText: 'Service Unavailable' });
    fixture.detectChanges();
    expect(start.disabled).toBe(false);

    klick();
    const erneut = http.expectOne('/api/v1/wissensbasis/exporte');
    expect(erneut.request.headers.get('Idempotency-Key')).toBe(schluessel);
    erneut.flush({
      id: 'e1', status: 'FERTIG', url: 'https://example.invalid/export', sha256: 'a'.repeat(64),
      gueltigBis: '2026-11-20T12:00:00Z',
    });
    fixture.detectChanges();
    expect(start.disabled).toBe(false);

    klick();
    const neuerVersuch = http.expectOne('/api/v1/wissensbasis/exporte');
    expect(neuerVersuch.request.headers.get('Idempotency-Key')).not.toBe(schluessel);
    neuerVersuch.flush({
      id: 'e2', status: 'FERTIG', url: 'https://example.invalid/export-2', sha256: 'b'.repeat(64),
      gueltigBis: '2026-11-20T12:00:00Z',
    });
    fixture.destroy();
  });

  it('zeigt einen unvollständigen fertigen Export nicht als Download an', async () => {
    const fixture = TestBed.createComponent(WissenEinstellungenSeite);
    http.expectOne('/api/v1/wissensbasis/einstellungen').flush({}, { headers: { ETag: '"1"' } });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes(TEXTE.wissenEinstellungen.exportStart))!.click();
    http.expectOne('/api/v1/wissensbasis/exporte').flush({ id: 'e1', status: 'FERTIG' });
    await fixture.whenStable();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.wissenEinstellungen.exportUngueltig);
    expect(element.textContent).not.toContain(TEXTE.wissenEinstellungen.herunterladen);
  });

  it('filtert den Index über die API und zeigt die sichtbaren Ergebnisse', async () => {
    const fixture = TestBed.createComponent(WissenIndex);
    fixture.detectChanges();
    http.expectOne('/api/v1/wissen/quellen').flush([]);
    http.expectOne((anfrage) => anfrage.url === '/api/v1/wissensseiten')
      .flush({ gesamt: 1, gruppen: [{ typ: 'Konzept', seiten: [
        { id: '1', pfad: 'konzepte/probe', titel: 'Probe', status: 'VERALTET', quellePruefen: true },
      ] }] });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Probe');
    expect(fixture.nativeElement.textContent).toContain(TEXTE.wissen.veraltet);
    expect(fixture.nativeElement.textContent).toContain(TEXTE.wissen.quellePruefen);

    const eingabe = fixture.nativeElement.querySelector('#wissen-suche') as HTMLInputElement;
    eingabe.value = 'Begriff';
    eingabe.dispatchEvent(new Event('input'));
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit'));
    const anfrage = http.expectOne((r) => r.url === '/api/v1/wissensseiten');
    expect(anfrage.request.params.get('q')).toBe('Begriff');
    anfrage.flush({ gesamt: 0, gruppen: [] });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain(TEXTE.wissen.keineSeiten);
  });

  it('zeigt Laden und Fehler, erlaubt Wiederholen und danach den leeren Index', async () => {
    const fixture = TestBed.createComponent(WissenIndex);
    fixture.detectChanges();
    http.expectOne('/api/v1/wissen/quellen').flush([]);
    const index = http.expectOne((anfrage) => anfrage.url === '/api/v1/wissensseiten');
    expect(fixture.nativeElement.querySelector('p.status[role=status]')?.textContent).toContain(
      TEXTE.wissen.laedt,
    );
    index.flush({}, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.httpFehler.server,
    );

    [...fixture.nativeElement.querySelectorAll('button')]
      .find((button) => button.textContent?.includes(TEXTE.wissen.erneut))!
      .click();
    http.expectOne((anfrage) => anfrage.url === '/api/v1/wissensseiten')
      .flush({ gesamt: 0, gruppen: [] });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain(TEXTE.wissen.keineSeiten);
    expect(fixture.nativeElement.querySelector('[role=alert]')).toBeNull();
  });

  it('lässt einen späteren Indexabruf nicht von einer alten Antwort überschreiben', async () => {
    const fixture = TestBed.createComponent(WissenIndex);
    fixture.detectChanges();
    http.expectOne('/api/v1/wissen/quellen').flush([]);
    const alt = http.expectOne((anfrage) => anfrage.url === '/api/v1/wissensseiten');

    const feld = fixture.nativeElement.querySelector('#wissen-suche') as HTMLInputElement;
    feld.value = 'neu';
    feld.dispatchEvent(new Event('input'));
    fixture.nativeElement.querySelector('form').dispatchEvent(new Event('submit', { cancelable: true }));
    const neu = http.expectOne((anfrage) => anfrage.url === '/api/v1/wissensseiten');
    neu.flush({
      gesamt: 1,
      gruppen: [{ typ: 'Konzept', seiten: [{ id: 'neu', pfad: 'konzepte/neu', titel: 'Neuer Eintrag' }] }],
    });
    await fixture.whenStable();
    alt.flush({
      gesamt: 1,
      gruppen: [{ typ: 'Konzept', seiten: [{ id: 'alt', pfad: 'konzepte/alt', titel: 'Alter Eintrag' }] }],
    });
    await fixture.whenStable();

    expect(fixture.nativeElement.textContent).toContain('Neuer Eintrag');
    expect(fixture.nativeElement.textContent).not.toContain('Alter Eintrag');
  });

  it('zeigt Wissensquellen mit Art, Markierungsdatum und Ingest-Status und entfernt eine Markierung', async () => {
    const fixture = TestBed.createComponent(WissenQuellen);
    fixture.detectChanges();
    http.expectOne('/api/v1/wissen/quellen').flush([{
      dokumentId: 'd1',
      titel: 'Synthetische Quelle',
      art: 'QUITTUNG',
      markiertAm: '2026-11-23T09:00:00Z',
      ingestStatus: 'IN_ARBEIT',
    }]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Synthetische Quelle');
    expect(element.textContent).toContain('QUITTUNG');
    expect(element.textContent).toContain('23.11.2026 10:00');
    expect(element.textContent).toContain(TEXTE.wissen.quellenListe.ingestStatus['IN_ARBEIT']);

    element.querySelector<HTMLButtonElement>(
      '[aria-label="Wissensquelle entfernen: «Synthetische Quelle»"]',
    )!.click();
    const entfernung = http.expectOne('/api/v1/dokumente/d1/wissensquelle');
    expect(entfernung.request.method).toBe('DELETE');
    entfernung.flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.wissen.quellenListe.entfernt);
    expect(element.textContent).toContain(TEXTE.wissen.quellenListe.keine);
  });

  it('lässt das Entfernen einer Wissensquelle nach dem Verlassen der Liste fertig laufen', async () => {
    const fixture = TestBed.createComponent(WissenQuellen);
    fixture.detectChanges();
    http.expectOne('/api/v1/wissen/quellen').flush([{
      dokumentId: 'd1', titel: 'Synthetische Quelle', art: 'QUITTUNG',
      markiertAm: '2026-11-23T09:00:00Z', ingestStatus: 'IN_ARBEIT',
    }]);
    await fixture.whenStable();
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLButtonElement>('[aria-label="Wissensquelle entfernen: «Synthetische Quelle»"]')!
      .click();
    const anfrage = http.expectOne('/api/v1/dokumente/d1/wissensquelle');

    fixture.destroy();
    expect(anfrage.cancelled).toBe(false);
    anfrage.flush(null, { status: 204, statusText: 'No Content' });
    http.expectNone('/api/v1/wissen/quellen');
  });

  it('zeigt die Liste ohne A16 weiter, aber ohne Entfernen-Aktion', async () => {
    rolle.wert = 'mitarbeiter';
    const fixture = TestBed.createComponent(WissenQuellen);
    fixture.detectChanges();
    http.expectOne('/api/v1/wissen/quellen').flush([{
      dokumentId: 'd1',
      titel: 'Synthetische Quelle',
      art: 'QUITTUNG',
      markiertAm: '2026-11-23T09:00:00Z',
      ingestStatus: 'OFFEN',
    }]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Synthetische Quelle');
    expect(element.querySelector('button')).toBeNull();
  });

  it('zeigt Fehler beim Abruf des Logs und lädt bei Wiederholung neu', async () => {
    const fixture = TestBed.createComponent(WissenLog);
    http.expectOne((r) => r.url === '/api/v1/wissensbasis/log')
      .flush({}, { status: 503, statusText: 'Unavailable' });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain(TEXTE.httpFehler.server);
    fixture.nativeElement.querySelector('button').click();
    http.expectOne((r) => r.url === '/api/v1/wissensbasis/log')
      .flush({ eintraege: [{ id: 1, text: 'Synthetischer Eintrag', seiten: [] }] });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain('Synthetischer Eintrag');
  });

  it('übernimmt nur interne Wissenslinks und stellt fremde Inhalte als Text dar', () => {
    const teile = wissenText('<p>Text <a href="/wissen/konzepte/probe">Probe</a> '
      + '<a href="javascript:alert(1)">Fremd</a><script>unsichtbar</script></p>');
    expect(teile).toEqual([{ art: 'p', kinder: [
      { art: 'text', text: 'Text ' }, { art: 'link', text: 'Probe', pfad: '/wissen/konzepte/probe' },
      { art: 'text', text: ' ' }, { art: 'text', text: 'Fremd' },
    ] }]);
  });

  it('stellt Wissensinhalt ohne fremde Elemente und Links dar (MF-34)', async () => {
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    const inhaltHtml = '<p>Text <a href="/wissen/ueberblick">Intern</a> '
      + '<a href="https://example.invalid/">Fremd</a>'
      + '<img src="https://example.invalid/bild" onerror="alert(1)">'
      + '<script>alert(1)</script><iframe src="https://example.invalid/"></iframe></p>';
    http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({
      id: 's1', titel: 'Probe', quellen: [], inhaltHtml,
    });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({
      versionen: [{ nummer: 2, zeit: '2026-01-01T10:00:00Z' }],
    });
    webseitenstatus();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const pruefen = (teil: Element) => {
      expect(teil.textContent).toContain('Fremd');
      expect(teil.querySelectorAll('a')).toHaveLength(1);
      expect(teil.querySelector('a')?.getAttribute('href')).toBe('/wissen/ueberblick');
      expect(teil.querySelector('img, script, iframe')).toBeNull();
    };
    pruefen(element.querySelector('article')!);
    [...element.querySelectorAll('button')].find((b) => b.textContent?.includes('Version 2'))!.click();
    http.expectOne('/api/v1/wissensseiten/s1/versionen/2').flush({ nummer: 2, inhaltHtml });
    await fixture.whenStable();
    pruefen(element.querySelector('.fruehere .text')!);
  });

  it('zeigt Quellendokumente mit Seitennummer und filtert die Darstellung auf Text und interne Links', async () => {
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    const seite = http.expectOne((r) => r.url === '/api/v1/wissensseiten');
    expect(seite.request.params.get('pfad')).toBe('konzepte/probe');
    seite.flush({
      id: 's1', titel: 'Probe', inhaltHtml: '<h2>Abschnitt</h2><ul><li>Eintrag</li></ul>'
        + '<p>Belegt <a href="/wissen/ueberblick">Überblick</a>'
        + '<sup class="footnote-ref"><a href="#fn-q1" data-footnote-ref>1</a></sup></p>'
        + '<section data-footnotes><ol><li><p>q1 <a href="#fnref-q1">↩</a></p></li></ol></section>',
      quellen: [{ schluessel: 'q1', dokumentId: 'd1', seiteVon: 3, dokumentTitel: 'Quelle', dokumentDatum: '2000-01-01' }],
      quellePruefen: true, widerspruchOffen: true, freigegebenAm: '2026-01-02T10:00:00Z',
    });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
    webseitenstatus();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(TEXTE.wissen.quellePruefen);
    expect(element.textContent).toContain(TEXTE.wissen.widerspruch);
    expect(element.textContent).toContain(`${TEXTE.wissen.quellendatum}: 01.01.2000`);
    expect(element.textContent).toContain('02.01.2026');
    expect(element.querySelector('article')?.textContent).toContain('Belegt');
    expect(element.querySelector('article h2')?.textContent).toBe('Abschnitt');
    expect(element.querySelector('article ul > li')?.textContent).toBe('Eintrag');
    expect(element.querySelector('article a')?.getAttribute('href')).toBe('/wissen/ueberblick');
    expect(element.querySelector('article a[href*="/dokument/d1"]')?.getAttribute('href'))
      .toBe('/dokument/d1?seite=3');
    expect(element.querySelector('article a[href*="/dokument/d1"]')?.getAttribute('aria-label'))
      .toBe('[1] Quelle · Seite 3');
    expect(element.querySelector('article')?.textContent).not.toContain('↩');
    expect(element.querySelector('a[href*="/dokument/d1"]')?.getAttribute('href'))
      .toBe('/dokument/d1?seite=3');
  });

  it('lädt Quellentitel nicht nach und zeigt Hinweise für abgelaufene Seiten und Seitenquellen', async () => {
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({
      id: 's1', titel: 'Probe', status: 'AKTIV', veraltetAb: '2000-01-01',
      quellen: [
        { schluessel: 'q1', dokumentId: 'd1', dokumentDateiname: 'scan.pdf' },
        { schluessel: 'q2', quellSeiteId: 's2', quellSeitePfad: 'quellen/zwei', quellSeiteTitel: 'Quelle Zwei' },
        { schluessel: 'q3', dokumentId: 'd3' },
      ],
    });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
    webseitenstatus();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain(TEXTE.wissen.abgelaufen);
    expect(element.querySelector('a[href="/wissen/quellen/zwei"]')?.textContent).toContain('Quelle Zwei');
    expect(element.querySelector('a[href*="/dokument/d1"]')?.textContent).toContain('scan.pdf');
    expect(element.querySelector('a[href*="/dokument/d3"]')?.textContent).toContain('q3');
  });

  it('hebt Widerspruchsblöcke als Warn-Hinweis hervor, gewöhnliche Zitate nicht', async () => {
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({
      id: 's1', titel: 'Probe', quellen: [],
      inhaltHtml: '<blockquote><p>⚠️ Widerspruch: A nennt 1, B nennt 2.</p></blockquote><blockquote><p>Zitat</p></blockquote>',
    });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
    webseitenstatus();
    await fixture.whenStable();
    const bloecke = (fixture.nativeElement as HTMLElement).querySelectorAll('article blockquote');
    expect(bloecke[0].classList).toContain('widerspruch');
    expect(bloecke[1].classList).not.toContain('widerspruch');
  });

  it('zeigt keinen Abgelaufen-Hinweis bei künftigem Datum oder Status VERALTET', async () => {
    for (const seite of [{ status: 'AKTIV', veraltetAb: '2999-01-01' }, { status: 'VERALTET', veraltetAb: '2000-01-01' }]) {
      const fixture = TestBed.createComponent(WissenSeite);
      fixture.componentRef.setInput('pfad', 'konzepte/probe');
      fixture.detectChanges();
      http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({ id: 's1', titel: 'Probe', quellen: [], ...seite });
      http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
      http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
      webseitenstatus();
      await fixture.whenStable();
      expect(fixture.nativeElement.textContent).not.toContain(TEXTE.wissen.abgelaufen);
    }
  });

  it('wertet das Ablaufdatum der Wissensseite nach dem Zürcher Kalendertag aus', async () => {
    const faelle = [
      { jetzt: '2026-12-31T22:59:00Z', datum: '2026-12-31' },
      { jetzt: '2026-12-31T23:00:00Z', datum: '2027-01-01' },
      { jetzt: '2026-12-31T23:30:00Z', datum: '2027-01-01' },
      { jetzt: '2026-12-31T23:59:00Z', datum: '2027-01-01' },
      { jetzt: '2027-01-01T00:00:00Z', datum: '2027-01-01' },
      { jetzt: '2027-01-01T00:30:00Z', datum: '2027-01-01' },
    ];
    try {
      for (const fall of faelle) {
        vi.useFakeTimers({ now: new Date(fall.jetzt), toFake: ['Date'] });
        const fixture = TestBed.createComponent(WissenSeite);
        fixture.componentRef.setInput('pfad', 'konzepte/probe');
        fixture.detectChanges();
        http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({
          id: 's1', titel: 'Probe', status: 'AKTIV', veraltetAb: fall.datum, quellen: [],
        });
        http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
        http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
        webseitenstatus();
        await fixture.whenStable();
        expect(fixture.nativeElement.textContent, fall.jetzt).toContain(TEXTE.wissen.abgelaufen);
        fixture.destroy();
      }
    } finally {
      vi.useRealTimers();
    }
  });

  it('zeigt bei fehlender oder unsichtbarer Wissensseite denselben 404-Hinweis', async () => {
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/fehlt');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten')
      .flush({}, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain(TEXTE.httpFehler.nichtGefunden);
  });

  it('zeigt je Fehlerstatus der Seite die passende Meldung ohne Rechte-Hinweis bei 404', async () => {
    for (const status of [401, 403, 404, 409, 429, 500, 0]) {
      const fixture = TestBed.createComponent(WissenSeite);
      fixture.componentRef.setInput('pfad', 'konzepte/probe');
      fixture.detectChanges();
      http.expectOne((r) => r.url === '/api/v1/wissensseiten')
        .flush({}, { status, statusText: 'Fehler' });
      await fixture.whenStable();
      const alarm = fixture.nativeElement.querySelector('[role="alert"]') as HTMLElement | null;
      expect(alarm?.textContent?.trim()).toBeTruthy();
      if (status === 404) expect(alarm?.textContent).toContain(TEXTE.httpFehler.nichtGefunden);
    }
  });

  it('fragt sichtbare Versionen beim Öffnen erneut ab und bietet unsichtbare nicht an', async () => {
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten')
      .flush({ id: 's1', titel: 'Probe', quellen: [] });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [
      { nummer: 1 }, { nummer: 2, zeit: '2026-01-01T10:00:00Z' },
    ] });
    webseitenstatus();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const buttons = Array.from(element.querySelectorAll('button'));
    expect(buttons.some((b) => b.textContent?.includes('Version 1'))).toBe(false);
    buttons.find((b) => b.textContent?.includes('Version 2'))!.click();
    http.expectOne('/api/v1/wissensseiten/s1/versionen/2').flush({
      nummer: 2, inhaltHtml: '<p>Frühere Fassung</p>',
    });
    await fixture.whenStable();
    expect(element.textContent).toContain('Frühere Fassung');
    buttons.find((b) => b.textContent?.includes('Version 2'))!.click();
    http.expectOne('/api/v1/wissensseiten/s1/versionen/2')
      .flush({}, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();
    expect(element.textContent).toContain(TEXTE.httpFehler.nichtGefunden);
    expect(element.textContent).not.toContain('Frühere Fassung');
  });

  it('verwirft verspätete Antworten älterer Versionsanfragen', async () => {
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten')
      .flush({ id: 's1', titel: 'Probe', quellen: [] });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [
      { nummer: 2, zeit: '2026-01-01T10:00:00Z' },
      { nummer: 3, zeit: '2026-01-02T10:00:00Z' },
    ] });
    webseitenstatus();
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const buttons = [...element.querySelectorAll('button')];
    buttons.find((b) => b.textContent?.includes('Version 2'))!.click();
    const alt = http.expectOne('/api/v1/wissensseiten/s1/versionen/2');
    buttons.find((b) => b.textContent?.includes('Version 3'))!.click();
    http.expectOne('/api/v1/wissensseiten/s1/versionen/3')
      .flush({ nummer: 3, inhaltHtml: '<p>Neuere Fassung</p>' });
    alt.flush({ nummer: 2, inhaltHtml: '<p>Ältere Fassung</p>' });
    await fixture.whenStable();
    expect(element.querySelector('.fruehere')?.textContent).toContain('Neuere Fassung');
    expect(element.querySelector('.fruehere')?.textContent).not.toContain('Ältere Fassung');
  });

  it('zeigt Quellenstufe und verhindert Freigabe bei ungeeigneten Quellen', async () => {
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({ id: 's1', titel: 'Probe', quellen: [] });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
    webseitenstatus(false, false, 'vorstand');
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Vorstand');
    expect(element.textContent).toContain(TEXTE.wissen.webseite.sperrgrund);
    const knopf = [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes(TEXTE.wissen.webseite.freigeben))!;
    expect(knopf.disabled).toBe(true);
  });

  it('zeigt ohne A16 keinen Freigabeknopf', async () => {
    rolle.wert = 'mitarbeiter';
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({ id: 's1', titel: 'Probe', quellen: [] });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
    webseitenstatus();
    await fixture.whenStable();
    const buttons = [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')];
    expect(buttons.some((button) => button.textContent?.includes(TEXTE.wissen.webseite.freigeben))).toBe(false);
  });

  it('verlangt Bestätigung und sendet den aktuellen ETag bei der Freigabe', async () => {
    const dialog = TestBed.inject(MatDialog);
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({ id: 's1', titel: 'Probe', quellen: [] });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
    webseitenstatus();
    await fixture.whenStable();
    [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')]
      .find((button) => button.textContent?.includes(TEXTE.wissen.webseite.freigeben))!.click();
    await fixture.whenStable();
    http.expectNone((r) => r.method === 'POST' && r.url.endsWith('/webseitenfreigabe'));
    expect(dialog.openDialogs).toHaveLength(1);
    dialog.openDialogs[0].close(true);
    await vi.waitFor(() => expect(dialog.openDialogs).toHaveLength(0));
    const anfrage = http.expectOne('/api/v1/wissensseiten/s1/webseitenfreigabe');
    expect(anfrage.request.method).toBe('POST');
    expect(anfrage.request.headers.get('If-Match')).toBe('"1-0"');
    expect(anfrage.request.body).toEqual({ freigeben: true });
    anfrage.flush(null, { status: 204, statusText: 'No Content' });
    webseitenstatus(true);
    await fixture.whenStable();
    expect(fixture.nativeElement.textContent).toContain(TEXTE.wissen.webseite.freigegeben);
  });

  it('lässt die bestätigte Webseitenfreigabe nach dem Verlassen fertig laufen', async () => {
    const dialog = TestBed.inject(MatDialog);
    const fixture = TestBed.createComponent(WissenSeite);
    fixture.componentRef.setInput('pfad', 'konzepte/probe');
    fixture.detectChanges();
    http.expectOne((r) => r.url === '/api/v1/wissensseiten').flush({ id: 's1', titel: 'Probe', quellen: [] });
    http.expectOne('/api/v1/wissensseiten/s1/eingehend').flush([]);
    http.expectOne('/api/v1/wissensseiten/s1/versionen').flush({ versionen: [] });
    webseitenstatus();
    await fixture.whenStable();
    [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')]
      .find((button) => button.textContent?.includes(TEXTE.wissen.webseite.freigeben))!.click();
    await fixture.whenStable();
    dialog.openDialogs[0].close(true);
    await vi.waitFor(() => expect(dialog.openDialogs).toHaveLength(0));
    const anfrage = http.expectOne('/api/v1/wissensseiten/s1/webseitenfreigabe');

    fixture.destroy();
    expect(anfrage.cancelled).toBe(false);
    anfrage.flush(null, { status: 204, statusText: 'No Content' });
    http.expectNone('/api/v1/wissensseiten/s1/webseitenfreigabe');
  });

  it('zeigt nur die vom Dokumentfilter gelieferten Seiten und setzt Paging beim Dokumentwechsel zurück', async () => {
    const fixture = TestBed.createComponent(WissenVerwendung);
    fixture.componentRef.setInput('dokumentId', 'd1');
    fixture.detectChanges();
    const erste = http.expectOne((r) => r.url === '/api/v1/wissensseiten');
    expect(erste.request.params.get('dokumentId')).toBe('d1');
    expect(erste.request.params.get('offset')).toBe('0');
    erste.flush({ gesamt: 51, gruppen: [{ typ: 'Konzept', seiten: [
      { id: 's1', pfad: 'konzepte/probe', titel: 'Sichtbare Seite' },
    ] }] });
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('a')?.getAttribute('href')).toBe('/wissen/konzepte/probe');
    element.querySelector('button')!.click();
    const zweite = http.expectOne((r) => r.url === '/api/v1/wissensseiten');
    expect(zweite.request.params.get('offset')).toBe('50');
    zweite.flush({ gesamt: 51, gruppen: [] });
    fixture.componentRef.setInput('dokumentId', 'd2');
    fixture.detectChanges();
    const wechsel = http.expectOne((r) => r.url === '/api/v1/wissensseiten');
    expect(wechsel.request.params.get('dokumentId')).toBe('d2');
    expect(wechsel.request.params.get('offset')).toBe('0');
    wechsel.flush({ gesamt: 0, gruppen: [] });
    await fixture.whenStable();
    expect(element.textContent).toContain(TEXTE.wissen.keineSeiten);
    expect(element.textContent).not.toContain('Sichtbare Seite');
  });
});
