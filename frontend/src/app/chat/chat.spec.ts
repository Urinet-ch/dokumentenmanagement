import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, Subject, of, throwError } from 'rxjs';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { Aktion, WISSEN_AKTIONEN } from '../gemeinsam/anmeldung/rechte';
import { ChatService } from '../gemeinsam/api/api/chat.service';
import { HttpErrorResponse } from '@angular/common/http';
import { Chat } from './chat';
import { fehlerText } from './chat-logik';
import {
  ChatEreignis,
  ChatFehler,
  ChatModus,
  ChatPort,
  GespeicherteNachricht,
  GespraechKopf,
} from './chat-port';

class ChatAttrappe extends ChatPort {
  angelegt: ChatModus[] = [];
  anlegenFehler = false;
  fragen_: {
    frage: string;
    gespraechId: string | null;
    schluessel: string;
    strom: Subject<ChatEreignis>;
    abgemeldet: boolean;
  }[] = [];
  liste: GespraechKopf[] = [];
  listeAbrufe = 0;
  listeFehler = false;
  verlauf = new Map<string, GespeicherteNachricht[]>();
  gespraechManuell = false;
  gespraechAntworten: Subject<GespeicherteNachricht[]>[] = [];
  vorgeschlagen: string[] = [];
  analyseSchluessel: string[] = [];
  analyseFehler = false;

  fragen(frage: string, gespraechId: string | null, schluessel: string): Observable<ChatEreignis> {
    const strom = new Subject<ChatEreignis>();
    const eintrag = { frage, gespraechId, schluessel, strom, abgemeldet: false };
    this.fragen_.push(eintrag);
    return new Observable<ChatEreignis>((abonnent) => {
      const abo = strom.subscribe(abonnent);
      return () => {
        eintrag.abgemeldet = true;
        abo.unsubscribe();
      };
    });
  }
  anlegen(modus: ChatModus): Observable<GespraechKopf> {
    this.angelegt.push(modus);
    if (this.anlegenFehler) return throwError(() => new ChatFehler('NICHT_ERLAUBT'));
    return of({
      id: 'neues-wissen',
      titel: 'Neues Gespräch',
      geaendert: '2026-11-24T00:00:00Z',
      modus,
    });
  }
  gespraeche(): Observable<GespraechKopf[]> {
    this.listeAbrufe++;
    return this.listeFehler ? throwError(() => new ChatFehler('ALLGEMEIN')) : of(this.liste);
  }
  gespraech(id: string): Observable<GespeicherteNachricht[]> {
    if (this.gespraechManuell) {
      const antwort = new Subject<GespeicherteNachricht[]>();
      this.gespraechAntworten.push(antwort);
      return antwort;
    }
    const n = this.verlauf.get(id);
    return n ? of(n) : throwError(() => new ChatFehler('NICHT_GEFUNDEN'));
  }
  analyseVorschlagen(id: string, schluessel: string): Observable<string> {
    this.vorgeschlagen.push(id);
    this.analyseSchluessel.push(schluessel);
    if (this.analyseFehler) return throwError(() => new ChatFehler('VERBINDUNG'));
    return of('00000000-0000-0000-0000-000000000001');
  }
}

describe('Chat (Req 6.1–6.3)', () => {
  let fixture: ComponentFixture<Chat>;
  let port: ChatAttrappe;
  let element: HTMLElement;
  let darfAnalyse: boolean;
  // Testdaten: Wissen ist freigeschaltet (Spec 04, Req 22.5); einzelne Tests schalten es aus
  let wissen: boolean;
  const t = TEXTE.chat;

  async function oeffnen() {
    fixture = TestBed.createComponent(Chat);
    element = fixture.nativeElement as HTMLElement;
    await fixture.whenStable();
  }

  beforeEach(async () => {
    port = new ChatAttrappe();
    darfAnalyse = true;
    wissen = true;
    port.liste = [
      {
        id: 'g1',
        titel: 'Offene Rechnungen im November',
        geaendert: '2026-11-13T23:30:00Z',
        modus: 'ARCHIV',
      },
      { id: 'g2', titel: 'Fristen 2027', geaendert: '2026-11-01T08:00:00Z', modus: 'WISSEN' },
    ];
    TestBed.configureTestingModule({
      imports: [Chat],
      providers: [
        provideRouter([]),
        { provide: ChatPort, useValue: port },
        {
          provide: ChatService,
          useValue: {
            apiV1ChatNachrichtenIdBewertungGet: () =>
              throwError(() => new HttpErrorResponse({ status: 404 })),
          },
        },
        {
          provide: AnmeldungService,
          useValue: { darf: (a: Aktion) => darfAnalyse && (wissen || !WISSEN_AKTIONEN.has(a)) },
        },
      ],
    });
    await oeffnen();
  });

  const feld = () => element.querySelector<HTMLTextAreaElement>('textarea[name=frage]')!;
  const sendenKnopf = () =>
    [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => b.textContent?.trim() === t.senden,
    )!;
  const knopf = (text: string) =>
    [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => b.textContent?.trim() === text,
    );
  const antworten = () =>
    [...element.querySelectorAll('[data-test=antwort] .inhalt')].map((e) => e.textContent);
  const hinweis = () => element.querySelector('[data-test=hinweis]')!.textContent!.trim();

  async function eingeben(text: string) {
    feld().value = text;
    feld().dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  async function taste(key: string, shiftKey = false) {
    const e = new KeyboardEvent('keydown', { key, shiftKey, cancelable: true });
    feld().dispatchEvent(e);
    await fixture.whenStable();
    return e;
  }

  async function senden(text: string) {
    await eingeben(text);
    sendenKnopf().click();
    await fixture.whenStable();
    return port.fragen_.at(-1)!;
  }

  async function ereignis(e: ChatEreignis) {
    port.fragen_.at(-1)!.strom.next(e);
    await fixture.whenStable();
  }

  it('zeigt die leere Gesprächsliste und den neuen Gesprächszustand', async () => {
    port.liste = [];
    fixture.destroy();
    await oeffnen();

    expect(element.querySelector('.gespraeche')?.textContent).toContain(t.keineGespraeche);
    expect(element.querySelectorAll('[data-test=gespraech]')).toHaveLength(0);
    expect(element.querySelector('.anfang')?.textContent).toContain(t.leer);
  });

  it('zeigt die letzten Gespräche mit Titel und Datum TT.MM.JJJJ', () => {
    const eintraege = [...element.querySelectorAll('[data-test=gespraech]')];
    expect(eintraege.map((e) => e.querySelector('.titel')!.textContent)).toEqual([
      'Offene Rechnungen im November',
      'Fristen 2027',
    ]);
    // 23:30 UTC ist in Zürich schon der nächste Tag
    expect(eintraege[0].querySelector('.datum')!.textContent).toBe('14.11.2026');
    expect(eintraege[1].querySelector('.datum')!.textContent).toBe('01.11.2026');
  });

  it('legt den gewählten Wissensmodus vor der ersten Frage an und zeigt ihn fest an', async () => {
    knopf(TEXTE.chatModus.wissen)!.click();
    await fixture.whenStable();
    const frage = await senden('Was gilt?');
    expect(port.angelegt).toEqual(['WISSEN']);
    expect(frage.gespraechId).toBe('neues-wissen');
    expect(element.querySelector('[data-test=aktiver-modus]')?.textContent).toContain(
      TEXTE.chatModus.wissen,
    );
    expect(element.querySelector('[role=group]')).toBeNull();
  });

  it('blendet die Auswahl ohne A15 aus', async () => {
    darfAnalyse = false;
    await oeffnen();
    expect(element.querySelector('[role=group]')).toBeNull();
    await senden('Frage');
    expect(port.angelegt).toEqual([]);
  });

  it('stellt bei abgelehntem Wissensgespräch keine Archivfrage und erhält die Eingabe', async () => {
    port.anlegenFehler = true;
    knopf(TEXTE.chatModus.wissen)!.click();
    await fixture.whenStable();
    await senden('Was gilt?');
    expect(port.fragen_).toHaveLength(0);
    expect(feld().value).toBe('Was gilt?');
    expect(element.querySelector('[role=alert]')).not.toBeNull();
    expect(knopf(TEXTE.chatModus.wissen)?.getAttribute('aria-pressed')).toBe('true');
  });

  it('zeigt beim Öffnen eines gespeicherten Gesprächs seinen festen Modus', async () => {
    port.verlauf.set('g2', []);
    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[1].click();
    await fixture.whenStable();
    expect(element.querySelector('[data-test=aktiver-modus]')?.textContent).toContain(
      TEXTE.chatModus.wissen,
    );
    expect(element.querySelector('[role=group]')).toBeNull();
  });

  it('zeigt die Antwort fortlaufend als reinen Text und sperrt Senden, solange gestreamt wird', async () => {
    const frage = await senden('  Welche Rechnungen sind offen?  ');
    expect(frage.frage).toBe('Welche Rechnungen sind offen?');
    expect(frage.gespraechId).toBeNull();
    expect(feld().value).toBe('');
    expect(hinweis()).toBe(t.wartet);
    await eingeben('Noch eine Frage');
    expect(sendenKnopf().disabled).toBe(true);

    await ereignis({ typ: 'text', delta: 'Zwei Rechnungen:\n' });
    expect(antworten()).toEqual(['Zwei Rechnungen:\n']);
    await ereignis({ typ: 'text', delta: "<b>CHF 1'234.50</b>" });
    expect(antworten()).toEqual(["Zwei Rechnungen:\n<b>CHF 1'234.50</b>"]);
    // kein HTML: das Tag steht als Text da
    expect(element.querySelector('[data-test=antwort] b')).toBeNull();

    await ereignis({ typ: 'fertig', gespraechId: 'g9' });
    port.fragen_.at(-1)!.strom.complete();
    await fixture.whenStable();
    expect(sendenKnopf().disabled).toBe(false);
    expect(knopf(t.abbrechen)).toBeUndefined();

    // die nächste Frage setzt das Gespräch fort
    const zweite = await senden('Und im Oktober?');
    expect(zweite.gespraechId).toBe('g9');
  });

  it('zeigt Modellausgaben im Strom und Verlauf ohne Bilder oder fremde Links (MF-27, MF-34)', async () => {
    const ausgabe =
      '![Bild](https://example.invalid/bild) [Link](https://example.invalid/) ' +
      '<img src="https://example.invalid/bild" onerror="alert(1)"><script>alert(1)</script>';
    await senden('Frage');
    await ereignis({ typ: 'text', delta: ausgabe });
    const pruefen = () => {
      const inhalt = element.querySelector('[data-test=antwort] .inhalt')!;
      expect(inhalt.textContent).toBe(ausgabe);
      expect(inhalt.querySelector('img, a, script, iframe')).toBeNull();
    };
    pruefen();
    await ereignis({ typ: 'fertig', gespraechId: 'g1' });
    port.fragen_.at(-1)!.strom.complete();
    port.verlauf.set('g1', [
      { rolle: 'ASSISTENT', inhalt: ausgabe, quellen: [], status: 'OK', zeit: '' },
    ]);
    element.querySelector<HTMLButtonElement>('[data-test=gespraech]')!.click();
    await fixture.whenStable();
    pruefen();
  });

  it('bietet Sterne erst nach einer abgeschlossenen Antwort mit Nachrichten-ID an', async () => {
    darfAnalyse = false;
    await senden('Frage');
    await ereignis({ typ: 'text', delta: 'Antwort' });
    expect(element.querySelector('[data-test=bewertung]')).toBeNull();
    await ereignis({ typ: 'fertig', gespraechId: 'g1', nachrichtId: '42' });
    fixture.detectChanges();
    await fixture.whenStable();
    expect(element.querySelectorAll('[data-test=stern]')).toHaveLength(5);
  });

  it('sendet mit Enter und beginnt mit Umschalt+Enter keine neue Frage', async () => {
    await eingeben('Erste Zeile');
    const umschalt = await taste('Enter', true);
    expect(umschalt.defaultPrevented).toBe(false);
    expect(port.fragen_).toHaveLength(0);
    const enter = await taste('Enter');
    expect(enter.defaultPrevented).toBe(true);
    expect(port.fragen_.map((f) => f.frage)).toEqual(['Erste Zeile']);
  });

  it('leert das Feld auch ohne Änderungserkennung zwischen Eingabe und Enter', async () => {
    feld().value = 'Schnell getippt';
    feld().dispatchEvent(new Event('input'));
    feld().dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
    await fixture.whenStable();
    expect(port.fragen_.map((f) => f.frage)).toEqual(['Schnell getippt']);
    expect(feld().value).toBe('');
  });

  it('sendet keine leere Frage und keine über 2000 Zeichen', async () => {
    await eingeben('   ');
    expect(sendenKnopf().disabled).toBe(true);
    await eingeben('x'.repeat(2000));
    expect(sendenKnopf().disabled).toBe(false);
    await eingeben('x'.repeat(2001));
    expect(sendenKnopf().disabled).toBe(true);
    await taste('Enter');
    expect(port.fragen_).toHaveLength(0);
  });

  it('zeigt den Werkzeug-Hinweis bis zum ersten Text (Req 6.2)', async () => {
    await senden('Wie viel haben wir eingenommen?');
    await ereignis({ typ: 'werkzeug', name: 'kennzahl' });
    expect(hinweis()).toBe('zähle Belege …');
    await ereignis({ typ: 'werkzeug', name: 'neues_werkzeug' });
    expect(hinweis()).toBe('arbeite …');
    await ereignis({ typ: 'text', delta: 'CHF' });
    expect(hinweis()).toBe('');
    await ereignis({ typ: 'werkzeug', name: 'dokument_zeigen' });
    expect(hinweis()).toBe('lese Dokument …');
    await ereignis({ typ: 'text', delta: ' 100.00' });
    expect(hinweis()).toBe('');
  });

  it('macht nur Quellen auf /dokument/<id> zu Links, Datenstand und andere Links nicht', async () => {
    await senden('Quellen?');
    await ereignis({
      typ: 'quellen',
      quellen: [
        { titel: 'Rechnung 2026-004', link: '/dokument/d1' },
        { titel: 'Fremde Seite', link: 'https://example.invalid/dokument/d1' },
        { titel: 'Andere Seite', link: '/verwaltung/protokoll' },
        { titel: 'Pfad mit Punkten', link: '/dokument/../export' },
        { datenstand: { zeitpunkt: '2026-11-14T08:00:00Z', anzahl: 1234 } },
      ],
    });

    const quellen = [...element.querySelectorAll('[data-test=quelle]')];
    expect(quellen.map((q) => q.tagName)).toEqual(['A', 'SPAN', 'SPAN', 'SPAN', 'SPAN']);
    expect(quellen[0].getAttribute('href')).toBe('/dokument/d1');
    expect(quellen[4].textContent).toBe("Datenstand: 14.11.2026 09:00, 1'234 Belege");
  });

  it('unterscheidet Wissensseiten und ihre Dokumente und verlinkt nur gültige Seitenpfade', async () => {
    await senden('Wissen?');
    await ereignis({
      typ: 'quellen',
      quellen: [
        {
          wissen: { titel: 'Konzept', link: '/wissen/konzepte/test' },
          dokumente: [{ titel: 'Beleg', link: '/dokument/d1', seiten: '1–2' }],
        },
        { wissen: { titel: 'Fremd', link: '/wissen/../verwaltung' }, dokumente: [] },
      ],
    });
    const quellen = [...element.querySelectorAll('[data-test=quelle]')];
    expect(quellen.map((q) => q.tagName)).toEqual(['A', 'A', 'SPAN']);
    expect(quellen[0].getAttribute('href')).toBe('/wissen/konzepte/test');
    expect(quellen[0].getAttribute('aria-label')).toBe('Wissensseite: Konzept');
    expect(quellen[1].getAttribute('href')).toBe('/dokument/d1');
    expect(quellen[1].getAttribute('aria-label')).toBeNull();
  });

  describe('ohne freigeschaltetes Wissen (Spec 04, Req 22.5, 22.7)', () => {
    beforeEach(async () => {
      wissen = false;
      fixture.destroy();
      await oeffnen();
    });

    it('zeigt keine Moduswahl, keinen Modus und keine Gespräche im Modus WISSEN', () => {
      expect(element.querySelector('[role=group]')).toBeNull();
      expect(element.querySelector('[data-test=aktiver-modus]')).toBeNull();
      expect(element.querySelectorAll('[data-test=gespraech-modus]').length).toBe(0);
      const titel = [...element.querySelectorAll('[data-test=gespraech]')].map(
        (g) => g.textContent ?? '',
      );
      expect(titel.length).toBe(1);
      expect(titel[0]).toContain('Offene Rechnungen im November');
      expect(element.querySelector(`a[href="/wissen/entwuerfe/meine"]`)).toBeNull();
    });

    it('fragt im Archivchat ohne Anlegen eines Wissensgesprächs', async () => {
      await senden('Frage');
      expect(port.angelegt).toEqual([]);
      expect(port.fragen_.at(-1)!.gespraechId).toBeNull();
    });

    it('zeigt von einer Wissensquelle nur die Quelldokumente, ohne Titel und Link der Seite', async () => {
      await senden('Früher?');
      await ereignis({
        typ: 'quellen',
        quellen: [
          {
            wissen: { titel: null, link: null },
            dokumente: [{ titel: 'Beleg', link: '/dokument/d1' }],
          },
          { wissen: { titel: 'Konzept', link: '/wissen/konzepte/test' }, dokumente: [] },
        ],
      });
      const quellen = [...element.querySelectorAll('[data-test=quelle]')];
      expect(quellen.map((q) => q.textContent?.trim())).toEqual(['Beleg']);
      expect(element.querySelector('a[href^="/wissen"]')).toBeNull();
    });
  });

  it('zeigt die Meldung aus fehler und übernimmt die gespraechId', async () => {
    await senden('Frage');
    await ereignis({ typ: 'text', delta: 'Teil' });
    await ereignis({
      typ: 'fehler',
      meldung: 'Der Chat ist im Moment nicht verfügbar.',
      gespraechId: 'g5',
    });
    port.fragen_.at(-1)!.strom.complete();
    await fixture.whenStable();
    expect(element.querySelector('[data-test=antwort] [role=alert]')!.textContent).toBe(
      'Der Chat ist im Moment nicht verfügbar.',
    );
    expect(antworten()).toEqual(['Teil']);
    expect((await senden('Nochmals')).gespraechId).toBe('g5');
  });

  it('stellt die Frage bei 401 wieder her und sendet sie nicht automatisch erneut', async () => {
    const frage = await senden('Allgemeine Testfrage?');
    frage.strom.error(new ChatFehler('SITZUNG'));
    await fixture.whenStable();

    expect(feld().value).toBe('Allgemeine Testfrage?');
    expect(element.querySelector('.gespraech > [role=alert]')?.textContent?.trim()).toBe(
      fehlerText(new ChatFehler('SITZUNG'), new Date()),
    );
    expect(element.querySelectorAll('[data-test=frage]')).toHaveLength(0);
    expect(port.fragen_).toHaveLength(1);
  });

  it('zeigt bei 429 die Uhrzeit, ab der es weitergeht, und legt die Frage zurück ins Feld', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-11-14T08:00:00Z'));
    try {
      await senden('Frage 101');
      port.fragen_.at(-1)!.strom.error(new ChatFehler('ZU_VIELE', 1200));
      fixture.detectChanges();
      expect(element.querySelector('.gespraech > [role=alert]')!.textContent).toBe(
        'Sie haben in dieser Stunde 100 Fragen gestellt. Ab 09:20 geht es weiter.',
      );
      expect(feld().value).toBe('Frage 101');
      expect(element.querySelectorAll('[data-test=frage]')).toHaveLength(0);
      expect(knopf(t.senden)!.disabled).toBe(true);
    } finally {
      vi.useRealTimers();
    }
  });

  it('zeigt bei 429 während einer anderen laufenden Frage einen eigenen Text', async () => {
    await senden('Frage');
    port.fragen_.at(-1)!.strom.error(new ChatFehler('ZU_VIELE', 5));
    fixture.detectChanges();
    expect(element.querySelector('.gespraech > [role=alert]')!.textContent).toBe(t.laufend);
    expect(knopf(t.senden)!.disabled).toBe(true);
  });

  it('erlaubt die nächste Frage erst nach der 429-Wartezeit', async () => {
    await senden('Frage');
    vi.useFakeTimers();
    try {
      port.fragen_.at(-1)!.strom.error(new ChatFehler('ZU_VIELE', 2, 'LAEUFT'));
      fixture.detectChanges();
      expect(knopf(t.senden)!.disabled).toBe(true);

      await vi.advanceTimersByTimeAsync(2_000);
      fixture.detectChanges();
      expect(knopf(t.senden)!.disabled).toBe(false);
      sendenKnopf().click();
      port.fragen_.at(-1)!.strom.error(new ChatFehler('VERBINDUNG'));
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-meldung"]')).toBeNull();
      expect(element.querySelector('.gespraech > [role=alert]')?.textContent).toBe(
        fehlerText(new ChatFehler('VERBINDUNG'), new Date()),
      );
    } finally {
      vi.useRealTimers();
    }
  });

  it('löscht nach Ablauf die Meldung bei «Neues Gespräch» und behält die aktive Sperrerklärung', async () => {
    await senden('Frage ohne Serverwartezeit');
    vi.useFakeTimers();
    try {
      port.fragen_.at(-1)!.strom.error(new ChatFehler('ZU_VIELE', null, 'STUNDENLIMIT'));
      fixture.detectChanges();

      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(
        t.zuVieleOhneRetryAfter,
      );
      expect(element.querySelector('[data-test="429-countdown"]')?.textContent).toContain(
        TEXTE.httpFehler.warteCountdown(5),
      );
      expect(knopf(t.senden)!.disabled).toBe(true);

      knopf(t.neuesGespraech)!.click();
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(
        t.zuVieleOhneRetryAfter,
      );

      await vi.advanceTimersByTimeAsync(5_000);
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-countdown"]')).toBeNull();
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(
        TEXTE.httpFehler.zuVieleEnde,
      );

      knopf(t.neuesGespraech)!.click();
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-meldung"]')).toBeNull();
      expect(knopf(t.senden)!.disabled).toBe(false);
    } finally {
      vi.useRealTimers();
    }
  });

  it('bricht mit «Abbrechen» ab und behält den Teil der Antwort', async () => {
    const frage = await senden('Lange Frage');
    await ereignis({ typ: 'text', delta: 'Angefangen' });
    knopf(t.abbrechen)!.click();
    await fixture.whenStable();
    expect(frage.abgemeldet).toBe(true);
    expect(antworten()).toEqual(['Angefangen']);
    expect(element.querySelector('[data-test=antwort]')!.textContent).toContain(t.abgebrochen);
    expect(knopf(t.abbrechen)).toBeUndefined();
  });

  describe('Wiederholung mit demselben Schlüssel (Spec 01, Req 17.18)', () => {
    const schluessel = () => port.fragen_.map((f) => f.schluessel);
    async function scheitern(art: ConstructorParameters<typeof ChatFehler>[0]) {
      port.fragen_.at(-1)!.strom.error(new ChatFehler(art));
      await fixture.whenStable();
    }

    it('behält ihn nach unklarem Fehler und nimmt nach der Antwort einen neuen', async () => {
      await senden('Frage?');
      await scheitern('VERBINDUNG');
      await senden('Frage?');
      await ereignis({ typ: 'fertig', gespraechId: 'g7', nachrichtId: '2' });
      port.fragen_.at(-1)!.strom.complete();
      await senden('Frage?');
      const [erster, zweiter, dritter] = schluessel();
      expect(erster).toMatch(/^[0-9a-f-]{36}$/);
      expect(zweiter).toBe(erster);
      expect(dritter).not.toBe(erster);
    });

    it('nimmt für eine geänderte Frage einen neuen', async () => {
      await senden('Frage?');
      await scheitern('VERBINDUNG');
      await senden('Andere Frage?');
      expect(new Set(schluessel()).size).toBe(2);
    });

    it('nimmt nach «Neues Gespräch» einen neuen', async () => {
      await senden('Frage?');
      await scheitern('VERBINDUNG');
      knopf(t.neuesGespraech)!.click();
      await senden('Frage?');
      expect(new Set(schluessel()).size).toBe(2);
    });

    it('legt die Frage bei 409 zurück und fragt beim nächsten Senden mit neuem Schlüssel', async () => {
      await senden('Frage?');
      await scheitern('VERBINDUNG');
      await senden('Frage?');
      await scheitern('KONFLIKT');
      expect(feld().value).toBe('Frage?');
      expect(element.textContent).toContain(t.fehler['KONFLIKT']);
      await senden('Frage?');
      const [erster, zweiter, dritter] = schluessel();
      expect(zweiter).toBe(erster);
      expect(dritter).not.toBe(erster);
    });

    it('ersetzt den abgerissenen Teil und bietet nach einem gespeicherten Abbruch die Frage neu an', async () => {
      await senden('Erste?');
      await ereignis({ typ: 'text', delta: 'Antwort eins' });
      await ereignis({ typ: 'fertig', gespraechId: 'g7', nachrichtId: '2' });
      port.fragen_.at(-1)!.strom.complete();
      await senden('Zweite?');
      await ereignis({ typ: 'text', delta: 'Bis hier' });
      await scheitern('ANTWORT');
      expect(antworten()).toEqual(['Antwort eins', 'Bis hier']);
      await senden('Zweite?');
      await ereignis({ typ: 'text', delta: 'Bis hierher' });
      await ereignis({ typ: 'fehler', meldung: 'Abgebrochen.', gespraechId: 'g7' });
      port.fragen_.at(-1)!.strom.complete();
      await fixture.whenStable();
      expect(antworten()).toEqual(['Antwort eins', 'Bis hierher']);
      expect(feld().value).toBe('Zweite?');
      await senden('Zweite?');
      const alle = schluessel();
      expect(alle[2]).toBe(alle[1]);
      expect(alle[3]).not.toBe(alle[1]);
    });
  });

  it('unterscheidet die 429 nach grund, sonst nach Retry-After bis 5 s, und rundet die Uhrzeit auf', () => {
    const jetzt = new Date('2026-11-14T08:00:40Z');
    const text = (sekunden: number | null, grund: 'STUNDENLIMIT' | 'LAEUFT' | null = null) =>
      fehlerText(new ChatFehler('ZU_VIELE', sekunden, grund), jetzt);
    // rollendes Stundenlimit kurz vor Ablauf: 30 s sind kein Zeichen einer laufenden Frage
    expect(text(30)).toBe(
      'Sie haben in dieser Stunde 100 Fragen gestellt. Ab 09:02 geht es weiter.',
    );
    expect(text(5)).toBe(t.laufend);
    expect(text(90, 'LAEUFT')).toBe(t.laufend);
    expect(text(null, 'LAEUFT')).toBe(t.laufend);
    expect(text(3, 'STUNDENLIMIT')).toBe(
      'Sie haben in dieser Stunde 100 Fragen gestellt. Ab 09:01 geht es weiter.',
    );
    // 09:00:40 in Zürich + 3'561 s = 10:00:01: angezeigt wird die erste Minute, in der es sicher weitergeht
    expect(text(3561)).toBe(
      'Sie haben in dieser Stunde 100 Fragen gestellt. Ab 10:01 geht es weiter.',
    );
    expect(text(null)).toBe(t.zuVieleOhneRetryAfter);
  });

  it('beginnt nach dem Abbruch der ersten Frage ein neues Gespräch auch in der Ansicht', async () => {
    await senden('Frage A');
    await ereignis({ typ: 'werkzeug', name: 'kennzahl' });
    await ereignis({ typ: 'text', delta: 'Es sind 3 …' });
    knopf(t.abbrechen)!.click();
    await fixture.whenStable();
    expect(antworten()).toEqual(['Es sind 3 …']);
    expect(element.querySelector('[data-test=neu-beginnen]')!.textContent).toBe(t.neuBeginnen);
    const b = await senden('Und welche davon ist die grösste?');
    expect(b.gespraechId).toBeNull();
    expect(
      [...element.querySelectorAll('[data-test=frage] .inhalt')].map((f) => f.textContent),
    ).toEqual(['Und welche davon ist die grösste?']);
    expect(element.querySelector('[data-test=neu-beginnen]')).toBeNull();
    await ereignis({ typ: 'fertig', gespraechId: 'g9' });
    port.fragen_.at(-1)!.strom.complete();
    await fixture.whenStable();
    expect(element.querySelector('[data-test=neu-beginnen]')).toBeNull();
    expect((await senden('Danke')).gespraechId).toBe('g9');
    expect(element.querySelectorAll('[data-test=frage]')).toHaveLength(2);
  });

  it('beginnt nach einer 404 im laufenden Gespräch mit der nächsten Frage eine leere Ansicht', async () => {
    await senden('Erste');
    await ereignis({ typ: 'fertig', gespraechId: 'g7' });
    port.fragen_.at(-1)!.strom.complete();
    await fixture.whenStable();
    await senden('Zweite');
    port.fragen_.at(-1)!.strom.error(new ChatFehler('NICHT_GEFUNDEN'));
    await fixture.whenStable();
    expect(element.querySelectorAll('[data-test=frage]')).toHaveLength(1);
    expect(element.querySelector('[data-test=neu-beginnen]')).not.toBeNull();
    expect(feld().value).toBe('Zweite');
    const neu = await senden('Zweite');
    expect(neu.gespraechId).toBeNull();
    expect(
      [...element.querySelectorAll('[data-test=frage] .inhalt')].map((f) => f.textContent),
    ).toEqual(['Zweite']);
  });

  it('bricht beim Verlassen der Seite ab', async () => {
    const frage = await senden('Frage');
    fixture.destroy();
    expect(frage.abgemeldet).toBe(true);
  });

  it('öffnet ein Gespräch, setzt es fort und beginnt ein neues', async () => {
    port.verlauf.set('g1', [
      {
        rolle: 'BENUTZER',
        inhalt: 'Welche Rechnungen sind offen?',
        quellen: [],
        status: null,
        zeit: '',
      },
      {
        rolle: 'ASSISTENT',
        inhalt: 'Zwei.',
        quellen: [{ titel: 'Rechnung 2026-004', link: '/dokument/d1' }],
        status: 'OK',
        zeit: '',
      },
    ]);
    (element.querySelector('[data-test=gespraech]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(antworten()).toEqual(['Zwei.']);
    expect(element.querySelector('[data-test=quelle]')!.getAttribute('href')).toBe('/dokument/d1');
    expect(element.querySelector('[data-test=gespraech]')!.getAttribute('aria-current')).toBe(
      'true',
    );
    expect((await senden('Und die dritte?')).gespraechId).toBe('g1');
    await ereignis({ typ: 'fertig', gespraechId: 'g1' });
    port.fragen_.at(-1)!.strom.complete();
    await fixture.whenStable();

    knopf(t.neuesGespraech)!.click();
    await fixture.whenStable();
    expect(antworten()).toEqual([]);
    expect((await senden('Neu')).gespraechId).toBeNull();
  });

  it('bietet die Analyse nur für berechtigte und geeignete Antworten an', async () => {
    port.verlauf.set('g1', [
      {
        id: '1',
        rolle: 'ASSISTENT',
        inhalt: 'Geeignet',
        quellen: [],
        status: 'OK',
        zeit: '',
        analyseMoeglich: true,
      },
      {
        id: '2',
        rolle: 'ASSISTENT',
        inhalt: 'Nicht geeignet',
        quellen: [],
        status: 'OK',
        zeit: '',
        analyseMoeglich: false,
      },
    ]);
    (element.querySelector('[data-test=gespraech]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(element.querySelectorAll('button').length).toBeGreaterThan(0);
    expect(
      [...element.querySelectorAll('button')].filter(
        (b) => b.textContent?.trim() === t.analyseVorschlagen,
      ),
    ).toHaveLength(1);
    knopf(t.analyseVorschlagen)!.click();
    await fixture.whenStable();
    expect(port.vorgeschlagen).toEqual(['1']);
    expect(
      element.querySelector(
        'a[href="/wissen/entwuerfe/meine/00000000-0000-0000-0000-000000000001"]',
      ),
    ).not.toBeNull();
    darfAnalyse = false;
    fixture.detectChanges();
    expect(knopf(t.analyseVorschlagen)).toBeUndefined();
  });

  it('wiederholt einen gescheiterten Analysevorschlag mit demselben Schlüssel (Spec 01, Req 17.18)', async () => {
    const nachricht = (id: string) => ({
      id, rolle: 'ASSISTENT' as const, inhalt: id, quellen: [], status: 'OK' as const, zeit: '', analyseMoeglich: true,
    });
    port.verlauf.set('g1', [nachricht('1'), nachricht('2')]);
    (element.querySelector('[data-test=gespraech]') as HTMLButtonElement).click();
    await fixture.whenStable();
    const vorschlagen = async () => {
      knopf(t.analyseVorschlagen)!.click();
      await fixture.whenStable();
    };
    port.analyseFehler = true;
    await vorschlagen();
    port.analyseFehler = false;
    await vorschlagen();
    await vorschlagen();
    expect(port.vorgeschlagen).toEqual(['1', '1', '2']);
    const [erster, zweiter, andere] = port.analyseSchluessel;
    expect(erster).toMatch(/^[0-9a-f-]{36}$/);
    expect(zweiter).toBe(erster);
    expect(andere).not.toBe(erster);
  });

  it('blendet die Analyse nach einem Steuerwerkzeugaufruf im laufenden Gespräch aus', async () => {
    port.verlauf.set('g1', [
      {
        id: '1',
        rolle: 'ASSISTENT',
        inhalt: 'Geeignet',
        quellen: [],
        status: 'OK',
        zeit: '',
        analyseMoeglich: true,
      },
    ]);
    (element.querySelector('[data-test=gespraech]') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(knopf(t.analyseVorschlagen)).not.toBeUndefined();

    await senden('Steuerfrage');
    await ereignis({ typ: 'werkzeug', name: 'steuer_uebersicht' });

    expect(knopf(t.analyseVorschlagen)).toBeUndefined();
  });

  it('bietet für eine nicht persistierte Steuerantwort die inhaltsfreie Bewertung an', async () => {
    await senden('Steuerfrage');
    await ereignis({ typ: 'werkzeug', name: 'steuer_uebersicht' });
    await ereignis({ typ: 'text', delta: 'Synthetische Steuerantwort' });
    await ereignis({ typ: 'quellen', quellen: [] });
    await ereignis({
      typ: 'fertig',
      gespraechId: 'g1',
      laufId: '00000000-0000-4000-8000-000000000001',
    });

    expect(
      element.querySelector('[data-test=bewertung-steuer-datenschutz]')?.textContent?.trim(),
    ).toBe(
      'Steuerwerkzeug-Durchgänge werden weder im Gesprächsverlauf gespeichert noch in den ' +
        'Bewertungsexport übernommen. Ihre Bewertung wird ohne Frage und Antwort gespeichert.',
    );
    expect(element.querySelector('[data-test=bewertung-datenschutz]')).toBeNull();
    expect(element.querySelector('[data-test=bewertung]')).not.toBeNull();
    expect(knopf(t.analyseVorschlagen)).toBeUndefined();
  });

  it('aktualisiert ältere Analyseangebote auch bei einer Antwort ohne Nachrichten-ID', async () => {
    const geeignet: GespeicherteNachricht = {
      id: '1',
      rolle: 'ASSISTENT',
      inhalt: 'Geeignet',
      quellen: [],
      status: 'OK',
      zeit: '',
      analyseMoeglich: true,
    };
    port.verlauf.set('g1', [geeignet]);
    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[0].click();
    await fixture.whenStable();
    expect(knopf(t.analyseVorschlagen)).not.toBeUndefined();

    await senden('Weitere Frage');
    port.verlauf.set('g1', [{ ...geeignet, analyseMoeglich: false }]);
    await ereignis({ typ: 'fertig', gespraechId: 'g1' });

    expect(knopf(t.analyseVorschlagen)).toBeUndefined();
  });

  it('fragt ohne gespeicherte Nachrichten keinen Analysestatus ab', async () => {
    await senden('Erste Frage');
    await ereignis({ typ: 'fertig', gespraechId: 'g9' });

    expect(element.textContent).not.toContain(t.analyseStatusFehler);
  });

  it('behält die Analysesperre bei fehlgeschlagenem Gesprächswechsel und setzt sie bei Erfolg zurück', async () => {
    const geeignet: GespeicherteNachricht = {
      id: '1',
      rolle: 'ASSISTENT',
      inhalt: 'Geeignet',
      quellen: [],
      status: 'OK',
      zeit: '',
      analyseMoeglich: true,
    };
    port.verlauf.set('g1', [geeignet]);
    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[0].click();
    await fixture.whenStable();
    expect(knopf(t.analyseVorschlagen)).not.toBeUndefined();

    await senden('Steuerfrage');
    await ereignis({ typ: 'werkzeug', name: 'steuer_uebersicht' });
    await ereignis({ typ: 'fertig', gespraechId: 'g1' });
    port.fragen_.at(-1)!.strom.complete();
    await fixture.whenStable();
    expect(knopf(t.analyseVorschlagen)).toBeUndefined();

    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[1].click();
    await fixture.whenStable();
    expect(element.querySelector('.gespraech > [role=alert]')!.textContent).toBe(
      t.fehler['NICHT_GEFUNDEN'],
    );
    expect(knopf(t.analyseVorschlagen)).toBeUndefined();
    expect(antworten()).toContain('Geeignet');

    port.verlauf.set('g2', [geeignet]);
    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[1].click();
    await fixture.whenStable();
    expect(knopf(t.analyseVorschlagen)).not.toBeUndefined();
  });

  it('leert einen alten Verlauf bei fehlender Berechtigung und erlaubt den erneuten Abruf', async () => {
    port.verlauf.set('g1', [
      { rolle: 'ASSISTENT', inhalt: 'Vorheriger Verlauf', quellen: [], status: 'OK', zeit: '' },
    ]);
    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[0].click();
    await fixture.whenStable();
    expect(element.textContent).toContain('Vorheriger Verlauf');

    port.gespraechManuell = true;
    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[1].click();
    await fixture.whenStable();
    expect(element.querySelector('[role=status]')?.textContent).toContain(t.gespraechLaden);
    expect(element.textContent).toContain('Vorheriger Verlauf');

    port.gespraechAntworten[0].error(new ChatFehler('NICHT_ERLAUBT'));
    await fixture.whenStable();
    expect(element.querySelector('.gespraech > [role=alert]')?.textContent).toBe(
      t.fehler['NICHT_ERLAUBT'],
    );
    expect(element.textContent).not.toContain('Vorheriger Verlauf');

    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[1].click();
    await fixture.whenStable();
    port.gespraechAntworten[1].next([
      {
        rolle: 'ASSISTENT',
        inhalt: 'Erneut geladener Verlauf',
        quellen: [],
        status: 'OK',
        zeit: '',
      },
    ]);
    await fixture.whenStable();
    expect(element.textContent).toContain('Erneut geladener Verlauf');
    expect(element.querySelector('.gespraech > [role=alert]')).toBeNull();
  });

  it('bietet nach fehlender Berechtigung im neuen Gespräch die Analyse trotz früherer Steuerfrage wieder an', async () => {
    await senden('Steuerfrage');
    await ereignis({ typ: 'werkzeug', name: 'steuer_uebersicht' });
    await ereignis({ typ: 'text', delta: 'Synthetische Steuerantwort' });
    await ereignis({ typ: 'fertig', gespraechId: 'g1' });
    port.fragen_.at(-1)!.strom.complete();
    await fixture.whenStable();

    port.gespraechManuell = true;
    element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]')[1].click();
    await fixture.whenStable();
    port.gespraechAntworten[0].error(new ChatFehler('NICHT_ERLAUBT'));
    await fixture.whenStable();
    expect(element.textContent).not.toContain('Synthetische Steuerantwort');

    port.gespraechManuell = false;
    port.verlauf.set('g3', [
      {
        id: '9',
        rolle: 'ASSISTENT',
        inhalt: 'Neue Antwort',
        quellen: [],
        status: 'OK',
        zeit: '',
        analyseMoeglich: true,
      },
    ]);
    await senden('Neue Frage');
    await ereignis({ typ: 'text', delta: 'Neue Antwort' });
    await ereignis({ typ: 'fertig', gespraechId: 'g3', nachrichtId: '9' });
    await fixture.whenStable();
    expect(knopf(t.analyseVorschlagen)).not.toBeUndefined();
  });

  it('verwirft die verspätete Antwort eines zuvor geöffneten Gesprächs', async () => {
    port.gespraechManuell = true;
    const gespraeche = element.querySelectorAll<HTMLButtonElement>('[data-test=gespraech]');
    gespraeche[0].click();
    await fixture.whenStable();
    gespraeche[1].click();
    await fixture.whenStable();

    port.gespraechAntworten[1].next([
      { rolle: 'ASSISTENT', inhalt: 'Neuer Verlauf', quellen: [], status: 'OK', zeit: '' },
    ]);
    await fixture.whenStable();
    port.gespraechAntworten[0].next([
      { rolle: 'ASSISTENT', inhalt: 'Veralteter Verlauf', quellen: [], status: 'OK', zeit: '' },
    ]);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.textContent).toContain('Neuer Verlauf');
    expect(element.textContent).not.toContain('Veralteter Verlauf');
  });

  it('meldet ein Gespräch, das es nicht mehr gibt', async () => {
    (element.querySelectorAll('[data-test=gespraech]')[1] as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(element.querySelector('.gespraech > [role=alert]')!.textContent).toBe(
      t.fehler['NICHT_GEFUNDEN'],
    );
  });

  it('zeigt einen Ladefehler trotz aktiver Sperre und behält die Sperrmeldung bei erfolgreichem Laden', async () => {
    await senden('Frage während der Sperre');
    vi.useFakeTimers();
    try {
      port.fragen_.at(-1)!.strom.error(new ChatFehler('ZU_VIELE', 5, 'LAEUFT'));
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(t.laufend);

      port.verlauf.set('g1', [
        { rolle: 'ASSISTENT', inhalt: 'Geladen', quellen: [], status: 'OK', zeit: '' },
      ]);
      (element.querySelectorAll('[data-test=gespraech]')[0] as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(t.laufend);
      expect(element.querySelectorAll('[role=alert]:not([data-test="429-meldung"])')).toHaveLength(
        0,
      );

      (element.querySelectorAll('[data-test=gespraech]')[1] as HTMLButtonElement).click();
      fixture.detectChanges();
      expect(element.querySelector('[data-test="429-meldung"]')?.textContent).toBe(t.laufend);
      expect(
        [...element.querySelectorAll('[role=alert]:not([data-test="429-meldung"])')].map(
          (meldung) => meldung.textContent,
        ),
      ).toContain(t.fehler['NICHT_GEFUNDEN']);
    } finally {
      vi.useRealTimers();
    }
  });

  it('lädt die Liste nach jeder beendeten Frage neu', async () => {
    expect(port.listeAbrufe).toBe(1);
    await senden('Frage');
    await ereignis({ typ: 'fertig', gespraechId: 'g3' });
    port.fragen_.at(-1)!.strom.complete();
    await fixture.whenStable();
    expect(port.listeAbrufe).toBe(2);
  });

  it('sperrt Gesprächsliste und «Neues Gespräch», solange gestreamt wird', async () => {
    await senden('Frage');
    expect(knopf(t.neuesGespraech)!.disabled).toBe(true);
    expect((element.querySelector('[data-test=gespraech]') as HTMLButtonElement).disabled).toBe(
      true,
    );
  });

  it('meldet, wenn die Liste nicht geladen werden kann', async () => {
    port.listeFehler = true;
    fixture.destroy();
    await oeffnen();
    expect(element.querySelector('.gespraeche [role=alert]')!.textContent).toBe(t.fehlerListe);
    expect(element.textContent).not.toContain(t.gespraecheLaden);

    port.listeFehler = false;
    element.querySelector<HTMLButtonElement>('[data-test=gespraeche-neu-laden]')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-test=gespraeche-neu-laden]')).toBeNull();
    expect(element.querySelectorAll('[data-test=gespraech]')).toHaveLength(2);
    expect(port.listeAbrufe).toBe(3);
  });
});
