import { computed, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import {
  AnmeldungService,
  Benutzer,
  Sitzungszustand,
} from '../../../gemeinsam/anmeldung/anmeldung.service';
import { Rolle, darf } from '../../../gemeinsam/anmeldung/rechte';
import { ONLINE } from '../../../gemeinsam/online';
import { TEXTE } from '../../../gemeinsam/texte.de-CH';
import { EingangskorbEntwurfSpeicher } from '../../../eingangskorb/entwurf-speicher';
import { Abmeldung } from '../../../konto/abmeldung';
import { MAX_AUFNAHME_BYTES, MAX_AUFNAHME_SEITEN, AufnahmeGrenzeFehler } from '../aufnahme-grenzen';
import { Ausgang, Eintrag } from './eintrag';
import { SpeicherImArbeitsspeicher, WarteschlangeSpeicher } from './speicher';
import { WarteschlangeUpload } from './warteschlange-upload';
import { WARTESCHLANGE_MAX_ALTER_TAGE, WarteschlangeService } from './warteschlange.service';

class AnmeldungAttrappe {
  readonly benutzer = signal<Benutzer | null>(null);
  readonly zustand = signal<Sitzungszustand>('abgemeldet');
  readonly angemeldet = computed(() => this.zustand() === 'angemeldet');
  readonly sitzungAbgelaufen = vi.fn(() => this.ende('abgelaufen'));
  readonly abmelden = vi.fn(() => this.ende());
  darf(aktion: 'A1') {
    const b = this.benutzer();
    return this.angemeldet() && !!b?.mandant && darf(b.rolle, aktion);
  }
  als(id: string, rolle: Rolle = 'mitarbeiter', mandant = 'urinet') {
    this.benutzer.set({ id, name: 'Test', mandant, rolle });
    this.zustand.set('angemeldet');
  }
  ende(zustand: Sitzungszustand = 'abgemeldet') {
    this.benutzer.set(null);
    this.zustand.set(zustand);
  }
}

class UploadAttrappe {
  readonly gesendet: string[] = [];
  readonly antworten: Ausgang[] = [];
  async senden(eintrag: Eintrag): Promise<Ausgang> {
    this.gesendet.push(eintrag.id);
    return (
      this.antworten.shift() ?? {
        art: 'angenommen',
        ergebnisse: [{ datei: 'x', status: 'NEU', id: 'd' }],
      }
    );
  }
}

const seite = () => ({ original: jpeg(100, 100), arbeitsfassung: new Blob(['a']) });

function jpeg(breite: number, hoehe: number): Blob {
  return new Blob(
    [
      new Uint8Array([
        0xff,
        0xd8,
        0xff,
        0xc0,
        0x00,
        0x11,
        0x08,
        (hoehe >> 8) & 0xff,
        hoehe & 0xff,
        (breite >> 8) & 0xff,
        breite & 0xff,
        0x03,
        0x01,
        0x11,
        0x00,
        0x02,
        0x11,
        0x00,
        0x03,
        0x11,
        0x00,
      ]),
    ],
    { type: 'image/jpeg' },
  );
}

describe('WarteschlangeService (Req 4.4–4.6, 4.8)', () => {
  let speicher: SpeicherImArbeitsspeicher;
  let upload: UploadAttrappe;
  let anmeldung: AnmeldungAttrappe;
  const online = signal(false);
  let schlange: WarteschlangeService;

  beforeEach(async () => {
    speicher = new SpeicherImArbeitsspeicher();
    upload = new UploadAttrappe();
    anmeldung = new AnmeldungAttrappe();
    online.set(false);
    TestBed.configureTestingModule({
      providers: [
        { provide: WarteschlangeSpeicher, useValue: speicher },
        { provide: WarteschlangeUpload, useValue: upload },
        { provide: AnmeldungService, useValue: anmeldung },
        { provide: ONLINE, useValue: online },
      ],
    });
    schlange = TestBed.inject(WarteschlangeService);
    await schlange.geladen;
  });

  afterEach(() => vi.useRealTimers());

  async function ruhig(): Promise<void> {
    TestBed.tick();
    await schlange.verarbeiten();
  }

  it('hält Aufnahmen offline und ohne Anmeldung und zählt sie als «wartet auf Upload»', async () => {
    await schlange.hinzufuegen([seite()], new Date('2026-11-13T07:15:00Z'));
    await schlange.hinzufuegen([seite(), seite()], new Date('2026-11-13T07:20:00Z'));
    await ruhig();
    expect(schlange.wartend()).toBe(2);
    expect(upload.gesendet).toEqual([]);
    expect(speicher.inhalt.size).toBe(2);
    expect([...speicher.inhalt.values()][0].aufgenommen).toBe('2026-11-13T07:15:00.000Z');
  });

  it('speichert keine Erfassung oberhalb der Seiten- oder Gesamtgrössengrenze', async () => {
    await expect(
      schlange.hinzufuegen(Array.from({ length: MAX_AUFNAHME_SEITEN + 1 }, seite), new Date()),
    ).rejects.toThrow(new AufnahmeGrenzeFehler('seiten'));
    await expect(
      schlange.hinzufuegen(
        [
          {
            original: new Blob([new Uint8Array(MAX_AUFNAHME_BYTES)]),
            arbeitsfassung: new Blob(['x']),
          },
        ],
        new Date(),
      ),
    ).rejects.toThrow(new AufnahmeGrenzeFehler('groesse'));
    expect(speicher.inhalt.size).toBe(0);
    expect(upload.gesendet).toEqual([]);
  });

  it('lädt alte Warteschlangeneinträge ausserhalb der Grenzen nicht hoch', async () => {
    anmeldung.als('u1');
    online.set(true);
    const alt: Eintrag = {
      id: 'zu-gross',
      aufgenommen: new Date().toISOString(),
      seiten: Array.from({ length: MAX_AUFNAHME_SEITEN + 1 }, seite),
      fehlversuche: 0,
      zustand: 'wartet',
      benutzer: 'u1',
      mandant: 'urinet',
    };
    await speicher.speichern(alt);

    await schlange.hinzufuegen([seite()], new Date());
    await schlange.verarbeiten();

    expect(upload.gesendet).toHaveLength(1);
    expect(schlange.fehlerhaft()).toMatchObject([
      { id: 'zu-gross', zustand: 'fehlerhaft', meldung: TEXTE.handy.aufnahmeZuVieleSeiten },
    ]);
  });

  it('behält einen alten Eintrag mit einem kleinen, aber übergrossen Original vor dem Upload', async () => {
    anmeldung.als('u1');
    online.set(true);
    const alt: Eintrag = {
      id: 'zu-viele-pixel',
      aufgenommen: new Date().toISOString(),
      seiten: [{ original: jpeg(4001, 3000), arbeitsfassung: new Blob(['a']) }],
      fehlversuche: 0,
      zustand: 'wartet',
      benutzer: 'u1',
      mandant: 'urinet',
    };
    expect(alt.seiten[0].original.size).toBeLessThan(MAX_AUFNAHME_BYTES);
    await speicher.speichern(alt);

    await schlange.hinzufuegen([seite()], new Date());
    await schlange.verarbeiten();

    expect(upload.gesendet).not.toContain('zu-viele-pixel');
    expect(speicher.inhalt.get('zu-viele-pixel')).toMatchObject({
      zustand: 'fehlerhaft',
      meldung: TEXTE.handy.aufnahmeZuVielePixel,
    });
  });

  it('lädt nach ausdrücklicher Übernahme und wieder online hoch und löscht übertragene Einträge', async () => {
    await schlange.hinzufuegen([seite()], new Date());
    anmeldung.als('u1');
    await ruhig();
    expect(upload.gesendet).toEqual([]);
    expect(schlange.unzugeordnetFrage()?.anzahl).toBe(1);
    expect(await schlange.unzugeordnetUebernehmen()).toBe(1);
    expect(upload.gesendet).toEqual([]);
    online.set(true);
    await ruhig();
    expect(upload.gesendet).toHaveLength(1);
    expect(schlange.wartend()).toBe(0);
    expect(speicher.inhalt.size).toBe(0);
  });

  it('lässt eine Ablehnung nicht gleichzeitig mit einer laufenden Übernahme zu', async () => {
    await schlange.hinzufuegen([seite()], new Date());
    anmeldung.als('u1');
    await ruhig();

    let freigeben!: () => void;
    const warten = new Promise<void>((resolve) => (freigeben = resolve));
    const speichern = speicher.speichern.bind(speicher);
    vi.spyOn(speicher, 'speichern').mockImplementationOnce(async (eintrag) => {
      await warten;
      await speichern(eintrag);
    });
    const uebernahme = schlange.unzugeordnetUebernehmen();
    await expect(schlange.unzugeordnetAblehnen()).rejects.toThrow('läuft bereits');
    freigeben();
    expect(await uebernahme).toBe(1);
    expect([...speicher.inhalt.values()][0]).toMatchObject({ benutzer: 'u1', mandant: 'urinet' });
  });

  it('löscht Dubletten wie übertragene Einträge', async () => {
    anmeldung.als('u1');
    upload.antworten.push({
      art: 'angenommen',
      ergebnisse: [{ datei: 'x', status: 'DUBLETTE', vorhandenId: 'v' }],
    });
    online.set(true);
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    expect(speicher.inhalt.size).toBe(0);
  });

  it('markiert nach drei Fehlversuchen online fehlerhaft und bietet die Wiederholung an', async () => {
    vi.useFakeTimers();
    anmeldung.als('u1');
    online.set(true);
    upload.antworten.push(
      { art: 'abgelehnt', status: 503 },
      { art: 'abgelehnt', status: 0 },
      { art: 'abgelehnt', status: 502 },
    );
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    expect(schlange.eintraege()[0]).toMatchObject({ zustand: 'wartet', fehlversuche: 1 });
    await vi.advanceTimersByTimeAsync(30_000);
    expect(schlange.eintraege()[0]).toMatchObject({ zustand: 'wartet', fehlversuche: 2 });
    await vi.advanceTimersByTimeAsync(60_000);
    expect(upload.gesendet).toHaveLength(3);
    expect(schlange.wartend()).toBe(0);
    expect(schlange.fehlerhaft()).toHaveLength(1);
    expect(speicher.inhalt.size).toBe(1);

    await schlange.wiederholen(schlange.fehlerhaft()[0].id);
    await ruhig();
    expect(upload.gesendet).toHaveLength(4);
    expect(speicher.inhalt.size).toBe(0);
  });

  it('versucht es nach einem Fehlversuch erst nach der Wartezeit erneut, wieder online sofort', async () => {
    anmeldung.als('u1');
    online.set(true);
    upload.antworten.push({ art: 'abgelehnt', status: 503 });
    await schlange.hinzufuegen([seite()], new Date());
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    expect(upload.gesendet).toHaveLength(1);
    online.set(false);
    TestBed.tick();
    online.set(true);
    await ruhig();
    expect(upload.gesendet).toHaveLength(3);
    expect(speicher.inhalt.size).toBe(0);
  });

  it('zählt Netzwerkfehler im Offline-Zustand nicht', async () => {
    anmeldung.als('u1');
    online.set(true);
    upload.antworten.push({ art: 'abgelehnt', status: 0 });
    upload.senden = async function (eintrag) {
      online.set(false);
      return UploadAttrappe.prototype.senden.call(this, eintrag);
    };
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    expect(schlange.eintraege()[0]).toMatchObject({ zustand: 'wartet', fehlversuche: 0 });
  });

  it('entfernt beim Start alte fehlerhafte und fremde Einträge, aber keine eigenen wartenden', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-08T12:00:00Z'));
    const aufgenommenVor = (tage: number) =>
      new Date(Date.now() - tage * 24 * 60 * 60 * 1000).toISOString();
    const eintrag = (
      id: string,
      aufgenommen: string,
      benutzer: string | undefined,
      zustand: Eintrag['zustand'] = 'wartet',
    ): Eintrag => ({
      id,
      aufgenommen,
      seiten: [seite()],
      fehlversuche: 0,
      zustand,
      ...(benutzer ? { benutzer, mandant: 'urinet' } : {}),
    });
    await speicher.speichern(
      eintrag(
        'alt-fehlerhaft',
        aufgenommenVor(WARTESCHLANGE_MAX_ALTER_TAGE + 1),
        'u1',
        'fehlerhaft',
      ),
    );
    await speicher.speichern(
      eintrag('alt-fremd', aufgenommenVor(WARTESCHLANGE_MAX_ALTER_TAGE + 1), 'u2'),
    );
    await speicher.speichern(
      eintrag('neu-fremd', aufgenommenVor(WARTESCHLANGE_MAX_ALTER_TAGE - 1), 'u2'),
    );
    await speicher.speichern(
      eintrag('alt-eigen', aufgenommenVor(WARTESCHLANGE_MAX_ALTER_TAGE + 1), 'u1'),
    );
    await speicher.speichern(
      eintrag('ohne-benutzer', aufgenommenVor(WARTESCHLANGE_MAX_ALTER_TAGE + 1), undefined),
    );
    await speicher.speichern(
      eintrag('neu-ohne-benutzer', aufgenommenVor(WARTESCHLANGE_MAX_ALTER_TAGE - 1), undefined),
    );
    await speicher.speichern(eintrag('ungueltig-eigen', 'kein Datum', 'u1'));
    await speicher.speichern(eintrag('ungueltig-ohne-benutzer', 'kein Datum', undefined));
    await schlange['neuLaden']();

    anmeldung.als('u1');
    TestBed.tick();
    await schlange.bereinigungAbwarten();

    expect([...speicher.inhalt.keys()].sort()).toEqual([
      'alt-eigen',
      'neu-fremd',
      'neu-ohne-benutzer',
    ]);
    expect(upload.gesendet).toEqual([]);
  });

  it('bereinigt alte Einträge ohne Benutzer bereits vor einer Anmeldung', async () => {
    const eintrag: Eintrag = {
      id: 'ohne-benutzer',
      aufgenommen: new Date(
        Date.now() - (WARTESCHLANGE_MAX_ALTER_TAGE + 1) * 86_400_000,
      ).toISOString(),
      seiten: [seite()],
      fehlversuche: 0,
      zustand: 'wartet',
    };
    await speicher.speichern(eintrag);
    await speicher.speichern({ ...eintrag, id: 'neu', aufgenommen: new Date().toISOString() });
    const neu = TestBed.runInInjectionContext(() => new WarteschlangeService());
    await neu.geladen;
    expect([...speicher.inhalt.keys()]).toEqual(['neu']);
  });

  it('löscht beim Abmelden nur die eigenen Einträge samt Aufnahmen', async () => {
    anmeldung.als('u1');
    const eigenerEintrag: Eintrag = {
      id: 'eigen',
      aufgenommen: new Date().toISOString(),
      seiten: [seite()],
      fehlversuche: 0,
      zustand: 'wartet',
      benutzer: 'u1',
      mandant: 'urinet',
    };
    const fremderEintrag = { ...eigenerEintrag, id: 'fremd', benutzer: 'u2' };
    const eigenerFehler = {
      ...eigenerEintrag,
      id: 'eigen-fehlerhaft',
      zustand: 'fehlerhaft' as const,
    };
    const ohneBenutzer = {
      ...eigenerEintrag,
      id: 'ohne-benutzer',
      benutzer: undefined,
      mandant: undefined,
    };
    await speicher.speichern(eigenerEintrag);
    await speicher.speichern(eigenerFehler);
    await speicher.speichern(fremderEintrag);
    await speicher.speichern(ohneBenutzer);
    await schlange['neuLaden']();

    await schlange.eigeneLoeschen(schlange.eigeneIds());

    expect([...speicher.inhalt.keys()].sort()).toEqual(['fremd', 'ohne-benutzer']);
    expect(schlange.eintraege().map((e) => e.id)).toEqual(['ohne-benutzer']);
  });

  it('entfernt beim Abmelden Aufnahmen und Entwürfe vor dem Benutzerwechsel (MF-35)', async () => {
    anmeldung.als('u1');
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    const entwuerfe = TestBed.inject(EingangskorbEntwurfSpeicher);
    entwuerfe.speichern(
      'u1',
      'd1',
      {
        art: '',
        titel: 'Entwurf',
        datum: '',
        partnerId: '',
        partnerName: '',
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
      },
      {},
    );
    expect(speicher.inhalt.size).toBe(1);
    expect(entwuerfe.lesen('u1', 'd1')).not.toBeNull();

    const abmeldung = TestBed.inject(Abmeldung);
    await abmeldung.anfragen(schlange);
    expect(abmeldung.frage()?.anzahl).toBe(1);
    await abmeldung.loeschen();
    expect(anmeldung.abmelden).toHaveBeenCalledOnce();
    expect(speicher.inhalt.size).toBe(0);
    expect(entwuerfe.lesen('u1', 'd1')).toBeNull();

    anmeldung.als('u2');
    online.set(true);
    await ruhig();
    expect(schlange.eintraege()).toEqual([]);
    expect(entwuerfe.lesen('u2', 'd1')).toBeNull();
    expect(upload.gesendet).toEqual([]);
  });

  it('wartet beim Löschen auf einen laufenden fehlgeschlagenen Upload und sperrt weitere Läufe', async () => {
    anmeldung.als('u1');
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    let antworten!: (ausgang: Ausgang) => void;
    let uploadGestartet!: () => void;
    const gestartet = new Promise<void>((resolve) => (uploadGestartet = resolve));
    upload.senden = async () => {
      uploadGestartet();
      return new Promise<Ausgang>((resolve) => (antworten = resolve));
    };
    online.set(true);
    const lauf = schlange.verarbeiten();
    await gestartet;
    const loeschen = schlange.eigeneLoeschen(schlange.eigeneIds());
    const weitererLauf = schlange.verarbeiten();
    antworten({ art: 'abgelehnt', status: 503 });
    await Promise.all([lauf, loeschen, weitererLauf]);
    expect(speicher.inhalt.size).toBe(0);
    expect(schlange.eigeneIds()).toEqual([]);
  });

  it('markiert 4xx sofort mit der Meldung des Servers als fehlerhaft und lädt die übrigen weiter hoch', async () => {
    anmeldung.als('u1');
    upload.antworten.push({ art: 'abgelehnt', status: 413, detail: 'Zu gross.' });
    await schlange.hinzufuegen([seite()], new Date());
    await schlange.hinzufuegen([seite()], new Date());
    online.set(true);
    await ruhig();
    expect(upload.gesendet).toHaveLength(2);
    expect(schlange.fehlerhaft()).toEqual([
      expect.objectContaining({ meldung: 'Zu gross.', fehlversuche: 0 }),
    ]);
    expect(speicher.inhalt.size).toBe(1);
  });

  it('wartet bei 429 nach Retry-After, zählt keinen Fehlversuch und sendet danach erneut', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-01T10:00:00Z'));
    try {
      anmeldung.als('u1');
      upload.antworten.push(
        { art: 'abgelehnt', status: 429, retryAfter: 60 },
        { art: 'abgelehnt', status: 503 },
      );
      await schlange.hinzufuegen([seite()], new Date());
      await schlange.hinzufuegen([seite()], new Date());
      await schlange.hinzufuegen([seite()], new Date());
      online.set(true);
      await ruhig();
      expect(upload.gesendet).toHaveLength(1);
      expect(schlange.eintraege()).toHaveLength(3);
      expect(
        schlange
          .eintraege()
          .every((eintrag) => eintrag.zustand === 'wartet' && eintrag.fehlversuche === 0),
      ).toBe(true);
      expect(schlange.fehlerhaft()).toEqual([]);
      await vi.advanceTimersByTimeAsync(59_000);
      await ruhig();
      expect(upload.gesendet).toHaveLength(1);
      await vi.advanceTimersByTimeAsync(2_000);
      await ruhig();
      expect(upload.gesendet).toHaveLength(2);
      expect(schlange.wartend()).toBe(3);
      expect(schlange.fehlerhaft()).toEqual([]);
      expect([...speicher.inhalt.values()].map((eintrag) => eintrag.fehlversuche)).toEqual([
        1, 0, 0,
      ]);
      await vi.advanceTimersByTimeAsync(28_000);
      expect(upload.gesendet).toHaveLength(2);
      await vi.advanceTimersByTimeAsync(2_000);
      await ruhig();
      expect(upload.gesendet).toHaveLength(5);
      expect(new Set(upload.gesendet).size).toBe(3);
      expect(schlange.fehlerhaft()).toEqual([]);
      expect(speicher.inhalt.size).toBe(0);
    } finally {
      vi.useRealTimers();
    }
  });

  it('behält Aufnahmen bei abgelaufener Anmeldung und verbirgt sie vor dem nächsten Benutzer', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-01T10:00:00Z'));
    anmeldung.als('u1');
    upload.antworten.push({ art: 'abgelehnt', status: 401 });
    await schlange.hinzufuegen([seite()], new Date());
    await schlange.hinzufuegen([seite()], new Date());
    online.set(true);
    await ruhig();
    expect(anmeldung.sitzungAbgelaufen).toHaveBeenCalledOnce();
    expect(schlange.eintraege()).toHaveLength(2);
    expect(
      schlange
        .eintraege()
        .every((eintrag) => eintrag.zustand === 'wartet' && eintrag.fehlversuche === 0),
    ).toBe(true);

    const eintragMit401 = upload.gesendet[0];
    anmeldung.als('u2');
    await ruhig();
    expect(schlange.eintraege()).toEqual([]);
    expect(upload.gesendet).toHaveLength(1);
    expect(speicher.inhalt.size).toBe(2);

    anmeldung.als('u1');
    await ruhig();
    expect(schlange.eintraege()).toEqual([]);
    expect(upload.gesendet).toHaveLength(3);
    expect(upload.gesendet.filter((id) => id === eintragMit401)).toHaveLength(2);
    expect(new Set(upload.gesendet).size).toBe(2);
    expect(speicher.inhalt.size).toBe(0);
  });

  it('behält eine Aufnahme bei geschlossenem Upload und lädt sie nach dem Neustart weiter', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-01T10:00:00Z'));
    anmeldung.als('u1');
    await schlange.hinzufuegen([seite()], new Date());
    const eigeneId = [...speicher.inhalt.keys()][0];
    const fremd = { ...speicher.inhalt.get(eigeneId)!, id: 'fremd', benutzer: 'u2' };
    await speicher.speichern(fremd);
    await schlange['neuLaden']();

    let fertig!: (ausgang: Ausgang) => void;
    let uploadGestartet!: () => void;
    const gestartet = new Promise<void>((resolve) => (uploadGestartet = resolve));
    upload.senden = async () => {
      uploadGestartet();
      return new Promise<Ausgang>((resolve) => (fertig = resolve));
    };
    online.set(true);
    const lauf = schlange.verarbeiten();
    await gestartet;
    expect(speicher.inhalt.has(eigeneId)).toBe(true);

    fertig({ art: 'unterbrochen' });
    await lauf;
    expect(speicher.inhalt.get(eigeneId)).toMatchObject({ zustand: 'wartet', benutzer: 'u1' });
    expect(schlange.wartend()).toBe(1);
    online.set(false);

    upload.senden = async (eintrag) => {
      upload.gesendet.push(eintrag.id);
      return {
        art: 'angenommen',
        ergebnisse: [{ datei: 'synthetisch.jpg', status: 'NEU', id: 'server-1' }],
      };
    };
    const nachNeustart = TestBed.runInInjectionContext(() => new WarteschlangeService());
    await nachNeustart.geladen;
    expect(nachNeustart.wartend()).toBe(1);
    expect(nachNeustart.eintraege().map((eintrag) => eintrag.id)).toEqual([eigeneId]);
    online.set(true);
    await nachNeustart.verarbeiten();
    expect(nachNeustart.eintraege().map((eintrag) => eintrag.id)).toEqual([]);
    expect(speicher.inhalt.has(eigeneId)).toBe(false);
    expect(speicher.inhalt.has('fremd')).toBe(true);
    expect(upload.gesendet).toEqual([eigeneId]);
  });

  it('behält einen Upload ohne Antwort und erkennt ihn beim Wiederholen als Dublette', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-01T10:00:00Z'));
    anmeldung.als('u1');
    // Die Server-Attrappe erkennt hier Dubletten; der Test belegt nur das Verhalten der App.
    const serverDokumente = new Set<string>();
    let versuche = 0;
    upload.senden = async (eintrag) => {
      versuche++;
      const inhalt = await eintrag.seiten[0].original.text();
      if (serverDokumente.has(inhalt)) {
        return {
          art: 'angenommen',
          ergebnisse: [{ datei: 'synthetisch.jpg', status: 'DUBLETTE', vorhandenId: 'server-1' }],
        };
      }
      serverDokumente.add(inhalt);
      return { art: 'abgelehnt', status: 0 };
    };
    await schlange.hinzufuegen([seite()], new Date());
    online.set(true);
    await ruhig();
    const [wartend] = schlange.eintraege();
    expect(wartend).toMatchObject({ zustand: 'wartet', fehlversuche: 1 });
    expect(schlange.wartend()).toBe(1);
    expect(serverDokumente.size).toBe(1);

    await vi.advanceTimersByTimeAsync(30_000);
    await ruhig();
    expect(versuche).toBe(2);
    expect(serverDokumente.size).toBe(1);
    expect(speicher.inhalt.size).toBe(0);
    expect(schlange.wartend()).toBe(0);
  });

  it('behandelt gleichzeitige Uploads aus zwei Fenstern ohne Dublette und ohne fremde Aufnahme', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-01T10:00:00Z'));
    anmeldung.als('u1');
    await schlange.hinzufuegen([seite()], new Date());
    const eigeneId = [...speicher.inhalt.keys()][0];
    await speicher.speichern({ ...speicher.inhalt.get(eigeneId)!, id: 'fremd', benutzer: 'u2' });
    await schlange['neuLaden']();
    const zweitesFenster = TestBed.runInInjectionContext(() => new WarteschlangeService());
    await zweitesFenster.geladen;

    const serverDokumente = new Set<string>();
    let uploadVersuche = 0;
    upload.senden = async (eintrag) => {
      uploadVersuche++;
      const inhalt = await eintrag.seiten[0].original.text();
      if (serverDokumente.has(inhalt)) {
        return {
          art: 'angenommen',
          ergebnisse: [{ datei: 'synthetisch.jpg', status: 'DUBLETTE', vorhandenId: 'server-1' }],
        };
      }
      serverDokumente.add(inhalt);
      return {
        art: 'angenommen',
        ergebnisse: [{ datei: 'synthetisch.jpg', status: 'NEU', id: 'server-1' }],
      };
    };
    online.set(true);
    await Promise.all([schlange.verarbeiten(), zweitesFenster.verarbeiten()]);

    expect(serverDokumente.size).toBe(1);
    expect(schlange.eintraege().map((eintrag) => eintrag.id)).toEqual([]);
    expect(zweitesFenster.eintraege().map((eintrag) => eintrag.id)).toEqual([]);
    expect(speicher.inhalt.has(eigeneId)).toBe(false);
    expect(speicher.inhalt.has('fremd')).toBe(true);
    expect(uploadVersuche).toBe(2);
  });

  it('lädt Einträge nur für den Benutzer hoch, der sie erfasst hat, und nur mit Recht A1', async () => {
    anmeldung.als('u1');
    await schlange.hinzufuegen([seite()], new Date());
    anmeldung.als('u2');
    online.set(true);
    await ruhig();
    expect(upload.gesendet).toEqual([]);
    anmeldung.als('u1', 'treuhaender');
    await ruhig();
    expect(upload.gesendet).toEqual([]);
    anmeldung.als('u1');
    await ruhig();
    expect(upload.gesendet).toHaveLength(1);
  });

  it('fragt vor der Zuordnung nach Aufnahmen ohne Anmeldung und lädt sie erst nach Übernahme hoch', async () => {
    await schlange.hinzufuegen([seite()], new Date());
    expect(schlange.wartend()).toBe(1);
    anmeldung.als('a', 'mitarbeiter', 'vhf-gsk');
    await ruhig();
    expect(schlange.unzugeordnetFrage()?.anzahl).toBe(1);
    expect(schlange.unzugeordnetFrage()?.ids).toHaveLength(1);
    expect([...speicher.inhalt.values()][0]).not.toHaveProperty('benutzer');
    expect(upload.gesendet).toEqual([]);
    expect(await schlange.unzugeordnetUebernehmen()).toBe(1);
    expect([...speicher.inhalt.values()][0]).toMatchObject({ benutzer: 'a', mandant: 'vhf-gsk' });
    expect(upload.gesendet).toEqual([]);

    anmeldung.als('b', 'inhaber', 'urinet');
    await ruhig();
    online.set(true);
    for (const [id, mandant] of [
      ['a', 'urinet'],
      ['b', 'urinet'],
      ['b', 'vhf-gsk'],
    ]) {
      anmeldung.als(id, 'inhaber', mandant);
      await ruhig();
      expect(schlange.wartend()).toBe(0);
    }
    expect(speicher.inhalt.size).toBe(1);
    anmeldung.ende();
    await ruhig();
    expect(schlange.wartend()).toBe(0);
    expect(upload.gesendet).toEqual([]);

    anmeldung.als('a', 'mitarbeiter', 'vhf-gsk');
    await ruhig();
    expect(upload.gesendet).toHaveLength(1);
  });

  it('zeigt fremde Einträge weder im Zähler noch unter «Nicht hochgeladen»', async () => {
    anmeldung.als('u1');
    upload.antworten.push({ art: 'abgelehnt', status: 400, detail: 'Ungültig.' });
    online.set(true);
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    online.set(false);
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    expect(schlange.fehlerhaft()).toHaveLength(1);
    expect(schlange.wartend()).toBe(1);

    anmeldung.als('u2');
    await ruhig();
    expect(schlange.fehlerhaft()).toEqual([]);
    expect(schlange.wartend()).toBe(0);
    await schlange.wiederholen([...speicher.inhalt.keys()][0]);
    expect([...speicher.inhalt.values()][0]).toMatchObject({ zustand: 'fehlerhaft' });

    anmeldung.ende();
    await ruhig();
    expect(schlange.fehlerhaft()).toEqual([]);
    expect(schlange.wartend()).toBe(0);
  });

  it('ordnet nach Ablauf der Sitzung neue Erfassungen weiter dem zuletzt angemeldeten Benutzer zu', async () => {
    anmeldung.als('u1');
    upload.antworten.push({ art: 'abgelehnt', status: 401 });
    online.set(true);
    await schlange.hinzufuegen([seite()], new Date());
    await ruhig();
    expect(anmeldung.zustand()).toBe('abgelaufen');
    await schlange.hinzufuegen([seite()], new Date());
    expect(schlange.wartend()).toBe(2);
    expect([...speicher.inhalt.values()].map((e) => e.benutzer)).toEqual(['u1', 'u1']);

    anmeldung.als('u2');
    await ruhig();
    expect(schlange.wartend()).toBe(0);
    expect(upload.gesendet).toHaveLength(1);
    anmeldung.als('u1');
    await ruhig();
    expect(upload.gesendet).toHaveLength(3);
  });
  describe('Benutzerwechsel und fehlerhafte Einträge (Req 4.10, 4.11)', () => {
    const fremd = (
      id: string,
      benutzer = 'u1',
      mandant = 'urinet',
      zustand: Eintrag['zustand'] = 'wartet',
    ): Eintrag => ({
      id,
      aufgenommen: new Date(Date.now() + id.length * 1000).toISOString(),
      seiten: [seite()],
      fehlversuche: 0,
      zustand,
      benutzer,
      mandant,
    });

    async function ablegen(...eintraege: Eintrag[]): Promise<void> {
      for (const e of eintraege) {
        speicher.inhalt.set(e.id, e);
      }
      await schlange['neuLaden']();
    }

    it('fragt beim Wechsel des Benutzers nach den wartenden Aufnahmen anderer Inhaber, ohne Namen', async () => {
      const erste = fremd('a');
      const zweite = fremd('bb', 'u3');
      await ablegen(erste, zweite);
      expect(schlange.fremdeFrage()).toBeNull();
      anmeldung.als('u2');
      await ruhig();
      expect(schlange.fremdeFrage()).toEqual({
        anzahl: 2,
        aufgenommen: [erste.aufgenommen, zweite.aufgenommen],
        ids: ['a', 'bb'],
      });
      expect(speicher.inhalt.size).toBe(2);
    });

    it('fragt vor der Zuordnung nach Aufnahmen ohne Inhaber und löscht sie bei Ablehnung lokal', async () => {
      const ohneInhaber: Eintrag = {
        id: 'ohne-inhaber',
        aufgenommen: new Date().toISOString(),
        seiten: [seite()],
        fehlversuche: 0,
        zustand: 'wartet',
      };
      await ablegen(ohneInhaber, fremd('fremd'));
      anmeldung.als('u2');
      await ruhig();
      expect(schlange.unzugeordnetFrage()?.anzahl).toBe(1);
      expect(upload.gesendet).toEqual([]);
      expect(await schlange.unzugeordnetAblehnen()).toBe(1);
      expect([...speicher.inhalt.keys()]).toEqual(['fremd']);
      expect(schlange.unzugeordnetFrage()).toBeNull();
      expect(upload.gesendet).toEqual([]);
    });

    it('fragt auch beim Wechsel des Mandanten', async () => {
      await ablegen(fremd('a', 'u1', 'urinet'));
      anmeldung.als('u1', 'mitarbeiter', 'vhf-gsk');
      await ruhig();
      expect(schlange.fremdeFrage()?.anzahl).toBe(1);
    });

    it('fragt nicht ohne fremde, ohne wartende (fehlerhafte) und nicht für den eigenen Inhaber', async () => {
      await ablegen(fremd('a', 'u2'), fremd('bb', 'u1', 'urinet', 'fehlerhaft'));
      anmeldung.als('u2');
      await ruhig();
      expect(schlange.fremdeFrage()).toBeNull();
    });

    it('«Behalten» lässt die Einträge unverändert und fragt nur einmal, auch nach abgelaufener Sitzung', async () => {
      await ablegen(fremd('a'));
      anmeldung.als('u2');
      await ruhig();
      schlange.fremdeBehalten();
      expect(schlange.fremdeFrage()).toBeNull();
      expect(speicher.inhalt.get('a')).toMatchObject({ benutzer: 'u1', zustand: 'wartet' });
      anmeldung.ende('abgelaufen');
      anmeldung.als('u2');
      await ruhig();
      expect(schlange.fremdeFrage()).toBeNull();
      expect(schlange.wartend()).toBe(0);
      expect(upload.gesendet).toEqual([]);
    });

    it('«Löschen» entfernt nur die wartenden Einträge anderer Inhaber, eigene und fehlerhafte bleiben', async () => {
      await ablegen(
        fremd('a'),
        fremd('bb', 'u3'),
        fremd('ccc', 'u1', 'urinet', 'fehlerhaft'),
        fremd('dddd', 'u2'),
      );
      anmeldung.als('u2');
      await ruhig();
      await schlange.fremdeLoeschen();
      expect([...speicher.inhalt.keys()].sort()).toEqual(['ccc', 'dddd']);
      expect(schlange.fremdeFrage()).toBeNull();
      expect(schlange.wartend()).toBe(1);
    });

    it('löscht ohne offene Frage nichts', async () => {
      await ablegen(fremd('a'));
      await schlange.fremdeLoeschen();
      expect(speicher.inhalt.size).toBe(1);
    });

    it('fragt nichts und löscht nichts bei Abmeldung und abgelaufener Sitzung', async () => {
      await ablegen(fremd('a'));
      anmeldung.als('u1');
      await ruhig();
      anmeldung.ende('abgelaufen');
      await ruhig();
      expect(schlange.fremdeFrage()).toBeNull();
      anmeldung.ende();
      await ruhig();
      expect(schlange.fremdeFrage()).toBeNull();
      expect(speicher.inhalt.size).toBe(1);
    });

    it('fragt nach dem Behalten wieder, wenn danach ein anderer Benutzer kommt', async () => {
      await ablegen(fremd('a'));
      anmeldung.als('u2');
      await ruhig();
      schlange.fremdeBehalten();
      anmeldung.ende();
      anmeldung.als('u3');
      await ruhig();
      expect(schlange.fremdeFrage()?.anzahl).toBe(1);
    });

    it('fragt wieder, wenn nach einem Zwischenwechsel derselbe Benutzer zurückkommt (u2 → u1 → u2)', async () => {
      await ablegen(fremd('a'));
      anmeldung.als('u2');
      await ruhig();
      schlange.fremdeBehalten();
      expect(schlange.fremdeFrage()).toBeNull();
      anmeldung.ende();
      anmeldung.als('u1');
      await ruhig();
      anmeldung.ende();
      anmeldung.als('u2');
      await ruhig();
      expect(schlange.fremdeFrage()?.anzahl).toBe(1);
    });

    it('«Löschen» löscht nur die gefragten Einträge und liefert deren Anzahl; Fehler werden weitergereicht', async () => {
      await ablegen(fremd('a'), fremd('bb', 'u3'));
      anmeldung.als('u2');
      await ruhig();
      vi.spyOn(speicher, 'loeschen').mockRejectedValueOnce(new Error('IndexedDB'));
      await expect(schlange.fremdeLoeschen()).rejects.toThrow('IndexedDB');
      expect(schlange.fremdeFrage()?.anzahl).toBe(2);
      const ids = schlange.fremdeFrage()!.ids.filter((id) => id === 'a');
      await ablegen(fremd('ccc', 'u3'));
      expect(await schlange.fremdeLoeschen(ids)).toBe(1);
      expect([...speicher.inhalt.keys()].sort()).toEqual(['bb', 'ccc']);
    });

    it('meldet, ob «loeschen» etwas gelöscht hat, und lädt bei einem Fehler trotzdem neu', async () => {
      anmeldung.als('u1');
      await ablegen(fremd('a', 'u1', 'urinet', 'fehlerhaft'));
      await ruhig();
      expect(await schlange.loeschen('gibtsnicht')).toBe(false);
      vi.spyOn(speicher, 'loeschen').mockRejectedValueOnce(new Error('IndexedDB'));
      await expect(schlange.loeschen('a')).rejects.toThrow('IndexedDB');
      expect(await schlange.loeschen('a')).toBe(true);
      expect(speicher.inhalt.size).toBe(0);
    });

    it('löscht einen fehlerhaften Eintrag des Inhabers samt Aufnahmen, nur diesen', async () => {
      anmeldung.als('u1');
      await ablegen(
        fremd('a', 'u1', 'urinet', 'fehlerhaft'),
        fremd('bb', 'u1', 'urinet', 'fehlerhaft'),
      );
      await ruhig();
      await schlange.loeschen('a');
      expect([...speicher.inhalt.keys()]).toEqual(['bb']);
      expect(schlange.fehlerhaft().map((e) => e.id)).toEqual(['bb']);
    });

    it('löscht weder wartende noch fremde noch unbekannte Einträge über «Löschen» (kein stilles Löschen)', async () => {
      anmeldung.als('u1');
      await ablegen(fremd('a'), fremd('bb', 'u2', 'urinet', 'fehlerhaft'));
      await ruhig();
      await schlange.loeschen('a');
      await schlange.loeschen('bb');
      await schlange.loeschen('gibtsnicht');
      expect([...speicher.inhalt.keys()].sort()).toEqual(['a', 'bb']);
    });

    it('behält fehlerhafte Einträge nach Wechsel, Abmeldung und «Löschen» der Frage', async () => {
      await ablegen(fremd('a', 'u1', 'urinet', 'fehlerhaft'), fremd('bb', 'u1'));
      anmeldung.als('u2');
      await ruhig();
      await schlange.fremdeLoeschen();
      anmeldung.ende();
      await ruhig();
      expect(speicher.inhalt.get('a')).toMatchObject({ zustand: 'fehlerhaft' });
    });
  });
});
