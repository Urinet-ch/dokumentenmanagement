import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Observable, of, switchMap, throwError, timer } from 'rxjs';
import { Dokument, DokumentAenderung, Dokumentart, Kontakt } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { Rolle, darf } from '../gemeinsam/anmeldung/rechte';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { DokumentPort } from './dokument-port';
import { MetadatenFormular } from './metadaten-formular';
import {
  DokumentKlassifikationen,
  DokumentKlassifikationenService,
  LEERE_DOKUMENT_KLASSIFIKATIONEN,
} from './klassifikationen';

const T = TEXTE.dokument.bearbeiten;

const ARTEN: Dokumentart[] = [
  {
    code: 'BEHOERDE',
    name: 'Behördenschreiben',
    gruppen: [],
    pflichtfelder: ['titel', 'datum'],
    zusatzSchema: {
      type: 'object',
      properties: { aktenzeichen: { type: 'string' }, frist: { type: 'string', format: 'date' } },
    },
    vertraulichkeit: 'NORMAL',
    gesetzlichePflicht: false,
    aktiv: true,
    selbstAusgestellt: false,
    belegnummerMuster: [],
    kiVorschlag: true,
    kiFelder: [],
    reihenfolge: 0,
  },
  {
    code: 'QUITTUNG',
    name: 'Quittung',
    gruppen: ['finanz'],
    pflichtfelder: ['titel', 'datum', 'betrag'],
    zusatzSchema: {},
    vertraulichkeit: 'INTERN',
    gesetzlichePflicht: true,
    aktiv: true,
    selbstAusgestellt: false,
    belegnummerMuster: [],
    kiVorschlag: true,
    kiFelder: [],
    reihenfolge: 0,
  },
  {
    code: 'BULLETIN',
    name: 'Bulletin',
    gruppen: [],
    pflichtfelder: ['titel', 'datum', 'zusatz.verband'],
    zusatzSchema: {
      type: 'object',
      properties: {
        zugriff: {
          type: 'string',
          enum: ['oeffentlich', 'mitglieder', 'vorstand'],
          default: 'mitglieder',
        },
        reihe: { type: 'string' },
        ausgabe: { type: 'string' },
        jahr: { type: 'integer' },
        fachgebiet: { type: 'string' },
        verband: {
          type: 'array',
          items: { type: 'string', enum: ['vhf', 'gsk'] },
          minItems: 1,
          uniqueItems: true,
        },
        veroeffentlicht: { type: 'boolean', default: false },
      },
    },
    vertraulichkeit: 'NORMAL',
    gesetzlichePflicht: false,
    aktiv: true,
    selbstAusgestellt: false,
    belegnummerMuster: [],
    kiVorschlag: true,
    kiFelder: [],
    reihenfolge: 0,
  },
];

const DOKUMENT: Dokument = {
  id: 'd1',
  art: 'BEHOERDE',
  titel: 'Brief Gemeinde',
  datum: '2026-11-08',
  eingang: '2026-11-08T08:00:00Z',
  quelle: 'UPLOAD',
  tags: [],
  vertraulichkeit: 'NORMAL',
  status: 'ARCHIVIERT',
  fristAbgelaufen: false,
  geschaeftsjahr: 2026,
  zusatz: { aktenzeichen: 'AZ-1' },
  version: 4,
  warnungen: [],
  pdfaFehlt: false,
  unsicher: [],
  versionen: [],
  klassifikationen: {},
  klassifikationenUngueltig: [],
  seitenvermerke: [],
};

class Attrappe extends DokumentPort {
  antwort: Observable<Dokument> = of(DOKUMENT);
  aufrufe: { id: string; version: number; aenderung: DokumentAenderung }[] = [];
  lesen = () => of(DOKUMENT);
  dokumentarten = () => of(ARTEN);
  adresse = () => throwError(() => new Error('nicht erwartet'));
  vorschau = () => throwError(() => new Error('nicht erwartet'));
  kontakte = (): Observable<Kontakt[]> => of([]);
  aendern(id: string, version: number, aenderung: DokumentAenderung): Observable<Dokument> {
    this.aufrufe.push({ id, version, aenderung });
    return this.antwort;
  }
}

describe('MetadatenFormular (Req 10.1)', () => {
  let fixture: ComponentFixture<MetadatenFormular>;
  let port: Attrappe;
  let element: HTMLElement;
  let rolle: Rolle;

  async function oeffnen(
    dokument: Dokument = DOKUMENT,
    klassifikationen: DokumentKlassifikationen = LEERE_DOKUMENT_KLASSIFIKATIONEN,
  ) {
    TestBed.configureTestingModule({
      imports: [MetadatenFormular],
      providers: [
        { provide: DokumentPort, useValue: port },
        {
          provide: DokumentKlassifikationenService,
          useValue: { fuerArt: () => of(klassifikationen) },
        },
        {
          provide: AnmeldungService,
          useValue: { darf: (a: Parameters<typeof darf>[1]) => darf(rolle, a) },
        },
      ],
    });
    fixture = TestBed.createComponent(MetadatenFormular);
    fixture.componentRef.setInput('dokument', dokument);
    fixture.componentRef.setInput('arten', ARTEN);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  beforeEach(() => {
    port = new Attrappe();
    rolle = 'inhaber';
  });

  function eingeben(selektor: string, wert: string) {
    const feld = element.querySelector<HTMLInputElement | HTMLTextAreaElement | HTMLSelectElement>(
      selektor,
    )!;
    feld.value = wert;
    feld.dispatchEvent(new Event(feld instanceof HTMLSelectElement ? 'change' : 'input'));
  }

  async function speichern() {
    element.querySelector<HTMLButtonElement>('[data-test=speichern]')!.click();
    await fixture.whenStable();
  }

  const fehler = () => element.querySelector('[data-test=formular-fehler]')?.textContent?.trim();

  it('zeigt Zusatzfelder aus dem Schema und ohne Finanzgruppe keine Finanzangaben', async () => {
    await oeffnen();
    expect(element.querySelector<HTMLInputElement>('#bearbeiten-zusatz-aktenzeichen')!.value).toBe(
      'AZ-1',
    );
    expect(element.querySelector<HTMLInputElement>('#bearbeiten-zusatz-frist')!.type).toBe('date');
    expect(element.querySelector('[data-test=finanz]')).toBeNull();
    expect(element.querySelector('#bearbeiten-grund')!.getAttribute('aria-required')).toBe('true');
  });

  it('bearbeitet Klassifikationswerte und sendet sie im Patch', async () => {
    const daten: DokumentKlassifikationen = {
      alle: [
        {
          code: 'fachgebiet',
          name: 'Fachgebiet',
          aktiv: true,
          mehrfach: false,
          kiVorschlag: false,
          werte: [
            { code: 'technik', name: 'Technik', aktiv: true },
            { code: 'recht', name: 'Recht', aktiv: true },
          ],
        },
      ],
      art: [
        {
          code: 'fachgebiet',
          name: 'Fachgebiet',
          aktiv: true,
          mehrfach: false,
          kiVorschlag: false,
          pflicht: true,
          standardWert: null,
          werte: [
            { code: 'technik', name: 'Technik', aktiv: true },
            { code: 'recht', name: 'Recht', aktiv: true },
          ],
        },
      ],
    };
    await oeffnen({ ...DOKUMENT, klassifikationen: { fachgebiet: ['technik'] } }, daten);
    eingeben('#bearbeiten-klassifikationen-fachgebiet', 'recht');
    eingeben('#bearbeiten-grund', 'Klassifikation korrigiert');
    await speichern();

    expect(port.aufrufe).toHaveLength(1);
    expect(port.aufrufe[0].aenderung.klassifikationen).toEqual({ fachgebiet: ['recht'] });
  });

  it('zeigt nach einem Artwechsel die Finanzangaben der neuen Art', async () => {
    await oeffnen();
    eingeben('#bearbeiten-art', 'QUITTUNG');
    await fixture.whenStable();
    expect(element.querySelector('[data-test=finanz]')).not.toBeNull();
    expect(element.querySelector('#bearbeiten-zusatz-aktenzeichen')).toBeNull();
  });

  it('zeigt Zugriffsstufe und Zusatzfelder, Veröffentlichung aber erst nach Archivierung', async () => {
    const bulletin = {
      ...DOKUMENT,
      art: 'BULLETIN',
      status: 'EINGANGSKORB' as const,
      zusatz: { zugriff: 'mitglieder', veroeffentlicht: false },
    };
    await oeffnen(bulletin);
    expect(element.querySelector('label[for="bearbeiten-zusatz-zugriff"]')?.textContent).toContain(
      'Zugriffsstufe',
    );
    expect(
      element.querySelector('#bearbeiten-zusatz-zugriff option[value="mitglieder"]')?.textContent,
    ).toContain('Mitglieder');
    expect(element.querySelector('#bearbeiten-zusatz-veroeffentlicht')).toBeNull();

    TestBed.resetTestingModule();
    await oeffnen({ ...bulletin, status: 'ARCHIVIERT' });
    expect(
      element.querySelector('label[for="bearbeiten-zusatz-veroeffentlicht"]')?.textContent,
    ).toContain('Veröffentlicht');
    expect(element.querySelector('#bearbeiten-zusatz-veroeffentlicht')).not.toBeNull();
  });

  it.each([
    { vorher: false, wert: 'true', grund: 'Veröffentlichung aktiviert' },
    { vorher: true, wert: 'false', grund: 'Veröffentlichung zurückgezogen' },
  ])(
    'veröffentlicht oder zieht eine archivierte Publikation zurück',
    async ({ vorher, wert, grund }) => {
      await oeffnen({
        ...DOKUMENT,
        art: 'BULLETIN',
        zusatz: { zugriff: 'mitglieder', verband: ['vhf'], veroeffentlicht: vorher },
      });
      eingeben('#bearbeiten-zusatz-veroeffentlicht', wert);
      eingeben('#bearbeiten-grund', grund);
      await speichern();

      expect(port.aufrufe).toHaveLength(1);
      expect(port.aufrufe[0].aenderung.zusatz).toEqual({
        zugriff: 'mitglieder',
        verband: ['vhf'],
        veroeffentlicht: wert === 'true',
      });
      expect(port.aufrufe[0].aenderung.grund).toBe(grund);
    },
  );

  it('sucht nach dem Entfernen eines Partners mit demselben Begriff erneut', async () => {
    await oeffnen({ ...DOKUMENT, partnerId: 'p1', partnerName: 'Testverein' });
    const abrufe: string[] = [];
    port.kontakte = (q?: string) => {
      abrufe.push(q ?? '');
      return of([{ id: 'p2', name: 'Müller' }] as Kontakt[]);
    };
    element.querySelector<HTMLButtonElement>('[data-test=partner-gewaehlt]')!.click();
    await fixture.whenStable();
    vi.useFakeTimers();
    try {
      for (let i = 0; i < 2; i++) {
        eingeben('[data-test=partner-suche]', 'Mül');
        await vi.advanceTimersByTimeAsync(300);
        fixture.detectChanges();
        expect(element.querySelector('[data-test=partner-treffer]')).not.toBeNull();
        if (i === 0) {
          element.querySelector<HTMLButtonElement>('[data-test=partner-treffer] button')!.click();
          fixture.detectChanges();
          element.querySelector<HTMLButtonElement>('[data-test=partner-gewaehlt]')!.click();
          fixture.detectChanges();
        }
      }
    } finally {
      vi.useRealTimers();
    }
    expect(abrufe).toEqual(['Mül', 'Mül']);
  });

  it('zeigt nach Wählen bei laufender Suche und Entfernen keine veraltete Trefferliste (Review #106)', async () => {
    await oeffnen();
    const abrufe: string[] = [];
    port.kontakte = (q?: string) => {
      abrufe.push(q ?? '');
      return of([{ id: 'p2', name: 'Müller' }] as Kontakt[]);
    };
    vi.useFakeTimers();
    try {
      eingeben('[data-test=partner-suche]', 'Mü');
      await vi.advanceTimersByTimeAsync(400);
      fixture.detectChanges();
      eingeben('[data-test=partner-suche]', 'Mül');
      element.querySelector<HTMLButtonElement>('[data-test=partner-treffer] button')!.click();
      fixture.detectChanges();
      await vi.advanceTimersByTimeAsync(400);
      element.querySelector<HTMLButtonElement>('[data-test=partner-gewaehlt]')!.click();
      fixture.detectChanges();
      await vi.advanceTimersByTimeAsync(400);
      fixture.detectChanges();
    } finally {
      vi.useRealTimers();
    }
    expect(abrufe).toEqual(['Mü']);
    expect(element.querySelector('[data-test=partner-treffer]')).toBeNull();
  });

  it('zeigt nach Wählen und Entfernen keine Antwort eines noch laufenden Abrufs (Review #107)', async () => {
    await oeffnen();
    const abrufe: string[] = [];
    port.kontakte = (q?: string) => {
      abrufe.push(q ?? '');
      const liste = of([{ id: 'p2', name: 'Müller' }] as Kontakt[]);
      return q === 'Mül' ? timer(200).pipe(switchMap(() => liste)) : liste;
    };
    vi.useFakeTimers();
    try {
      eingeben('[data-test=partner-suche]', 'Mü');
      await vi.advanceTimersByTimeAsync(400);
      fixture.detectChanges();
      eingeben('[data-test=partner-suche]', 'Mül');
      await vi.advanceTimersByTimeAsync(350);
      expect(abrufe).toEqual(['Mü', 'Mül']);
      element.querySelector<HTMLButtonElement>('[data-test=partner-treffer] button')!.click();
      fixture.detectChanges();
      await vi.advanceTimersByTimeAsync(100);
      element.querySelector<HTMLButtonElement>('[data-test=partner-gewaehlt]')!.click();
      fixture.detectChanges();
      await vi.advanceTimersByTimeAsync(150);
      fixture.detectChanges();
      expect(element.querySelector('[data-test=partner-treffer]')).toBeNull();
      await vi.advanceTimersByTimeAsync(1000);
      fixture.detectChanges();
    } finally {
      vi.useRealTimers();
    }
    expect(element.querySelector('[data-test=partner-treffer]')).toBeNull();
  });

  it('sendet ohne Grund nichts und markiert das Feld', async () => {
    await oeffnen();
    eingeben('#bearbeiten-titel', 'Brief Gemeinde Seedorf');
    await speichern();
    expect(port.aufrufe).toEqual([]);
    expect(fehler()).toBe(T.grundFehlt);
    expect(element.querySelector('#bearbeiten-grund')!.getAttribute('aria-invalid')).toBe('true');
  });

  describe('Listenfeld (Array)', () => {
    const BULLETIN = { ...DOKUMENT, art: 'BULLETIN', zusatz: { verband: ['vhf'] } };
    const box = (wert: string) =>
      element.querySelector<HTMLInputElement>(`[data-test=listenfeld] input[value=${wert}]`)!;

    it('zeigt die Auswahl und sendet geänderte Werte als Array', async () => {
      await oeffnen(BULLETIN);
      expect(box('vhf').checked).toBe(true);
      expect(box('gsk').checked).toBe(false);
      box('gsk').click();
      eingeben('#bearbeiten-grund', 'Verband ergänzt');
      await speichern();
      expect(port.aufrufe[0].aenderung).toEqual({
        zusatz: { verband: ['vhf', 'gsk'] },
        grund: 'Verband ergänzt',
      });
    });

    it('lässt ein leeres Pflichtfeld nicht zu und markiert es', async () => {
      await oeffnen(BULLETIN);
      box('vhf').click();
      eingeben('#bearbeiten-grund', 'Verband entfernt');
      await speichern();
      expect(port.aufrufe).toEqual([]);
      expect(box('gsk').getAttribute('aria-invalid')).toBe('true');
    });
  });

  it('speichert die Änderung mit Grund und der geladenen Version', async () => {
    await oeffnen();
    const gespeichert: Dokument[] = [];
    fixture.componentInstance.gespeichert.subscribe((d) => gespeichert.push(d));
    eingeben('#bearbeiten-titel', 'Brief Gemeinde Seedorf');
    eingeben('#bearbeiten-zusatz-frist', '2026-12-01');
    eingeben('#bearbeiten-grund', 'Frist ergänzt');
    await speichern();
    expect(port.aufrufe).toEqual([
      {
        id: 'd1',
        version: 4,
        aenderung: {
          titel: 'Brief Gemeinde Seedorf',
          zusatz: { aktenzeichen: 'AZ-1', frist: '2026-12-01' },
          grund: 'Frist ergänzt',
        },
      },
    ]);
    expect(gespeichert).toEqual([DOKUMENT]);
  });

  it('meldet eine abgelaufene Sitzung beim Speichern verständlich und sendet nicht erneut', async () => {
    port.antwort = throwError(() => new HttpErrorResponse({ status: 401 }));
    await oeffnen();
    eingeben('#bearbeiten-titel', 'Testtitel');
    eingeben('#bearbeiten-grund', 'Korrekturgrund');

    await speichern();

    expect(port.aufrufe).toHaveLength(1);
    expect(fehler()).toBe(TEXTE.eingangskorb.fehlerSitzung);
    expect(element.querySelector<HTMLInputElement>('#bearbeiten-titel')!.value).toBe('Testtitel');
    expect(element.querySelector<HTMLInputElement>('#bearbeiten-grund')!.value).toBe(
      'Korrekturgrund',
    );
  });

  it('belegt den Titel nie mit dem Dateinamen vor und sendet ihn nicht (Req 14.10)', async () => {
    await oeffnen({ ...DOKUMENT, titel: null, dateiname: 'Scan_Brief.pdf' });
    expect(element.querySelector<HTMLInputElement>('#bearbeiten-titel')!.value).toBe('');
    eingeben('#bearbeiten-datum', '2026-11-09');
    eingeben('#bearbeiten-grund', 'Datum korrigiert');
    await speichern();
    expect(port.aufrufe.length).toBe(1);
    expect(port.aufrufe[0].aenderung).not.toHaveProperty('titel');
    expect(JSON.stringify(port.aufrufe[0].aenderung)).not.toContain('Scan_Brief');
  });

  it('zeigt die Vertraulichkeit nur mit A8', async () => {
    rolle = 'mitarbeiter';
    await oeffnen();
    expect(element.querySelector('#bearbeiten-vertraulichkeit')).toBeNull();
    TestBed.resetTestingModule();
    rolle = 'inhaber';
    await oeffnen();
    expect(element.querySelector('#bearbeiten-vertraulichkeit')).not.toBeNull();
  });

  it('markiert fehlende Pflichtfelder aus der Antwort des Archivs', async () => {
    port.antwort = throwError(
      () =>
        new HttpErrorResponse({
          status: 422,
          error: { fehlercode: 'PFLICHTFELD_FEHLT', felder: ['datum', 'zusatz.frist'] },
        }),
    );
    await oeffnen();
    eingeben('#bearbeiten-datum', '');
    eingeben('#bearbeiten-grund', 'Datum unklar');
    await speichern();
    expect(fehler()).toBe(
      T.fehlerPflichtfelder(`Belegdatum, ${TEXTE.eingangskorb.zusatzFeld('frist')}`),
    );
    expect(element.querySelector('#bearbeiten-datum')!.getAttribute('aria-invalid')).toBe('true');
    expect(element.querySelector<HTMLInputElement>('#bearbeiten-datum')!.value).toBe('');
    expect(element.querySelector('#bearbeiten-zusatz-frist')!.getAttribute('aria-invalid')).toBe(
      'true',
    );
  });

  it('markiert ein Geschäftsjahr ausserhalb der API-Grenzen und behält die Eingabe', async () => {
    await oeffnen();
    eingeben('#bearbeiten-geschaeftsjahr', '1899');
    eingeben('#bearbeiten-grund', 'Jahr korrigieren');
    await speichern();

    const jahr = element.querySelector<HTMLInputElement>('#bearbeiten-geschaeftsjahr')!;
    expect(port.aufrufe).toEqual([]);
    expect(jahr.getAttribute('aria-invalid')).toBe('true');
    expect(jahr.getAttribute('aria-describedby')).toBe('formular-fehler');
    expect(jahr.value).toBe('1899');
    expect(fehler()).toContain(T.feld['geschaeftsjahr']);
  });

  it('meldet einen Konflikt (412) an die Ansicht, damit sie neu lädt', async () => {
    port.antwort = throwError(
      () => new HttpErrorResponse({ status: 412, error: { fehlercode: 'VERSION_KONFLIKT' } }),
    );
    await oeffnen();
    const veraltet: string[] = [];
    fixture.componentInstance.veraltet.subscribe((m) => veraltet.push(m));
    eingeben('#bearbeiten-titel', 'Neu');
    eingeben('#bearbeiten-grund', 'Korrektur');
    await speichern();
    expect(veraltet).toEqual([T.fehlercode['VERSION_KONFLIKT']]);
  });

  it('meldet 403 ohne Recht verständlich', async () => {
    port.antwort = throwError(
      () => new HttpErrorResponse({ status: 403, error: { fehlercode: 'ZUGRIFF_VERWEIGERT' } }),
    );
    await oeffnen();
    eingeben('#bearbeiten-titel', 'Neu');
    eingeben('#bearbeiten-grund', 'Korrektur');
    await speichern();
    expect(fehler()).toBe(T.fehlercode['NICHT_ERLAUBT']);
  });
});
