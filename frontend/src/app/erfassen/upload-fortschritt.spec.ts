import { HttpClient, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Subject, of } from 'rxjs';
import { DokumenteService } from '../gemeinsam/api';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { UploadEreignis, UploadErgebnis } from './upload-port';
import { UploadFortschritt, UploadUnterbrochen } from './upload-fortschritt';

describe('UploadFortschritt', () => {
  let http: HttpTestingController;
  let fortschritt: UploadFortschritt;

  beforeEach(() => {
    window.sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        UploadFortschritt,
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: DokumenteService,
          useValue: {
            apiV1DokumenteIdGet: (id: string) => TestBed.inject(HttpClient).get(`/api/v1/dokumente/${id}`),
          },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    fortschritt = TestBed.inject(UploadFortschritt);
  });

  afterEach(() => {
    http.verify();
    window.sessionStorage.clear();
    vi.useRealTimers();
  });

  it('behält laufende Uploads für denselben Benutzer und Mandanten und stoppt nach Abschluss', async () => {
    vi.useFakeTimers();
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([angenommen()]);
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({ status: 'VERARBEITUNG', fehler: null });
    expect(fortschritt.eintraege()[0].status).toBe('VERARBEITUNG');

    fortschritt.benutzerWechsel(null);
    expect(fortschritt.eintraege()).toEqual([]);
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    expect(fortschritt.eintraege()[0].status).toBe('VERARBEITUNG');
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({ status: 'EINGANGSKORB', fehler: null });
    expect(fortschritt.eintraege()[0].status).toBe('EINGANGSKORB');

    await vi.advanceTimersByTimeAsync(9_000);
    http.expectNone('/api/v1/dokumente/dokument-1');
  });

  it('trennt Einträge zwischen Benutzern und Mandanten', () => {
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([angenommen()]);
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-2', mandant: 'urinet' });
    expect(fortschritt.eintraege()).toEqual([]);
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'vhf-gsk' });
    expect(fortschritt.eintraege()).toEqual([]);
    http.expectNone('/api/v1/dokumente/dokument-1');
  });

  it('zeigt Ablehnungen und Dubletten ohne Statusabfrage', () => {
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([
      { datei: 'abgelehnt.pdf', status: 'ABGELEHNT' },
      { datei: 'vorhanden.pdf', status: 'DUBLETTE' },
    ]);

    expect(fortschritt.eintraege().map((eintrag) => eintrag.status)).toEqual(['ABGELEHNT', 'DUBLETTE']);
    http.expectNone((anfrage) => anfrage.url.startsWith('/api/v1/dokumente/'));
  });

  it('macht einen fehlgeschlagenen Statusabruf sichtbar und bietet erneutes Abfragen an', async () => {
    vi.useFakeTimers();
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([angenommen()]);
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({}, { status: 401, statusText: 'Unauthorized' });

    expect(fortschritt.eintraege()[0].abfrageFehler).toBe(true);
    fortschritt.erneutAbfragen('dokument-1');
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({ status: 'EINGANGSKORB', fehler: null });
    expect(fortschritt.eintraege()[0].status).toBe('EINGANGSKORB');
  });

  it('entfernt ein Dokument, das für diesen Benutzer nicht sichtbar ist', async () => {
    vi.useFakeTimers();
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen([angenommen()]);
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({}, { status: 404, statusText: 'Not Found' });

    expect(fortschritt.eintraege()).toEqual([]);
    await vi.advanceTimersByTimeAsync(9_000);
    http.expectNone('/api/v1/dokumente/dokument-1');
  });

  it('begrenzt parallele Abfragen und arbeitet wartende IDs auch bei Fehlern ab', async () => {
    vi.useFakeTimers();
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    fortschritt.uebernehmen(Array.from({ length: 9 }, (_, i) => ({
      id: `d-${i}`, datei: `${i}.pdf`, status: 'NEU',
    })));
    await vi.advanceTimersByTimeAsync(0);
    const erste = http.match((anfrage) => anfrage.url.startsWith('/api/v1/dokumente/'));
    expect(erste).toHaveLength(4);
    await vi.advanceTimersByTimeAsync(6_000);
    http.expectNone((anfrage) => anfrage.url.startsWith('/api/v1/dokumente/'));
    erste[0].flush({}, { status: 500, statusText: 'Error' });
    const fuenfte = http.expectOne('/api/v1/dokumente/d-4');
    erste.slice(1).forEach((anfrage) => anfrage.flush({ status: 'EINGANGSKORB' }));
    const weitere = http.match((anfrage) => anfrage.url.startsWith('/api/v1/dokumente/'));
    expect(weitere).toHaveLength(3);
    fuenfte.flush({ status: 'EINGANGSKORB' });
    const letzte = http.expectOne('/api/v1/dokumente/d-8');
    weitere.forEach((anfrage) => anfrage.flush({ status: 'EINGANGSKORB' }));
    letzte.flush({ status: 'EINGANGSKORB' });
    expect(fortschritt.eintraege().find((eintrag) => eintrag.id === 'd-0')?.abfrageFehler).toBe(true);
    fortschritt.erneutAbfragen('d-0');
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/d-0').flush({ status: 'EINGANGSKORB' });
    await vi.advanceTimersByTimeAsync(9_000);
    http.expectNone((anfrage) => anfrage.url.startsWith('/api/v1/dokumente/'));
  });

  it('hält die Übertragung nach Abmeldung des Seiten-Beobachters bis zum Ergebnis aktiv', async () => {
    vi.useFakeTimers();
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    const quelle = new Subject<UploadEreignis>();
    const speichern = vi.spyOn(Storage.prototype, 'setItem');
    const seite = fortschritt.verfolgen(['a.pdf', 'b.pdf'], quelle).subscribe();
    expect(speichern).toHaveBeenCalledTimes(1);
    quelle.next({ typ: 'fortschritt', prozent: 40 });
    quelle.next({ typ: 'fortschritt', prozent: 65 });
    expect(speichern).toHaveBeenCalledTimes(1);
    seite.unsubscribe();
    expect(fortschritt.eintraege().map((eintrag) => [eintrag.status, eintrag.prozent]))
      .toEqual([['UEBERTRAGUNG', 65], ['UEBERTRAGUNG', 65]]);
    expect(fortschritt.aktiv(fortschritt.eintraege()[0])).toBe(true);
    quelle.next({ typ: 'fertig', ergebnisse: [angenommen()] });
    expect(speichern).toHaveBeenCalledTimes(2);
    expect(fortschritt.eintraege().map((eintrag) => eintrag.status)).toEqual(['NEU']);
    await vi.advanceTimersByTimeAsync(0);
    http.expectOne('/api/v1/dokumente/dokument-1').flush({ status: 'EINGANGSKORB' });
  });

  it('bricht bei Inhaberwechsel ab und meldet eine unterbrochene Übertragung nach Rückkehr', () => {
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    const quelle = new Subject<UploadEreignis>();
    const abgebrochen = vi.fn();
    fortschritt.verfolgen(['a.pdf'], quelle).subscribe({ error: abgebrochen });
    quelle.next({ typ: 'fortschritt', prozent: 40 });
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-2', mandant: 'urinet' });
    expect(quelle.observed).toBe(false);
    expect(abgebrochen).toHaveBeenCalledWith(expect.any(UploadUnterbrochen));
    expect(fortschritt.eintraege()).toEqual([]);
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    expect(fortschritt.eintraege()[0]).toMatchObject({
      status: 'ABGELEHNT', fehler: TEXTE.upload.fortschrittUnterbrochen,
    });
  });

  it('übernimmt auch ein synchrones Ergebnis und stellt es dem Seiten-Beobachter zu', () => {
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    const ergebnis: UploadEreignis = { typ: 'fertig', ergebnisse: [{ datei: 'a.pdf', status: 'DUBLETTE' }] };
    const empfangen: UploadEreignis[] = [];
    fortschritt.verfolgen(['a.pdf'], of(ergebnis)).subscribe((ereignis) => empfangen.push(ereignis));
    expect(empfangen).toEqual([ergebnis]);
    expect(fortschritt.eintraege()[0].status).toBe('DUBLETTE');
  });

  it('zeigt einen Übertragungsfehler auch nach dem Seitenwechsel', () => {
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    const quelle = new Subject<UploadEreignis>();
    const seite = fortschritt.verfolgen(['a.pdf'], quelle).subscribe();
    seite.unsubscribe();
    quelle.next({ typ: 'fehler', fehler: { status: 413 } });
    expect(fortschritt.eintraege()[0]).toMatchObject({
      status: 'ABGELEHNT', fehler: TEXTE.upload.fehlerAnfrageZuGross,
    });
  });

  it('zeigt nach Neuladen eine nicht fortsetzbare Übertragung als unterbrochen', () => {
    window.sessionStorage.setItem('archiv.upload-fortschritt.v1:urinet:benutzer-1', JSON.stringify([{
      schluessel: '1', datei: 'a.pdf', status: 'UEBERTRAGUNG', prozent: 40, abfrageFehler: false,
    }]));
    fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' });
    expect(fortschritt.eintraege()[0]).toMatchObject({
      status: 'ABGELEHNT', fehler: TEXTE.upload.fortschrittUnterbrochen,
    });
  });

  it('meldet einen verweigerten sessionStorage-Lesezugriff ohne die App abzubrechen', () => {
    const lesen = vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('Zugriff verweigert', 'SecurityError');
    });
    expect(() => fortschritt.benutzerWechsel({ benutzer: 'benutzer-1', mandant: 'urinet' })).not.toThrow();
    expect(fortschritt.speicherFehler()).toBe(true);
    expect(fortschritt.eintraege()).toEqual([]);
    lesen.mockRestore();
  });
});

function angenommen(): UploadErgebnis {
  return { id: 'dokument-1', datei: 'scan.pdf', status: 'NEU' };
}
