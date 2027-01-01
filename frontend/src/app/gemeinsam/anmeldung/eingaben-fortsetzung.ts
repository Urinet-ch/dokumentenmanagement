import { DOCUMENT } from '@angular/common';
import { DestroyRef, Injectable, inject } from '@angular/core';

const SCHLUESSEL = 'archiv.eingaben.fortsetzung';
const VERSION = 1;
const MAX_ALTER_MS = 30 * 60 * 1000;
const MAX_GROESSE = 16_384;
const MAX_GROESSE_GESAMT = 8 * MAX_GROESSE;

export type EingabeFormular = 'chat' | 'metadaten' | 'eingangskorb' | 'kontakt' | 'datei-upload';
export type EingabeWert =
  string | readonly string[] | Readonly<Record<string, string | readonly string[]>>;
export type EingabeWerte = Readonly<Record<string, EingabeWert>>;

export interface EingabenBenutzer {
  readonly id: string;
  readonly mandant: string | null;
}

export interface EingabenRegistrierung {
  readonly ansicht: string;
  readonly route: string;
  readonly formular: EingabeFormular;
  readonly erfassen: () => EingabeWerte;
  readonly wiederherstellen: (werte: EingabeWerte, dateiAusgewaehlt: boolean) => void;
  readonly datensatzVersion?: () => number | null;
  readonly dateiAusgewaehlt?: () => boolean;
  readonly veraltet?: () => void;
}

interface Eintrag {
  readonly version: 1;
  readonly ansicht: string;
  readonly route: string;
  readonly mandant: string;
  readonly person: string;
  readonly erstellt: number;
  readonly formular: EingabeFormular;
  readonly werte: EingabeWerte;
  readonly dateiAusgewaehlt: boolean;
  readonly datensatzVersion: number | null;
}

const ZULASSUNG: Record<EingabeFormular, readonly string[]> = {
  chat: ['frage'],
  metadaten: [
    'art',
    'titel',
    'datum',
    'partnerId',
    'partnerName',
    'projekt',
    'tags',
    'vertraulichkeit',
    'geschaeftsjahr',
    'belegnummer',
    'richtung',
    'betrag',
    'waehrung',
    'faelligkeit',
    'qrReferenz',
    'konto',
    'gueltigAb',
    'gueltigBis',
    'kuendigungsfrist',
    'naechsteFrist',
    'grund',
    'zusatz',
    'klassifikationen',
  ],
  eingangskorb: [
    'art',
    'titel',
    'datum',
    'partnerId',
    'partnerName',
    'projekt',
    'belegnummer',
    'richtung',
    'betrag',
    'waehrung',
    'faelligkeit',
    'qrReferenz',
    'gueltigAb',
    'gueltigBis',
    'vertraulichkeit',
    'tags',
    'zusatz',
    'klassifikationen',
  ],
  kontakt: [
    'typ',
    'name',
    'vorname',
    'strasse',
    'plz',
    'ort',
    'email',
    'telefon',
    'uid',
    'iban',
    'kategorie',
  ],
  'datei-upload': [],
};

/**
 * Mehrere Formulare können gleichzeitig offen sein (Karten im Eingangskorb), darum je Ansicht ein Eintrag. Einträge
 * verschwinden nach 30 Minuten auch ohne neue Anmeldung, solange die Seite offen ist, sonst beim nächsten Öffnen.
 */
@Injectable({ providedIn: 'root' })
export class EingabenFortsetzung {
  private readonly fenster = inject(DOCUMENT).defaultView;
  private readonly registrierungen = new Set<EingabenRegistrierung>();
  private speichernLaufend: Promise<void> = Promise.resolve();
  /** Zählt jedes vollständige Leeren: Ein noch laufendes Speichern schreibt danach nichts mehr. */
  private geleert = 0;
  private ablaufTimer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    this.veralteteLoeschen();
    inject(DestroyRef).onDestroy(() => clearTimeout(this.ablaufTimer));
  }

  registrieren(
    registrierung: EingabenRegistrierung,
    benutzer: EingabenBenutzer | null,
  ): () => void {
    this.registrierungen.add(registrierung);
    if (benutzer) void this.wiederherstellen(registrierung, benutzer);
    return () => this.registrierungen.delete(registrierung);
  }

  async wartetAuf(
    ansicht: string,
    route: string,
    benutzer: EingabenBenutzer | null,
  ): Promise<boolean> {
    const passende = await this.nurPassende(route, benutzer);
    return passende.some((eintrag) => eintrag.ansicht === ansicht);
  }

  beiAblauf(benutzer: EingabenBenutzer | null): void {
    this.leeren();
    if (!benutzer?.id || !benutzer.mandant) return;

    const mandant = benutzer.mandant;
    const erfasst = [...this.registrierungen].flatMap((registrierung) => {
      const werte = this.zulassen(registrierung.formular, registrierung.erfassen());
      const dateiAusgewaehlt = registrierung.dateiAusgewaehlt?.() ?? false;
      // Ohne Inhalt (z. B. leere Chatfrage) gibt es nichts zu erhalten und nach der Anmeldung nichts zu melden
      if (!Object.values(werte).some(hatInhalt) && !dateiAusgewaehlt) return [];
      return [
        {
          ansicht: registrierung.ansicht,
          route: normalisierteRoute(registrierung.route, this.fenster?.location.origin),
          formular: registrierung.formular,
          werte,
          dateiAusgewaehlt,
          datensatzVersion: registrierung.datensatzVersion?.() ?? null,
        },
      ];
    });
    if (erfasst.length === 0) return;

    const stand = this.geleert;
    const erstellt = Date.now();
    this.speichernLaufend = this.personKennung(benutzer.id)
      .then((person) => {
        if (!person || stand !== this.geleert) return;
        this.schreiben(
          erfasst.map((teil) => ({ version: VERSION, ...teil, mandant, person, erstellt })),
        );
      })
      .catch(() => this.leeren());
  }

  async anmelden(ziel: string, benutzer: EingabenBenutzer | null): Promise<void> {
    await this.speichernLaufend;
    await this.nurPassende(ziel, benutzer);
  }

  async speichernAbwarten(): Promise<void> {
    await this.speichernLaufend;
  }

  leeren(): void {
    this.geleert++;
    clearTimeout(this.ablaufTimer);
    try {
      this.fenster?.sessionStorage.removeItem(SCHLUESSEL);
    } catch {
      // Der Sitzungs-Speicher ist optional.
    }
  }

  private async wiederherstellen(
    registrierung: EingabenRegistrierung,
    benutzer: EingabenBenutzer,
  ): Promise<void> {
    await this.speichernLaufend;
    const passende = await this.nurPassende(registrierung.route, benutzer);
    // Inzwischen neu registriert oder geschlossen: Der Eintrag bleibt für die neue Registrierung liegen
    if (passende.length === 0 || !this.registrierungen.has(registrierung)) return;
    const gleicheArt = passende.filter((e) => e.formular === registrierung.formular);
    const eigener = gleicheArt.find((e) => e.ansicht === registrierung.ansicht);
    this.schreiben(gleicheArt.filter((e) => e !== eigener));
    if (!eigener) return;

    if (eigener.datensatzVersion !== (registrierung.datensatzVersion?.() ?? null)) {
      registrierung.veraltet?.();
      return;
    }
    registrierung.wiederherstellen(eigener.werte, eigener.dateiAusgewaehlt);
  }

  /** Löscht, was nicht zu Person, Mandant, Route oder Frist passt, und liefert den Rest. */
  private async nurPassende(route: string, benutzer: EingabenBenutzer | null): Promise<Eintrag[]> {
    if (this.lesen().length === 0) return [];
    const person = benutzer?.id ? await this.personKennung(benutzer.id) : null;
    // Erst nach dem Warten lesen: Eine andere Karte kann ihren Eintrag inzwischen entnommen haben
    const alle = this.lesen();
    const pfad = normalisierteRoute(route, this.fenster?.location.origin);
    const passende = alle.filter(
      (e) =>
        person !== null &&
        e.person === person &&
        e.mandant === benutzer?.mandant &&
        e.route === pfad &&
        this.zeitlichGueltig(e),
    );
    if (passende.length < alle.length) this.schreiben(passende);
    return passende;
  }

  private veralteteLoeschen(): void {
    const alle = this.lesen();
    if (alle.length > 0) this.schreiben(alle.filter((e) => this.zeitlichGueltig(e)));
  }

  private zeitlichGueltig(eintrag: Eintrag): boolean {
    const alter = Date.now() - eintrag.erstellt;
    return Number.isFinite(alter) && alter >= 0 && alter <= MAX_ALTER_MS;
  }

  private zulassen(formular: EingabeFormular, werte: EingabeWerte): EingabeWerte {
    const erlaubt = new Set(ZULASSUNG[formular]);
    const auswahl: Record<string, EingabeWert> = {};
    for (const [feld, wert] of Object.entries(werte)) {
      if (!erlaubt.has(feld)) continue;
      if (typeof wert === 'string') auswahl[feld] = wert;
      else if (
        feld === 'tags' &&
        Array.isArray(wert) &&
        wert.every((tag) => typeof tag === 'string')
      ) {
        auswahl[feld] = [...wert];
      } else if (feld === 'zusatz' || feld === 'klassifikationen') {
        const mappe = textMappe(feld, wert);
        if (mappe) auswahl[feld] = mappe;
      }
    }
    return auswahl;
  }

  private lesen(): Eintrag[] {
    try {
      const json = this.fenster?.sessionStorage.getItem(SCHLUESSEL);
      if (!json) return [];
      const wert: unknown = json.length > MAX_GROESSE_GESAMT ? null : JSON.parse(json);
      if (Array.isArray(wert) && wert.every(istEintrag)) return wert;
    } catch {
      // Unlesbar: wie ein ungültiger Eintrag löschen
    }
    this.leeren();
    return [];
  }

  private schreiben(eintraege: readonly Eintrag[]): void {
    const passend = eintraege.filter((e) => JSON.stringify(e).length <= MAX_GROESSE);
    const json = JSON.stringify(passend);
    if (passend.length === 0 || json.length > MAX_GROESSE_GESAMT) {
      this.leeren();
      return;
    }
    try {
      this.fenster?.sessionStorage.setItem(SCHLUESSEL, json);
    } catch {
      this.leeren();
      return;
    }
    clearTimeout(this.ablaufTimer);
    const aeltester = Math.min(...passend.map((e) => e.erstellt));
    this.ablaufTimer = setTimeout(
      () => this.veralteteLoeschen(),
      Math.max(0, aeltester + MAX_ALTER_MS + 1 - Date.now()),
    );
  }

  private async personKennung(id: string): Promise<string | null> {
    try {
      const digest = await globalThis.crypto.subtle.digest('SHA-256', new TextEncoder().encode(id));
      return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, '0')).join(
        '',
      );
    } catch {
      return null;
    }
  }
}

function hatInhalt(wert: EingabeWert): boolean {
  return typeof wert === 'string' ? wert.trim() !== '' : Object.keys(wert).length > 0;
}

function normalisierteRoute(route: string, origin: string | undefined): string {
  try {
    const url = new URL(route, origin);
    return url.origin === origin ? url.pathname : '';
  } catch {
    return '';
  }
}

function istEintrag(wert: unknown): wert is Eintrag {
  if (!wert || typeof wert !== 'object' || Array.isArray(wert)) return false;
  const eintrag = wert as Record<string, unknown>;
  if (
    eintrag['version'] !== VERSION ||
    typeof eintrag['ansicht'] !== 'string' ||
    typeof eintrag['route'] !== 'string' ||
    typeof eintrag['mandant'] !== 'string' ||
    typeof eintrag['person'] !== 'string' ||
    typeof eintrag['erstellt'] !== 'number' ||
    typeof eintrag['dateiAusgewaehlt'] !== 'boolean' ||
    !(eintrag['datensatzVersion'] === null || typeof eintrag['datensatzVersion'] === 'number') ||
    typeof eintrag['formular'] !== 'string' ||
    !Object.hasOwn(ZULASSUNG, eintrag['formular']) ||
    !eintrag['werte'] ||
    typeof eintrag['werte'] !== 'object' ||
    Array.isArray(eintrag['werte'])
  )
    return false;
  const werte = eintrag['werte'] as Record<string, unknown>;
  const erlaubt = new Set(ZULASSUNG[eintrag['formular'] as EingabeFormular]);
  return Object.entries(werte).every(([feld, item]) => {
    if (!erlaubt.has(feld)) return false;
    if (typeof item === 'string') return true;
    if (feld === 'tags' && Array.isArray(item)) return item.every((tag) => typeof tag === 'string');
    return (feld === 'zusatz' || feld === 'klassifikationen') && textMappe(feld, item) !== null;
  });
}

function textMappe(
  feld: 'zusatz' | 'klassifikationen',
  wert: unknown,
): Readonly<Record<string, string | readonly string[]>> | null {
  if (!wert || typeof wert !== 'object' || Array.isArray(wert)) return null;
  const eintraege = Object.entries(wert);
  if (feld === 'zusatz') {
    const textEintraege: [string, string][] = [];
    for (const [name, eintrag] of eintraege) {
      if (typeof eintrag !== 'string') return null;
      textEintraege.push([name, eintrag]);
    }
    return Object.fromEntries(textEintraege);
  }
  const listenEintraege: [string, readonly string[]][] = [];
  for (const [code, eintrag] of eintraege) {
    if (!Array.isArray(eintrag) || !eintrag.every((text) => typeof text === 'string')) return null;
    listenEintraege.push([code, [...eintrag]]);
  }
  return Object.fromEntries(listenEintraege);
}
