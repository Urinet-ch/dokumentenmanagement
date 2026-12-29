import { DestroyRef, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { AnmeldungService } from '../../../gemeinsam/anmeldung/anmeldung.service';
import { ONLINE } from '../../../gemeinsam/online';
import { httpFehlerText } from '../../../gemeinsam/http-fehler';
import { TEXTE } from '../../../gemeinsam/texte.de-CH';
import { AufnahmeGrenzeFehler, aufnahmeGrenzeMeldung, pruefeAufnahme } from '../aufnahme-grenzen';
import { leseBildAbmessungen } from '../bild-abmessungen';
import { Eintrag, Meldungen, Seite, bewerten } from './eintrag';
import { WarteschlangeSpeicher } from './speicher';
import { WarteschlangeUpload } from './warteschlange-upload';

/** Nach einem Fehlversuch im Online-Zustand: neuer Versuch nach Fehlversuche × diese Zeit. */
export const WIEDERHOLEN_NACH_MS = 30_000;

/** Höchstalter für fehlerhafte, fremde und nicht zugeordnete Einträge auf diesem Gerät. */
export const WARTESCHLANGE_MAX_ALTER_TAGE = 7;

const MELDUNGEN: Meldungen = {
  unbekannt: TEXTE.handy.fehlerUnbekannt,
  wiederholtFehlgeschlagen: TEXTE.handy.fehlerWiederholt,
  fehlercode: TEXTE.upload.fehlercode,
  status: (status) => httpFehlerText(status),
};

/**
 * Warteschlange der Handy-Erfassung (Req 4.4–4.8): hält Erfassungen in IndexedDB und lädt sie hoch, sobald das Gerät
 * online und der Benutzer mit Recht A1 angemeldet ist – beim Start der App, beim Wechsel auf online, nach der Anmeldung
 * und nach dem Erfassen. Die Tokens liegen nur im Arbeitsspeicher (AnmeldungService), darum kein Background Sync.
 *
 * Mandantentrennung: Jeder Eintrag gehört einem Benutzer in einem Mandanten. Nur dieser sieht ihn (Zähler, Liste) und
 * lädt ihn hoch. Ist die Sitzung abgelaufen, gilt bis zur nächsten Anmeldung weiter der zuletzt angemeldete Benutzer,
 * aber nur bis zum Neuladen der PWA (`zuletzt` liegt nur im Arbeitsspeicher); danach entstehen Einträge ohne Benutzer.
 * Einträge ohne Anmeldung erfasst gehören niemandem; nach der nächsten Anmeldung entscheidet der Benutzer ausdrücklich,
 * ob er sie übernimmt oder lokal löscht.
 *
 * Benutzerwechsel (Req 4.10): Meldet sich ein anderer Inhaber an und liegen wartende Einträge anderer Inhaber vor, hält
 * `fremdeFrage` die Frage bereit («Löschen» oder «Behalten»). Gemerkt wird nur im Arbeitsspeicher, wem schon gefragt
 * wurde. Fehlerhafte, fremde und nicht zugeordnete Einträge werden nach Ablauf des Höchstalters entfernt (Req 4.11).
 */
@Injectable({ providedIn: 'root' })
export class WarteschlangeService {
  private readonly speicher = inject(WarteschlangeSpeicher);
  private readonly upload = inject(WarteschlangeUpload);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly online = inject(ONLINE);

  private readonly alleEintraege = signal<Eintrag[]>([]);
  private readonly bereinigungFehlerIntern = signal(false);
  readonly bereinigungFehler = this.bereinigungFehlerIntern.asReadonly();
  private laeuft: Promise<void> | null = null;
  private loeschung: Promise<void> | null = null;
  private bereinigungLauf: Promise<void> = Promise.resolve();
  private nochmal = false;
  private unzugeordnetEntscheidLaeuft = false;
  private timer: ReturnType<typeof setTimeout> | undefined;
  /** Frühester nächster Versuch je Eintrag nach einem Fehlversuch (nur im Arbeitsspeicher). */
  private readonly nichtVor = new Map<string, number>();

  /** Zuletzt angemeldet; gilt weiter, solange die Sitzung nur abgelaufen ist (nicht nach Abmelden oder Neuladen). */
  private readonly zuletzt = signal<Inhaber | null>(null);
  private readonly angemeldet = computed<Inhaber | null>(() => {
    const benutzer = this.anmeldung.benutzer();
    return this.anmeldung.angemeldet() && benutzer?.id && benutzer.mandant
      ? { benutzer: benutzer.id, mandant: benutzer.mandant }
      : null;
  });
  private readonly inhaber = computed(
    () => this.angemeldet() ?? (this.anmeldung.zustand() === 'abgelaufen' ? this.zuletzt() : null),
  );

  /** Einträge, die das Gerät gerade zeigen darf: die eigenen und die ohne Benutzer, nie die anderer Benutzer. */
  readonly eintraege = computed(() => {
    const inhaber = this.inhaber();
    return this.alleEintraege().filter((e) => !e.benutzer || (!!inhaber && gehoert(e, inhaber)));
  });
  /** Einträge des aktuell oder zuletzt angemeldeten Benutzers, nicht die ohne Anmeldung erfassten. */
  private readonly eigeneEintraege = computed(() => {
    const inhaber = this.angemeldet() ?? this.zuletzt();
    return inhaber ? this.alleEintraege().filter((e) => gehoert(e, inhaber)) : [];
  });
  /** Zähler «wartet auf Upload» (Req 4.4). */
  readonly wartend = computed(() => this.eintraege().filter((e) => e.zustand === 'wartet').length);
  readonly fehlerhaft = computed(() => this.eintraege().filter((e) => e.zustand === 'fehlerhaft'));
  /** Schlüssel des Inhabers, dem für die laufende Anmeldung schon gefragt wurde (nur Arbeitsspeicher). */
  private readonly gefragtFuer = signal<string | null>(null);
  /** Wartende Einträge anderer Inhaber, die nach Benutzer- oder Mandantenwechsel auf einen Entscheid warten (Req 4.10). */
  private readonly fremdeWartende = computed(() => {
    const inhaber = this.angemeldet();
    return inhaber
      ? this.alleEintraege().filter((e) => e.zustand === 'wartet' && !!e.benutzer && !gehoert(e, inhaber))
      : [];
  });
  /** Offene Frage: nur Anzahl und Aufnahmezeitpunkte, ohne Benutzernamen und Inhalte; `null`, wenn nichts zu fragen ist. */
  readonly fremdeFrage = computed<FremdeFrage | null>(() => {
    const inhaber = this.angemeldet();
    const fremde = this.fremdeWartende();
    if (!inhaber || fremde.length === 0 || this.gefragtFuer() === schluessel(inhaber)) {
      return null;
    }
    return { anzahl: fremde.length, aufgenommen: fremde.map((e) => e.aufgenommen), ids: fremde.map((e) => e.id) };
  });
  private readonly unzugeordnetWartende = computed(() =>
    this.alleEintraege().filter((e) => e.zustand === 'wartet' && !e.benutzer),
  );
  /** Aufnahmen ohne Inhaber werden erst nach ausdrücklicher Entscheidung des angemeldeten Benutzers übernommen. */
  readonly unzugeordnetFrage = computed<UnzugeordnetFrage | null>(() => {
    const inhaber = this.angemeldet();
    const eintraege = this.unzugeordnetWartende();
    if (!inhaber || eintraege.length === 0) {
      return null;
    }
    return { anzahl: eintraege.length, aufgenommen: eintraege.map((e) => e.aufgenommen), ids: eintraege.map((e) => e.id) };
  });
  readonly geladen: Promise<void>;

  constructor() {
    this.geladen = this.initialisieren().catch(() => this.bereinigungFehlerIntern.set(true));
    // Wieder online: Die Fehlversuche lagen womöglich an der Verbindung, darum ohne Wartezeit erneut
    let warOnline = true;
    effect(() => {
      const online = this.online();
      if (online && !warOnline) {
        untracked(() => this.nichtVor.clear());
      }
      warOnline = online;
    });
    effect(() => {
      const angemeldet = this.angemeldet();
      if (angemeldet) {
        untracked(() => {
          this.zuletzt.set(angemeldet);
          // Neuer Wechsel (Req 4.10): Hat der Inhaber gewechselt, gilt die frühere Antwort nicht mehr. Abmelden und
          // abgelaufene Sitzung (`angemeldet` ist dann null) lassen sie stehen.
          if (this.gefragtFuer() !== null && this.gefragtFuer() !== schluessel(angemeldet)) {
            this.gefragtFuer.set(null);
          }
          this.bereinigungLauf = this.bereinigungLauf
            .then(() => this.geladen)
            .then(() => this.bereinigen())
            .catch(() => this.bereinigungFehlerIntern.set(true));
        });
      }
    });
    // Nach der Anmeldung lädt der Lauf nur bereits zugeordnete Einträge hoch.
    effect(() => {
      if (this.angemeldet() && this.online()) {
        untracked(() => void this.verarbeiten());
      }
    });
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
  }

  /** Legt eine Erfassung in die Warteschlange und versucht sofort den Upload. */
  async hinzufuegen(seiten: Seite[], aufgenommen: Date): Promise<void> {
    pruefeAufnahme(seiten);
    const eintrag: Eintrag = {
      id: crypto.randomUUID(),
      aufgenommen: aufgenommen.toISOString(),
      seiten,
      fehlversuche: 0,
      zustand: 'wartet',
      ...this.inhaber(),
    };
    await this.speicher.speichern(eintrag);
    // Bittet den Browser, die Warteschlange nicht bei Platzmangel zu räumen (vor allem Safari)
    void navigator.storage?.persist?.().catch(() => false);
    await this.neuLaden();
    void this.verarbeiten();
  }

  /** Manuelle Wiederholung eines fehlerhaften Eintrags (Req 4.6, 4.8). */
  async wiederholen(id: string): Promise<void> {
    const eintrag = this.eintraege().find((e) => e.id === id);
    if (eintrag) {
      this.nichtVor.delete(id);
      await this.speicher.speichern({ ...eintrag, zustand: 'wartet', fehlversuche: 0, meldung: undefined });
      await this.neuLaden();
      void this.verarbeiten();
    }
  }

  /** «Behalten»: Die Einträge bleiben unverändert dem bisherigen Inhaber zugeordnet und verborgen; nicht mehr fragen. */
  fremdeBehalten(): void {
    this.gefragtFuer.set(schluessel(this.angemeldet()));
  }

  /**
   * «Löschen» (nach der zweiten Bestätigung der Seite): entfernt die gefragten wartenden Einträge anderer Inhaber
   * endgültig, ohne Angabe die aktuell offene Frage. Liefert die Anzahl gelöschter Einträge (0 ohne offene Frage).
   * Schlägt das Löschen fehl, wird die Anzeige trotzdem neu geladen und der Fehler weitergereicht.
   */
  async fremdeLoeschen(ids?: string[]): Promise<number> {
    const frage = this.fremdeFrage();
    if (!frage) {
      return 0;
    }
    const gefragt = new Set(ids ?? frage.ids);
    let geloescht = 0;
    try {
      for (const eintrag of this.fremdeWartende()) {
        if (gefragt.has(eintrag.id)) {
          await this.speicher.loeschen(eintrag.id);
          geloescht++;
        }
      }
      this.gefragtFuer.set(schluessel(this.angemeldet()));
    } finally {
      await this.neuLaden();
    }
    return geloescht;
  }

  /** Ordnet die ausgewählten wartenden Aufnahmen ohne Benutzer dem aktuell angemeldeten Benutzer zu. */
  async unzugeordnetUebernehmen(ids?: string[]): Promise<number> {
    const frage = this.unzugeordnetFrage();
    const inhaber = this.angemeldet();
    if (!frage || !inhaber) {
      return 0;
    }
    if (this.unzugeordnetEntscheidLaeuft) {
      throw new Error('Der Entscheid über Aufnahmen ohne Zuordnung läuft bereits.');
    }
    this.unzugeordnetEntscheidLaeuft = true;
    const ausgewaehlt = new Set(ids ?? frage.ids);
    let uebernommen = 0;
    try {
      for (const eintrag of this.unzugeordnetWartende()) {
        if (ausgewaehlt.has(eintrag.id)) {
          await this.speicher.speichern({ ...eintrag, ...inhaber });
          uebernommen++;
        }
      }
    } finally {
      try {
        await this.neuLaden();
      } finally {
        this.unzugeordnetEntscheidLaeuft = false;
      }
    }
    if (uebernommen > 0) {
      void this.verarbeiten();
    }
    return uebernommen;
  }

  /** Löscht nach «Ablehnen» nur die wartenden Aufnahmen ohne Benutzer aus der offenen Frage. */
  async unzugeordnetAblehnen(ids?: string[]): Promise<number> {
    const frage = this.unzugeordnetFrage();
    if (!frage) {
      return 0;
    }
    if (this.unzugeordnetEntscheidLaeuft) {
      throw new Error('Der Entscheid über Aufnahmen ohne Zuordnung läuft bereits.');
    }
    this.unzugeordnetEntscheidLaeuft = true;
    const ausgewaehlt = new Set(ids ?? frage.ids);
    let geloescht = 0;
    try {
      for (const eintrag of this.unzugeordnetWartende()) {
        if (ausgewaehlt.has(eintrag.id)) {
          await this.speicher.loeschen(eintrag.id);
          geloescht++;
        }
      }
    } finally {
      try {
        await this.neuLaden();
      } finally {
        this.unzugeordnetEntscheidLaeuft = false;
      }
    }
    return geloescht;
  }

  /**
   * Löscht einen fehlerhaften Eintrag des angemeldeten Inhabers (Req 4.11) samt Aufnahmen; `false`, wenn es ihn nicht (mehr) gibt. Die Seite fragt vorher zweistufig;
   * alles andere (wartende, fremde, unbekannte Einträge) bleibt unberührt.
   */
  async loeschen(id: string): Promise<boolean> {
    const eintrag = this.fehlerhaft().find((e) => e.id === id);
    if (!eintrag) {
      return false;
    }
    this.nichtVor.delete(id);
    try {
      await this.speicher.loeschen(id);
    } finally {
      await this.neuLaden();
    }
    return true;
  }

  /** Kennungen der eigenen Warteschlangeneinträge für die Rückfrage beim Abmelden. */
  eigeneIds(): string[] {
    return this.eigeneEintraege().map((eintrag) => eintrag.id);
  }

  /** Entfernt genau die angegebenen eigenen Einträge samt Originalen und Arbeitsfassungen. */
  async eigeneLoeschen(ids: readonly string[]): Promise<void> {
    const vorher = this.loeschung;
    let freigeben!: () => void;
    const sperre = new Promise<void>((resolve) => (freigeben = resolve));
    this.loeschung = sperre;
    try {
      await vorher;
      await this.laeuft;
      const eigeneIds = new Set(this.eigeneIds());
      for (const id of ids) {
        if (eigeneIds.has(id)) {
          await this.speicher.loeschen(id);
        }
      }
    } finally {
      try {
        await this.neuLaden();
      } finally {
        if (this.loeschung === sperre) this.loeschung = null;
        freigeben();
      }
    }
  }

  /** Wartet, bis die anfängliche Bereinigung für die aktuelle Anmeldung abgeschlossen ist. */
  async bereinigungAbwarten(): Promise<void> {
    await this.geladen;
    await this.bereinigungLauf;
    if (this.bereinigungFehler()) {
      try {
        await this.bereinigen();
      } catch (fehler) {
        this.bereinigungFehlerIntern.set(true);
        throw fehler;
      }
    }
  }

  /**
   * Lädt alle wartenden Einträge des angemeldeten Benutzers nacheinander hoch; nie zwei Läufe gleichzeitig. Ein Aufruf
   * während eines Laufs hängt einen weiteren an; das Versprechen erfüllt sich erst nach allen.
   */
  verarbeiten(): Promise<void> {
    if (this.loeschung) {
      return this.loeschung.then(() => this.verarbeiten());
    }
    if (this.laeuft) {
      this.nochmal = true;
      return this.laeuft;
    }
    this.laeuft = (async () => {
      do {
        this.nochmal = false;
        await this.lauf();
      } while (this.nochmal);
    })().finally(() => (this.laeuft = null));
    return this.laeuft;
  }

  private async lauf(): Promise<void> {
    await this.geladen;
    await this.bereinigungLauf;
    if (this.bereinigungFehler()) {
      return;
    }
    const angemeldet = this.angemeldet();
    if (angemeldet) {
      this.zuletzt.set(angemeldet);
    }
    for (const eintrag of this.alleEintraege()) {
      if (!this.darfHochladen(eintrag)) {
        continue;
      }
      if (!this.online()) {
        return;
      }
      try {
        pruefeAufnahme(eintrag.seiten);
        for (const seite of eintrag.seiten) {
          await leseBildAbmessungen(seite.original);
        }
      } catch (fehler) {
        if (!(fehler instanceof AufnahmeGrenzeFehler)) {
          throw fehler;
        }
        await this.speicher.speichern({ ...eintrag, zustand: 'fehlerhaft', meldung: aufnahmeGrenzeMeldung(fehler) });
        await this.neuLaden();
        continue;
      }
      // Nach einem Fehlversuch wartet die Schlange, auch wenn sie inzwischen anders angestossen wird (Req 4.6)
      const warten = (this.nichtVor.get(eintrag.id) ?? 0) - Date.now();
      if (warten > 0) {
        this.wecken(warten);
        return;
      }
      const ausgang = await this.upload.senden(eintrag);
      const bewertung = bewerten(eintrag, ausgang, this.online(), MELDUNGEN);
      if (bewertung.art === 'anmelden') {
        this.anmeldung.sitzungAbgelaufen();
        return;
      }
      this.nichtVor.delete(eintrag.id);
      const wartenMs = bewertung.art === 'behalten' ? bewertung.wartenMs : undefined;
      if (bewertung.art === 'loeschen') {
        await this.speicher.loeschen(eintrag.id);
      } else {
        await this.speicher.speichern(bewertung.eintrag);
      }
      await this.neuLaden();
      const neu = bewertung.art === 'behalten' ? bewertung.eintrag : null;
      if (neu?.zustand === 'wartet' && wartenMs !== undefined) {
        // 429 mit Retry-After: genau so lange warten, kein Fehlversuch
        this.nichtVor.set(eintrag.id, Date.now() + wartenMs);
        this.wecken(wartenMs);
        return;
      }
      if (neu?.zustand === 'wartet') {
        // Netzwerkfehler oder 5xx: später erneut; offline wartet die Schlange auf das Ereignis «online»
        if (neu.fehlversuche > eintrag.fehlversuche) {
          this.nichtVor.set(eintrag.id, Date.now() + WIEDERHOLEN_NACH_MS * neu.fehlversuche);
          this.wecken(WIEDERHOLEN_NACH_MS * neu.fehlversuche);
        }
        return;
      }
    }
  }

  private wecken(nachMs: number): void {
    clearTimeout(this.timer);
    this.timer = setTimeout(() => void this.verarbeiten(), nachMs);
  }

  /** Nur angemeldet mit Recht A1 und nur Einträge dieses Benutzers in seinem Mandanten. */
  private darfHochladen(eintrag: Eintrag): boolean {
    const inhaber = this.angemeldet();
    return eintrag.zustand === 'wartet' && this.anmeldung.darf('A1') && !!inhaber && gehoert(eintrag, inhaber);
  }

  private async neuLaden(): Promise<void> {
    this.alleEintraege.set(await this.speicher.alle());
  }

  private async initialisieren(): Promise<void> {
    await this.neuLaden();
    await this.bereinigen();
  }

  private async bereinigen(): Promise<void> {
    const grenze = Date.now() - WARTESCHLANGE_MAX_ALTER_TAGE * 24 * 60 * 60 * 1000;
    const inhaber = this.angemeldet();
    for (const eintrag of this.alleEintraege()) {
      const zeitpunkt = Date.parse(eintrag.aufgenommen);
      const unlesbar = !Number.isFinite(zeitpunkt);
      const abgelaufen = unlesbar || zeitpunkt < grenze;
      const fremd = !!inhaber && !!eintrag.benutzer && !gehoert(eintrag, inhaber);
      if (abgelaufen && (unlesbar || eintrag.zustand === 'fehlerhaft' || fremd || !eintrag.benutzer)) {
        await this.speicher.loeschen(eintrag.id);
      }
    }
    await this.neuLaden();
    this.bereinigungFehlerIntern.set(false);
  }
}

interface Inhaber {
  benutzer: string;
  mandant: string;
}

/** Frage nach Aufnahmen anderer Inhaber (Req 4.10): Anzahl und Zeitpunkte (ISO), sonst nichts. */
export interface FremdeFrage {
  anzahl: number;
  aufgenommen: string[];
  /** Ids der gefragten Einträge: «Löschen» betrifft nur diese, nie später dazugekommene. */
  ids: string[];
}

/** Frage zur Übernahme oder lokalen Löschung von Aufnahmen, die ohne Anmeldung entstanden sind. */
export interface UnzugeordnetFrage {
  anzahl: number;
  aufgenommen: string[];
  ids: string[];
}

const schluessel = (inhaber: Inhaber | null): string | null => (inhaber ? `${inhaber.mandant}/${inhaber.benutzer}` : null);

function gehoert(eintrag: Eintrag, inhaber: Inhaber): boolean {
  return eintrag.benutzer === inhaber.benutzer && eintrag.mandant === inhaber.mandant;
}
