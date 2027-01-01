import { DOCUMENT } from '@angular/common';
import { EnvironmentInjector, createEnvironmentInjector } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import {
  EingabenBenutzer,
  EingabenFortsetzung,
  EingabenRegistrierung,
  EingabeWerte,
} from './eingaben-fortsetzung';

const SCHLUESSEL = 'archiv.eingaben.fortsetzung';
const URSPRUNG = 'https://archiv.test';
const BENUTZER: EingabenBenutzer = { id: 'opaque-user-id', mandant: 'urinet' };

class SpeicherAttrappe implements Storage {
  private readonly werte = new Map<string, string>();
  get length() {
    return this.werte.size;
  }
  clear() {
    this.werte.clear();
  }
  getItem(schluessel: string) {
    return this.werte.get(schluessel) ?? null;
  }
  key(index: number) {
    return [...this.werte.keys()][index] ?? null;
  }
  removeItem(schluessel: string) {
    this.werte.delete(schluessel);
  }
  setItem(schluessel: string, wert: string) {
    this.werte.set(schluessel, wert);
  }
}

describe('EingabenFortsetzung (Spec 07, Req 4.8)', () => {
  let injektoren: EnvironmentInjector[];

  beforeEach(() => {
    injektoren = [];
    TestBed.configureTestingModule({});
  });

  afterEach(() => {
    injektoren.forEach((injector) => injector.destroy());
    TestBed.resetTestingModule();
    vi.useRealTimers();
  });

  function dienst(speicher: SpeicherAttrappe): EingabenFortsetzung {
    const injector = createEnvironmentInjector(
      [
        {
          provide: DOCUMENT,
          useValue: { defaultView: { location: { origin: URSPRUNG }, sessionStorage: speicher } },
        },
        EingabenFortsetzung,
      ],
      TestBed.inject(EnvironmentInjector),
    );
    injektoren.push(injector);
    return injector.get(EingabenFortsetzung);
  }

  function formular(
    aktualisieren: (werte: EingabeWerte, datei: boolean) => void,
    overrides: Partial<EingabenRegistrierung> = {},
  ): EingabenRegistrierung {
    return {
      ansicht: 'chat',
      route: '/chat',
      formular: 'chat',
      erfassen: () => ({ frage: 'Welche Fristen gelten?', passwort: 'nicht speichern' }),
      wiederherstellen: aktualisieren,
      ...overrides,
    };
  }

  async function sichern(
    instanz: EingabenFortsetzung,
    registration = formular(() => {}),
    benutzer = BENUTZER,
  ): Promise<void> {
    instanz.registrieren(registration, benutzer);
    instanz.beiAblauf(benutzer);
    await instanz.speichernAbwarten();
  }

  it('speichert erst beim Sitzungsablauf nur erlaubte Felder und stellt sie ohne Absenden wieder her', async () => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    const erste = formular(() => {}, {
      erfassen: () => ({ frage: 'Noch nicht gesendet', accessToken: 'geheim' }),
    });

    instanz.registrieren(erste, BENUTZER);
    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
    instanz.beiAblauf(BENUTZER);
    await instanz.speichernAbwarten();

    const [eintrag] = JSON.parse(speicher.getItem(SCHLUESSEL)!) as {
      person: string;
      werte: Record<string, unknown>;
    }[];
    expect(eintrag.person).not.toBe(BENUTZER.id);
    expect(JSON.stringify(eintrag)).not.toContain(BENUTZER.id);
    expect(eintrag.werte).toEqual({ frage: 'Noch nicht gesendet' });

    await instanz.anmelden('/chat', BENUTZER);
    let wiederhergestellt: EingabeWerte | null = null;
    const abgeschlossen = new Promise<void>((resolve) => {
      instanz.registrieren(
        formular((werte) => {
          wiederhergestellt = werte;
          resolve();
        }),
        BENUTZER,
      );
    });
    await abgeschlossen;
    expect(wiederhergestellt).toEqual({ frage: 'Noch nicht gesendet' });
    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });

  it('speichert eine leere Chatfrage nicht', async () => {
    const speicher = new SpeicherAttrappe();
    await sichern(
      dienst(speicher),
      formular(() => {}, { erfassen: () => ({ frage: ' ' }) }),
    );

    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });

  it('erhält explizit zugelassene Zusatzangaben und Klassifikationen der Metadatenformulare', async () => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    const metadaten = formular(() => {}, {
      formular: 'metadaten',
      ansicht: 'dokument-metadaten:doc-1',
      route: '/dokument/doc-1',
      erfassen: () => ({
        titel: 'Noch nicht gespeichert',
        zusatz: { ausgabe: '12' },
        klassifikationen: { bereich: ['betrieb'] },
        kennwort: 'nicht speichern',
      }),
    });

    await sichern(instanz, metadaten);

    const [eintrag] = JSON.parse(speicher.getItem(SCHLUESSEL)!) as {
      werte: Record<string, unknown>;
    }[];
    expect(eintrag.werte).toEqual({
      titel: 'Noch nicht gespeichert',
      zusatz: { ausgabe: '12' },
      klassifikationen: { bereich: ['betrieb'] },
    });
  });

  it.each([
    ['andere Person', { id: 'another-user', mandant: 'urinet' }],
    ['anderer Mandant', { id: BENUTZER.id, mandant: 'vhf-gsk' }],
  ])('löscht den Eintrag bei %s', async (_fall, fremderBenutzer) => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    await sichern(instanz);

    expect(await instanz.wartetAuf('chat', '/chat', fremderBenutzer)).toBe(false);
    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });

  it('löscht einen mehr als 30 Minuten alten Eintrag', async () => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2027-01-01T10:00:00Z'));
    await sichern(instanz);
    vi.setSystemTime(new Date('2027-01-01T10:30:01Z'));

    expect(await instanz.wartetAuf('chat', '/chat', BENUTZER)).toBe(false);
    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });

  it('löscht einen Eintrag, wenn eine andere Art Formular offen ist', async () => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    await sichern(instanz);
    await instanz.anmelden('/chat', BENUTZER);
    instanz.registrieren(
      formular(() => {}, { ansicht: 'dokument-metadaten:doc-1', formular: 'metadaten' }),
      BENUTZER,
    );

    await vi.waitFor(() => expect(speicher.getItem(SCHLUESSEL)).toBeNull());
  });

  it('löscht beim Abmelden und hält zwei Tabs voneinander getrennt', async () => {
    const speicherA = new SpeicherAttrappe();
    const speicherB = new SpeicherAttrappe();
    const tabA = dienst(speicherA);
    const tabB = dienst(speicherB);
    await sichern(tabA);

    expect(speicherB.getItem(SCHLUESSEL)).toBeNull();
    expect(await tabB.wartetAuf('chat', '/chat', BENUTZER)).toBe(false);
    tabA.leeren();
    expect(speicherA.getItem(SCHLUESSEL)).toBeNull();
  });

  it('löscht einen Eintrag nach 30 Minuten auch ohne neue Anmeldung', async () => {
    const speicher = new SpeicherAttrappe();
    vi.useFakeTimers();
    await sichern(dienst(speicher));

    vi.advanceTimersByTime(30 * 60 * 1000);
    expect(speicher.getItem(SCHLUESSEL)).not.toBeNull();
    vi.advanceTimersByTime(1);
    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });

  it('löscht einen abgelaufenen Eintrag beim nächsten Öffnen der App', async () => {
    const speicher = new SpeicherAttrappe();
    vi.useFakeTimers();
    await sichern(dienst(speicher));
    const json = speicher.getItem(SCHLUESSEL)!;
    vi.advanceTimersByTime(31 * 60 * 1000);
    speicher.setItem(SCHLUESSEL, json);

    dienst(speicher);

    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });

  it('schreibt nach dem Abmelden nichts mehr, auch wenn das Speichern noch läuft', async () => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    instanz.registrieren(
      formular(() => {}),
      BENUTZER,
    );
    instanz.beiAblauf(BENUTZER);
    instanz.leeren();
    await instanz.speichernAbwarten();

    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });

  it('erhält die Eingaben mehrerer gleichzeitig offener Karten, auch nach dem Schliessen einer davon', async () => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    const karte = (nr: number, aktualisieren: (werte: EingabeWerte) => void = () => {}) =>
      formular(aktualisieren, {
        ansicht: `eingangskorb-metadaten:doc-${nr}`,
        route: '/eingangskorb',
        formular: 'eingangskorb',
        erfassen: () => ({ titel: `Karte ${nr}` }),
      });
    const schliessen = [1, 2, 3].map((nr) => instanz.registrieren(karte(nr), BENUTZER));
    schliessen[2]();
    instanz.beiAblauf(BENUTZER);
    schliessen.forEach((beenden) => beenden());
    await instanz.anmelden('/eingangskorb', BENUTZER);

    const erhalten: EingabeWerte[] = [];
    [1, 2, 3].forEach((nr) =>
      instanz.registrieren(
        karte(nr, (werte) => erhalten.push(werte)),
        BENUTZER,
      ),
    );

    await vi.waitFor(() => expect(erhalten).toHaveLength(2));
    // Je Karte läuft eine eigene asynchrone Prüfsumme, die Reihenfolge der Wiederherstellung ist darum offen
    expect(erhalten.map((werte) => werte['titel']).sort()).toEqual(['Karte 1', 'Karte 2']);
    await vi.waitFor(() => expect(speicher.getItem(SCHLUESSEL)).toBeNull());
  });

  it('speichert keine Datei, sondern meldet die nötige Neuauswahl', async () => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    const dateiFormular = formular(() => {}, {
      formular: 'datei-upload',
      ansicht: 'erfassen-datei-upload',
      route: '/erfassen',
      erfassen: () => ({}),
      dateiAusgewaehlt: () => true,
    });
    await sichern(instanz, dateiFormular);
    expect(speicher.getItem(SCHLUESSEL)).not.toContain('beleg.pdf');

    await instanz.anmelden('/erfassen', BENUTZER);
    let dateiMarkiert = false;
    const abgeschlossen = new Promise<void>((resolve) => {
      instanz.registrieren(
        {
          ...dateiFormular,
          wiederherstellen: (_werte, datei) => {
            dateiMarkiert = datei;
            resolve();
          },
        },
        BENUTZER,
      );
    });
    await abgeschlossen;
    expect(dateiMarkiert).toBe(true);
    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });

  it('verwendet den bestehenden Konfliktpfad bei geänderter Datensatzversion', async () => {
    const speicher = new SpeicherAttrappe();
    const instanz = dienst(speicher);
    await sichern(
      instanz,
      formular(() => {}, { datensatzVersion: () => 1 }),
    );
    await instanz.anmelden('/chat', BENUTZER);
    const veraltet = vi.fn();
    const wiederherstellen = vi.fn();
    const abgeschlossen = new Promise<void>((resolve) => {
      instanz.registrieren(
        formular(
          () => {
            wiederherstellen();
            resolve();
          },
          {
            datensatzVersion: () => 2,
            veraltet: () => {
              veraltet();
              resolve();
            },
          },
        ),
        BENUTZER,
      );
    });
    await abgeschlossen;

    expect(veraltet).toHaveBeenCalledOnce();
    expect(wiederherstellen).not.toHaveBeenCalled();
    expect(speicher.getItem(SCHLUESSEL)).toBeNull();
  });
});
