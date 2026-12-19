import { TestBed } from '@angular/core/testing';
import { FENSTER } from '../gemeinsam/anmeldung/anmeldung.service';
import { EingangskorbEntwurfSpeicher } from './entwurf-speicher';
import { Entwurf } from './entwurf';

const ENTWURF: Entwurf = {
  art: 'RECHNUNG',
  titel: 'Testbeleg',
  datum: '2026-12-01',
  partnerId: 'partner-1',
  partnerName: 'Musterbetrieb',
  projekt: '',
  belegnummer: '',
  richtung: '',
  betrag: '',
  waehrung: '',
  faelligkeit: '',
  qrReferenz: '',
  gueltigAb: '',
  gueltigBis: '',
  vertraulichkeit: '',
  tags: [],
};

describe('EingangskorbEntwurfSpeicher', () => {
  let speicher: EingangskorbEntwurfSpeicher;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [{ provide: FENSTER, useValue: window }],
    });
    speicher = TestBed.inject(EingangskorbEntwurfSpeicher);
  });

  afterEach(() => sessionStorage.clear());

  it('speichert isolierte Kopien des Entwurfs und seiner Zusatzfelder', () => {
    const tags = ['prüfung'];
    const zusatz = { referenz: 'A-1' };
    speicher.speichern('benutzer-1', 'dokument-1', { ...ENTWURF, tags }, zusatz);
    tags.push('später');
    zusatz.referenz = 'geändert';

    const gelesen = speicher.lesen('benutzer-1', 'dokument-1')!;
    expect(gelesen.entwurf.tags).toEqual(['prüfung']);
    expect(gelesen.zusatz).toEqual({ referenz: 'A-1' });

    gelesen.zusatz['referenz'] = 'lokal';
    expect(speicher.lesen('benutzer-1', 'dokument-1')).toEqual({
      entwurf: { ...ENTWURF, tags: ['prüfung'] },
      zusatz: { referenz: 'A-1' },
    });
  });

  it('löscht beim Benutzerwechsel fremde Entwürfe und erlaubt danach den neuen Benutzer', () => {
    speicher.speichern('benutzer-1', 'dokument-1', ENTWURF, {});
    speicher.benutzerWechsel('benutzer-2');

    expect(
      Object.keys(sessionStorage).filter((schluessel) =>
        schluessel.startsWith('archiv.eingangskorb.entwurf.'),
      ),
    ).toEqual([]);
    speicher.speichern('benutzer-2', 'dokument-2', ENTWURF, {});
    expect(speicher.lesen('benutzer-2', 'dokument-2')?.entwurf).toEqual(ENTWURF);
  });

  it('entfernt einen beschädigten Entwurf statt ihn zurückzugeben', () => {
    speicher.speichern('benutzer-1', 'dokument-1', ENTWURF, {});
    const schluessel = Object.keys(sessionStorage).find((key) => key.includes(':dokument-1'))!;
    sessionStorage.setItem(schluessel, '{kein JSON');

    expect(speicher.lesen('benutzer-1', 'dokument-1')).toBeNull();
    expect(sessionStorage.getItem(schluessel)).toBeNull();
  });

  it('löscht beim Kontolöschen nur Entwürfe und Markierung des betroffenen Benutzers', () => {
    speicher.speichern('benutzer-1', 'dokument-1', ENTWURF, {});
    sessionStorage.setItem(
      'archiv.eingangskorb.entwurf.v1:benutzer-2:dokument-2',
      JSON.stringify({ version: 1 }),
    );

    expect(speicher.benutzerLoeschen('benutzer-1')).toBe(true);
    expect(
      Object.keys(sessionStorage).filter((schluessel) =>
        schluessel.startsWith('archiv.eingangskorb.entwurf.'),
      ),
    ).toEqual(['archiv.eingangskorb.entwurf.v1:benutzer-2:dokument-2']);
  });
});
