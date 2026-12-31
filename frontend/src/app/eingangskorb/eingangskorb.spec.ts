import { HttpHeaders, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Dokument, provideApi } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { Aktion, Rolle, darf } from '../gemeinsam/anmeldung/rechte';
import { EingangskorbZaehler } from '../gemeinsam/eingangskorb-zaehler';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { Eingangskorb } from './eingangskorb';

const T = TEXTE.eingangskorb;

const dokument = (id: string, titel: string): Dokument => ({
  id,
  titel,
  eingang: '2026-11-08T09:30:00Z',
  quelle: 'UPLOAD',
  tags: [],
  vertraulichkeit: 'PERSONAL',
  status: 'EINGANGSKORB',
  fristAbgelaufen: false,
  version: 1,
  warnungen: [],
  pdfaFehlt: false,
  unsicher: [],
  versionen: [],
  klassifikationen: {},
  klassifikationenUngueltig: [],
  seitenvermerke: [],
  art: 'QUITTUNG',
});

class ZaehlerAttrappe extends EingangskorbZaehler {
  readonly anzahl = signal<number | null>(null);
  aufgefrischt = 0;
  override auffrischen() {
    this.aufgefrischt++;
  }
}

describe('Eingangskorb (Req 8.1, 8.6)', () => {
  let fixture: ComponentFixture<Eingangskorb>;
  let element: HTMLElement;
  let http: HttpTestingController;
  let zaehler: ZaehlerAttrappe;
  const benutzerRolle = signal<Rolle | null>(null);

  beforeEach(async () => {
    benutzerRolle.set('inhaber');
    zaehler = new ZaehlerAttrappe();
    TestBed.configureTestingModule({
      imports: [Eingangskorb],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideApi(''),
        {
          provide: AnmeldungService,
          useValue: {
            darf: (a: Aktion) => darf(benutzerRolle(), a),
            benutzer: () =>
              benutzerRolle()
                ? { id: 'test', name: 'Test', mandant: 'urinet', rolle: benutzerRolle() }
                : null,
            zustand: () => 'abgemeldet',
          },
        },
        { provide: EingangskorbZaehler, useValue: zaehler },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(Eingangskorb);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
    http.expectOne('/api/v1/dokumentarten').flush([]);
  });

  afterEach(() => {
    http
      .match((anfrage) => anfrage.url === '/api/v1/stapel')
      .forEach((anfrage) => {
        if (!anfrage.cancelled) anfrage.flush([]);
      });
    http
      .match((anfrage) => anfrage.url === '/api/v1/dubletten')
      .forEach((anfrage) => {
        if (!anfrage.cancelled) anfrage.flush([]);
      });
    http.verify();
  });

  async function seite(seite: number, eintraege: Dokument[], gesamt: number, kiFreigegeben = true) {
    http.expectOne(`/api/v1/eingangskorb?groesse=20&seite=${seite}`).flush({
      eintraege,
      gesamt,
      seite,
      groesse: 20,
      kiFreigegeben,
    });
    await fixture.whenStable();
  }

  const titel = () => [...element.querySelectorAll('h2')].map((h) => h.textContent?.trim());

  it('zeigt die Einträge in der Reihenfolge des Archivs und lädt weitere nach', async () => {
    await seite(0, [dokument('a', 'Neu'), dokument('b', 'Älter')], 3);
    expect(titel()).toEqual(['Neu', 'Älter']);
    expect(element.querySelector('[data-test=anzahl]')?.textContent).toContain(T.anzahl(2, 3));
    const mehr = [...element.querySelectorAll('button')].find(
      (b) => b.textContent?.trim() === T.mehr,
    )!;
    mehr.click();
    await seite(1, [dokument('c', 'Am ältesten')], 3);
    expect(titel()).toEqual(['Neu', 'Älter', 'Am ältesten']);
    expect(
      [...element.querySelectorAll('button')].some((b) => b.textContent?.trim() === T.mehr),
    ).toBe(false);
  });

  it('verbirgt die KI-Neuanforderung, wenn der Mandant die KI-Texte nicht freigegeben hat', async () => {
    await seite(0, [dokument('a', 'Ohne KI-Freigabe')], 1, false);

    expect(titel()).toEqual(['Ohne KI-Freigabe']);
    expect(element.textContent).not.toContain(T.kiVorschlagNeuAnfordern);
  });

  it('hängt beim Nachladen keine Dokumente doppelt an (Review PR #68, K2)', async () => {
    await seite(0, [dokument('a', 'Neu'), dokument('b', 'Älter')], 4);
    [...element.querySelectorAll('button')].find((b) => b.textContent?.trim() === T.mehr)!.click();
    await seite(1, [dokument('b', 'Älter'), dokument('c', 'Am ältesten')], 4);
    expect(titel()).toEqual(['Neu', 'Älter', 'Am ältesten']);
  });

  it('zeigt einen leeren Eingangskorb', async () => {
    await seite(0, [], 0);
    expect(element.querySelector('[data-test=leer]')?.textContent).toContain(T.leer);
  });

  it('weist berechtigte Rollen auf angehaltene Stapel hin', async () => {
    await seite(0, [], 0);
    const anfrage = http.expectOne('/api/v1/stapel?status=ANGEHALTEN');
    anfrage.flush([{ id: 'stapel-a', status: 'ANGEHALTEN' }]);
    await fixture.whenStable();
    expect(element.querySelector('[data-test=stapel-hinweis]')?.textContent).toContain(
      T.angehalteneStapel(1),
    );
    expect(element.querySelector('[data-test=stapel-hinweis] a')?.getAttribute('href')).toBe(
      '/stapel',
    );
    expect(element.querySelector('.treuhaender-hinweis')).toBeNull();
  });

  it('erklärt dem Treuhänder den leeren, nach Sichtbarkeit gefilterten Eingangskorb', async () => {
    benutzerRolle.set('treuhaender');
    fixture.detectChanges();
    await seite(0, [], 0);
    expect(element.querySelector('[data-test=leer]')?.textContent).toContain(T.leer);
    expect(element.querySelector('.treuhaender-hinweis')?.textContent).toContain(
      T.leerHinweisTreuhaender,
    );
  });

  it('lädt nach einer Aktion neu, meldet sie und frischt den Zähler auf', async () => {
    await seite(0, [dokument('a', 'Neu')], 1);
    [...element.querySelectorAll('button')]
      .find((b) => b.textContent?.trim() === T.bestaetigen)!
      .click();
    await fixture.whenStable();
    http
      .expectOne('/api/v1/dokumente/a/bestaetigen')
      .flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
    await seite(0, [], 0);
    expect(element.querySelector('[data-test=meldung]')?.textContent).toContain(
      T.erfolgBestaetigt('Neu'),
    );
    expect(zaehler.aufgefrischt).toBe(1);
    expect(document.activeElement?.tagName).toBe('H1');
  });

  it('entfernt eine bearbeitet bestätigte Karte nach erfolgreichem Neuladen trotz vorherigem Ladefehler', async () => {
    await seite(0, [dokument('a', 'Vorher')], 1);
    const karte = element.querySelector<HTMLElement>('app-eingangskorb-karte')!;
    [...karte.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.aendern)!
      .click();
    await fixture.whenStable();
    const titelEingabe = karte.querySelector<HTMLInputElement>('#a-titel')!;
    titelEingabe.value = 'Bearbeitet';
    titelEingabe.dispatchEvent(new Event('input'));
    karte
      .querySelector<HTMLFormElement>('form')!
      .querySelector<HTMLButtonElement>('button[type=submit]')!
      .click();
    await fixture.whenStable();

    http
      .expectOne('/api/v1/dokumente/a/bestaetigen')
      .flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
    http
      .expectOne('/api/v1/eingangskorb?groesse=20&seite=0')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();

    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.neuLaden)!
      .click();
    await fixture.whenStable();
    await seite(0, [], 0);

    expect(element.querySelectorAll('app-eingangskorb-karte')).toHaveLength(0);
    expect(element.querySelector('[data-test=leer]')?.textContent).toContain(T.leer);
  });

  it('behält den Marker einer bestätigten Karte beim Laden weiterer Einträge nach einem Ladefehler', async () => {
    await seite(0, [dokument('a', 'Bearbeitet'), dokument('b', 'Zweites')], 3);
    const klicken = async (wurzel: HTMLElement, text: string) => {
      [...wurzel.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === text)!
        .click();
      await fixture.whenStable();
    };
    const karten = element.querySelectorAll<HTMLElement>('app-eingangskorb-karte');
    const annahme = { status: 202, statusText: 'Accepted' };
    await klicken(karten[0], T.aendern);
    await klicken(karten[0], T.bestaetigen);
    http.expectOne('/api/v1/dokumente/a/bestaetigen').flush(null, annahme);
    await fixture.whenStable();
    http
      .expectOne('/api/v1/eingangskorb?groesse=20&seite=0')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();

    await klicken(element, T.mehr);
    await seite(1, [dokument('c', 'Drittes')], 3);
    await klicken(karten[1], T.bestaetigen);
    http.expectOne('/api/v1/dokumente/b/bestaetigen').flush(null, annahme);
    await fixture.whenStable();
    await seite(0, [dokument('c', 'Drittes')], 1);

    expect(element.querySelectorAll('app-eingangskorb-karte')).toHaveLength(1);
    expect(element.textContent).not.toContain('Bearbeitet');
  });

  it('schützt einen erneut bearbeiteten Kartenentwurf nach einem Ladefehler', async () => {
    await seite(0, [dokument('a', 'Vorher')], 1);
    const karte = element.querySelector<HTMLElement>('app-eingangskorb-karte')!;
    [...karte.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.aendern)!
      .click();
    await fixture.whenStable();
    const titelEingabe = karte.querySelector<HTMLInputElement>('#a-titel')!;
    titelEingabe.value = 'Bestätigt';
    titelEingabe.dispatchEvent(new Event('input'));
    karte
      .querySelector<HTMLFormElement>('form')!
      .querySelector<HTMLButtonElement>('button[type=submit]')!
      .click();
    await fixture.whenStable();

    http
      .expectOne('/api/v1/dokumente/a/bestaetigen')
      .flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
    http
      .expectOne('/api/v1/eingangskorb?groesse=20&seite=0')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();

    titelEingabe.value = 'Neuer Entwurf';
    titelEingabe.dispatchEvent(new Event('input', { bubbles: true }));
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.neuLaden)!
      .click();
    await fixture.whenStable();
    await seite(0, [], 0);

    expect(element.querySelectorAll('app-eingangskorb-karte')).toHaveLength(1);
    expect(element.querySelector<HTMLInputElement>('#a-titel')?.value).toBe('Neuer Entwurf');
  });

  it('schützt eine geänderte Auswahl nach einem Ladefehler', async () => {
    await seite(0, [dokument('a', 'Vorher')], 2);
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.aendern)!
      .click();
    await fixture.whenStable();
    const karte = element.querySelector<HTMLElement>('app-eingangskorb-karte')!;
    const vertraulichkeit = element.querySelector<HTMLSelectElement>('#a-vertraulichkeit')!;
    vertraulichkeit.value = 'INTERN';
    vertraulichkeit.dispatchEvent(new Event('change', { bubbles: true }));

    [...karte.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.bestaetigen)!
      .click();
    await fixture.whenStable();
    http
      .expectOne('/api/v1/dokumente/a/bestaetigen')
      .flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
    http
      .expectOne('/api/v1/eingangskorb?groesse=20&seite=0')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();

    vertraulichkeit.value = 'PERSONAL';
    vertraulichkeit.dispatchEvent(new Event('change', { bubbles: true }));
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.neuLaden)!
      .click();
    await fixture.whenStable();
    await seite(0, [], 0);

    expect(element.querySelectorAll('app-eingangskorb-karte')).toHaveLength(1);
    expect(element.querySelector<HTMLSelectElement>('#a-vertraulichkeit')?.value).toBe('PERSONAL');
  });

  it('kündigt den Wechsel des lokalen Zustands zentral an', async () => {
    const ohneErgebnis = {
      ...dokument('a', 'Statusbeleg'),
      lokalerKlassifizierungszustand: 'OHNE_ERGEBNIS' as const,
    };
    await seite(0, [ohneErgebnis], 1);

    element.querySelector<HTMLButtonElement>('[data-test=online-vorschlag-anfordern]')!.click();
    await fixture.whenStable();
    const anforderung = http.expectOne('/api/v1/dokumente/a/ki-vorschlag');
    expect(anforderung.request.headers.get('If-Match')).toBe('"1"');
    anforderung.flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
    await seite(0, [{ ...ohneErgebnis, lokalerKlassifizierungszustand: 'ONLINE_ANGEFORDERT' }], 1);

    const meldung = element.querySelector('[data-test=meldung]');
    expect(meldung?.getAttribute('role')).toBe('status');
    expect(meldung?.textContent?.trim()).toBe(
      `${T.erfolgKiVorschlagNeuAnfordern('Statusbeleg')} ${T.lokalerZustandGeaendert(
        'Statusbeleg',
        T.lokaleZustaende.ONLINE_ANGEFORDERT,
      )}`,
    );
    const kennzeichnung = element.querySelector('[data-test=online-vorschlag-angefordert]');
    expect(kennzeichnung?.getAttribute('role')).toBeNull();
    expect(kennzeichnung?.getAttribute('aria-live')).toBeNull();
    expect(kennzeichnung?.getAttribute('aria-label')).toBeNull();
  });

  it('sagt eingetroffene Vorschläge und mehrere Statuswechsel an, ohne die Aktionsmeldung zu verlieren', async () => {
    const onlineAngefordert = {
      ...dokument('a', 'Onlinebeleg'),
      lokalerKlassifizierungszustand: 'ONLINE_ANGEFORDERT' as const,
    };
    const wartet = {
      ...dokument('b', 'Wartebeleg'),
      lokalerKlassifizierungszustand: 'WARTET' as const,
    };
    const aktion = dokument('c', 'Aktionsbeleg');
    await seite(0, [onlineAngefordert, wartet, aktion], 3);

    const aktionKarte = element.querySelectorAll<HTMLElement>('[data-test=eintrag]')[2];
    [...aktionKarte.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === T.bestaetigen)!
      .click();
    await fixture.whenStable();
    http
      .expectOne('/api/v1/dokumente/c/bestaetigen')
      .flush(null, { status: 202, statusText: 'Accepted' });
    await fixture.whenStable();
    await seite(
      0,
      [
        dokument('a', 'Onlinebeleg'),
        { ...wartet, lokalerKlassifizierungszustand: 'OHNE_ERGEBNIS' },
      ],
      2,
    );

    expect(element.querySelector('[data-test=meldung]')?.textContent?.trim()).toBe(
      [
        T.erfolgBestaetigt('Aktionsbeleg'),
        T.onlineVorschlagEingetroffen('Onlinebeleg'),
        T.lokalerZustandGeaendert('Wartebeleg', T.lokaleZustaende.OHNE_ERGEBNIS),
      ].join(' '),
    );
  });

  it.each([true, false])(
    'behält den Entwurf einer anderen Karte nach einem Dublettenentscheid (auf erster Seite: %s)',
    async (aufErsterSeite) => {
      const erstes = dokument('a', 'Erster Beleg');
      const zweites = dokument('b', 'Zweiter Beleg');
      await seite(0, [erstes, zweites], 2);
      http.expectOne('/api/v1/dubletten?dokumentId=a').flush([
        {
          id: 'vergleich',
          dokumentId: 'a',
          kandidatId: 'b',
          entscheidDokumentId: 'a',
          entscheidKandidatId: 'b',
          stufe: 'SICHER',
        },
      ]);
      http.expectOne('/api/v1/dubletten?dokumentId=b').flush([]);
      http.expectOne('/api/v1/dokumente/b').flush(zweites);
      await fixture.whenStable();

      const karten = element.querySelectorAll<HTMLElement>('[data-test=eintrag]');
      [...karten[1].querySelectorAll('button')]
        .find((button) => button.textContent?.trim() === T.aendern)!
        .click();
      await fixture.whenStable();
      const eingabe = karten[1].querySelector<HTMLInputElement>('#b-titel')!;
      eingabe.value = 'Ungespeicherter Entwurf';
      eingabe.dispatchEvent(new Event('input'));
      const auswahl = karten[0].querySelector<HTMLSelectElement>('.entscheid select')!;
      auswahl.value = 'KEIN_DUPLIKAT';
      auswahl.dispatchEvent(new Event('change'));
      await fixture.whenStable();
      [...karten[0].querySelectorAll('button')]
        .find((button) => button.textContent?.trim() === T.dubletten.entscheiden)!
        .click();
      http.expectOne('/api/v1/dubletten/vergleich/entscheiden').flush(null, {
        status: 204,
        statusText: 'No Content',
      });
      await fixture.whenStable();
      await seite(
        0,
        aufErsterSeite ? [{ ...erstes }, { ...zweites, version: 2 }] : [{ ...erstes }],
        2,
      );

      expect(element.querySelector<HTMLInputElement>('#b-titel')?.value).toBe(
        'Ungespeicherter Entwurf',
      );
      expect(element.querySelectorAll('[data-test=eintrag]')).toHaveLength(2);
      element
        .querySelector<HTMLInputElement>('#b-titel')!
        .closest('form')!
        .querySelector<HTMLButtonElement>('button[type=submit]')!
        .click();
      const bestaetigung = http.expectOne('/api/v1/dokumente/b/bestaetigen');
      expect(bestaetigung.request.headers.get('If-Match')).toBe('"1"');
      bestaetigung.flush(
        { fehlercode: 'VERSION_KONFLIKT' },
        { status: 409, statusText: 'Conflict' },
      );
      await fixture.whenStable();
      expect(element.querySelector<HTMLInputElement>('#b-titel')?.value).toBe(
        'Ungespeicherter Entwurf',
      );
    },
  );

  it('erhält den Entwurf, wenn die Bearbeitung während eines Dublettenentscheids geöffnet wird', async () => {
    const erstes = dokument('a', 'Erster Beleg');
    const zweites = dokument('b', 'Zweiter Beleg');
    await seite(0, [erstes], 1);
    http.expectOne('/api/v1/dubletten?dokumentId=a').flush([
      {
        id: 'vergleich',
        dokumentId: 'a',
        kandidatId: 'b',
        entscheidDokumentId: 'a',
        entscheidKandidatId: 'b',
        stufe: 'SICHER',
      },
    ]);
    http.expectOne('/api/v1/dokumente/b').flush(zweites);
    await fixture.whenStable();
    const auswahl = element.querySelector<HTMLSelectElement>('.entscheid select')!;
    auswahl.value = 'KEIN_DUPLIKAT';
    auswahl.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === T.dubletten.entscheiden)!
      .click();
    const entscheid = http.expectOne('/api/v1/dubletten/vergleich/entscheiden');
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.trim() === T.aendern)!
      .click();
    await fixture.whenStable();
    const eingabe = element.querySelector<HTMLInputElement>('#a-titel')!;
    eingabe.value = 'Noch nicht gespeichert';
    eingabe.dispatchEvent(new Event('input'));
    entscheid.flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    await seite(0, [{ ...erstes, version: 2 }], 1);
    expect(element.querySelector<HTMLInputElement>('#a-titel')?.value).toBe(
      'Noch nicht gespeichert',
    );
  });

  it.each([
    [0, TEXTE.httpFehler.verbindung],
    [401, TEXTE.anmeldung.abgelaufen],
    [403, TEXTE.httpFehler.keinZugriff],
    [404, TEXTE.httpFehler.nichtGefunden],
    [409, TEXTE.httpFehler.konflikt],
    [412, TEXTE.httpFehler.versionKonflikt],
    [429, TEXTE.httpFehler.zuViele(42)],
    [503, TEXTE.httpFehler.server],
  ] as const)('meldet HTTP %s ohne Dauerladen und bietet «Neu laden»', async (status, erwartet) => {
    expect(element.textContent).toContain(T.laedt);
    const anfrage = http.expectOne('/api/v1/eingangskorb?groesse=20&seite=0');
    if (status === 0) {
      anfrage.error(new ProgressEvent('error'));
    } else {
      anfrage.flush(null, {
        status,
        statusText: 'Synthetischer Fehler',
        ...(status === 429 ? { headers: new HttpHeaders({ 'Retry-After': '42' }) } : {}),
      });
    }
    await fixture.whenStable();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(erwartet);
    expect(element.querySelector('[aria-busy=true]')).toBeNull();

    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.neuLaden)!
      .click();
    await fixture.whenStable();
    await seite(0, [], 0);
    expect(element.querySelector('[role=alert]')).toBeNull();
  });

  it('verwirft eine verspätete Eingangskorbantwort nach einer neueren Aktion', async () => {
    await seite(0, [dokument('a', 'Neu'), dokument('b', 'Älter')], 2);

    const karten = element.querySelectorAll<HTMLElement>('app-eingangskorb-karte');
    const bestaetigen = (karte: HTMLElement) =>
      [...karte.querySelectorAll<HTMLButtonElement>('button')].find(
        (button) => button.textContent?.trim() === T.bestaetigen,
      )!;
    bestaetigen(karten[0]).click();
    await fixture.whenStable();
    http.expectOne('/api/v1/dokumente/a/bestaetigen').flush(null, {
      status: 202,
      statusText: 'Accepted',
    });
    await fixture.whenStable();
    const alteListe = http.expectOne('/api/v1/eingangskorb?groesse=20&seite=0');

    bestaetigen(karten[1]).click();
    await fixture.whenStable();
    http.expectOne('/api/v1/dokumente/b/bestaetigen').flush(null, {
      status: 202,
      statusText: 'Accepted',
    });
    await fixture.whenStable();
    const neueListe = http.expectOne('/api/v1/eingangskorb?groesse=20&seite=0');
    neueListe.flush({ eintraege: [], gesamt: 0, seite: 0, groesse: 20, kiFreigegeben: true });
    await fixture.whenStable();

    alteListe.flush({
      eintraege: [dokument('b', 'Älter')],
      gesamt: 1,
      seite: 0,
      groesse: 20,
      kiFreigegeben: true,
    });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('[data-test=leer]')?.textContent).toContain(T.leer);
  });

  it('entfernt eine bearbeitete und bestätigte Karte auch, wenn eine zweite Aktion ihre Abfrage ablöst', async () => {
    await seite(0, [dokument('a', 'Bearbeitet'), dokument('b', 'Zweites')], 2);
    const karten = element.querySelectorAll<HTMLElement>('app-eingangskorb-karte');
    const klicken = async (karte: HTMLElement, text: string) => {
      [...karte.querySelectorAll<HTMLButtonElement>('button')]
        .find((button) => button.textContent?.trim() === text)!
        .click();
      await fixture.whenStable();
    };
    await klicken(karten[0], T.aendern);
    await klicken(karten[0], T.bestaetigen);
    const annahme = { status: 202, statusText: 'Accepted' };
    http.expectOne('/api/v1/dokumente/a/bestaetigen').flush(null, annahme);
    await fixture.whenStable();
    const abgeloest = http.expectOne('/api/v1/eingangskorb?groesse=20&seite=0');
    await klicken(karten[1], T.bestaetigen);
    http.expectOne('/api/v1/dokumente/b/bestaetigen').flush(null, annahme);
    await fixture.whenStable();
    http
      .expectOne('/api/v1/eingangskorb?groesse=20&seite=0')
      .flush({ eintraege: [], gesamt: 0, seite: 0, groesse: 20, kiFreigegeben: true });
    abgeloest.flush({ eintraege: [], gesamt: 0, seite: 0, groesse: 20, kiFreigegeben: true });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelectorAll('app-eingangskorb-karte')).toHaveLength(0);
  });

  it('meldet auch einen Fehler beim Laden der Dokumentarten und ermöglicht das Wiederholen', async () => {
    fixture.componentInstance.ngOnInit();
    const listen = http.match('/api/v1/eingangskorb?groesse=20&seite=0');
    expect(listen).toHaveLength(2);
    listen.forEach((anfrage) =>
      anfrage.flush({ eintraege: [], gesamt: 0, seite: 0, groesse: 20, kiFreigegeben: true }),
    );
    http
      .expectOne('/api/v1/dokumentarten')
      .flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    expect(element.querySelector('[data-test=fehler-arten]')?.textContent).toContain(
      TEXTE.httpFehler.server,
    );

    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === T.neuLaden)!
      .click();
    http.expectOne('/api/v1/dokumentarten').flush([]);
    await fixture.whenStable();
    expect(element.querySelector('[data-test=fehler-arten]')).toBeNull();
  });
});
