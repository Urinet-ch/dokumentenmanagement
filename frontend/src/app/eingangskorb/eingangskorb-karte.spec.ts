import { HttpHeaders, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { Dokument, Dokumentart, provideApi } from '../gemeinsam/api';
import {
  AnmeldungService,
  Benutzer,
  FENSTER,
  Sitzungszustand,
} from '../gemeinsam/anmeldung/anmeldung.service';
import { Rolle, Aktion, darf } from '../gemeinsam/anmeldung/rechte';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import {
  DokumentKlassifikationen,
  DokumentKlassifikationenService,
  LEERE_DOKUMENT_KLASSIFIKATIONEN,
} from '../dokument/klassifikationen';
import { EingangskorbKarte } from './eingangskorb-karte';
import { feldName } from './entwurf';
import { EingangskorbEntwurfSpeicher } from './entwurf-speicher';

const T = TEXTE.eingangskorb;

function dokument(angaben: Partial<Dokument> = {}): Dokument {
  return {
    id: 'd1',
    eingang: '2026-11-08T09:30:00Z',
    quelle: 'UPLOAD',
    tags: [],
    vertraulichkeit: 'PERSONAL',
    status: 'EINGANGSKORB',
    fristAbgelaufen: false,
    version: 3,
    warnungen: [],
    pdfaFehlt: false,
    unsicher: [],
    versionen: [],
    klassifikationen: {},
    klassifikationenUngueltig: [],
    seitenvermerke: [],
    ...angaben,
  };
}

const ARTEN: Dokumentart[] = [
  {
    code: 'LIEFERANTENRECHNUNG',
    name: 'Lieferantenrechnung',
    gruppen: ['finanz'],
    pflichtfelder: ['datum', 'partner', 'betrag'],
    zusatzSchema: {},
    vertraulichkeit: 'NORMAL',
    gesetzlichePflicht: true,
    aktiv: true,
    selbstAusgestellt: false,
    belegnummerMuster: [],
    kiVorschlag: true,
    kiFelder: [],
    reihenfolge: 0,
  },
  {
    code: 'LOHNABRECHNUNG',
    name: 'Lohnabrechnung',
    gruppen: [],
    pflichtfelder: ['datum', 'zusatz.periode'],
    zusatzSchema: {},
    vertraulichkeit: 'PERSONAL',
    gesetzlichePflicht: true,
    aktiv: true,
    selbstAusgestellt: true,
    belegnummerMuster: [],
    kiVorschlag: true,
    kiFelder: [],
    reihenfolge: 0,
  },
];

const VHF_ART: Dokumentart = {
  code: 'BULLETIN',
  name: 'Bulletin',
  gruppen: [],
  pflichtfelder: [
    'zusatz.reihe',
    'zusatz.ausgabe',
    'zusatz.jahr',
    'zusatz.fachgebiet',
    'zusatz.zugriff',
    'zusatz.veroeffentlicht',
  ],
  zusatzSchema: {
    type: 'object',
    properties: {
      reihe: { type: 'string' },
      ausgabe: { type: 'string' },
      jahr: { type: 'integer' },
      fachgebiet: { type: 'string', enum: ['Bad', 'Eis', 'Technik', 'Recht', 'Allgemein'] },
      zugriff: {
        type: 'string',
        enum: ['oeffentlich', 'mitglieder', 'vorstand'],
        default: 'mitglieder',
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
};

const ZAHL_ART: Dokumentart = {
  ...VHF_ART,
  code: 'ZAHLEN',
  name: 'Zahlen',
  pflichtfelder: ['zusatz.dezimal', 'zusatz.anzahl'],
  zusatzSchema: {
    type: 'object',
    properties: {
      dezimal: { type: 'number' },
      anzahl: { type: 'integer' },
    },
  },
};

const LIST_ART: Dokumentart = {
  ...VHF_ART,
  code: 'LIST',
  name: 'Liste',
  pflichtfelder: [],
  zusatzSchema: {
    type: 'object',
    properties: {
      stichworte: { type: 'array', items: { type: 'string' } },
    },
  },
};

class SpeicherAttrappe implements Storage {
  private readonly werte = new Map<string, string>();
  fehler = false;
  voll = false;

  get length(): number {
    this.pruefen();
    return this.werte.size;
  }

  clear(): void {
    this.pruefen();
    this.werte.clear();
  }

  getItem(schluessel: string): string | null {
    this.pruefen();
    return this.werte.get(schluessel) ?? null;
  }

  key(index: number): string | null {
    this.pruefen();
    return [...this.werte.keys()][index] ?? null;
  }

  removeItem(schluessel: string): void {
    this.pruefen();
    this.werte.delete(schluessel);
  }

  setItem(schluessel: string, wert: string): void {
    this.pruefen();
    if (this.voll) {
      throw new DOMException('Storage ist voll', 'QuotaExceededError');
    }
    this.werte.set(schluessel, String(wert));
  }

  private pruefen(): void {
    if (this.fehler) {
      throw new DOMException('Storage ist nicht verfügbar', 'SecurityError');
    }
  }
}

describe('EingangskorbKarte (Req 8.1, 8.5, 8.7, 8.10)', () => {
  let fixture: ComponentFixture<EingangskorbKarte>;
  let element: HTMLElement;
  let http: HttpTestingController;
  let erledigt: string[];
  let veraltet: string[];
  let benutzer: ReturnType<typeof signal<Benutzer | null>>;
  let zustand: ReturnType<typeof signal<Sitzungszustand>>;
  let speicher: SpeicherAttrappe;

  async function zeigen(
    d: Dokument,
    rolle: Rolle = 'inhaber',
    arten: Dokumentart[] = ARTEN,
    klassifikationen: Record<string, DokumentKlassifikationen | null> = {},
    kiFreigegeben = true,
  ) {
    benutzer = signal<Benutzer | null>({ id: 'u-1', name: 'Test', mandant: 'urinet', rolle });
    zustand = signal<Sitzungszustand>('angemeldet');
    speicher = new SpeicherAttrappe();
    TestBed.configureTestingModule({
      imports: [EingangskorbKarte],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideApi(''),
        {
          provide: AnmeldungService,
          useValue: {
            darf: (a: Aktion) => darf(rolle, a),
            benutzer: benutzer.asReadonly(),
            zustand: zustand.asReadonly(),
          },
        },
        {
          provide: FENSTER,
          useValue: {
            location: { origin: 'https://test.invalid', assign: vi.fn() },
            sessionStorage: speicher,
          },
        },
        {
          provide: DokumentKlassifikationenService,
          useValue: {
            fuerArt: (code: string) =>
              klassifikationen[code] === null
                ? throwError(() => new Error('Nicht verfügbar'))
                : of(klassifikationen[code] ?? LEERE_DOKUMENT_KLASSIFIKATIONEN),
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    await montieren(d, arten, kiFreigegeben);
  }

  async function montieren(
    d: Dokument,
    arten: Dokumentart[] = ARTEN,
    kiFreigegeben = true,
  ) {
    fixture = TestBed.createComponent(EingangskorbKarte);
    fixture.componentRef.setInput('dokument', d);
    fixture.componentRef.setInput('arten', new Map(arten.map((a) => [a.code, a])));
    fixture.componentRef.setInput('kiFreigegeben', kiFreigegeben);
    erledigt = [];
    veraltet = [];
    fixture.componentInstance.erledigt.subscribe((m) => erledigt.push(m));
    fixture.componentInstance.veraltet.subscribe((m) => veraltet.push(m));
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  afterEach(() => {
    try {
      http
        .match((anfrage) => anfrage.url === '/api/v1/dubletten')
        .forEach((anfrage) => {
          if (!anfrage.cancelled) anfrage.flush([]);
        });
      http.verify();
    } finally {
      vi.restoreAllMocks();
    }
  });

  const knoepfe = () => [...element.querySelectorAll('button')].map((b) => b.textContent?.trim());

  async function klicken(text: string) {
    const knopf = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => b.textContent?.trim() === text,
    );
    if (!knopf) {
      throw new Error(`Knopf «${text}» fehlt`);
    }
    knopf.click();
    await fixture.whenStable();
  }

  async function antworten(
    url: string,
    body: Parameters<ReturnType<HttpTestingController['expectOne']>['flush']>[0],
    status = 200,
    statusText = 'OK',
    headers?: HttpHeaders,
  ) {
    const patches = http.match({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
    for (const patch of patches) {
      patch.flush(dokument({ version: 4 }));
      await fixture.whenStable();
    }
    const anfrage = http.expectOne(url);
    anfrage.flush(body, { status, statusText, headers });
    await fixture.whenStable();
    return anfrage.request;
  }

  const MIT_VORSCHLAG = dokument({
    projekt: 'P-1',
    personBenutzer: 'u-1',
    geschaeftsjahr: 2026,
    vorschlag: {
      art: 'LIEFERANTENRECHNUNG',
      titel: 'Rechnung Muster AG',
      datum: '2026-11-02',
      partnerName: 'Muster AG',
      betrag: 1234.5,
      waehrung: 'CHF',
      vertraulichkeit: null,
    },
    unsicher: ['betrag'],
  });

  it('begrenzt den Titel im Bestätigungsformular auf die API-Höchstlänge', async () => {
    await zeigen(dokument());
    await klicken(T.aendern);
    expect(element.querySelector<HTMLInputElement>('#d1-titel')?.maxLength).toBe(500);
  });

  it('bietet bei OHNE_ERGEBNIS das Zurücksetzen mit A10 an', async () => {
    await zeigen(
      dokument({ vertraulichkeit: 'NORMAL', lokalerKlassifizierungszustand: 'OHNE_ERGEBNIS' }),
      'inhaber',
    );
    expect(knoepfe()).toContain(T.lokaleKlassifizierungZuruecksetzen);

    await klicken(T.lokaleKlassifizierungZuruecksetzen);
    const anfrage = http.expectOne({
      method: 'POST',
      url: '/api/v1/eingangskorb/d1/lokale-klassifizierung-zuruecksetzen',
    });
    anfrage.flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    expect(erledigt).toEqual([T.lokaleKlassifizierungZurueckgesetzt(T.ohneTitel)]);
  });

  it('bietet das Zurücksetzen der Geschäftsstelle mit A10 an', async () => {
    await zeigen(
      dokument({ vertraulichkeit: 'NORMAL', lokalerKlassifizierungszustand: 'OHNE_ERGEBNIS' }),
      'geschaeftsstelle',
    );
    expect(knoepfe()).toContain(T.lokaleKlassifizierungZuruecksetzen);
  });

  it('bietet das Zurücksetzen einem Treuhänder nicht an', async () => {
    await zeigen(
      dokument({ vertraulichkeit: 'NORMAL', lokalerKlassifizierungszustand: 'OHNE_ERGEBNIS' }),
      'treuhaender',
    );
    expect(knoepfe()).not.toContain(T.lokaleKlassifizierungZuruecksetzen);
  });

  it('bietet das Zurücksetzen während einer Online-Anforderung nicht an', async () => {
    await zeigen(
      dokument({
        vertraulichkeit: 'NORMAL',
        lokalerKlassifizierungszustand: 'ONLINE_ANGEFORDERT',
      }),
      'inhaber',
    );

    expect(knoepfe()).not.toContain(T.lokaleKlassifizierungZuruecksetzen);
  });

  it('zeigt einen sichtbaren Dublettentreffer direkt auf der Eingangskorbkarte', async () => {
    await zeigen(MIT_VORSCHLAG);
    http
      .expectOne('/api/v1/dubletten?dokumentId=d1')
      .flush([{ id: 't1', dokumentId: 'd1', kandidatId: 'd2', stufe: 'SICHER' }]);
    http.expectOne('/api/v1/dokumente/d2').flush(dokument({ id: 'd2', titel: 'Testkopie' }));
    await fixture.whenStable();
    expect(element.querySelector('app-dubletten-vergleich')?.textContent).toContain('Testkopie');
    expect(element.querySelector('app-dubletten-vergleich')?.textContent).toContain('sicher');
  });

  it('bietet während der Bearbeitung keinen Dublettenentscheid an, der den Entwurf verlieren würde', async () => {
    await zeigen(MIT_VORSCHLAG);
    http.expectOne('/api/v1/dubletten?dokumentId=d1').flush([
      {
        id: 't1',
        dokumentId: 'd1',
        kandidatId: 'd2',
        entscheidDokumentId: 'd1',
        entscheidKandidatId: 'd2',
      },
    ]);
    http.expectOne('/api/v1/dokumente/d2').flush(dokument({ id: 'd2', titel: 'Testkopie' }));
    await fixture.whenStable();
    expect(element.querySelector('app-dubletten-vergleich select')).not.toBeNull();
    await klicken('Angaben ändern');
    expect(element.querySelector('app-dubletten-vergleich select')).toBeNull();
  });

  it('zeigt die QR-Herkunft nur beim unveränderten Vorschlagswert', async () => {
    await zeigen(
      dokument({
        vorschlag: {
          art: 'LIEFERANTENRECHNUNG',
          betrag: 12.5,
          belegnummer: 'R-77',
          datum: '2026-11-02',
          herkunft: { betrag: 'QR', belegnummer: 'QR_S1', datum: 'QR_S1', faelligkeit: 'QR' },
        },
      }),
    );
    const uebersicht = () => element.querySelector('[data-feld="betrag"] [data-test=qr-herkunft]');
    expect(uebersicht()).not.toBeNull();
    expect(uebersicht()?.textContent).toContain(T.qr.herkunft);
    await klicken(T.aendern);
    const betrag = element.querySelector<HTMLInputElement>('#d1-betrag')!;
    const pille = () => betrag.closest('.feld')?.querySelector('[data-test=qr-herkunft]');
    const datum = element.querySelector<HTMLInputElement>('#d1-datum')!;
    const datumPille = () => datum.closest('.feld')?.querySelector('[data-test=qr-herkunft]');
    expect(pille()).not.toBeNull();
    expect(datumPille()).not.toBeNull();
    expect(
      element
        .querySelector('#d1-faelligkeit')
        ?.closest('.feld')
        ?.querySelector('[data-test=qr-herkunft]'),
    ).toBeNull();
    datum.value = '2026-11-03';
    datum.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(datumPille()).toBeNull();
    datum.value = '2026-11-02';
    datum.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(datumPille()).not.toBeNull();
    betrag.value = '15.00';
    betrag.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(pille()).toBeNull();
    expect(uebersicht()).toBeNull();
    expect(
      element.querySelector('[data-feld="belegnummer"] [data-test=qr-herkunft]'),
    ).not.toBeNull();
    betrag.value = '12.5';
    betrag.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(pille()).not.toBeNull();
    expect(uebersicht()).not.toBeNull();
  });

  it('zeigt keine QR-Herkunft für einen abweichenden gespeicherten Wert', async () => {
    await zeigen(
      dokument({
        finanz: { betrag: 20, waehrung: 'CHF' },
        vorschlag: { art: 'LIEFERANTENRECHNUNG', betrag: 12.5, herkunft: { betrag: 'QR' } },
      }),
    );
    expect(element.querySelector('[data-feld="betrag"] [data-test=qr-herkunft]')).toBeNull();
    await klicken(T.aendern);
    expect(
      element
        .querySelector('#d1-betrag')
        ?.closest('.feld')
        ?.querySelector('[data-test=qr-herkunft]'),
    ).toBeNull();
  });

  it('behält die QR-Herkunft bei gleichwertigen Betragsschreibweisen', async () => {
    await zeigen(
      dokument({
        vorschlag: { art: 'LIEFERANTENRECHNUNG', betrag: 12.5, herkunft: { betrag: 'QR' } },
      }),
    );
    await klicken(T.aendern);
    const betrag = element.querySelector<HTMLInputElement>('#d1-betrag')!;
    betrag.value = '12.50';
    betrag.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(betrag.closest('.feld')?.querySelector('[data-test=qr-herkunft]')).not.toBeNull();
    betrag.value = '12.51';
    betrag.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(betrag.closest('.feld')?.querySelector('[data-test=qr-herkunft]')).toBeNull();
  });

  it('behält die QR-Herkunft beim Betrag mit geradem oder typografischem Tausenderapostroph', async () => {
    await zeigen(
      dokument({
        vorschlag: { art: 'LIEFERANTENRECHNUNG', betrag: 1234.5, herkunft: { betrag: 'QR' } },
      }),
    );
    await klicken(T.aendern);
    const betrag = element.querySelector<HTMLInputElement>('#d1-betrag')!;
    for (const [wert, ausQr] of [["1'234,50", true], ['1’234,51', false], ['1’234,50', true]] as const) {
      betrag.value = wert;
      betrag.dispatchEvent(new Event('input'));
      await fixture.whenStable();
      expect(betrag.closest('.feld')?.querySelector('[data-test=qr-herkunft]') !== null, wert).toBe(ausQr);
    }
  });

  it('kennzeichnet auch einen nicht zugeordneten Partner-Vorschlag aus QR', async () => {
    await zeigen(
      dokument({
        vorschlag: {
          art: 'LIEFERANTENRECHNUNG',
          partnerName: 'Testkontakt',
          herkunft: { partnerName: 'QR' },
        },
      }),
    );
    expect(
      element.querySelector('[data-test=partner-vorschlag] [data-test=qr-herkunft]'),
    ).not.toBeNull();
    await klicken(T.aendern);
    expect(element.querySelector('#d1-partner-vorschlag [data-test=qr-herkunft]')).not.toBeNull();
  });

  it('nennt mehrere gültige Codes', async () => {
    await zeigen(
      dokument({
        vorschlag: { qr: { gueltig: true, grund: 'QR_MEHRERE', anzahl: 2 } },
      }),
    );
    expect(element.querySelector('[data-test=qr-hinweis]')?.textContent).toContain(T.qr.mehrere(2));
  });

  it('nennt mehrere Codes auch bei einem ungültigen massgebenden Code', async () => {
    await zeigen(
      dokument({
        vorschlag: {
          qr: { gueltig: false, grund: 'QR_KONTO', anzahl: 3 },
          qrReferenz: 'SYNTH-REFERENZ',
        },
      }),
    );
    const hinweis = element.querySelector('[data-test=qr-hinweis]');
    expect(hinweis?.getAttribute('role')).toBe('status');
    expect(hinweis?.textContent).toContain(T.qr.mehrere(3));
    expect(hinweis?.textContent).toContain(T.qr.gruende['QR_KONTO']);
    expect(hinweis?.textContent).not.toContain('SYNTH-REFERENZ');
    expect(hinweis?.textContent).not.toContain('CH9300762011623852957');
  });

  it('bewertet bei nicht-finanzieller Probe-Art nur passende Felder und bestätigt vollständig', async () => {
    const probe = dokument({
      probeFelder: ['art', 'titel', 'datum', 'partnerName', 'vertraulichkeit', 'tags'],
      vorschlag: {
        probe: true,
        probeLauf: 'lauf-1',
        art: 'LIST',
        titel: 'Vorgeschlagener Titel',
      },
    });
    await zeigen(probe, 'inhaber', [...ARTEN, LIST_ART]);

    expect(element.querySelector('[data-test=probe-marker]')?.textContent).toContain(
      T.probe.marker,
    );
    await klicken(T.probe.pruefen);
    expect(element.querySelector<HTMLInputElement>('#d1-titel')?.value).toBe('');
    expect(element.querySelector<HTMLSelectElement>('#d1-art')?.value).toBe('');
    const probeFelder = [...element.querySelectorAll<HTMLElement>('[data-probe-feld]')].map(
      (feld) => feld.dataset['probeFeld'],
    );
    expect(probeFelder).toHaveLength(6);
    expect(probeFelder).not.toContain('belegnummer');
    expect(probeFelder).not.toContain('richtung');
    expect(probeFelder).not.toContain('betrag');
    expect(probeFelder).not.toContain('waehrung');
    expect(probeFelder).not.toContain('faelligkeit');
    expect(probeFelder).not.toContain('qrReferenz');

    await klicken(T.bestaetigen);
    expect(element.querySelector('[data-test=probe-unvollstaendig]')?.textContent).toContain(
      T.probe.unvollstaendig,
    );
    http.expectNone('/api/v1/dokumente/d1/bestaetigen');

    const felder = [...element.querySelectorAll<HTMLElement>('[data-probe-feld]')];
    for (const feld of felder) {
      feld.querySelector<HTMLInputElement>('input[type=radio]')!.click();
      await fixture.whenStable();
    }
    const art = element.querySelector<HTMLSelectElement>('#d1-art')!;
    art.value = 'LIST';
    art.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    await klicken(T.bestaetigen);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body.probeBewertungen).toMatchObject({
      art: 'UNVERAENDERT',
      titel: 'UNVERAENDERT',
      datum: 'NICHT_ANWENDBAR',
      partnerName: 'NICHT_ANWENDBAR',
    });
    expect(Object.keys(anfrage.body.probeBewertungen)).toHaveLength(6);
  });

  it('bewertet nach einer Artkorrektur weiterhin die Felder der ursprünglichen Probe-Art', async () => {
    const probeArt = { ...LIST_ART, kiFelder: ['probeFeld'] };
    const andereArt = { ...LIST_ART, code: 'ANDERE', name: 'Andere', kiFelder: ['anderesFeld'] };
    const klassifikation = (code: string) => ({
      code,
      name: code,
      aktiv: true,
      kiVorschlag: true,
      mehrfach: false,
      pflicht: false,
      standardWert: null,
      werte: [],
    });
    await zeigen(
      dokument({
        probeFelder: ['art', 'zusatz.probeFeld', 'klassifikationen.probeKlasse'],
        vorschlag: {
          probe: true,
          probeLauf: 'lauf-1',
          art: 'LIST',
          'zusatz.probeFeld': 'Wert',
          'klassifikationen.probeKlasse': 'Wert',
        },
      }),
      'inhaber',
      [probeArt, andereArt],
      {
        LIST: { alle: [], art: [klassifikation('probeKlasse')] },
        ANDERE: { alle: [], art: [klassifikation('andereKlasse')] },
      },
    );
    await klicken(T.probe.pruefen);
    const art = element.querySelector<HTMLSelectElement>('#d1-art')!;
    art.value = 'ANDERE';
    art.dispatchEvent(new Event('change'));
    await fixture.whenStable();

    const felder = [...element.querySelectorAll<HTMLElement>('[data-probe-feld]')];
    const schluessel = felder.map((feld) => feld.dataset['probeFeld']);
    expect(schluessel).toContain('zusatz.probeFeld');
    expect(schluessel).toContain('klassifikationen.probeKlasse');
    expect(schluessel).not.toContain('zusatz.anderesFeld');
    expect(schluessel).not.toContain('klassifikationen.andereKlasse');
    for (const feld of felder) {
      feld.querySelector<HTMLInputElement>('input[type=radio]')!.click();
      await fixture.whenStable();
    }

    await klicken(T.bestaetigen);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body.art).toBe('ANDERE');
    expect(Object.keys(anfrage.body.probeBewertungen).sort()).toEqual(schluessel.sort());
  });

  it('verwendet die Backend-Feldliste auch bei geänderter Konfiguration', async () => {
    const art = { ...LIST_ART, kiFelder: ['neu'] };
    await zeigen(
      dokument({
        probeFelder: ['art', 'zusatz.alt', 'klassifikationen.frueher'],
        vorschlag: { probe: true, probeLauf: 'lauf-1', art: 'LIST' },
      }),
      'inhaber',
      [art],
      {
        LIST: {
          alle: [],
          art: [
            {
              code: 'inaktiv',
              name: 'Inaktiv',
              aktiv: false,
              kiVorschlag: true,
              mehrfach: false,
              pflicht: false,
              standardWert: null,
              werte: [],
            },
          ],
        },
      },
    );
    await klicken(T.probe.pruefen);
    const felder = [...element.querySelectorAll<HTMLElement>('[data-probe-feld]')].map(
      (feld) => feld.dataset['probeFeld'],
    );
    expect(felder).toEqual(['art', 'zusatz.alt', 'klassifikationen.frueher']);
  });

  it('bestätigt mit der Backend-Feldliste, wenn die Klassifikationen der Probe-Art nicht laden', async () => {
    await zeigen(
      dokument({
        probeFelder: ['art'],
        vorschlag: { probe: true, probeLauf: 'lauf-1', art: 'LIST' },
      }),
      'inhaber',
      [LIST_ART, { ...LIST_ART, code: 'ANDERE', name: 'Andere' }],
      { LIST: null },
    );
    await klicken(T.probe.pruefen);
    const art = element.querySelector<HTMLSelectElement>('#d1-art')!;
    art.value = 'ANDERE';
    art.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    element.querySelector<HTMLInputElement>('[data-probe-feld="art"] input[type=radio]')!.click();
    await fixture.whenStable();
    await klicken(T.bestaetigen);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body.probeBewertungen).toEqual({ art: 'UNVERAENDERT' });
  });

  it('bestätigt keine Probe, wenn die Klassifikationen der gewählten Art nicht laden', async () => {
    await zeigen(
      dokument({ probeFelder: [], vorschlag: { probe: true, probeLauf: 'lauf-1', art: 'LIST' } }),
      'inhaber',
      [LIST_ART],
      { LIST: null },
    );
    await klicken(T.probe.pruefen);
    const art = element.querySelector<HTMLSelectElement>('#d1-art')!;
    art.value = 'LIST';
    art.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    await klicken(T.bestaetigen);
    expect(element.textContent).toContain(T.klassifikationenFehler);
    http.expectNone('/api/v1/dokumente/d1/bestaetigen');
  });

  it('bestätigt keine Probe, wenn ihre Feldliste fehlt', async () => {
    await zeigen(
      dokument({ vorschlag: { probe: true, probeLauf: 'lauf-1', art: 'LIST' } }),
      'inhaber',
      [LIST_ART],
    );
    await klicken(T.probe.pruefen);
    await klicken(T.bestaetigen);
    expect(element.textContent).toContain(T.probe.unvollstaendig);
    http.expectNone('/api/v1/dokumente/d1/bestaetigen');
  });

  it('bestätigt eine Probe mit leerer Backend-Feldliste ohne Bewertungen', async () => {
    await zeigen(
      dokument({
        probeFelder: [],
        vorschlag: { probe: true, probeLauf: 'lauf-1', art: 'ENTFERNT' },
      }),
      'inhaber',
      [LIST_ART],
      { ENTFERNT: null },
    );
    await klicken(T.probe.pruefen);
    const art = element.querySelector<HTMLSelectElement>('#d1-art')!;
    art.value = 'LIST';
    art.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    await klicken(T.bestaetigen);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body.probeBewertungen).toEqual({});
  });

  it('zeigt den Vorschlag mit «bitte prüfen» und bestätigt in einem Tipp mit dem ganzen Body', async () => {
    await zeigen(MIT_VORSCHLAG);
    expect(element.textContent).toContain('Rechnung Muster AG');
    expect(element.textContent).toContain("CHF 1'234.50");
    expect(element.textContent).toContain('02.11.2026');
    expect(element.textContent).toContain(T.partnerVorschlag('Muster AG'));
    const pruefen = element.querySelectorAll('[data-test=bitte-pruefen]');
    expect(pruefen.length).toBe(1);
    expect(pruefen[0].closest('[data-feld]')?.getAttribute('data-feld')).toBe('betrag');
    expect(knoepfe()).toEqual([T.grossansicht.oeffnen, T.bestaetigen, T.aendern, T.verwerfen]);

    await klicken(T.bestaetigen);
    expect(http.match({ method: 'PATCH', url: '/api/v1/dokumente/d1' })).toHaveLength(0);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.headers.get('If-Match')).toBe('"3"');
    expect(anfrage.body).toEqual(
      expect.objectContaining({
        art: 'LIEFERANTENRECHNUNG',
        titel: 'Rechnung Muster AG',
        datum: '2026-11-02',
        partnerId: null,
        projekt: 'P-1',
        personBenutzer: 'u-1',
        geschaeftsjahr: 2026,
        betrag: 1234.5,
        waehrung: 'CHF',
      }),
    );
    expect(anfrage.body).not.toHaveProperty('vertraulichkeit');
    expect(anfrage.body).not.toHaveProperty('ohnePdfa');
    expect(erledigt).toEqual([T.erfolgBestaetigt('Rechnung Muster AG')]);
  });

  it('zeigt die lokale Herkunft samt Modell und markiert nur unsichere Vorschlagsfelder', async () => {
    const modell = 'synthetisches-lokalmodell';
    await zeigen(
      dokument({
        ...MIT_VORSCHLAG,
        lokalesModell: modell,
        unsicher: ['betrag'],
      }),
    );

    expect(element.querySelector('[data-test=lokal-vorbereitet]')?.textContent).toContain(
      T.lokalVorbereitet(modell),
    );
    expect(element.querySelectorAll('[data-test=bitte-pruefen]')).toHaveLength(1);
    expect(element.querySelector('[data-feld=betrag] [data-test=bitte-pruefen]')).not.toBeNull();
    expect(element.querySelector('[data-feld=art] [data-test=bitte-pruefen]')).toBeNull();
    expect(knoepfe()).toContain(T.kiVorschlagNeuAnfordern);
  });

  it('liest die bisherige Online-Herkunft aus der Herkunfts-Map (Req 18.14)', async () => {
    await zeigen(
      dokument({
        ...MIT_VORSCHLAG,
        lokalesModell: 'synthetisches-lokalmodell',
        vorschlag: {
          ...MIT_VORSCHLAG.vorschlag,
          herkunft: { vorschlag: 'ONLINE' },
        },
      }),
    );

    expect(element.querySelector('[data-test=online-vorschlag]')?.textContent).toContain(
      T.onlineVorschlag,
    );
    expect(element.querySelector('[data-test=lokal-vorbereitet]')).toBeNull();
    expect(knoepfe()).not.toContain(T.kiVorschlagNeuAnfordern);
  });

  it('zeigt die getrennte Online-Herkunft statt des ersetzten lokalen Vorschlags (Req 18.14)', async () => {
    await zeigen(
      dokument({
        ...MIT_VORSCHLAG,
        lokalesModell: 'synthetisches-lokalmodell',
        vorschlag: {
          ...MIT_VORSCHLAG.vorschlag,
          herkunft: { betrag: 'QR' },
          vorschlagHerkunft: 'ONLINE',
        },
      }),
    );

    expect(element.querySelector('[data-test=online-vorschlag]')?.textContent).toContain(
      T.onlineVorschlag,
    );
    expect(element.querySelector('[data-test=lokal-vorbereitet]')).toBeNull();
    expect(knoepfe()).not.toContain(T.kiVorschlagNeuAnfordern);
  });

  it('behält den angeforderten Zustand nach dem Neuladen mit nachbearbeitetem lokalem Vorschlag', async () => {
    await zeigen(
      dokument({
        ...MIT_VORSCHLAG,
        lokalesModell: 'synthetisches-lokalmodell',
        lokalerKlassifizierungszustand: 'ONLINE_ANGEFORDERT',
      }),
    );

    expect(element.querySelector('[data-test=online-vorschlag-angefordert]')?.textContent).toContain(
      T.lokaleZustaende.ONLINE_ANGEFORDERT,
    );
    expect(knoepfe()).not.toContain(T.kiVorschlagNeuAnfordern);
  });

  it('zeigt den lokalen Wartezustand nur für WARTET und ohne eigene Live-Region', async () => {
    await zeigen(
      dokument({
        lokalBereitgestelltAm: '2026-11-07T23:30:00Z',
        lokalerKlassifizierungszustand: 'WARTET',
      }),
    );

    const kennzeichnung = element.querySelector('[data-test=wartet-lokaler-vorschlag]');
    expect(kennzeichnung?.textContent?.trim()).toBe(
      T.wartetAufLokalenVorschlag('08.11.2026 00:30'),
    );
    expect(kennzeichnung?.getAttribute('role')).toBeNull();
    expect(kennzeichnung?.getAttribute('aria-live')).toBeNull();
    expect(kennzeichnung?.getAttribute('aria-label')).toBeNull();
    expect(element.querySelector('[data-test=lokal-vorbereitet]')).toBeNull();
    expect(element.querySelector('[data-test=online-vorschlag]')).toBeNull();
  });

  it('zeigt «lokal ohne Ergebnis» und hebt den Online-Vorschlag hervor', async () => {
    await zeigen(
      dokument({
        lokalBereitgestelltAm: '2026-11-07T23:30:00Z',
        lokalerKlassifizierungszustand: 'OHNE_ERGEBNIS',
      }),
    );

    const kennzeichnung = element.querySelector('[data-test=lokal-ohne-ergebnis]');
    expect(kennzeichnung?.textContent?.trim()).toBe(T.lokaleZustaende.OHNE_ERGEBNIS);
    expect(kennzeichnung?.getAttribute('aria-live')).toBeNull();
    expect(kennzeichnung?.getAttribute('aria-label')).toBeNull();
    const anfordern = element.querySelector<HTMLButtonElement>(
      '[data-test=online-vorschlag-anfordern]',
    );
    expect(anfordern?.textContent).toContain(T.kiVorschlagNeuAnfordern);
    expect(anfordern?.classList.contains('online-vorschlag-fallback')).toBe(true);
    expect(element.querySelector('[data-test=wartet-lokaler-vorschlag]')).toBeNull();
  });

  it('zeigt keinen lokalen Wartezustand ausserhalb des Eingangskorbs', async () => {
    await zeigen(
      dokument({
        status: 'FEHLER',
        lokalBereitgestelltAm: '2026-11-07T23:30:00Z',
        lokalerKlassifizierungszustand: 'WARTET',
      }),
    );

    expect(element.querySelector('[data-test=wartet-lokaler-vorschlag]')).toBeNull();
  });

  it('zeigt keinen Wartezustand, sobald ein lokaler Vorschlag vorliegt', async () => {
    await zeigen(
      dokument({
        ...MIT_VORSCHLAG,
        lokalesModell: 'synthetisches-lokalmodell',
        lokalBereitgestelltAm: '2026-11-07T23:30:00Z',
        lokalerKlassifizierungszustand: 'LOKAL_VORBEREITET',
      }),
    );

    expect(element.querySelector('[data-test=wartet-lokaler-vorschlag]')).toBeNull();
    expect(
      element.querySelector('[data-test=lokal-vorbereitet]')?.getAttribute('aria-live'),
    ).toBeNull();
    expect(
      element.querySelector('[data-test=lokal-vorbereitet]')?.getAttribute('aria-label'),
    ).toBeNull();
  });

  it.each([undefined, null, {}])(
    'zeigt ohne Vorschlag trotz lokalem Modell keine lokale Herkunft (%s)',
    async (vorschlag) => {
      await zeigen(dokument({ lokalesModell: 'synthetisches-lokalmodell', vorschlag }));
      expect(element.querySelector('[data-test=lokal-vorbereitet]')).toBeNull();
    },
  );

  it('zeigt ohne lokales Modell trotz Vorschlag keine lokale Herkunft', async () => {
    await zeigen(MIT_VORSCHLAG);
    expect(element.querySelector('[data-test=lokal-vorbereitet]')).toBeNull();
  });

  it('@req-2.4 zeigt Steuerwerte ausdrücklich als Vorschläge und nicht als bestätigte Markierung', async () => {
    await zeigen(
      dokument({
        finanz: { betrag: 88.4, waehrung: 'CHF' },
        vorschlag: {
          steuerVorschlaege: [
            {
              steuerjahr: '2026',
              kategorieCode: 'BANKZINS',
              betrag: 12.35,
              waehrung: 'CHF',
              bittePruefen: true,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);

    expect(element.querySelector('[data-test=steuer-vorschlaege]')?.textContent).toContain('2026');
    expect(element.querySelector('[data-test=steuer-vorschlaege]')?.textContent).toContain(
      'BANKZINS',
    );
    expect(element.querySelector('[data-test=steuer-vorschlaege]')?.textContent).toContain(
      'CHF 12.35',
    );
    expect(element.querySelector('[data-test=steuer-vorschlaege]')?.textContent).toContain(
      T.steuerVorschlagNichtBestaetigt,
    );
    expect(knoepfe()).not.toContain('Steuermarkierung bestätigen');
  });

  it('zeigt fehlende Steuerwerte als prüfbedürftig', async () => {
    await zeigen(
      dokument({
        vorschlag: {
          steuerVorschlaege: [
            {
              steuerjahr: null,
              kategorieCode: null,
              betrag: null,
              bittePruefen: true,
              waehrung: null,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);
    const text = element.querySelector('[data-test=steuer-vorschlaege]')?.textContent;
    expect(text).toContain(T.steuerjahrFehlt);
    expect(text).toContain(T.steuerkategorieFehlt);
    expect(text).toContain(T.steuerbetragFehlt);
    expect(text).toContain(T.bittePruefen);
    expect(element.querySelector('[data-test=vorschlag-vollstaendig]')).toBeNull();
  });

  it('zeigt eine fehlende Währung auch bei älteren sicheren Vorschlägen zur Korrektur', async () => {
    await zeigen(
      dokument({
        vorschlag: {
          steuerVorschlaege: [
            {
              steuerjahr: '2025',
              kategorieCode: 'BANKZINS',
              betrag: 12.35,
              bittePruefen: false,
              waehrung: null,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);
    const text = element.querySelector('[data-test=steuer-vorschlaege]')?.textContent;
    expect(text).toContain(T.steuerwaehrungFehlt);
    expect(text).toContain(T.bittePruefen);
    expect(text).not.toContain('CHF');
    const waehrung = element.querySelectorAll<HTMLInputElement>(
      '[data-test=steuer-korrektur-0] input',
    )[3];
    expect(waehrung.value).toBe('');
  });

  it('zeigt die Steuerkorrektur bei Probevorschlägen leer und erlaubt manuelle Eingaben', async () => {
    await zeigen(
      dokument({
        vorschlag: {
          probe: true,
          probeLauf: 'lauf-1',
          steuerVorschlaege: [
            {
              steuerjahr: '2025',
              kategorieCode: 'BANKZINS',
              betrag: 12.35,
              bittePruefen: true,
              waehrung: 'CHF',
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);
    const form = element.querySelector<HTMLElement>('[data-test=steuer-korrektur-0]')!;
    const eingaben = form.querySelectorAll<HTMLInputElement>('input');
    expect(Array.from(eingaben, (eingabe) => eingabe.value)).toEqual(['', '', '', '', '']);
    expect(form.textContent).not.toContain(T.steuerjahrEingangHinweis);
    eingaben[0].value = '2024';
    eingaben[0].dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(eingaben[0].value).toBe('2024');

    fixture.componentRef.setInput(
      'dokument',
      dokument({
        vorschlag: {
          probe: true,
          probeLauf: 'lauf-1',
          steuerVorschlaege: [
            {
              steuerjahr: '2025',
              kategorieCode: 'BANKZINS',
              betrag: 12.35,
              bittePruefen: true,
              waehrung: 'CHF',
            },
          ],
        },
      }),
    );
    await fixture.whenStable();
    expect(
      element.querySelector<HTMLInputElement>('[data-test=steuer-korrektur-0] input')!.value,
    ).toBe('2024');

    fixture.componentRef.setInput(
      'dokument',
      dokument({
        id: 'd2',
        vorschlag: {
          probe: true,
          probeLauf: 'lauf-2',
          steuerVorschlaege: [
            {
              steuerjahr: '2025',
              kategorieCode: 'BANKZINS',
              betrag: 12.35,
              bittePruefen: true,
              waehrung: 'CHF',
            },
          ],
        },
      }),
    );
    await fixture.whenStable();
    http.expectOne('/api/v1/dokumente/d2/steuer-markierungen').flush([]);
    await fixture.whenStable();
    const neueEingaben = element.querySelectorAll<HTMLInputElement>(
      '[data-test=steuer-korrektur-0] input',
    );
    expect(Array.from(neueEingaben, (eingabe) => eingabe.value)).toEqual(['', '', '', '', '']);
  });

  it('belegt das Steuerjahr mit dem Belegdatum vor und lässt die manuelle Änderung zu', async () => {
    await zeigen(
      dokument({
        datum: null,
        vorschlag: {
          datum: '2024-12-31',
          steuerVorschlaege: [
            {
              steuerjahr: '2025',
              kategorieCode: null,
              betrag: null,
              bittePruefen: true,
              waehrung: null,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);

    const jahr = element.querySelector<HTMLInputElement>('[data-test=steuer-korrektur-0] input')!;
    expect(jahr.value).toBe('2024');
    jahr.value = '2023';
    jahr.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    expect(jahr.value).toBe('2023');
  });

  it('nimmt ohne Belegdatum das Jahr des Eingangszeitpunkts in Zürich', async () => {
    await zeigen(
      dokument({
        eingang: '2026-12-31T23:30:00Z',
        vorschlag: {
          steuerVorschlaege: [
            {
              steuerjahr: null,
              kategorieCode: null,
              betrag: null,
              bittePruefen: true,
              waehrung: null,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);

    const jahr = element.querySelector<HTMLInputElement>('[data-test=steuer-korrektur-0] input')!;
    expect(jahr.value).toBe('2027');
    expect(element.textContent).toContain(T.steuerjahrEingangHinweis);
  });

  it('nimmt am Jahreswechsel ohne Belegdatum vor Mitternacht in Zürich noch das bisherige Jahr', async () => {
    await zeigen(
      dokument({
        eingang: '2026-12-31T22:30:00Z',
        vorschlag: {
          steuerVorschlaege: [
            {
              steuerjahr: null,
              kategorieCode: null,
              betrag: null,
              bittePruefen: true,
              waehrung: null,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);

    const jahr = element.querySelector<HTMLInputElement>('[data-test=steuer-korrektur-0] input')!;
    expect(jahr.value).toBe('2026');
  });

  it('speichert einen Beleg von 2026 mit Eingang 2027 im vorbelegten Steuerjahr 2026', async () => {
    await zeigen(
      dokument({
        eingang: '2027-01-02T08:30:00Z',
        datum: null,
        vorschlag: {
          datum: '2026-12-31',
          steuerVorschlaege: [
            {
              steuerjahr: '2027',
              kategorieCode: null,
              betrag: null,
              bittePruefen: true,
              waehrung: null,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);

    const form = element.querySelector<HTMLElement>('[data-test=steuer-korrektur-0]')!;
    const eingaben = form.querySelectorAll<HTMLInputElement>('input');
    expect(eingaben[0].value).toBe('2026');
    for (const [index, wert] of ['BANKZINS', '12.35', 'CHF', 'Belegdatum geprüft'].entries()) {
      eingaben[index + 1].value = wert;
      eingaben[index + 1].dispatchEvent(new Event('input'));
    }
    await fixture.whenStable();
    await klicken(T.steuerKorrekturSpeichern);

    const anfrage = await antworten(
      '/api/v1/dokumente/d1/steuer-markierungen',
      {
        id: 'm1',
        version: 1,
        status: 'VORGESCHLAGEN',
        betragQuelle: 'MANUELL',
        steuerjahr: 2026,
        kategorieCode: 'BANKZINS',
        betrag: 12.35,
        waehrung: 'CHF',
      },
      201,
      'Created',
    );
    expect(anfrage.body.steuerjahr).toBe(2026);
  });

  it('speichert eine berechtigte Korrektur als manuellen Vorschlag', async () => {
    await zeigen(
      dokument({
        ...MIT_VORSCHLAG,
        vorschlag: {
          ...MIT_VORSCHLAG.vorschlag,
          steuerVorschlaege: [
            {
              steuerjahr: null,
              kategorieCode: null,
              betrag: null,
              bittePruefen: true,
              waehrung: null,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);
    const form = element.querySelector<HTMLElement>('[data-test=steuer-korrektur-0]')!;
    const eingaben = form.querySelectorAll<HTMLInputElement>('input');
    for (const [index, wert] of [
      '2026',
      'BANKZINS',
      '12.35',
      'CHF',
      'Korrektur geprüft',
    ].entries()) {
      eingaben[index].value = wert;
      eingaben[index].dispatchEvent(new Event('input'));
    }
    await fixture.whenStable();
    await klicken(T.steuerKorrekturSpeichern);

    const anfrage = await antworten(
      '/api/v1/dokumente/d1/steuer-markierungen',
      {
        id: 'm1',
        version: 1,
        status: 'VORGESCHLAGEN',
        betragQuelle: 'MANUELL',
        steuerjahr: 2026,
        kategorieCode: 'BANKZINS',
        betrag: 12.35,
        waehrung: 'CHF',
      },
      201,
      'Created',
    );
    expect(anfrage.method).toBe('POST');
    expect(anfrage.body).toEqual({
      steuerjahr: 2026,
      kategorieCode: 'BANKZINS',
      betrag: 12.35,
      waehrung: 'CHF',
      betragQuelle: 'MANUELL',
      teilbetrag: false,
      begruendung: 'Korrektur geprüft',
    });
    expect(anfrage.headers.get('Idempotency-Key')).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
    );
    expect(
      element.querySelectorAll('[data-test=steuer-vorschlaege] input[type=checkbox]'),
    ).toHaveLength(1);
    expect(erledigt).toEqual([T.steuerKorrekturGespeichert]);
    element
      .querySelector<HTMLInputElement>('[data-test=steuer-vorschlaege] input[type=checkbox]')!
      .click();
    await fixture.whenStable();
    await klicken(T.bestaetigen);
    const bestaetigung = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(bestaetigung.body.steuerMarkierungen).toEqual([{ id: 'm1', version: 1 }]);
  });

  it('wiederholt eine unklare Markierungsanlage mit demselben Schlüssel und erneuert ihn nach Eingabeänderung', async () => {
    await zeigen(
      dokument({
        ...MIT_VORSCHLAG,
        vorschlag: {
          ...MIT_VORSCHLAG.vorschlag,
          steuerVorschlaege: [
            { steuerjahr: null, kategorieCode: null, betrag: null, bittePruefen: true, waehrung: null },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);
    const form = element.querySelector<HTMLElement>('[data-test=steuer-korrektur-0]')!;
    const eingaben = form.querySelectorAll<HTMLInputElement>('input');
    for (const [index, wert] of ['2026', 'BANKZINS', '12.35', 'CHF', 'Korrektur geprüft'].entries()) {
      eingaben[index].value = wert;
      eingaben[index].dispatchEvent(new Event('input'));
    }
    await fixture.whenStable();
    await klicken(T.steuerKorrekturSpeichern);

    const erste = http.expectOne({ method: 'POST', url: '/api/v1/dokumente/d1/steuer-markierungen' });
    const schluessel = erste.request.headers.get('Idempotency-Key');
    expect(schluessel).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
    );
    erste.flush({}, { status: 0, statusText: 'Netzwerkfehler' });
    await fixture.whenStable();

    await klicken(T.steuerKorrekturSpeichern);
    const wiederholung = http.expectOne({ method: 'POST', url: '/api/v1/dokumente/d1/steuer-markierungen' });
    expect(wiederholung.request.headers.get('Idempotency-Key')).toBe(schluessel);
    wiederholung.flush({}, { status: 0, statusText: 'Netzwerkfehler' });
    await fixture.whenStable();
    eingaben[4].value = 'Korrektur angepasst';
    eingaben[4].dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await klicken(T.steuerKorrekturSpeichern);
    const geaendert = http.expectOne({ method: 'POST', url: '/api/v1/dokumente/d1/steuer-markierungen' });
    const geaenderungsSchluessel = geaendert.request.headers.get('Idempotency-Key');
    expect(geaenderungsSchluessel).not.toBe(schluessel);
    expect(geaendert.request.body.begruendung).toBe('Korrektur angepasst');
    geaendert.flush({
      id: 'm1',
      version: 1,
      status: 'VORGESCHLAGEN',
      betragQuelle: 'MANUELL',
      steuerjahr: 2026,
      kategorieCode: 'BANKZINS',
      betrag: 12.35,
      waehrung: 'CHF',
    });
    await fixture.whenStable();

    await klicken(T.steuerKorrekturSpeichern);
    const nachErfolg = http.expectOne({ method: 'POST', url: '/api/v1/dokumente/d1/steuer-markierungen' });
    expect(nachErfolg.request.headers.get('Idempotency-Key')).not.toBe(geaenderungsSchluessel);
    nachErfolg.flush({
      id: 'm2',
      version: 1,
      status: 'VORGESCHLAGEN',
      betragQuelle: 'MANUELL',
      steuerjahr: 2026,
      kategorieCode: 'BANKZINS',
      betrag: 12.35,
      waehrung: 'CHF',
    });
    await fixture.whenStable();
  });

  it.each(['0', '-12.35'])('erlaubt die Korrektur mit Betrag %s', async (betrag) => {
    await zeigen(
      dokument({
        vorschlag: {
          steuerVorschlaege: [
            {
              steuerjahr: null,
              kategorieCode: null,
              betrag: null,
              bittePruefen: true,
              waehrung: null,
            },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([]);
    const form = element.querySelector<HTMLElement>('[data-test=steuer-korrektur-0]')!;
    const eingaben = form.querySelectorAll<HTMLInputElement>('input');
    for (const [index, wert] of [
      '2026',
      'BANKZINS',
      betrag,
      'CHF',
      'Korrektur geprüft',
    ].entries()) {
      eingaben[index].value = wert;
      eingaben[index].dispatchEvent(new Event('input'));
    }
    await fixture.whenStable();
    await klicken(T.steuerKorrekturSpeichern);
    const anfrage = await antworten(
      '/api/v1/dokumente/d1/steuer-markierungen',
      {
        id: 'm1',
        version: 1,
        status: 'VORGESCHLAGEN',
        betragQuelle: 'MANUELL',
        steuerjahr: 2026,
        kategorieCode: 'BANKZINS',
        betrag: Number(betrag),
        waehrung: 'CHF',
      },
      201,
      'Created',
    );
    expect(anfrage.body.betrag).toBe(Number(betrag));
  });

  it('bestätigt nur ausdrücklich ausgewählte Steuerpositionen mit ihrer Version', async () => {
    await zeigen(
      dokument({
        ...MIT_VORSCHLAG,
        vorschlag: {
          ...MIT_VORSCHLAG.vorschlag,
          steuerVorschlaege: [
            { steuerjahr: '2026', kategorieCode: 'TEST', betrag: 12.35, bittePruefen: true },
          ],
        },
      }),
    );
    http.expectOne('/api/v1/dokumente/d1/steuer-markierungen').flush([
      {
        id: 'm1',
        version: 2,
        status: 'VORGESCHLAGEN',
        betragQuelle: 'KI_VORSCHLAG',
        steuerjahr: 2026,
        kategorieCode: 'TEST',
        betrag: 12.35,
        waehrung: 'CHF',
      },
      {
        id: 'm2',
        version: 1,
        status: 'VORGESCHLAGEN',
        betragQuelle: 'KI_VORSCHLAG',
        steuerjahr: 2026,
        kategorieCode: 'TEST',
        betrag: 8,
        waehrung: 'CHF',
      },
    ]);
    await fixture.whenStable();
    const auswahl = element.querySelectorAll<HTMLInputElement>(
      '[data-test=steuer-vorschlaege] input[type=checkbox]',
    );
    expect(auswahl).toHaveLength(2);
    expect(auswahl[0].checked).toBe(false);
    auswahl[0].click();
    await fixture.whenStable();
    await klicken(T.bestaetigen);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body.steuerMarkierungen).toEqual([{ id: 'm1', version: 2 }]);
  });

  it('zählt die unsicheren Felder in einer Pille, nicht nur über die Farbe (Req 8.1)', async () => {
    await zeigen(MIT_VORSCHLAG);
    const pille = element.querySelector('[data-test=unsichere-felder]');
    expect(pille?.textContent?.trim()).toBe(T.unsichereFelder(1));
    expect(element.querySelector('[data-feld=betrag]')?.classList).toContain('warnung');
    expect(element.querySelector('[data-test=vorschlag-vollstaendig]')).toBeNull();
    expect(knoepfe()).toEqual([T.grossansicht.oeffnen, T.bestaetigen, T.aendern, T.verwerfen]);
  });

  it('nennt den Vorschlag vollständig nur mit Vorschlag und ohne unsichere Felder', async () => {
    await zeigen(dokument({ vorschlag: { art: 'LIEFERANTENRECHNUNG', titel: 'Rechnung' } }));
    expect(element.querySelector('[data-test=vorschlag-vollstaendig]')?.textContent?.trim()).toBe(
      T.vorschlagVollstaendig,
    );
    expect(element.querySelector('[data-test=unsichere-felder]')).toBeNull();
    TestBed.resetTestingModule();
    await zeigen(dokument());
    expect(element.querySelector('[data-test=vorschlag-vollstaendig]')).toBeNull();
    expect(element.querySelector('[data-test=unsichere-felder]')).toBeNull();
  });

  it('zeigt Zusatzfelder je Art und setzt die Zugriffsstufe manuell auf Mitglieder', async () => {
    await zeigen(
      dokument({
        art: 'BULLETIN',
        vorschlag: { zugriff: 'vorstand', veroeffentlicht: true, betrag: 123.45, waehrung: 'CHF' },
      }),
      'geschaeftsstelle',
      [VHF_ART],
    );
    await klicken(T.aendern);

    expect(element.querySelector('[data-test=zusatzfelder]')).not.toBeNull();
    expect(element.querySelector('#d1-zusatz-reihe')).not.toBeNull();
    expect(element.querySelector('#d1-zusatz-ausgabe')).not.toBeNull();
    expect(element.querySelector('#d1-zusatz-jahr')).not.toBeNull();
    expect(element.querySelector('#d1-zusatz-fachgebiet')).not.toBeNull();
    expect(element.querySelector<HTMLInputElement>('#d1-zusatz-veroeffentlicht')).toBeNull();
    expect(element.querySelector<HTMLSelectElement>('#d1-zusatz-zugriff')?.value).toBe(
      'mitglieder',
    );
    expect(
      [...element.querySelectorAll<HTMLSelectElement>('#d1-zusatz-zugriff option')].map(
        (o) => o.value,
      ),
    ).toEqual(['', 'oeffentlich', 'mitglieder', 'vorstand']);
    expect(element.querySelector('#d1-betrag')).toBeNull();
  });

  it('belegt die Zugriffsstufe mit dem Standard vorstand der Art vor, nicht mit dem KI-Vorschlag (Spec 05, Req 2.7; Spec 03, Req 3.3)', async () => {
    const vorstandsArt: Dokumentart = {
      ...VHF_ART,
      code: 'PROBE_VORSTAND',
      name: 'Probe Vorstand',
      zusatzSchema: {
        type: 'object',
        properties: {
          ...(VHF_ART.zusatzSchema as { properties: Record<string, unknown> }).properties,
          zugriff: {
            type: 'string',
            enum: ['oeffentlich', 'mitglieder', 'vorstand'],
            default: 'vorstand',
          },
        },
      },
    };
    await zeigen(
      dokument({ art: 'PROBE_VORSTAND', vorschlag: { zugriff: 'mitglieder' } }),
      'geschaeftsstelle',
      [vorstandsArt],
    );
    await klicken(T.aendern);

    expect(element.querySelector<HTMLSelectElement>('#d1-zusatz-zugriff')?.value).toBe('vorstand');
  });

  it('speichert Zusatzfelder vor der Bestätigung und setzt veroeffentlicht nicht durch die KI', async () => {
    await zeigen(
      dokument({
        art: 'BULLETIN',
        vorschlag: { zugriff: 'vorstand', veroeffentlicht: true, betrag: 123.45, waehrung: 'CHF' },
      }),
      'geschaeftsstelle',
      [VHF_ART],
    );
    await klicken(T.bestaetigen);
    http.expectNone('/api/v1/dokumente/d1/bestaetigen');

    const textfeld = (id: string, value: string) => {
      const input = element.querySelector<HTMLInputElement>(id)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    textfeld('#d1-zusatz-reihe', 'Bulletin');
    textfeld('#d1-zusatz-ausgabe', '12');
    textfeld('#d1-zusatz-jahr', '2026');
    const fachgebiet = element.querySelector<HTMLSelectElement>('#d1-zusatz-fachgebiet')!;
    fachgebiet.value = 'Technik';
    fachgebiet.dispatchEvent(new Event('change'));
    const zugriff = element.querySelector<HTMLSelectElement>('#d1-zusatz-zugriff')!;
    zugriff.value = 'oeffentlich';
    zugriff.dispatchEvent(new Event('change'));

    await klicken(T.bestaetigen);
    const patch = http.expectOne({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
    expect(patch.request.headers.get('If-Match')).toBe('"3"');
    expect(patch.request.body).toEqual({
      zusatz: {
        reihe: 'Bulletin',
        ausgabe: '12',
        jahr: 2026,
        fachgebiet: 'Technik',
        zugriff: 'oeffentlich',
        veroeffentlicht: false,
      },
    });
    patch.flush(dokument({ art: 'BULLETIN', version: 4, zusatz: patch.request.body.zusatz }));
    await fixture.whenStable();

    const bestaetigung = http.expectOne('/api/v1/dokumente/d1/bestaetigen');
    expect(bestaetigung.request.headers.get('If-Match')).toBe('"4"');
    expect(bestaetigung.request.body).not.toHaveProperty('zugriff');
    expect(bestaetigung.request.body).not.toHaveProperty('veroeffentlicht');
    expect(bestaetigung.request.body).not.toHaveProperty('betrag');
    expect(bestaetigung.request.body).not.toHaveProperty('waehrung');
    bestaetigung.flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
    expect(erledigt).toEqual([T.erfolgBestaetigt('Ohne Titel')]);
  });

  const zusatzAusfuellen = (jahr: string) => {
    const textfeld = (id: string, value: string) => {
      const input = element.querySelector<HTMLInputElement>(id)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    textfeld('#d1-zusatz-reihe', 'Bulletin');
    textfeld('#d1-zusatz-ausgabe', '12');
    textfeld('#d1-zusatz-jahr', jahr);
    const fachgebiet = element.querySelector<HTMLSelectElement>('#d1-zusatz-fachgebiet')!;
    fachgebiet.value = 'Technik';
    fachgebiet.dispatchEvent(new Event('change'));
  };

  it('sendet die gewählte Art mit, wenn sie nur im Vorschlag steht (Review #229, M1)', async () => {
    await zeigen(dokument({ vorschlag: { art: 'BULLETIN' } }), 'geschaeftsstelle', [VHF_ART]);
    await klicken(T.bestaetigen);
    zusatzAusfuellen('2026');
    await klicken(T.bestaetigen);
    const patch = http.expectOne({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
    expect(patch.request.body.art).toBe('BULLETIN');
    expect(patch.request.body.zusatz.jahr).toBe(2026);
    patch.flush(dokument({ art: 'BULLETIN', version: 4, zusatz: patch.request.body.zusatz }));
    await fixture.whenStable();
    http.expectOne('/api/v1/dokumente/d1/bestaetigen');
  });

  it('verwirft ungültige Zahlen im Zusatzfeld, statt sie zu kürzen (Review #229, S2)', async () => {
    await zeigen(dokument({ art: 'BULLETIN' }), 'geschaeftsstelle', [VHF_ART]);
    await klicken(T.bestaetigen);
    zusatzAusfuellen('20x4');
    await klicken(T.bestaetigen);
    http.expectNone({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
    expect(element.textContent).toContain(T.zusatzUngueltig(feldName('zusatz.jahr')));
  });

  it('bestätigt typografische Tausenderapostrophe in Dezimal- und Ganzzahl-Zusatzfeldern als Zahlen', async () => {
    await zeigen(dokument({ art: 'ZAHLEN' }), 'geschaeftsstelle', [ZAHL_ART]);
    await klicken(T.bestaetigen);
    for (const [feld, wert] of [
      ['dezimal', '1’234,5'],
      ['anzahl', '1’234'],
    ]) {
      const eingabe = element.querySelector<HTMLInputElement>(`#d1-zusatz-${feld}`)!;
      eingabe.value = wert;
      eingabe.dispatchEvent(new Event('input'));
    }

    await klicken(T.bestaetigen);
    const patch = http.expectOne({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
    expect(patch.request.body.zusatz).toEqual({ dezimal: 1234.5, anzahl: 1234 });
    patch.flush(dokument({ art: 'ZAHLEN', version: 4, zusatz: patch.request.body.zusatz }));
    await fixture.whenStable();
    const bestaetigung = http.expectOne('/api/v1/dokumente/d1/bestaetigen');
    bestaetigung.flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
  });

  it('weist ungültige Dezimal- und Ganzzahl-Zusatzfelder weiterhin ab', async () => {
    await zeigen(dokument({ art: 'ZAHLEN' }), 'geschaeftsstelle', [ZAHL_ART]);
    await klicken(T.bestaetigen);
    for (const [feld, wert] of [
      ['dezimal', '1,2,3'],
      ['anzahl', '12,5'],
    ]) {
      const eingabe = element.querySelector<HTMLInputElement>(`#d1-zusatz-${feld}`)!;
      eingabe.value = wert;
      eingabe.dispatchEvent(new Event('input'));
    }

    await klicken(T.bestaetigen);
    http.expectNone({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
    expect(element.querySelector('#d1-zusatz-dezimal')?.getAttribute('aria-invalid')).toBe('true');
    expect(element.querySelector('#d1-zusatz-anzahl')?.getAttribute('aria-invalid')).toBe('true');
  });

  it('zeigt dem Mitarbeiter keine Aktion (Req 2.6, A6–A10)', async () => {
    await zeigen(MIT_VORSCHLAG, 'mitarbeiter');
    expect(knoepfe()).toEqual([T.grossansicht.oeffnen]);
    expect(element.textContent).toContain(T.keineAktion);
  });

  it('zeigt den unvollständigen KI-Hinweis und fordert mit A10 einen neuen Vorschlag an (Req 8.15)', async () => {
    await zeigen(dokument({ fehler: 'KI_VORSCHLAG_UNVOLLSTAENDIG' }));

    expect(element.textContent).toContain(T.kiVorschlagUnvollstaendig);
    expect(element.textContent).not.toContain('KI_VORSCHLAG_UNVOLLSTAENDIG');
    expect(knoepfe()).toContain(T.kiVorschlagNeuAnfordern);

    await klicken(T.kiVorschlagNeuAnfordern);
    const anfrage = http.expectOne({
      method: 'POST',
      url: '/api/v1/dokumente/d1/ki-vorschlag',
    });
    expect(anfrage.request.headers.get('If-Match')).toBe('"3"');
    anfrage.flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();

    expect(erledigt).toEqual([T.erfolgKiVorschlagNeuAnfordern(T.ohneTitel)]);
    expect(knoepfe()).not.toContain(T.kiVorschlagNeuAnfordern);

    fixture.componentRef.setInput(
      'dokument',
      dokument({ fehler: 'KI_VORSCHLAG_UNVOLLSTAENDIG', version: 4 }),
    );
    await fixture.whenStable();
    expect(knoepfe()).toContain(T.kiVorschlagNeuAnfordern);
  });

  it('fordert mit A10 auch bei einem lokalen Vorschlag einen Online-Vorschlag an (Req 18.13)', async () => {
    await zeigen(dokument({ ...MIT_VORSCHLAG, lokalesModell: 'synthetisches-lokalmodell' }));

    expect(knoepfe()).toContain(T.kiVorschlagNeuAnfordern);
    await klicken(T.kiVorschlagNeuAnfordern);
    const anfrage = http.expectOne({
      method: 'POST',
      url: '/api/v1/dokumente/d1/ki-vorschlag',
    });
    expect(anfrage.request.headers.get('If-Match')).toBe('"3"');
    anfrage.flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();

    expect(erledigt).toEqual([T.erfolgKiVorschlagNeuAnfordern('Rechnung Muster AG')]);
    expect(knoepfe()).not.toContain(T.kiVorschlagNeuAnfordern);
  });

  it('blendet den Hinweis aus, sobald ein vollständiger Vorschlag vorliegt', async () => {
    await zeigen(
      dokument({
        fehler: 'KI_VORSCHLAG_UNVOLLSTAENDIG',
        vorschlag: { art: 'LIEFERANTENRECHNUNG', titel: 'Vorgeschlagene Rechnung' },
      }),
    );

    expect(element.querySelector('[data-test=ki-vorschlag-unvollstaendig]')).toBeNull();
  });

  it('zeigt die Neuanforderung nicht, wenn die KI des Mandanten nicht freigegeben ist', async () => {
    await zeigen(dokument({ fehler: 'KI_VORSCHLAG_UNVOLLSTAENDIG' }), 'inhaber', ARTEN, {}, false);

    expect(knoepfe()).not.toContain(T.kiVorschlagNeuAnfordern);
  });

  it('fragt bei fehlender PDF/A-Fassung nach und sendet dann ohnePdfa (Req 5.9)', async () => {
    await zeigen(dokument({ art: 'LIEFERANTENRECHNUNG', pdfaFehlt: true }));
    expect(element.querySelector('[data-test=hinweis-pdfa]')).not.toBeNull();
    await klicken(T.bestaetigen);
    http.expectNone('/api/v1/dokumente/d1/bestaetigen');
    expect(element.querySelector('[data-test=rueckfrage]')?.textContent).toContain(
      T.rueckfragePdfa,
    );
    await klicken(T.rueckfragePdfaJa);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body).toEqual(expect.objectContaining({ ohnePdfa: true }));
  });

  it('fragt bei abgelaufener Frist nach und bestätigt den Entscheid (Req 9.8)', async () => {
    await zeigen(dokument({ art: 'LIEFERANTENRECHNUNG' }));
    await klicken(T.bestaetigen);
    await antworten(
      '/api/v1/dokumente/d1/bestaetigen',
      { fehlercode: 'FRIST_ABGELAUFEN' },
      409,
      'Conflict',
    );
    expect(element.querySelector('[data-test=rueckfrage]')?.textContent).toContain(
      T.rueckfrageFrist,
    );
    await klicken(T.rueckfrageFristJa);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body).toEqual(expect.objectContaining({ fristAbgelaufenAkzeptiert: true }));
  });

  it('öffnet bei fehlenden Pflichtfeldern das Formular und markiert sie (Req 8.3)', async () => {
    await zeigen(dokument({ art: 'LIEFERANTENRECHNUNG' }));
    await klicken(T.bestaetigen);
    await antworten(
      '/api/v1/dokumente/d1/bestaetigen',
      { fehlercode: 'PFLICHTFELD_FEHLT', felder: ['partner', 'qr_referenz'] },
      422,
      'Unprocessable Entity',
    );
    expect(element.querySelector('[data-test=formular]')).not.toBeNull();
    expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(
      T.fehlerPflichtfelder(`${T.feld['partner']}, ${T.feld['qrReferenz']}`),
    );
    expect(element.querySelector('#d1-partner')?.getAttribute('aria-invalid')).toBe('true');
    expect(element.querySelector('#d1-qrReferenz')?.getAttribute('aria-invalid')).toBe('true');
    expect(element.querySelector('#d1-partner')?.getAttribute('aria-required')).toBe('true');
  });

  it('verlangt ohne Art zuerst die Wahl der Art', async () => {
    await zeigen(dokument());
    await klicken(T.bestaetigen);
    http.expectNone('/api/v1/dokumente/d1/bestaetigen');
    expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(T.artWaehlen);
    expect(element.querySelector('#d1-art')?.getAttribute('aria-invalid')).toBe('true');
  });

  it.each([
    [409, 'Conflict'],
    [412, 'Precondition Failed'],
  ] as const)(
    'behält Formulareingaben bei HTTP %s, bis der Benutzer die aktuelle Version neu lädt',
    async (status, statusText) => {
      await zeigen({ ...MIT_VORSCHLAG, partnerId: 'k1' });
      await klicken(T.aendern);
      const titel = element.querySelector<HTMLInputElement>('#d1-titel')!;
      titel.value = 'Entwurf bleibt erhalten';
      titel.dispatchEvent(new Event('input'));
      await fixture.whenStable();
      await klicken(T.bestaetigen);
      await antworten(
        '/api/v1/dokumente/d1/bestaetigen',
        { fehlercode: 'VERSION_KONFLIKT' },
        status,
        statusText,
      );
      expect(veraltet).toEqual([]);
      expect(element.querySelector('[data-test=formular]')).not.toBeNull();
      expect(element.querySelector<HTMLInputElement>('#d1-titel')?.value).toBe(
        'Entwurf bleibt erhalten',
      );
      expect(element.querySelector('[data-test=konflikt-neu-laden]')?.textContent).toContain(
        T.neuLaden,
      );

      await klicken(T.neuLaden);
      expect(veraltet).toEqual([T.fehlercode['VERSION_KONFLIKT']]);
    },
  );

  it('zeigt bei 409 mit fachlichem Code dessen Text, behält die Eingaben und bietet kein «Neu laden» an', async () => {
    await zeigen({ ...MIT_VORSCHLAG, partnerId: 'k1' });
    await klicken(T.aendern);
    const titel = element.querySelector<HTMLInputElement>('#d1-titel')!;
    titel.value = 'Bleibt';
    titel.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await klicken(T.bestaetigen);
    await antworten(
      '/api/v1/dokumente/d1/bestaetigen',
      { fehlercode: 'BELEGNUMMER_VERGEBEN' },
      409,
      'Conflict',
    );
    expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(
      T.fehlercode['BELEGNUMMER_VERGEBEN'],
    );
    expect(element.querySelector<HTMLInputElement>('#d1-titel')?.value).toBe('Bleibt');
    expect(element.querySelector('[data-test=konflikt-neu-laden]')).toBeNull();
  });

  it.each(['DUBLETTE_OFFEN', 'DUBLETTE_PRUEFUNG_AUSSTEHEND'])(
    'erklärt den Dublettenfehler %s und erhält die Eingaben',
    async (code) => {
      await zeigen({ ...MIT_VORSCHLAG, partnerId: 'k1' });
      await klicken(T.aendern);
      const titel = element.querySelector<HTMLInputElement>('#d1-titel')!;
      titel.value = 'Bleibt';
      titel.dispatchEvent(new Event('input'));
      await fixture.whenStable();
      await klicken(T.bestaetigen);
      await antworten('/api/v1/dokumente/d1/bestaetigen', { fehlercode: code }, 409, 'Conflict');
      expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(
        T.fehlercode[code],
      );
      if (code === 'DUBLETTE_OFFEN') {
        expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(
          'ziehen Sie den Inhaber bei',
        );
      }
      expect(element.querySelector<HTMLInputElement>('#d1-titel')?.value).toBe('Bleibt');
    },
  );

  it('zeigt bei ungültiger Klassifikation einen verständlichen Text', async () => {
    await zeigen({ ...MIT_VORSCHLAG, partnerId: 'k1' });
    await klicken(T.aendern);
    const titel = element.querySelector<HTMLInputElement>('#d1-titel')!;
    titel.value = 'Bleibt';
    titel.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    await klicken(T.bestaetigen);
    await antworten(
      '/api/v1/dokumente/d1/bestaetigen',
      { fehlercode: 'KLASSIFIKATION_UNGUELTIG' },
      422,
      'Unprocessable Entity',
    );
    expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(
      T.fehlercode['KLASSIFIKATION_UNGUELTIG'],
    );
  });

  it('sperrt bei 429 ohne Retry-After kurz und erlaubt danach das Wiederholen', async () => {
    await zeigen(dokument({ status: 'FEHLER', fehler: 'OCR fehlgeschlagen' }));
    await klicken(T.erneutVerarbeiten);
    const anfrage = http.expectOne('/api/v1/dokumente/d1/wiederholen');
    vi.useFakeTimers();
    try {
      anfrage.flush(null, {
        status: 429,
        statusText: 'Too Many Requests',
      });
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toContain(
        TEXTE.httpFehler.zuVieleBeginn,
      );
      expect(element.querySelector('[data-test="429-countdown"]')?.textContent).toContain(
        TEXTE.httpFehler.warteCountdown(1),
      );
      expect(element.querySelector('[data-test="429-countdown"]')?.closest('[role=alert]')).toBeNull();
      const erneut = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
        (button) => button.textContent?.trim() === T.erneutVerarbeiten,
      )!;
      expect(erneut.disabled).toBe(true);
      erneut.click();
      http.expectNone('/api/v1/dokumente/d1/wiederholen');
      await vi.advanceTimersByTimeAsync(1_000);
      fixture.detectChanges();
      expect(erneut.disabled).toBe(false);
      expect(element.querySelector('[data-test="429-countdown"]')).toBeNull();
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toContain(
        TEXTE.httpFehler.zuVieleEnde,
      );
      vi.useRealTimers();
      erneut.click();
      http.expectOne('/api/v1/dokumente/d1/wiederholen').flush(null, {
        status: 503,
        statusText: 'Unavailable',
      });
      await fixture.whenStable();
      expect(element.querySelector('[data-test="429-meldung"]')).toBeNull();
      expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(TEXTE.httpFehler.server);
      expect(veraltet).toEqual([]);
    } finally {
      vi.useRealTimers();
    }
  });

  it('deaktiviert «Bestätigen» während der 429-Sperre in Ansicht und Formular', async () => {
    await zeigen(MIT_VORSCHLAG);
    await klicken(T.bestaetigen);
    const anfrage = http.expectOne('/api/v1/dokumente/d1/bestaetigen');
    vi.useFakeTimers();
    try {
      anfrage.flush(null, {
        status: 429,
        statusText: 'Too Many Requests',
        headers: new HttpHeaders({ 'Retry-After': '2' }),
      });
      fixture.detectChanges();

      const bestaetigen = () => [...element.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === T.bestaetigen)!;
      expect(bestaetigen().disabled).toBe(true);
      expect(element.querySelector('[data-test="429-countdown"]')?.getAttribute('aria-hidden')).toBe('true');

      [...element.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === T.aendern)!
        .click();
      fixture.detectChanges();
      expect(bestaetigen().disabled).toBe(true);
      await vi.advanceTimersByTimeAsync(2_000);
      fixture.detectChanges();
      expect(bestaetigen().disabled).toBe(false);
    } finally {
      vi.useRealTimers();
    }
  });

  it('sendet eine Wiederholung bei Doppelklick nur einmal', async () => {
    await zeigen(dokument({ status: 'FEHLER', fehler: 'OCR fehlgeschlagen' }));
    const erneut = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (button) => button.textContent?.trim() === T.erneutVerarbeiten,
    )!;
    erneut.click();
    erneut.click();
    const anfragen = http.match({
      method: 'POST',
      url: '/api/v1/dokumente/d1/wiederholen',
    });
    expect(anfragen).toHaveLength(1);
    anfragen[0].flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
  });

  it('verwirft nur mit Grund nach Rückfrage (Req 8.5)', async () => {
    await zeigen(dokument());
    await klicken(T.verwerfen);
    expect(element.textContent).toContain(T.rueckfrageVerwerfen);
    await klicken(T.verwerfenJa);
    http.expectNone('/api/v1/dokumente/d1/verwerfen');
    expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(T.grundFehlt);
    const grund = element.querySelector<HTMLTextAreaElement>('#d1-grund')!;
    grund.value = 'Doppelt erfasst';
    grund.dispatchEvent(new Event('input'));
    await klicken(T.verwerfenJa);
    const anfrage = await antworten('/api/v1/dokumente/d1/verwerfen', null, 204, 'No Content');
    expect(anfrage.body).toEqual({ grund: 'Doppelt erfasst' });
    expect(anfrage.headers.get('If-Match')).toBe('"3"');
    expect(erledigt.length).toBe(1);
  });

  it('zeigt bei FEHLER den Fehlertext, «erneut verarbeiten» und «verwerfen» (Req 8.7)', async () => {
    await zeigen(dokument({ status: 'FEHLER', fehler: 'OCR fehlgeschlagen' }));
    expect(element.querySelector('[data-test=fehlertext]')?.textContent).toContain(
      'OCR fehlgeschlagen',
    );
    expect(knoepfe()).toEqual([T.grossansicht.oeffnen, T.erneutVerarbeiten, T.verwerfen]);
    await klicken(T.erneutVerarbeiten);
    await antworten('/api/v1/dokumente/d1/wiederholen', null, 202, 'Accepted');
    expect(erledigt).toEqual([T.erfolgWiederholt(T.ohneTitel)]);
  });

  it('lässt die Wiederholung nach dem Verlassen der Karte fertig laufen', async () => {
    await zeigen(dokument({ status: 'FEHLER', fehler: 'OCR fehlgeschlagen' }));
    await klicken(T.erneutVerarbeiten);
    const anfrage = http.expectOne('/api/v1/dokumente/d1/wiederholen');
    fixture.destroy();
    expect(anfrage.cancelled).toBe(false);
    anfrage.flush(null, { status: 202, statusText: 'Accepted' });
    expect(erledigt).toEqual([]);
  });

  it('zeigt ohne Titel und Vorschlag den Dateinamen als Platzhalter und sendet ihn nie als Titel (Req 8.11)', async () => {
    await zeigen(dokument({ art: 'LIEFERANTENRECHNUNG', dateiname: 'Scan_Rechnung-2026.pdf' }));
    const titel = element.querySelector('h2')!;
    expect(titel.querySelector('bdi')!.textContent).toBe('Scan_Rechnung-2026.pdf');
    expect(titel.querySelector('.nur-screenreader')!.textContent).toBe(
      'Ohne Titel, Dateiname Scan_Rechnung-2026.pdf',
    );
    await klicken(T.aendern);
    expect(element.querySelector<HTMLInputElement>('#d1-titel')!.value).toBe('');
    await klicken(T.bestaetigen);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect((anfrage.body as { titel?: unknown }).titel ?? null).toBeNull();
    expect(JSON.stringify(anfrage.body)).not.toContain('Scan_Rechnung');
    expect(erledigt).toEqual([
      T.erfolgBestaetigt('Ohne Titel · \u2068Scan_Rechnung-2026.pdf\u2069'),
    ]);
  });

  it('nimmt den vorgeschlagenen Titel vor dem Dateinamen (Req 8.11)', async () => {
    await zeigen({ ...MIT_VORSCHLAG, dateiname: 'Scan.pdf' });
    expect(element.querySelector('h2')!.textContent).toContain('Rechnung Muster AG');
    expect(element.querySelector('[data-test=titel-platzhalter]')).toBeNull();
  });

  it('bietet bei ARCHIVIERUNG_FEHLER nur «Archivierung wiederholen» (Req 8.7)', async () => {
    await zeigen(dokument({ status: 'ARCHIVIERUNG_FEHLER', fehler: 'Ablage nicht erreichbar' }));
    expect(knoepfe()).toEqual([T.grossansicht.oeffnen, T.archivierungWiederholen]);
  });

  it('warnt bei bekannter Belegnummer mit Link zum vorhandenen Dokument (Req 8.10)', async () => {
    await zeigen(dokument({ warnungen: [{ code: 'BELEGNUMMER_BEKANNT', vorhandenId: 'd0' }] }));
    const warnung = element.querySelector('[data-test=warnung-belegnummer]')!;
    expect(warnung.textContent).toContain(T.warnungBelegnummer);
    expect(warnung.querySelector('a')?.getAttribute('href')).toBe('/dokument/d0');
  });

  it('lädt die Vorschau als Bild mit Alternativtext (Req 8.1)', async () => {
    const erstellen = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:vorschau');
    const freigeben = vi.spyOn(URL, 'revokeObjectURL').mockImplementation(() => {});
    await zeigen(dokument({ titel: 'Beleg', seiten: 2 }));
    await antworten('/api/v1/dokumente/d1/vorschau?seite=1', new Blob(['png']));
    const bild = element.querySelector<HTMLImageElement>('[data-test=vorschau]')!;
    expect(bild.getAttribute('src')).toBe('blob:vorschau');
    expect(bild.alt).toBe(T.vorschau('Beleg'));
    fixture.destroy();
    expect(freigeben).toHaveBeenCalledWith('blob:vorschau');
  });

  it('zeigt die Vertraulichkeit nur mit Recht A8 und sendet sie nur bei einer Wahl (Req 2.22)', async () => {
    await zeigen(dokument({ art: 'LIEFERANTENRECHNUNG' }));
    await klicken(T.aendern);
    const wahl = element.querySelector<HTMLSelectElement>('#d1-vertraulichkeit')!;
    wahl.value = 'INTERN';
    wahl.dispatchEvent(new Event('change'));
    await klicken(T.bestaetigen);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body).toEqual(expect.objectContaining({ vertraulichkeit: 'INTERN' }));
  });
  it('behält gespeicherte Finanz- und Vertragsangaben beim Bestätigen (Review PR #68, M1)', async () => {
    await zeigen(
      dokument({
        art: 'LIEFERANTENRECHNUNG',
        finanz: {
          belegnummer: 'F-1',
          richtung: 'AUSGABE',
          betrag: 99.9,
          waehrung: 'EUR',
          faelligkeit: '2026-12-01',
          qrReferenz: 'QR-1',
          konto: '4000-TEST',
        },
        vertrag: {
          gueltigAb: '2026-01-01',
          gueltigBis: '2027-12-31',
          kuendigungsfrist: '3 Monate',
          naechsteFrist: '2027-09-30',
        },
        vorschlag: { betrag: 1234.5, waehrung: 'CHF', belegnummer: 'X-9' },
        unsicher: ['betrag'],
      }),
    );
    expect(element.textContent).toContain('EUR 99.90');
    expect(element.querySelectorAll('[data-test=bitte-pruefen]').length).toBe(0);
    await klicken(T.bestaetigen);
    const anfrage = await antworten('/api/v1/dokumente/d1/bestaetigen', null, 202, 'Accepted');
    expect(anfrage.body).toEqual(
      expect.objectContaining({
        belegnummer: 'F-1',
        richtung: 'AUSGABE',
        betrag: 99.9,
        waehrung: 'EUR',
        faelligkeit: '2026-12-01',
        qrReferenz: 'QR-1',
        konto: '4000-TEST',
        gueltigAb: '2026-01-01',
        gueltigBis: '2027-12-31',
        kuendigungsfrist: '3 Monate',
        naechsteFrist: '2027-09-30',
      }),
    );
  });

  it('nennt fehlende Pflicht-Zusatzfelder und verlinkt auf die Dokumentansicht (Review PR #68, S1)', async () => {
    await zeigen(dokument({ art: 'LOHNABRECHNUNG' }));
    const hinweis = element.querySelector('[data-test=hinweis-zusatz]');
    expect(hinweis?.textContent).toContain(T.hinweisZusatz(T.zusatzFeld('periode')));
    expect(hinweis?.textContent).toContain(T.zusatzErgaenzen);
    expect(hinweis?.querySelector('a')?.getAttribute('href')).toBe('/dokument/d1');
    await klicken(T.bestaetigen);
    await antworten(
      '/api/v1/dokumente/d1/bestaetigen',
      { fehlercode: 'PFLICHTFELD_FEHLT', felder: ['zusatz.periode'] },
      422,
      'Unprocessable Entity',
    );
    expect(element.querySelector('[data-test=fehler]')?.textContent).toContain(
      `${T.fehlerPflichtfelder(T.zusatzFeld('periode'))} ${T.zusatzBleibtImKorb}`,
    );
  });

  it('gibt eine Art, die nur im Vorschlag steht, als ?art= an die Dokumentansicht weiter (Review #106)', async () => {
    await zeigen(dokument({ vorschlag: { art: 'LOHNABRECHNUNG' } }));
    const hinweis = element.querySelector('[data-test=hinweis-zusatz]');
    expect(hinweis?.textContent).toContain(T.zusatzErgaenzenArt('Lohnabrechnung'));
    expect(hinweis?.querySelector('a')?.getAttribute('href')).toBe(
      '/dokument/d1?art=LOHNABRECHNUNG',
    );
  });

  it('gibt eine inaktive Vorschlags-Art nicht weiter und verlangt zuerst eine aktive Art (Review #107)', async () => {
    const arten = ARTEN.map((a) => (a.code === 'LOHNABRECHNUNG' ? { ...a, aktiv: false } : a));
    await zeigen(dokument({ vorschlag: { art: 'LOHNABRECHNUNG' } }), 'inhaber', arten);
    const hinweis = element.querySelector('[data-test=hinweis-zusatz]');
    expect(hinweis?.querySelector('[data-test=art-inaktiv]')?.textContent).toBe(
      T.zusatzArtInaktiv('Lohnabrechnung'),
    );
    expect(hinweis?.textContent).not.toContain(T.zusatzErgaenzenArt('Lohnabrechnung'));
    expect(hinweis?.querySelector('a')?.getAttribute('href')).toBe('/dokument/d1');
  });

  it('zeigt keinen Zusatz-Hinweis, wenn das Zusatzfeld am Dokument steht', async () => {
    await zeigen(dokument({ art: 'LOHNABRECHNUNG', zusatz: { periode: '2026-10' } }));
    expect(element.querySelector('[data-test=hinweis-zusatz]')).toBeNull();
  });

  it('leert die vorgeschlagene Vertraulichkeit beim Wechsel der Art, ausser der Benutzer hat sie gewählt (Review PR #68, K3)', async () => {
    await zeigen(
      dokument({ vorschlag: { art: 'LIEFERANTENRECHNUNG', vertraulichkeit: 'INTERN' } }),
    );
    await klicken(T.aendern);
    const art = element.querySelector<HTMLSelectElement>('#d1-art')!;
    const vertraulichkeit = () => element.querySelector<HTMLSelectElement>('#d1-vertraulichkeit')!;
    const waehlen = async (select: HTMLSelectElement, wert: string) => {
      select.value = wert;
      select.dispatchEvent(new Event('change'));
      await fixture.whenStable();
    };
    expect(vertraulichkeit().value).toBe('INTERN');
    await waehlen(art, 'LOHNABRECHNUNG');
    expect(vertraulichkeit().value).toBe('');
    await waehlen(art, 'LIEFERANTENRECHNUNG');
    expect(vertraulichkeit().value).toBe('INTERN');
    await waehlen(vertraulichkeit(), 'NORMAL');
    await waehlen(art, 'LOHNABRECHNUNG');
    expect(vertraulichkeit().value).toBe('NORMAL');
  });

  describe('Partnersuche (Req 8, Folge Review #117)', () => {
    const MUELLER = [{ id: 'p2', name: 'Müller' }];
    const ANDERE_ART: Dokumentart = {
      ...ARTEN[0],
      code: 'ANDERE_RECHNUNG',
      name: 'Andere Rechnung',
      pflichtfelder: [],
    };
    const istKontaktAbruf = (r: { url: string }) => r.url === '/api/v1/kontakte';
    const trefferliste = () => element.querySelector('[data-test=partner-treffer]');

    async function oeffnen() {
      // Ohne `seiten`, damit kein Vorschau-Abruf läuft.
      await zeigen(dokument());
      await klicken(T.aendern);
    }

    function eingeben(wert: string) {
      const feld = element.querySelector<HTMLInputElement>('[data-test=partner-suche]')!;
      feld.value = wert;
      feld.dispatchEvent(new Event('input'));
    }

    function tippen(selektor: string) {
      element.querySelector<HTMLButtonElement>(selektor)!.click();
      fixture.detectChanges();
    }

    function abruf(q: string) {
      const anfrage = http.expectOne(istKontaktAbruf);
      // Der generierte Client kodiert den Parameter schon beim Setzen.
      expect(decodeURIComponent(anfrage.request.params.get('q') ?? '')).toBe(q);
      return anfrage;
    }

    async function mitGespeicherterArt(partnerId?: string) {
      await zeigen(
        dokument({ art: ARTEN[0].code, partnerId }),
        'inhaber',
        [...ARTEN, ANDERE_ART],
      );
      await klicken(T.aendern);
      const art = element.querySelector<HTMLSelectElement>('#d1-art')!;
      art.value = ANDERE_ART.code;
      art.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      await klicken(T.bestaetigen);
      http
        .expectOne({ method: 'PATCH', url: '/api/v1/dokumente/d1' })
        .flush(dokument({ art: ANDERE_ART.code, version: 4 }));
      await fixture.whenStable();
      http.expectOne('/api/v1/dokumente/d1/bestaetigen').flush(null, {
        status: 500,
        statusText: 'Internal Server Error',
      });
      await fixture.whenStable();
    }

    it('zeigt den Suchhinweis im Info-Symbol und den erkannten Partner weiterhin sichtbar', async () => {
      await zeigen(dokument({ vorschlag: { partnerName: 'Muster AG' } }));
      await klicken(T.aendern);
      const feld = element.querySelector<HTMLInputElement>('[data-test=partner-suche]')!;
      expect(feld.getAttribute('aria-describedby')).toBe('d1-partner-hinweis d1-partner-vorschlag');
      const vorschlag = element.querySelector<HTMLElement>('#d1-partner-vorschlag')!;
      expect(vorschlag.textContent).toContain(T.partnerVorschlag('Muster AG'));
      const info = element.querySelector('app-info')!;
      expect(info.closest('label')).toBeNull();
      const blase = info.querySelector<HTMLElement>('#d1-partner-hinweis')!;
      expect(blase.textContent).toBe(T.partnerSuchenHinweis);
      expect(blase.classList.contains('offen')).toBe(false);
      info.querySelector<HTMLButtonElement>('button')!.click();
      fixture.detectChanges();
      expect(blase.classList.contains('offen')).toBe(true);
    });

    it('berücksichtigt eine Partnerauswahl nach einem fehlgeschlagenen Bestätigen beim nächsten Speichern', async () => {
      await mitGespeicherterArt();
      eingeben('Mü');
      await new Promise((resolve) => setTimeout(resolve, 350));
      abruf('Mü').flush(MUELLER);
      fixture.detectChanges();
      tippen('[data-test=partner-treffer] button');
      await klicken(T.bestaetigen);
      http.expectOne({ method: 'PATCH', url: '/api/v1/dokumente/d1' })
        .flush(dokument({ art: ANDERE_ART.code, version: 5 }));
      await fixture.whenStable();
      const bestaetigung = http.expectOne('/api/v1/dokumente/d1/bestaetigen');
      expect(bestaetigung.request.body.partnerId).toBe('p2');
      bestaetigung.flush(null, { status: 202, statusText: 'Accepted' });
      await fixture.whenStable();
    });

    it('berücksichtigt das Entfernen eines Partners nach einem fehlgeschlagenen Bestätigen beim nächsten Speichern', async () => {
      await mitGespeicherterArt('p1');
      tippen('[data-test=partner-gewaehlt]');
      await klicken(T.bestaetigen);
      http
        .expectOne({ method: 'PATCH', url: '/api/v1/dokumente/d1' })
        .flush(dokument({ art: ANDERE_ART.code, version: 5 }));
      await fixture.whenStable();
      const bestaetigung = http.expectOne('/api/v1/dokumente/d1/bestaetigen');
      expect(bestaetigung.request.body.partnerId).toBeNull();
      bestaetigung.flush(null, { status: 202, statusText: 'Accepted' });
      await fixture.whenStable();
    });

    it('setzt den Bestätigungsmarker nicht allein durch eine Partnersuche zurück', async () => {
      await mitGespeicherterArt();
      eingeben('Mü');
      await new Promise((resolve) => setTimeout(resolve, 350));
      abruf('Mü').flush([]);
      fixture.detectChanges();
      await klicken(T.bestaetigen);
      http.expectNone({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
      const bestaetigung = http.expectOne('/api/v1/dokumente/d1/bestaetigen');
      expect(bestaetigung.request.body.partnerId).toBeNull();
      bestaetigung.flush(null, { status: 202, statusText: 'Accepted' });
      await fixture.whenStable();
    });

    describe('Partner auf der Karte anlegen (Req 8.14)', () => {
      async function starten() {
        await zeigen(MIT_VORSCHLAG);
        await klicken(T.aendern);
        await klicken(T.partnerNeuOeffnen);
        expect(element.querySelector<HTMLInputElement>('[data-test=partner-neu-name]')!.value).toBe(
          'Muster AG',
        );
        const typ = element.querySelector<HTMLSelectElement>('[data-test=partner-neu-typ]')!;
        typ.value = 'ORGANISATION';
        typ.dispatchEvent(new Event('change'));
        fixture.detectChanges();
      }

      async function pruefen(kontakte: object[] = []) {
        await klicken(T.partnerNeuPruefen);
        const suche = http.expectOne((r) => r.method === 'GET' && r.url === '/api/v1/kontakte');
        expect(decodeURIComponent(suche.request.params.get('q') ?? '')).toBe('Muster AG');
        suche.flush(kontakte);
        await fixture.whenStable();
      }

      it('legt erst nach Dublettenprüfung an und sendet die Zuordnung erst beim Bestätigen', async () => {
        await starten();
        await pruefen();
        expect(element.textContent).toContain(T.partnerNeuKeine);
        await klicken(T.partnerNeuSpeichern);
        const anlage = http.expectOne({ method: 'POST', url: '/api/v1/kontakte' });
        expect(anlage.request.body).toEqual({ name: 'Muster AG', typ: 'ORGANISATION' });
        expect(anlage.request.headers.get('Idempotency-Key')).toMatch(
          /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
        );
        http.expectNone((r) => r.url.startsWith('/api/v1/dokumente/d1'));
        anlage.flush({ id: 'k-neu', name: 'Muster AG', typ: 'ORGANISATION' });
        await fixture.whenStable();
        expect(element.querySelector('[data-test=partner-gewaehlt]')).not.toBeNull();
        await klicken(T.bestaetigen);
        const bestaetigung = http.expectOne({
          method: 'POST',
          url: '/api/v1/dokumente/d1/bestaetigen',
        });
        expect(bestaetigung.request.body.partnerId).toBe('k-neu');
        bestaetigung.flush(dokument());
        await fixture.whenStable();
      });

      it('sendet bei Wiederholung nach Netzfehler denselben Idempotency-Key', async () => {
        await starten();
        await pruefen();
        await klicken(T.partnerNeuSpeichern);
        const ersteAnlage = http.expectOne({ method: 'POST', url: '/api/v1/kontakte' });
        const schluessel = ersteAnlage.request.headers.get('Idempotency-Key');
        expect(schluessel).toMatch(
          /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i,
        );
        ersteAnlage.flush({}, { status: 0, statusText: 'Netzwerkfehler' });
        await fixture.whenStable();

        await pruefen();
        await klicken(T.partnerNeuSpeichern);
        const wiederholung = http.expectOne({ method: 'POST', url: '/api/v1/kontakte' });
        expect(wiederholung.request.headers.get('Idempotency-Key')).toBe(schluessel);
        wiederholung.flush({ id: 'k-neu', name: 'Muster AG', typ: 'ORGANISATION' });
        await fixture.whenStable();
      });

      it('lässt einen ähnlichen Kontakt statt der Neuanlage wählen', async () => {
        await starten();
        await pruefen([{ id: 'k-alt', name: 'Muster AG', ort: 'Altdorf' }]);
        expect(element.textContent).toContain(T.partnerNeuAehnliche);
        await klicken('Muster AG, Altdorf');
        expect(element.querySelector('[data-test=partner-gewaehlt]')).not.toBeNull();
        http.expectNone({ method: 'POST', url: '/api/v1/kontakte' });
      });

      it('verlangt eine erneute Prüfung nach Namensänderung', async () => {
        await starten();
        await pruefen();
        const name = element.querySelector<HTMLInputElement>('[data-test=partner-neu-name]')!;
        name.value = 'Andere AG';
        name.dispatchEvent(new Event('input'));
        fixture.detectChanges();
        expect(element.querySelector('[data-test=partner-neu-speichern]')).toBeNull();
        expect(element.querySelector('[data-test=partner-neu-pruefen]')).not.toBeNull();
      });

      it.each([0, 409])(
        'meldet Fehler %s und legt keinen Partner am Dokument fest',
        async (status) => {
          await starten();
          await pruefen();
          await klicken(T.partnerNeuSpeichern);
          http
            .expectOne({ method: 'POST', url: '/api/v1/kontakte' })
            .flush({}, { status, statusText: 'Fehler' });
          await fixture.whenStable();
          expect(
            element.querySelector('[data-test=partner-neu] [role=alert]')?.textContent?.trim(),
          ).toBe(status === 409 ? T.partnerNeuKonflikt : T.partnerNeuVerbindung);
          expect(element.querySelector('[data-test=partner-gewaehlt]')).toBeNull();
          expect(element.querySelector('[data-test=partner-neu-speichern]')).toBeNull();
        },
      );

      it('zeigt einen Suchfehler und verhindert die Neuanlage', async () => {
        await starten();
        await klicken(T.partnerNeuPruefen);
        http
          .expectOne((r) => r.method === 'GET' && r.url === '/api/v1/kontakte')
          .flush({}, { status: 500, statusText: 'Fehler' });
        await fixture.whenStable();
        expect(element.querySelector('[data-test=partner-neu] [role=alert]')).not.toBeNull();
        expect(element.querySelector('[data-test=partner-neu-speichern]')).toBeNull();
      });

      it('bietet die Anlage ohne A12 nicht an', async () => {
        await zeigen(MIT_VORSCHLAG, 'geschaeftsstelle');
        await klicken(T.aendern);
        expect(element.querySelector('[data-test=partner-neu-oeffnen]')).toBeNull();
      });

      it('behält den angelegten Kontakt beim Verwerfen des Kartenentwurfs ohne Dokumentzuordnung', async () => {
        await starten();
        await pruefen();
        await klicken(T.partnerNeuSpeichern);
        http
          .expectOne({ method: 'POST', url: '/api/v1/kontakte' })
          .flush({ id: 'k-neu', name: 'Muster AG' });
        await fixture.whenStable();
        await klicken(T.aendernSchliessen);
        expect(element.querySelector('[data-test=partner-gewaehlt]')).toBeNull();
        http.expectNone((r) => r.url.startsWith('/api/v1/dokumente/d1'));
        await klicken(T.aendern);
        expect(element.querySelector('[data-test=partner-gewaehlt]')).toBeNull();
      });
    });

    it('zeigt nach Wählen und Entfernen keine Antwort eines noch laufenden Abrufs (wie Review #107)', async () => {
      await oeffnen();
      vi.useFakeTimers();
      try {
        eingeben('Mü');
        await vi.advanceTimersByTimeAsync(400);
        abruf('Mü').flush(MUELLER);
        fixture.detectChanges();
        expect(trefferliste()).not.toBeNull();
        eingeben('Mül');
        await vi.advanceTimersByTimeAsync(350);
        const offen = abruf('Mül');
        tippen('[data-test=partner-treffer] button');
        tippen('[data-test=partner-gewaehlt]');
        expect(offen.cancelled).toBe(true);
        expect(trefferliste()).toBeNull();
        await vi.advanceTimersByTimeAsync(1000);
        fixture.detectChanges();
        expect(trefferliste()).toBeNull();
        http.expectNone(istKontaktAbruf);
      } finally {
        vi.useRealTimers();
      }
    });

    it('schickt nach Wählen während der Wartezeit und Entfernen keinen Abruf (wie Review #106)', async () => {
      await oeffnen();
      vi.useFakeTimers();
      try {
        eingeben('Mü');
        await vi.advanceTimersByTimeAsync(400);
        abruf('Mü').flush(MUELLER);
        fixture.detectChanges();
        eingeben('Mül');
        tippen('[data-test=partner-treffer] button');
        tippen('[data-test=partner-gewaehlt]');
        await vi.advanceTimersByTimeAsync(400);
        fixture.detectChanges();
        http.expectNone(istKontaktAbruf);
        expect(trefferliste()).toBeNull();
      } finally {
        vi.useRealTimers();
      }
    });

    it('sucht nach dem Entfernen mit derselben Eingabe erneut', async () => {
      await oeffnen();
      vi.useFakeTimers();
      try {
        for (let i = 0; i < 2; i++) {
          eingeben('Mül');
          await vi.advanceTimersByTimeAsync(400);
          abruf('Mül').flush(MUELLER);
          fixture.detectChanges();
          expect(trefferliste()).not.toBeNull();
          tippen('[data-test=partner-treffer] button');
          tippen('[data-test=partner-gewaehlt]');
        }
      } finally {
        vi.useRealTimers();
      }
    });

    it('sucht unter 2 Zeichen nicht', async () => {
      await oeffnen();
      vi.useFakeTimers();
      try {
        eingeben('M');
        await vi.advanceTimersByTimeAsync(400);
        fixture.detectChanges();
        http.expectNone(istKontaktAbruf);
        expect(trefferliste()).toBeNull();
        expect(element.textContent).not.toContain(T.partnerKeine);
      } finally {
        vi.useRealTimers();
      }
    });
  });

  describe('Sitzungsentwurf (O.10)', () => {
    it('speichert bei 401 nur Metadaten, stellt sie sichtbar wieder her und löscht nach Erfolg', async () => {
      const d = dokument({
        id: 'doc-401',
        art: 'LIEFERANTENRECHNUNG',
        vorschlag: {
          art: 'LIEFERANTENRECHNUNG',
          titel: 'Vorgeschlagener Titel',
          dokumenttext: 'SYNTHETISCHER OCR-TEXT',
        },
      });
      await zeigen(d);
      await klicken(T.aendern);
      const titel = element.querySelector<HTMLInputElement>('#doc-401-titel')!;
      titel.value = 'Korrigierter Titel';
      titel.dispatchEvent(new Event('input'));
      await klicken(T.bestaetigen);
      zustand.set('abgelaufen');
      await antworten('/api/v1/dokumente/doc-401/bestaetigen', null, 401, 'Unauthorized');

      const entwurfSpeicher = TestBed.inject(EingangskorbEntwurfSpeicher);
      const gespeichert = entwurfSpeicher.lesen('u-1', 'doc-401');
      expect(gespeichert?.entwurf.titel).toBe('Korrigierter Titel');
      expect(JSON.stringify(gespeichert)).not.toContain('SYNTHETISCHER OCR-TEXT');

      zustand.set('angemeldet');
      fixture.destroy();
      await montieren(d);
      expect(
        element.querySelector('[role=status][data-test=entwurf-wiederhergestellt]')?.textContent,
      ).toContain(T.entwurfWiederhergestellt);
      await klicken(T.aendern);
      expect(element.querySelector<HTMLInputElement>('#doc-401-titel')?.value).toBe(
        'Korrigierter Titel',
      );
      await klicken(T.bestaetigen);
      await antworten('/api/v1/dokumente/doc-401/bestaetigen', null, 202, 'Accepted');
      expect(entwurfSpeicher.lesen('u-1', 'doc-401')).toBeNull();
      expect(element.querySelector('[data-test=entwurf-wiederhergestellt]')).toBeNull();
    });

    it('verwirft den wiederhergestellten Entwurf und bewahrt Listenfelder als Rohwerte', async () => {
      const d = dokument({
        id: 'doc-liste',
        art: 'LIST',
        zusatz: { stichworte: ['eins', ' zwei '] },
      });
      await zeigen(d, 'geschaeftsstelle', [LIST_ART]);
      await klicken(T.bestaetigen);
      zustand.set('abgelaufen');
      await antworten('/api/v1/dokumente/doc-liste', null, 401, 'Unauthorized');
      const entwurfSpeicher = TestBed.inject(EingangskorbEntwurfSpeicher);
      expect(entwurfSpeicher.lesen('u-1', 'doc-liste')?.zusatz['stichworte']).toBe('eins\n zwei ');

      zustand.set('angemeldet');
      fixture.destroy();
      await montieren(d, [LIST_ART]);
      await klicken(T.entwurfVerwerfen);
      expect(entwurfSpeicher.lesen('u-1', 'doc-liste')).toBeNull();
      expect(element.querySelector('[data-test=entwurf-wiederhergestellt]')).toBeNull();
    });

    it.each(['blockiert', 'voll'] as const)(
      'arbeitet bei %s sessionStorage ohne gespeicherten Entwurf weiter',
      async (zustandSpeicher) => {
        const d = dokument({
          id: 'doc-storage',
          art: 'LIEFERANTENRECHNUNG',
          vorschlag: { art: 'LIEFERANTENRECHNUNG', titel: 'Probe' },
        });
        await zeigen(d);
        if (zustandSpeicher === 'blockiert') {
          speicher.fehler = true;
        } else {
          speicher.voll = true;
        }
        await klicken(T.bestaetigen);
        zustand.set('abgelaufen');
        await antworten('/api/v1/dokumente/doc-storage/bestaetigen', null, 401, 'Unauthorized');
        expect(element.querySelector('[role=alert]')?.textContent).toContain(
          TEXTE.anmeldung.abgelaufen,
        );
        expect(element.querySelector('[data-test=entwurf-wiederhergestellt]')).toBeNull();
        expect(TestBed.inject(EingangskorbEntwurfSpeicher).lesen('u-1', 'doc-storage')).toBeNull();
      },
    );

    it('speichert keinen Entwurf oberhalb der Grössengrenze', async () => {
      const d = dokument({
        id: 'doc-gross',
        art: 'LIEFERANTENRECHNUNG',
        vorschlag: { art: 'LIEFERANTENRECHNUNG', titel: 'x'.repeat(20_000) },
      });
      await zeigen(d);
      await klicken(T.bestaetigen);
      zustand.set('abgelaufen');
      await antworten('/api/v1/dokumente/doc-gross/bestaetigen', null, 401, 'Unauthorized');
      expect(TestBed.inject(EingangskorbEntwurfSpeicher).lesen('u-1', 'doc-gross')).toBeNull();
    });
  });

  describe('Listenfelder (Arrays) im Zusatz-Schema', () => {
    const VERBAND_ART: Dokumentart = {
      ...VHF_ART,
      pflichtfelder: [...VHF_ART.pflichtfelder, 'zusatz.verband'],
      zusatzSchema: {
        type: 'object',
        properties: {
          ...(VHF_ART.zusatzSchema as { properties: object }).properties,
          verband: {
            type: 'array',
            items: { type: 'string', enum: ['vhf', 'gsk'] },
            'x-labels': { vhf: 'VHF', gsk: 'GSK' },
            minItems: 1,
            uniqueItems: true,
          },
          stichworte: { type: 'array', items: { type: 'string' } },
        },
      },
    };
    const feldAusfuellen = () => {
      const textfeld = (id: string, value: string) => {
        const input = element.querySelector<HTMLInputElement>(id)!;
        input.value = value;
        input.dispatchEvent(new Event('input'));
      };
      textfeld('#d1-zusatz-reihe', 'Bulletin');
      textfeld('#d1-zusatz-ausgabe', '12');
      textfeld('#d1-zusatz-jahr', '2026');
      const fachgebiet = element.querySelector<HTMLSelectElement>('#d1-zusatz-fachgebiet')!;
      fachgebiet.value = 'Technik';
      fachgebiet.dispatchEvent(new Event('change'));
    };
    const checkbox = (wert: string) =>
      element.querySelector<HTMLInputElement>(
        `[data-test=listenfeld] input[type=checkbox][value=${wert}]`,
      )!;
    async function umschalten(wert: string) {
      checkbox(wert).click();
      await fixture.whenStable();
    }

    it('zeigt ein Mehrfachfeld als Checkbox-Gruppe mit Beschriftung, Pflichtstern und Hinweis', async () => {
      await zeigen(dokument({ art: 'BULLETIN' }), 'geschaeftsstelle', [VERBAND_ART]);
      await klicken(T.aendern);
      const gruppe = element.querySelector<HTMLFieldSetElement>('fieldset[data-test=listenfeld]')!;
      expect(gruppe.querySelector('legend')?.textContent).toContain('Verband');
      expect(gruppe.querySelector('legend')?.textContent).toContain('*');
      expect([...gruppe.querySelectorAll('label')].map((l) => l.textContent?.trim())).toEqual([
        'VHF',
        'GSK',
      ]);
      expect(checkbox('vhf').checked).toBe(false);
      expect(checkbox('vhf').getAttribute('aria-required')).toBe('true');
      expect(gruppe.textContent).toContain('Mindestens einen Wert auswählen.');
    });

    it('zeigt die gespeicherten Werte als gewählt', async () => {
      await zeigen(
        dokument({ art: 'BULLETIN', zusatz: { verband: ['gsk'] } }),
        'geschaeftsstelle',
        [VERBAND_ART],
      );
      await klicken(T.aendern);
      expect(checkbox('vhf').checked).toBe(false);
      expect(checkbox('gsk').checked).toBe(true);
    });

    it('meldet ein leeres Pflicht-Listenfeld und sendet nichts', async () => {
      await zeigen(dokument({ art: 'BULLETIN' }), 'geschaeftsstelle', [VERBAND_ART]);
      await klicken(T.bestaetigen);
      feldAusfuellen();
      await klicken(T.bestaetigen);
      http.expectNone({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
      expect(element.textContent).toContain(T.fehlerPflichtfelder(feldName('zusatz.verband')));
      expect(checkbox('vhf').getAttribute('aria-invalid')).toBe('true');
    });

    it('zeigt ohne x-labels den Rohwert; der Wert der Checkbox bleibt vhf', async () => {
      const ohne = {
        ...VERBAND_ART,
        zusatzSchema: {
          type: 'object',
          properties: {
            ...(VERBAND_ART.zusatzSchema as { properties: object }).properties,
            verband: {
              type: 'array',
              items: { type: 'string', enum: ['vhf', 'gsk'] },
              minItems: 1,
            },
          },
        },
      };
      await zeigen(dokument({ art: 'BULLETIN' }), 'geschaeftsstelle', [ohne]);
      await klicken(T.aendern);
      const gruppe = element.querySelector<HTMLFieldSetElement>('fieldset[data-test=listenfeld]')!;
      expect([...gruppe.querySelectorAll('label')].map((l) => l.textContent?.trim())).toEqual([
        'vhf',
        'gsk',
      ]);
    });

    it('sendet die gewählten Werte als Array an PATCH und bestätigt danach', async () => {
      await zeigen(dokument({ art: 'BULLETIN' }), 'geschaeftsstelle', [VERBAND_ART]);
      await klicken(T.bestaetigen);
      feldAusfuellen();
      await umschalten('gsk');
      await umschalten('vhf');
      await klicken(T.bestaetigen);
      const patch = http.expectOne({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
      expect(patch.request.body.zusatz.verband).toEqual(['vhf', 'gsk']);
      patch.flush(dokument({ art: 'BULLETIN', version: 4, zusatz: patch.request.body.zusatz }));
      await fixture.whenStable();
      http
        .expectOne('/api/v1/dokumente/d1/bestaetigen')
        .flush(null, { status: 202, statusText: 'Accepted' });
      await fixture.whenStable();
      expect(erledigt).toHaveLength(1);
    });

    it('lässt Auswahl wieder abwählen und meldet dann den Pflichtfehler', async () => {
      await zeigen(
        dokument({ art: 'BULLETIN', zusatz: { verband: ['vhf'] } }),
        'geschaeftsstelle',
        [VERBAND_ART],
      );
      await klicken(T.bestaetigen);
      feldAusfuellen();
      await umschalten('vhf');
      await klicken(T.bestaetigen);
      http.expectNone({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
      expect(element.textContent).toContain(T.fehlerPflichtfelder(feldName('zusatz.verband')));
    });

    it('bearbeitet eine Liste freier Texte mit Hinzufügen (Knopf und Enter) und Entfernen', async () => {
      await zeigen(
        dokument({ art: 'BULLETIN', zusatz: { verband: ['vhf'] } }),
        'geschaeftsstelle',
        [VERBAND_ART],
      );
      await klicken(T.aendern);
      const eingabe = element.querySelector<HTMLInputElement>('#d1-zusatz-stichworte')!;
      eingabe.value = 'Eis';
      eingabe.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
      await fixture.whenStable();
      eingabe.value = 'Bad';
      await klicken('Hinzufügen');
      const eintraege = () =>
        [...element.querySelectorAll('.eintraege li > span:first-child')].map((e) =>
          e.textContent?.trim(),
        );
      expect(eintraege()).toEqual(['Eis', 'Bad']);
      await klicken('Entfernen');
      expect(eintraege()).toEqual(['Bad']);
    });

    it('übernimmt einen getippten, nicht bestätigten Eintrag beim Verlassen des Felds', async () => {
      await zeigen(
        dokument({ art: 'BULLETIN', zusatz: { verband: ['vhf'] } }),
        'geschaeftsstelle',
        [VERBAND_ART],
      );
      await klicken(T.aendern);
      const eingabe = element.querySelector<HTMLInputElement>('#d1-zusatz-stichworte')!;
      eingabe.value = 'Rechnung';
      eingabe.dispatchEvent(new Event('blur'));
      await fixture.whenStable();
      expect(
        [...element.querySelectorAll('.eintraege li > span:first-child')].map((e) =>
          e.textContent?.trim(),
        ),
      ).toEqual(['Rechnung']);
      expect(eingabe.value).toBe('');
    });

    it('zeigt einen Altwert ausserhalb des Schemas als gewählt und lässt ihn abwählen', async () => {
      await zeigen(
        dokument({ art: 'BULLETIN', zusatz: { verband: ['alt', 'vhf'] } }),
        'geschaeftsstelle',
        [VERBAND_ART],
      );
      await klicken(T.aendern);
      expect(checkbox('alt').checked).toBe(true);
      await umschalten('gsk');
      expect(checkbox('alt').checked).toBe(true);
    });

    it('erkennt ein Pflichtfeld, das nur im Schema unter `required` steht (Seed vhf-gsk)', async () => {
      const nurSchema: Dokumentart = {
        ...VERBAND_ART,
        pflichtfelder: VHF_ART.pflichtfelder,
        zusatzSchema: { ...(VERBAND_ART.zusatzSchema as object), required: ['verband'] },
      };
      await zeigen(dokument({ art: 'BULLETIN' }), 'geschaeftsstelle', [nurSchema]);
      await klicken(T.aendern);
      expect(checkbox('vhf').getAttribute('aria-required')).toBe('true');
      await klicken(T.bestaetigen);
      feldAusfuellen();
      await klicken(T.bestaetigen);
      http.expectNone({ method: 'PATCH', url: '/api/v1/dokumente/d1' });
      expect(element.textContent).toContain(T.fehlerPflichtfelder(feldName('zusatz.verband')));
    });
  });
});
