import { HttpErrorResponse, HttpHeaders, HttpResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import axe from 'axe-core';
import { mitFehlendemCanvas } from '../../../../test/axe-testhilfe';
import { Observable, Subject, of, throwError } from 'rxjs';
import { DokumentartenService } from '../../gemeinsam/api/api/dokumentarten.service';
import { KonfigurationService } from '../../gemeinsam/api/api/konfiguration.service';
import { Dokumentart } from '../../gemeinsam/api/model/dokumentart';
import { Klassifikation } from '../../gemeinsam/api/model/klassifikation';
import { KonfigurationsVersion } from '../../gemeinsam/api/model/konfigurations-version';
import { Regel } from '../../gemeinsam/api/model/regel';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { Verwaltung } from './verwaltung';

const ART: Dokumentart = {
  code: 'RECHNUNG',
  name: 'Rechnung',
  beschreibung: '',
  gruppen: ['finanz'],
  pflichtfelder: ['belegdatum'],
  zusatzSchema: { type: 'object', properties: {}, additionalProperties: false },
  vertraulichkeit: 'NORMAL',
  aufbewahrungJahre: 10,
  aufbewahrungAb: 'GESCHAEFTSJAHR',
  gesetzlichePflicht: true,
  aktiv: true,
  selbstAusgestellt: false,
  belegnummerMuster: [],
  kiVorschlag: true,
  kiFelder: [],
  reihenfolge: 1,
};

const REGEL: Regel = {
  code: 'probe_regel',
  art: 'RECHNUNG',
  typ: 'EINDEUTIG',
  parameter: { felder: ['titel'] },
  schwere: 'WARNUNG',
  meldung: 'Titel muss eindeutig sein.',
  aktiv: true,
};

function antwort<T>(body: T, etag = '"konfig-7"'): HttpResponse<T> {
  return new HttpResponse({
    body,
    headers: new HttpHeaders({ ETag: etag }),
  });
}

describe('Verwaltung der Dokumentarten', () => {
  let fixture: ComponentFixture<Verwaltung>;
  let element: HTMLElement;

  const dokumentartenService = {
    apiV1DokumentartenGet: vi.fn(),
    apiV1DokumentartenPost: vi.fn(),
    apiV1DokumentartenCodePatch: vi.fn(),
    apiV1DokumentartenCodeDelete: vi.fn(),
  };
  const konfigurationService = {
    apiV1KlassifikationenGet: vi.fn(),
    apiV1KonfigurationVersionenGet: vi.fn(),
    apiV1KlassifikationenPost: vi.fn(),
    apiV1KlassifikationenCodePatch: vi.fn(),
    apiV1KlassifikationenCodeDelete: vi.fn(),
    apiV1KlassifikationenCodeWertePost: vi.fn(),
    apiV1KlassifikationenCodeWerteWertPatch: vi.fn(),
    apiV1KlassifikationenCodeWerteWertDelete: vi.fn(),
    apiV1DokumentartenArtKlassifikationenPost: vi.fn(),
    apiV1DokumentartenArtKlassifikationenCodePatch: vi.fn(),
    apiV1DokumentartenArtKlassifikationenCodeDelete: vi.fn(),
    apiV1KonfigurationVersionenNummerGet: vi.fn(),
    apiV1DokumentartenArtKlassifikationenGet: vi.fn(),
    apiV1KonfigurationPruefenPost: vi.fn(),
    apiV1KonfigurationVergleichenPost: vi.fn(),
    apiV1KonfigurationPut: vi.fn(),
    apiV1KonfigurationGet: vi.fn(),
    apiV1RegelnGet: vi.fn(),
    apiV1RegelnPost: vi.fn(),
    apiV1RegelnCodePatch: vi.fn(),
  };

  async function starten(
    patchAntwort: Observable<HttpResponse<Dokumentart>> = of(antwort(ART)),
    versionen: KonfigurationsVersion[] = [],
    arten: Dokumentart[] = [ART],
    regelnEtag = '"konfig-7"',
    klassifikationen: Klassifikation[] = [],
  ) {
    dokumentartenService.apiV1DokumentartenGet.mockReset().mockReturnValue(of(antwort(arten)));
    dokumentartenService.apiV1DokumentartenPost.mockReset().mockReturnValue(of(antwort(ART)));
    dokumentartenService.apiV1DokumentartenCodePatch.mockReset().mockReturnValue(patchAntwort);
    dokumentartenService.apiV1DokumentartenCodeDelete
      .mockReset()
      .mockReturnValue(of(antwort(undefined)));
    konfigurationService.apiV1KlassifikationenGet
      .mockReset()
      .mockReturnValue(of(antwort(klassifikationen)));
    konfigurationService.apiV1KonfigurationVersionenGet
      .mockReset()
      .mockReturnValue(of(antwort(versionen)));
    konfigurationService.apiV1RegelnGet
      .mockReset()
      .mockReturnValue(of(antwort([REGEL], regelnEtag)));
    konfigurationService.apiV1RegelnPost
      .mockReset()
      .mockReturnValue(of(antwort({ ...REGEL, betroffeneDokumente: 0 })));
    konfigurationService.apiV1RegelnCodePatch
      .mockReset()
      .mockReturnValue(of(antwort({ ...REGEL, betroffeneDokumente: 0 })));
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet
      .mockReset()
      .mockReturnValue(of(antwort([])));

    TestBed.configureTestingModule({
      imports: [Verwaltung],
      providers: [
        { provide: DokumentartenService, useValue: dokumentartenService },
        { provide: KonfigurationService, useValue: konfigurationService },
      ],
    });
    fixture = TestBed.createComponent(Verwaltung);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function knopf(text: string): HTMLButtonElement {
    return [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (eintrag) => eintrag.textContent?.trim() === text,
    )!;
  }

  function eingabe(labelText: string): HTMLInputElement {
    const label = [...element.querySelectorAll<HTMLLabelElement>('label')].find((eintrag) =>
      eintrag.textContent?.includes(labelText),
    );
    return label?.querySelector('input')!;
  }

  function textbereich(labelText: string): HTMLTextAreaElement {
    const label = [...element.querySelectorAll<HTMLLabelElement>('label')].find((eintrag) =>
      eintrag.textContent?.includes(labelText),
    );
    return label?.querySelector('textarea')!;
  }

  function auswahl(labelText: string): HTMLSelectElement {
    const label = [...element.querySelectorAll<HTMLLabelElement>('label')].find((eintrag) =>
      eintrag.textContent?.includes(labelText),
    );
    return label?.querySelector('select')!;
  }

  it('zeigt Dokumentarten, inaktive Stati, Klassifikationen und Versionen', async () => {
    await starten();

    expect(element.querySelector('h1')?.textContent).toContain(
      TEXTE.verwaltung.dokumentarten.titel,
    );
    expect(element.textContent).toContain(ART.name);
    expect(element.textContent).toContain(TEXTE.verwaltung.dokumentarten.liste);
    expect(element.textContent).toContain(TEXTE.verwaltung.klassifikationen.titel);
    expect(element.textContent).toContain(REGEL.code);
    expect(element.textContent).toContain(TEXTE.verwaltung.regeln.titel);
    expect(element.textContent).toContain(TEXTE.verwaltung.versionen.titel);
    expect(element.textContent).toContain(TEXTE.verwaltung.datei.titel);
  });

  it('zeigt einen Bereich; das Segment wechselt ihn, die anderen bleiben mit hidden im DOM', async () => {
    await starten();
    const ids = ['dokumentarten', 'klassifikationen', 'regeln', 'versionen', 'konfigurationsdatei'];
    const sichtbar = () => ids.filter((id) => !element.querySelector<HTMLElement>('#' + id)!.hidden);
    const segment = element.querySelector('[data-test=bereiche]')!;
    const gedrueckt = () =>
      [...segment.querySelectorAll('button')]
        .filter((eintrag) => eintrag.getAttribute('aria-pressed') === 'true')
        .map((eintrag) => eintrag.textContent?.trim());

    expect(segment.getAttribute('role')).toBe('group');
    expect(segment.getAttribute('aria-label')).toBe(TEXTE.verwaltung.navigation);
    expect([...segment.querySelectorAll('button')].map((b) => b.getAttribute('aria-controls'))).toEqual(ids);
    expect(sichtbar()).toEqual(['dokumentarten']);
    expect(gedrueckt()).toEqual([TEXTE.verwaltung.bereiche.arten]);

    // Eingabe im ersten Bereich bleibt beim Wechsel stehen
    knopf(TEXTE.verwaltung.dokumentarten.neu).click();
    fixture.detectChanges();
    await fixture.whenStable();
    const name = eingabe(TEXTE.verwaltung.dokumentarten.name);
    name.value = 'Entwurf';
    name.dispatchEvent(new Event('input'));

    knopf(TEXTE.verwaltung.bereiche.regeln).click();
    fixture.detectChanges();
    expect(sichtbar()).toEqual(['regeln']);
    expect(gedrueckt()).toEqual([TEXTE.verwaltung.bereiche.regeln]);

    knopf(TEXTE.verwaltung.bereiche.arten).click();
    fixture.detectChanges();
    expect(sichtbar()).toEqual(['dokumentarten']);
    expect(eingabe(TEXTE.verwaltung.dokumentarten.name).value).toBe('Entwurf');
  });

  it('legt die Formathinweise hinter das Info-Symbol und beschreibt die Felder weiter damit', async () => {
    await starten();
    knopf(TEXTE.verwaltung.dokumentarten.neu).click();
    knopf(TEXTE.verwaltung.regeln.neueRegel).click();
    fixture.detectChanges();
    await fixture.whenStable();
    for (const [feld, hinweis] of [
      [TEXTE.verwaltung.dokumentarten.pflichtfelder, TEXTE.verwaltung.dokumentarten.pflichtfelderHinweis],
      [TEXTE.verwaltung.dokumentarten.belegnummerMuster, TEXTE.verwaltung.dokumentarten.belegnummerMusterHinweis],
      [TEXTE.verwaltung.dokumentarten.kiFelder, TEXTE.verwaltung.dokumentarten.kiFelderHinweis],
      [TEXTE.verwaltung.regeln.parameter, TEXTE.verwaltung.regeln.parameterHinweis],
    ]) {
      const bereich = textbereich(feld);
      const blase = element.querySelector('#' + bereich.getAttribute('aria-describedby'))!;
      expect(blase.getAttribute('role')).toBe('tooltip');
      expect(blase.textContent).toBe(hinweis);
      // nicht im <label>: Der Hinweis gehört nicht zum Namen des Felds
      expect(bereich.closest('label')!.textContent).not.toContain(hinweis);
    }
    // Pflicht- und Zustandshinweise bleiben sichtbar, nicht im Tooltip
    const tooltips = [...element.querySelectorAll('[role=tooltip]')].map((t) => t.textContent);
    expect(tooltips).not.toContain(TEXTE.verwaltung.dokumentarten.gruppeFreiHinweis);
    expect(element.textContent).toContain(TEXTE.verwaltung.dokumentarten.gruppeFreiHinweis);
  });

  it('besteht die axe-Prüfung für die Verwaltungsseite', async () => {
    await starten();

    const ergebnis = await mitFehlendemCanvas(() => axe.run(element, {
      runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
    }));

    expect(ergebnis.violations).toEqual([]);
  });

  it('sendet den aktuellen If-Match-Wert und erhält Formulareingaben bei 412', async () => {
    await starten(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 412,
            error: { detail: 'CH0000000000000000000' },
          }),
      ),
    );

    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const name = eingabe(TEXTE.verwaltung.dokumentarten.name);
    name.value = 'Geänderte Rechnung';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.speichern).click();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.speichern).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(dokumentartenService.apiV1DokumentartenCodePatch).toHaveBeenCalledExactlyOnceWith(
      ART.code,
      '"konfig-7"',
      expect.objectContaining({ name: 'Geänderte Rechnung' }),
      'response',
    );
    expect(eingabe(TEXTE.verwaltung.dokumentarten.name).value).toBe('Geänderte Rechnung');
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.fehlerKonflikt,
    );
    expect(element.textContent).toContain(TEXTE.verwaltung.erneutLaden);
    expect(element.textContent).not.toContain('CH0000000000000000000');
  });

  it('lädt nach einem 412 den neuen Stand und ermöglicht danach wieder Speichern', async () => {
    await starten();
    dokumentartenService.apiV1DokumentartenCodePatch
      .mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 412 })))
      .mockReturnValueOnce(of(antwort({ ...ART, name: 'Neue Rechnung' }, '"konfig-9"')));

    await ersteArtSpeichern();
    await speichernBestaetigen();
    expect(element.textContent).toContain(TEXTE.verwaltung.erneutLaden);

    dokumentartenService.apiV1DokumentartenGet.mockReturnValue(
      of(antwort([{ ...ART, name: 'Serverstand' }], '"konfig-8"')),
    );
    konfigurationService.apiV1KlassifikationenGet.mockReturnValue(of(antwort([], '"konfig-8"')));
    konfigurationService.apiV1RegelnGet.mockReturnValue(of(antwort([REGEL], '"konfig-8"')));
    konfigurationService.apiV1KonfigurationVersionenGet.mockReturnValue(
      of(antwort([], '"konfig-8"')),
    );
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet.mockReturnValue(
      of(antwort([], '"konfig-8"')),
    );

    knopf(TEXTE.verwaltung.erneutLaden).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(eingabe(TEXTE.verwaltung.dokumentarten.name).value).toBe('Serverstand');
    expect(element.querySelector('[role=alert]')).toBeNull();
    const name = eingabe(TEXTE.verwaltung.dokumentarten.name);
    name.value = 'Aktualisierte Rechnung';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    await speichernBestaetigen();

    expect(dokumentartenService.apiV1DokumentartenCodePatch.mock.calls[1][1]).toBe('"konfig-8"');
  });

  it('meldet 409 ohne Serverdetails und empfiehlt Deaktivieren statt Löschen', async () => {
    await starten();
    dokumentartenService.apiV1DokumentartenCodeDelete.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 409,
            error: { fehlercode: 'DOKUMENTART_IN_GEBRAUCH', detail: 'private value' },
          }),
      ),
    );

    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.loeschen).click();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.loeschen).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.fehlerGebrauch,
    );
    expect(element.textContent).not.toContain('private value');
  });

  async function ersteArtSpeichern(): Promise<void> {
    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const name = eingabe(TEXTE.verwaltung.dokumentarten.name);
    name.value = 'Geänderter Name';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
  }

  async function speichernBestaetigen(): Promise<void> {
    knopf(TEXTE.verwaltung.speichern).click();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.speichern).click();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('behält im JSON-Modus die Pflichtfelder zusatz.* und das Schema beim Speichern', async () => {
    const lohn: Dokumentart = {
      ...ART,
      code: 'LOHNABRECHNUNG',
      pflichtfelder: ['titel', 'zusatz.periode', 'zusatz.person'],
      zusatzSchema: {
        type: 'object',
        properties: {
          periode: { type: 'string', pattern: '^\\d{4}-\\d{2}$' },
          person: { type: 'string', minLength: 1 },
        },
        additionalProperties: false,
      },
    };
    await starten(of(antwort(lohn)), [], [lohn]);

    await ersteArtSpeichern();
    await speichernBestaetigen();

    const body = dokumentartenService.apiV1DokumentartenCodePatch.mock.calls[0][2];
    expect(body.pflichtfelder).toEqual(['titel', 'zusatz.periode', 'zusatz.person']);
    expect(body.zusatzSchema).toEqual(lohn.zusatzSchema);
  });

  it('behält im Feld-Modus Pflichtfelder zusatz.* ohne neues required im Schema', async () => {
    const bank: Dokumentart = {
      ...ART,
      code: 'BANK',
      pflichtfelder: ['titel', 'zusatz.periode_von', 'zusatz.periode_bis'],
      zusatzSchema: {
        type: 'object',
        properties: {
          periode_von: { type: 'string', format: 'date' },
          periode_bis: { type: 'string', format: 'date' },
        },
        additionalProperties: false,
      },
    };
    await starten(of(antwort(bank)), [], [bank]);

    await ersteArtSpeichern();
    await speichernBestaetigen();

    const body = dokumentartenService.apiV1DokumentartenCodePatch.mock.calls[0][2];
    expect(body.pflichtfelder).toEqual(bank.pflichtfelder);
    expect(body.zusatzSchema).toEqual(bank.zusatzSchema);
  });

  it('klappt die seltenen Angaben unter «Weitere» ein; ein gesetzter Wert hält den Bereich offen (Entscheid Fabian 29.11.2026)', async () => {
    const mitMuster: Dokumentart = { ...ART, code: 'MUSTER', name: 'Mit Muster', belegnummerMuster: ['^R-\\d+$'] };
    await starten(of(antwort(ART)), [], [ART, mitMuster]);
    const weitere = () => element.querySelector<HTMLDetailsElement>('[data-test=art-weitere]')!;
    const auswahl = [...element.querySelectorAll<HTMLButtonElement>('.auswahl')];

    auswahl[0].click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(weitere().open).toBe(false);
    for (const feld of [
      TEXTE.verwaltung.dokumentarten.belegnummerMuster,
      TEXTE.verwaltung.dokumentarten.fremdbelegArt,
      TEXTE.verwaltung.dokumentarten.ohneZahlungsdatenArt,
      TEXTE.verwaltung.dokumentarten.kiFelder,
      TEXTE.verwaltung.dokumentarten.kiHinweise,
      TEXTE.verwaltung.dokumentarten.reihenfolge,
    ]) {
      const label = [...weitere().querySelectorAll('label')].find((l) => l.textContent?.includes(feld));
      expect(label, feld).toBeDefined();
    }
    // Aufbewahrung, gesetzliche Pflicht und KI-Schalter bleiben ausserhalb
    for (const feld of [
      TEXTE.verwaltung.dokumentarten.aufbewahrungAb,
      TEXTE.verwaltung.dokumentarten.gesetzlichePflicht,
      TEXTE.verwaltung.dokumentarten.kiVorschlag,
    ]) {
      expect(weitere().textContent).not.toContain(feld);
      expect(element.textContent).toContain(feld);
    }

    auswahl[1].click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(weitere().open).toBe(true);
    weitere().querySelector('summary')!.click();
    expect(weitere().open).toBe(true);
    weitere().open = false;
    weitere().dispatchEvent(new Event('toggle'));
    expect(weitere().open).toBe(true);
  });

  it('behält «Weitere» und den Fokus beim Eingeben und Leeren', async () => {
    await starten();
    document.body.appendChild(element);
    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    const weitere = element.querySelector<HTMLDetailsElement>('[data-test=art-weitere]')!;
    weitere.querySelector('summary')!.click();
    await new Promise((resolve) => setTimeout(resolve, 0));
    await fixture.whenStable();
    expect(weitere.open).toBe(true);
    const feld = textbereich(TEXTE.verwaltung.dokumentarten.belegnummerMuster);
    feld.focus();
    feld.value = '^R-\\d+$';
    feld.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    feld.value = '';
    feld.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(weitere.open).toBe(true);
    expect(document.activeElement).toBe(feld);
    weitere.querySelector('summary')!.click();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(weitere.open).toBe(false);
    element.remove();
  });

  it('öffnet «Weitere» für eine vom Standard abweichende Reihenfolge und setzt den Zustand beim Wechsel zurück', async () => {
    const andere: Dokumentart = { ...ART, code: 'ANDERE', name: 'Andere', reihenfolge: 10 };
    await starten(of(antwort(ART)), [], [ART, andere]);
    const auswahl = [...element.querySelectorAll<HTMLButtonElement>('.auswahl')];
    auswahl[1].click();
    await fixture.whenStable();
    const weitere = element.querySelector<HTMLDetailsElement>('[data-test=art-weitere]')!;
    expect(weitere.open).toBe(true);
    weitere.querySelector('summary')!.click();
    expect(weitere.open).toBe(true);
    auswahl[0].click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('.formular h3')!.textContent).toContain(ART.name);
    expect(element.querySelector<HTMLDetailsElement>('[data-test=art-weitere]')!.open).toBe(false);
  });

  it('öffnet «Weitere», wenn Neuladen dort einen Wert bringt', async () => {
    await starten();
    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector<HTMLDetailsElement>('[data-test=art-weitere]')!.open).toBe(false);
    dokumentartenService.apiV1DokumentartenGet.mockReturnValue(
      of(antwort([{ ...ART, belegnummerMuster: ['^R-\\d+$'] }])),
    );
    (fixture.componentInstance as unknown as { neuLaden(): void }).neuLaden();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector<HTMLDetailsElement>('[data-test=art-weitere]')!.open).toBe(true);
  });

  it('zeigt vorhandene required-Felder als nicht änderbare Pflicht an', async () => {
    const requiredArt: Dokumentart = {
      ...ART,
      zusatzSchema: {
        type: 'object',
        properties: { status: { type: 'string' } },
        required: ['status'],
      },
    };
    await starten(of(antwort(requiredArt)), [], [requiredArt]);

    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    const pflichtCheckbox = element.querySelector<HTMLInputElement>(
      'fieldset.feld-editor label.inline input[type="checkbox"]',
    );
    expect(pflichtCheckbox?.disabled).toBe(true);
    expect(element.textContent).toContain(TEXTE.verwaltung.dokumentarten.feldPflichtSchemaHinweis);
  });

  it('sperrt gespeicherte Feldcodes und neu hinzugefügte erst nach dem Speichern', async () => {
    const schema = {
      type: 'object',
      properties: { status: { type: 'string', title: 'Status' } },
      additionalProperties: false,
    };
    const art = { ...ART, zusatzSchema: schema };
    const gespeichert = {
      ...art,
      zusatzSchema: {
        ...schema,
        properties: { ...schema.properties, notiz: { type: 'string', title: 'Notiz' } },
      },
    };
    await starten(of(antwort(gespeichert)), [], [art]);
    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    const felder = () => [...element.querySelectorAll<HTMLElement>('.feld-editor')];
    const code = (feld: HTMLElement) => feld.querySelector<HTMLInputElement>('input')!;
    const bestehendesFeld = felder()[0];
    expect(code(bestehendesFeld).value).toBe('status');
    expect(code(bestehendesFeld).disabled).toBe(true);
    const hinweisId = code(bestehendesFeld).getAttribute('aria-describedby');
    expect(hinweisId).toBeTruthy();
    expect(element.querySelector(`#${hinweisId}`)?.textContent?.trim()).toBe(
      TEXTE.verwaltung.dokumentarten.feldCodeBestehendHinweis,
    );
    expect(bestehendesFeld.querySelectorAll<HTMLInputElement>('input')[1].disabled).toBe(false);
    expect(bestehendesFeld.querySelector<HTMLTextAreaElement>('textarea')!.disabled).toBe(false);
    const axeErgebnis = await mitFehlendemCanvas(() =>
      axe.run(element, {
        runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
      }),
    );
    expect(axeErgebnis.violations).toEqual([]);

    knopf(TEXTE.verwaltung.dokumentarten.feldHinzufuegen).click();
    fixture.detectChanges();
    await fixture.whenStable();
    const neuesFeld = felder()[1];
    expect(code(neuesFeld).disabled).toBe(false);
    expect(code(neuesFeld).hasAttribute('aria-describedby')).toBe(false);
    code(neuesFeld).value = 'notiz';
    code(neuesFeld).dispatchEvent(new Event('input', { bubbles: true }));
    const name = neuesFeld.querySelectorAll<HTMLInputElement>('input')[1];
    name.value = 'Notiz';
    name.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    await speichernBestaetigen();

    const body = dokumentartenService.apiV1DokumentartenCodePatch.mock.calls[0][2];
    expect(body.zusatzSchema).toEqual(gespeichert.zusatzSchema);
    expect(JSON.stringify(body)).not.toContain('bestehend');
    expect(felder().map((feld) => code(feld).disabled)).toEqual([true, true]);
    expect(code(felder()[1]).value).toBe('notiz');

    dokumentartenService.apiV1DokumentartenGet.mockReturnValue(of(antwort([gespeichert])));
    (fixture.componentInstance as unknown as { neuLaden(): void }).neuLaden();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(felder().map((feld) => code(feld).disabled)).toEqual([true, true]);
  });

  it('lässt beim Anlegen einer Dokumentart alle neuen Feldcodes ändern', async () => {
    await starten();
    knopf(TEXTE.verwaltung.dokumentarten.neu).click();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.dokumentarten.feldHinzufuegen).click();
    knopf(TEXTE.verwaltung.dokumentarten.feldHinzufuegen).click();
    fixture.detectChanges();
    await fixture.whenStable();

    const codes = [
      ...element.querySelectorAll<HTMLInputElement>('.feld-editor > label:first-of-type input'),
    ];
    expect(codes).toHaveLength(2);
    expect(codes.every((feld) => !feld.disabled)).toBe(true);
    codes[0].value = 'neu';
    codes[0].dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    expect(codes[0].value).toBe('neu');
  });

  it('sendet den Klassifikationscode beim Anlegen einer Zuordnung mit', async () => {
    const klassifikation: Klassifikation = {
      code: 'PROBE',
      name: 'Probe',
      aktiv: true,
    };
    await starten(of(antwort(ART)), [], [ART], '"konfig-7"', [klassifikation]);
    konfigurationService.apiV1DokumentartenArtKlassifikationenPost.mockReturnValue(
      of(antwort({ klassifikation: 'PROBE', pflicht: false })),
    );

    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const klassifikationSelect = auswahl(TEXTE.verwaltung.dokumentarten.klassifikationHinzufuegen);
    klassifikationSelect.value = 'PROBE';
    klassifikationSelect.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
    const formular = element.querySelector<HTMLElement>('.zuordnungen .formular')!;
    [...formular.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.verwaltung.speichern)!
      .click();
    await fixture.whenStable();
    fixture.detectChanges();

    const anfrage = konfigurationService.apiV1DokumentartenArtKlassifikationenPost.mock.calls[0];
    expect(anfrage[0]).toBe(ART.code);
    expect(JSON.parse(anfrage[1])).toEqual({
      klassifikation: 'PROBE',
      pflicht: false,
      standardWert: null,
    });
  });

  it('lässt den Klassifikationscode beim Ändern einer Zuordnung im Pfad', async () => {
    await starten();
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet.mockReturnValue(
      of(antwort([{ klassifikation: 'PROBE', pflicht: false }])),
    );
    konfigurationService.apiV1DokumentartenArtKlassifikationenCodePatch.mockReturnValue(
      of(antwort({ klassifikation: 'PROBE', pflicht: true })),
    );

    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();
    element.querySelector<HTMLButtonElement>('.zuordnungen li button')!.click();
    fixture.detectChanges();
    const pflicht = element.querySelector<HTMLInputElement>(
      '.zuordnungen .formular input[type="checkbox"]',
    )!;
    pflicht.checked = true;
    pflicht.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
    const formular = element.querySelector<HTMLElement>('.zuordnungen .formular')!;
    [...formular.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.verwaltung.speichern)!
      .click();
    await fixture.whenStable();
    fixture.detectChanges();

    const anfrage =
      konfigurationService.apiV1DokumentartenArtKlassifikationenCodePatch.mock.calls[0];
    expect(anfrage[0]).toBe(ART.code);
    expect(anfrage[1]).toBe('PROBE');
    expect(JSON.parse(anfrage[2])).toEqual({ pflicht: true, standardWert: null });
  });

  it('speichert eine über das Zahlenfeld geänderte Aufbewahrungsdauer', async () => {
    await starten();

    await ersteArtSpeichern();
    const jahre = eingabe(TEXTE.verwaltung.dokumentarten.aufbewahrungJahre);
    jahre.value = '11';
    jahre.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    await speichernBestaetigen();

    expect(dokumentartenService.apiV1DokumentartenCodePatch).toHaveBeenCalledExactlyOnceWith(
      ART.code,
      '"konfig-7"',
      expect.objectContaining({ aufbewahrungJahre: 11 }),
      'response',
    );
  });

  it('übernimmt keinen neueren ETag aus den Zuordnungen und speichert mit dem Stand der Liste', async () => {
    await starten();
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet.mockReturnValue(
      of(antwort([], '"konfig-9"')),
    );

    await ersteArtSpeichern();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.fehlerKonflikt,
    );
    await speichernBestaetigen();

    expect(dokumentartenService.apiV1DokumentartenCodePatch.mock.calls[0][1]).toBe('"konfig-7"');
  });

  it('speichert nicht, solange die Listen verschiedene Stände haben', async () => {
    await starten(of(antwort(ART)), [], [ART], '"konfig-8"');
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.fehlerKonflikt,
    );
    expect(element.textContent).toContain(TEXTE.verwaltung.erneutLaden);

    await ersteArtSpeichern();
    await speichernBestaetigen();

    expect(dokumentartenService.apiV1DokumentartenCodePatch).not.toHaveBeenCalled();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.fehlerLaden,
    );
  });

  it('lädt die Versionsliste nach dem Speichern einer Art neu', async () => {
    await starten(of(antwort(ART, '"konfig-8"')));
    await ersteArtSpeichern();
    konfigurationService.apiV1KonfigurationVersionenGet.mockReturnValue(
      of(antwort([], '"konfig-8"')),
    );
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet.mockReturnValue(
      of(antwort([], '"konfig-8"')),
    );
    await speichernBestaetigen();

    expect(konfigurationService.apiV1KonfigurationVersionenGet).toHaveBeenCalledTimes(2);
    expect(element.querySelector('[role=alert]')).toBeNull();
  });

  it('legt Regeln mit If-Match an und zeigt die Zahl betroffener Dokumente', async () => {
    await starten();
    konfigurationService.apiV1RegelnPost.mockReturnValue(
      of(antwort({ ...REGEL, code: 'probe_neu', betroffeneDokumente: 2 })),
    );

    knopf(TEXTE.verwaltung.regeln.neueRegel).click();
    fixture.detectChanges();
    const code = eingabe(TEXTE.verwaltung.regeln.code);
    code.value = 'probe_neu';
    code.dispatchEvent(new Event('input', { bubbles: true }));
    const art = auswahl(TEXTE.verwaltung.regeln.art);
    art.value = 'RECHNUNG';
    art.dispatchEvent(new Event('change', { bubbles: true }));
    const typ = auswahl(TEXTE.verwaltung.regeln.typ);
    typ.value = 'EINDEUTIG';
    typ.dispatchEvent(new Event('change', { bubbles: true }));
    const parameter = textbereich(TEXTE.verwaltung.regeln.parameter);
    parameter.value = '{"felder":["titel"]}';
    parameter.dispatchEvent(new Event('input', { bubbles: true }));
    const meldung = textbereich(TEXTE.verwaltung.regeln.meldung);
    meldung.value = 'Titel muss eindeutig sein.';
    meldung.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();

    knopf(TEXTE.verwaltung.speichern).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(konfigurationService.apiV1RegelnPost).toHaveBeenCalledExactlyOnceWith(
      '"konfig-7"',
      expect.objectContaining({
        code: 'probe_neu',
        art: 'RECHNUNG',
        typ: 'EINDEUTIG',
        parameter: { felder: ['titel'] },
        meldung: 'Titel muss eindeutig sein.',
      }),
      'response',
    );
    expect(element.textContent).toContain(TEXTE.verwaltung.regeln.gespeichert);
    expect(element.textContent).toContain(TEXTE.verwaltung.regeln.betroffene(2));
  });

  it('weist ungültige Regelparameter zurück, ohne sie an die API zu senden', async () => {
    await starten();

    knopf(TEXTE.verwaltung.regeln.neueRegel).click();
    fixture.detectChanges();
    const code = eingabe(TEXTE.verwaltung.regeln.code);
    code.value = 'probe_neu';
    code.dispatchEvent(new Event('input', { bubbles: true }));
    const meldung = textbereich(TEXTE.verwaltung.regeln.meldung);
    meldung.value = 'Titel muss eindeutig sein.';
    meldung.dispatchEvent(new Event('input', { bubbles: true }));
    const parameter = textbereich(TEXTE.verwaltung.regeln.parameter);
    parameter.value = '[';
    parameter.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();

    knopf(TEXTE.verwaltung.speichern).click();
    fixture.detectChanges();

    expect(konfigurationService.apiV1RegelnPost).not.toHaveBeenCalled();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.regeln.parameterUngueltig,
    );
  });

  it('behält Regeländerungen bei einem Versionskonflikt im Formular', async () => {
    await starten();
    konfigurationService.apiV1RegelnCodePatch.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 412,
            error: { detail: 'private value' },
          }),
      ),
    );

    element.querySelector<HTMLButtonElement>('#regeln .auswahl')!.click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const meldung = textbereich(TEXTE.verwaltung.regeln.meldung);
    meldung.value = 'Geänderte Meldung';
    meldung.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.speichern).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(konfigurationService.apiV1RegelnCodePatch).toHaveBeenCalledExactlyOnceWith(
      REGEL.code,
      '"konfig-7"',
      expect.objectContaining({ meldung: 'Geänderte Meldung' }),
      'response',
    );
    expect(textbereich(TEXTE.verwaltung.regeln.meldung).value).toBe('Geänderte Meldung');
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.fehlerKonflikt,
    );
    expect(element.textContent).not.toContain('private value');
  });

  it('vergleicht zwei Konfigurationsversionen und zeigt keine Kennungen', async () => {
    const versionen: KonfigurationsVersion[] = [
      {
        version: 6,
        zeit: '2026-11-18T08:00:00Z',
        wer: 'Inhaber',
        quelle: 'APP',
        sha256: 'a'.repeat(64),
      },
      {
        version: 7,
        zeit: '2026-11-19T08:00:00Z',
        wer: 'Inhaber',
        quelle: 'APP',
        sha256: 'b'.repeat(64),
      },
    ];
    await starten(of(antwort(ART)), versionen);
    konfigurationService.apiV1KonfigurationVersionenNummerGet.mockImplementation((nummer: number) =>
      of(
        antwort({
          inhalt: {
            kennungen: { iban: nummer === 6 ? 'synthetic-old' : 'synthetic-new' },
            geschaeftsjahrEnde: nummer === 6 ? '12-31' : '06-30',
          },
        }),
      ),
    );

    knopf(TEXTE.verwaltung.versionen.vergleichen).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(konfigurationService.apiV1KonfigurationVersionenNummerGet).toHaveBeenNthCalledWith(
      1,
      6,
      'response',
    );
    expect(konfigurationService.apiV1KonfigurationVersionenNummerGet).toHaveBeenNthCalledWith(
      2,
      7,
      'response',
    );
    expect(element.textContent).toContain(TEXTE.verwaltung.versionen.werteVerdeckt);
    expect(element.textContent).not.toContain('synthetic-old');
    expect(element.textContent).not.toContain('synthetic-new');
  });

  it('spielt eine Datei erst nach Prüfung und Vergleich ein und verdeckt Kennungen in der Vorschau', async () => {
    await starten();
    const inhalt = JSON.stringify({ basisVersion: 7 });
    konfigurationService.apiV1KonfigurationPruefenPost.mockReturnValue(
      of(
        antwort({
          basisVersion: 7,
          aktuelleVersion: 7,
          gueltig: true,
          befunde: [],
          aenderungen: [],
        }),
      ),
    );
    konfigurationService.apiV1KonfigurationVergleichenPost.mockReturnValue(
      of(
        antwort({
          basisVersion: 7,
          aktuelleVersion: 7,
          gueltig: true,
          befunde: [],
          aenderungen: [
            {
              pfad: '/kennungen/iban',
              alt: 'sensitive-old',
              neu: 'sensitive-new',
              betroffeneDokumente: 3,
            },
          ],
        }),
      ),
    );
    konfigurationService.apiV1KonfigurationPut.mockReturnValue(of(antwort({})));

    const dateiFeld = element.querySelector<HTMLInputElement>('input[type=file]')!;
    const datei = new File([inhalt], 'private-dateiname.json', { type: 'application/json' });
    Object.defineProperty(dateiFeld, 'files', { value: [datei] });
    dateiFeld.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.textContent).not.toContain(datei.name);
    knopf(TEXTE.verwaltung.datei.pruefen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(konfigurationService.apiV1KonfigurationPut).not.toHaveBeenCalled();

    knopf(TEXTE.verwaltung.datei.vergleichen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.verwaltung.versionen.werteVerdeckt);
    expect(element.textContent).not.toContain('sensitive-old');
    expect(element.textContent).not.toContain('sensitive-new');
    expect(element.textContent).toContain('3');

    const grund = eingabe(TEXTE.verwaltung.datei.grund);
    grund.value = 'Geprüfte Anpassung';
    grund.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.einspielen).click();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.einspielenBestaetigen).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(konfigurationService.apiV1KonfigurationPut).toHaveBeenCalledExactlyOnceWith(
      inhalt,
      'Geprüfte Anpassung',
      'response',
    );
    expect(element.textContent).toContain(TEXTE.verwaltung.datei.einspielenErfolgreich);
  });

  it('lädt nach dem Einspielen Listen und offenes Formular neu und speichert mit dem neuen Stand', async () => {
    await starten();
    konfigurationService.apiV1KonfigurationPruefenPost.mockReturnValue(
      of(
        antwort({
          basisVersion: 7,
          aktuelleVersion: 7,
          gueltig: true,
          befunde: [],
          aenderungen: [],
        }),
      ),
    );
    konfigurationService.apiV1KonfigurationVergleichenPost.mockReturnValue(
      of(
        antwort({
          basisVersion: 7,
          aktuelleVersion: 7,
          gueltig: true,
          befunde: [],
          aenderungen: [],
        }),
      ),
    );
    konfigurationService.apiV1KonfigurationPut.mockReturnValue(of(antwort({}, '"konfig-8"')));
    await ersteArtSpeichern();

    const neu = { ...ART, name: 'Rechnung aus Datei' };
    dokumentartenService.apiV1DokumentartenGet.mockReturnValue(of(antwort([neu], '"konfig-8"')));
    konfigurationService.apiV1KlassifikationenGet.mockReturnValue(of(antwort([], '"konfig-8"')));
    konfigurationService.apiV1RegelnGet.mockReturnValue(of(antwort([REGEL], '"konfig-8"')));
    konfigurationService.apiV1KonfigurationVersionenGet.mockReturnValue(
      of(antwort([], '"konfig-8"')),
    );
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet.mockReturnValue(
      of(antwort([], '"konfig-8"')),
    );
    const dateiFeld = element.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(dateiFeld, 'files', {
      value: [new File(['{"basisVersion":7}'], 'k.json', { type: 'application/json' })],
    });
    dateiFeld.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.pruefen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.vergleichen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    const grund = element.querySelector<HTMLInputElement>(
      '#konfigurationsdatei label input:not([type=file])',
    )!;
    grund.value = 'Geprüfte Anpassung';
    grund.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.einspielen).click();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.einspielenBestaetigen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(dokumentartenService.apiV1DokumentartenGet).toHaveBeenCalledTimes(2);
    expect(eingabe(TEXTE.verwaltung.dokumentarten.name).value).toBe('Rechnung aus Datei');
    await speichernBestaetigen();
    expect(dokumentartenService.apiV1DokumentartenCodePatch).toHaveBeenCalledExactlyOnceWith(
      ART.code,
      '"konfig-8"',
      expect.objectContaining({ name: 'Rechnung aus Datei' }),
      'response',
    );
  });

  it('spielt keinen Grund mit Zeichen ausserhalb von Latin-1 ein', async () => {
    await starten();
    konfigurationService.apiV1KonfigurationPruefenPost.mockReturnValue(
      of(
        antwort({
          basisVersion: 7,
          aktuelleVersion: 7,
          gueltig: true,
          befunde: [],
          aenderungen: [],
        }),
      ),
    );
    konfigurationService.apiV1KonfigurationVergleichenPost.mockReturnValue(
      of(
        antwort({
          basisVersion: 7,
          aktuelleVersion: 7,
          gueltig: true,
          befunde: [],
          aenderungen: [],
        }),
      ),
    );
    konfigurationService.apiV1KonfigurationPut.mockReset();
    const dateiFeld = element.querySelector<HTMLInputElement>('input[type=file]')!;
    Object.defineProperty(dateiFeld, 'files', {
      value: [new File(['{"basisVersion":7}'], 'k.json', { type: 'application/json' })],
    });
    dateiFeld.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.pruefen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.vergleichen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    const grund = element.querySelector<HTMLInputElement>(
      '#konfigurationsdatei label input:not([type=file])',
    )!;
    grund.value = 'Anpassung – Jahresabschluss';
    grund.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.einspielen).click();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.einspielenBestaetigen).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(konfigurationService.apiV1KonfigurationPut).not.toHaveBeenCalled();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.datei.grundZeichen,
    );
  });

  it('verwirft nach 409 KONFIGURATION_VERALTET die Vorschau, behält die Datei und verlangt einen neuen Vergleich', async () => {
    await starten();
    const inhalt = JSON.stringify({ basisVersion: 7 });
    konfigurationService.apiV1KonfigurationPruefenPost.mockReturnValue(
      of(antwort({ basisVersion: 7, gueltig: true, befunde: [], aenderungen: [] })),
    );
    konfigurationService.apiV1KonfigurationVergleichenPost.mockReturnValue(
      of(
        antwort({
          basisVersion: 7,
          aktuelleVersion: 7,
          gueltig: true,
          befunde: [],
          aenderungen: [],
        }),
      ),
    );
    konfigurationService.apiV1KonfigurationPut.mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 409,
            error: { fehlercode: 'KONFIGURATION_VERALTET', detail: 'private value' },
          }),
      ),
    );

    const dateiFeld = element.querySelector<HTMLInputElement>('input[type=file]')!;
    const datei = new File([inhalt], 'private-dateiname.json', { type: 'application/json' });
    Object.defineProperty(dateiFeld, 'files', { value: [datei] });
    dateiFeld.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.pruefen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.vergleichen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    const grund = eingabe(TEXTE.verwaltung.datei.grund);
    grund.value = 'Geprüfte Anpassung';
    grund.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.einspielen).click();
    fixture.detectChanges();
    knopf(TEXTE.verwaltung.datei.einspielenBestaetigen).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.datei.fehlerVeraltet,
    );
    expect(element.textContent).not.toContain('private value');
    expect(element.textContent).toContain(TEXTE.verwaltung.datei.dateiBereit);
    expect(element.textContent).not.toContain(TEXTE.verwaltung.datei.einspielen);
    expect(konfigurationService.apiV1KonfigurationPut).toHaveBeenCalledOnce();
  });

  it('setzt bei einem Pflicht-Zusatzfeld die Gruppe frei und zeigt sie im Formular', async () => {
    const bank: Dokumentart = {
      ...ART,
      code: 'BANK',
      gruppen: ['finanz'],
      pflichtfelder: ['titel', 'zusatz.periode_von'],
      zusatzSchema: {
        type: 'object',
        properties: { periode_von: { type: 'string', format: 'date' } },
        additionalProperties: false,
      },
    };
    await starten(
      throwError(() => new HttpErrorResponse({ status: 500 })),
      [],
      [bank],
    );

    await ersteArtSpeichern();
    await speichernBestaetigen();

    const body = dokumentartenService.apiV1DokumentartenCodePatch.mock.calls[0][2];
    expect(body.gruppen).toEqual(['finanz', 'frei']);
    const frei = [...element.querySelectorAll<HTMLInputElement>('fieldset input[type=checkbox]')]
      .filter((feld) => feld.closest('label')?.textContent?.includes('Frei'))
      .pop()!;
    expect(frei.checked).toBe(true);
    expect(element.textContent).toContain(TEXTE.verwaltung.dokumentarten.gruppeFreiHinweis);
  });

  it('lässt die Gruppen ohne Pflicht-Zusatzfeld unverändert', async () => {
    await starten();

    await ersteArtSpeichern();
    await speichernBestaetigen();

    expect(dokumentartenService.apiV1DokumentartenCodePatch.mock.calls[0][2].gruppen).toEqual([
      'finanz',
    ]);
  });

  const FEHLERFAELLE: [number, () => string, Record<string, string>][] = [
    [0, () => TEXTE.httpFehler.verbindung, {}],
    [401, () => TEXTE.anmeldung.abgelaufen, {}],
    [403, () => TEXTE.httpFehler.keinZugriff, {}],
    [404, () => TEXTE.httpFehler.nichtGefunden, {}],
    [422, () => TEXTE.verwaltung.fehlerUngueltig, {}],
    [429, () => TEXTE.httpFehler.zuViele(7), { 'Retry-After': '7' }],
    [500, () => TEXTE.httpFehler.server, {}],
  ];

  it.each(FEHLERFAELLE)(
    'zeigt beim Speichern bei Status %i die Meldung, ohne Eingaben oder Serverdetails zu verlieren',
    async (status, erwartet, kopf) => {
      await starten(
        throwError(
          () =>
            new HttpErrorResponse({
              status,
              headers: new HttpHeaders(kopf),
              error: { detail: 'private value' },
            }),
        ),
      );

      await ersteArtSpeichern();
      await speichernBestaetigen();

      expect(element.querySelector('[role=alert]')?.textContent).toContain(erwartet());
      expect(eingabe(TEXTE.verwaltung.dokumentarten.name).value).toBe('Geänderter Name');
      expect(element.textContent).not.toContain('private value');
    },
  );

  it.each(FEHLERFAELLE.filter(([status]) => status !== 422))(
    'zeigt beim Laden bei Status %i die Meldung ohne Serverdetails',
    async (status, erwartet, kopf) => {
      await starten();
      konfigurationService.apiV1DokumentartenArtKlassifikationenGet.mockReturnValue(
        throwError(
          () =>
            new HttpErrorResponse({
              status,
              headers: new HttpHeaders(kopf),
              error: { detail: 'private value' },
            }),
        ),
      );

      element.querySelector<HTMLButtonElement>('.auswahl')!.click();
      await fixture.whenStable();
      fixture.detectChanges();

      const text = element.querySelector('[role=alert]')?.textContent ?? '';
      expect(text).toContain(status === 0 ? TEXTE.verwaltung.fehlerLaden : erwartet());
      expect(text).not.toContain('private value');
    },
  );

  it('zeigt beim Laden einer Art mit Status 422 die Meldung für ungültige Konfiguration', async () => {
    await starten();
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet.mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 422 })),
    );

    element.querySelector<HTMLButtonElement>('.auswahl')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.fehlerUngueltig,
    );
  });

  it('verwirft die Zuordnungen einer zuvor gewählten Art, wenn deren Antwort zu spät kommt', async () => {
    const andere: Dokumentart = { ...ART, code: 'VERTRAG', name: 'Vertrag' };
    await starten(of(antwort(ART)), [], [ART, andere]);
    const spaet = new Subject<HttpResponse<unknown>>();
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet
      .mockReturnValueOnce(spaet)
      .mockReturnValueOnce(of(antwort([])));

    const knoepfe = element.querySelectorAll<HTMLButtonElement>('#dokumentarten .auswahl');
    knoepfe[0].click();
    knoepfe[1].click();
    spaet.next(antwort([{ klassifikation: 'ZUSPAET', pflicht: false, standardWert: null }]));
    spaet.complete();
    fixture.detectChanges();

    expect(element.textContent).not.toContain('ZUSPAET');
  });

  it('bricht eine laufende Zuordnungsanfrage beim Verlassen der Seite ab', async () => {
    await starten();
    const ausstehend = new Subject<HttpResponse<unknown>>();
    konfigurationService.apiV1DokumentartenArtKlassifikationenGet.mockReturnValueOnce(ausstehend);

    element.querySelector<HTMLButtonElement>('#dokumentarten .auswahl')!.click();
    expect(ausstehend.observed).toBe(true);

    fixture.destroy();

    expect(ausstehend.observed).toBe(false);
  });

  it('lehnt eine Konfigurationsdatei über 1 MiB ab, ohne sie zu lesen', async () => {
    await starten();
    const dateiFeld = element.querySelector<HTMLInputElement>('input[type=file]')!;
    const gross = new File([new Uint8Array(1024 * 1024 + 1)], 'k.json');
    Object.defineProperty(dateiFeld, 'files', { value: [gross] });
    const lesen = vi.spyOn(gross, 'text');

    dateiFeld.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.verwaltung.datei.dateiZuGross,
    );
    expect(lesen).not.toHaveBeenCalled();
    expect(element.textContent).not.toContain(TEXTE.verwaltung.datei.dateiBereit);
    expect(konfigurationService.apiV1KonfigurationPruefenPost).not.toHaveBeenCalled();
  });

  it('sperrt die Dateiauswahl während einer Anfrage und verwirft späte Antworten einer früheren Datei', async () => {
    await starten();
    const spaet = new Subject<HttpResponse<unknown>>();
    konfigurationService.apiV1KonfigurationPruefenPost.mockReturnValue(spaet);
    const dateiFeld = element.querySelector<HTMLInputElement>('input[type=file]')!;
    const waehlen = async (inhalt: string) => {
      Object.defineProperty(dateiFeld, 'files', {
        value: [new File([inhalt], 'k.json')],
        configurable: true,
      });
      dateiFeld.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      fixture.detectChanges();
    };

    await waehlen('{"a":1}');
    knopf(TEXTE.verwaltung.datei.pruefen).click();
    fixture.detectChanges();
    expect(dateiFeld.disabled).toBe(true);

    await waehlen('{"b":2}');
    spaet.next(
      antwort({ basisVersion: 7, aktuelleVersion: 7, gueltig: true, befunde: [], aenderungen: [] }),
    );
    spaet.complete();
    fixture.detectChanges();

    expect(
      element.querySelector('#konfigurationsdatei [role=status]')?.textContent ?? '',
    ).toContain(TEXTE.verwaltung.datei.dateiBereit);
    expect(
      element.querySelector('#konfigurationsdatei .befund, #konfigurationsdatei table'),
    ).toBeNull();
  });
});
