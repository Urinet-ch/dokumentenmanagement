import { DOCUMENT } from '@angular/common';
import { Injectable, inject } from '@angular/core';

const SCHLUESSEL = 'archiv.eingaben.fortsetzung';
const VERSION = 1;
const MAX_ALTER_MS = 30 * 60 * 1000;
const MAX_GROESSE = 16_384;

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

@Injectable({ providedIn: 'root' })
export class EingabenFortsetzung {
  private readonly fenster = inject(DOCUMENT).defaultView;
  private aktiveRegistrierung: EingabenRegistrierung | null = null;
  private speichernLaufend: Promise<void> = Promise.resolve();

  registrieren(
    registrierung: EingabenRegistrierung,
    benutzer: EingabenBenutzer | null,
  ): () => void {
    this.aktiveRegistrierung = registrierung;
    if (benutzer) void this.wiederherstellen(registrierung, benutzer);
    return () => {
      if (this.aktiveRegistrierung === registrierung) this.aktiveRegistrierung = null;
    };
  }

  async wartetAuf(
    ansicht: string,
    route: string,
    benutzer: EingabenBenutzer | null,
  ): Promise<boolean> {
    const eintrag = this.lesen();
    if (!eintrag) return false;
    if (!(await this.passt(eintrag, route, benutzer))) {
      this.leeren();
      return false;
    }
    return eintrag.ansicht === ansicht;
  }

  beiAblauf(benutzer: EingabenBenutzer | null): void {
    const registrierung = this.aktiveRegistrierung;
    if (!registrierung || !benutzer?.id || !benutzer.mandant) {
      this.leeren();
      return;
    }

    const werte = this.zulassen(registrierung.formular, registrierung.erfassen());
    const dateiAusgewaehlt = registrierung.dateiAusgewaehlt?.() ?? false;
    if (Object.keys(werte).length === 0 && !dateiAusgewaehlt) {
      this.leeren();
      return;
    }

    const person = benutzer.id;
    this.speichernLaufend = this.personKennung(person)
      .then((kennung) => {
        if (!kennung) {
          this.leeren();
          return;
        }
        const eintrag: Eintrag = {
          version: VERSION,
          ansicht: registrierung.ansicht,
          route: normalisierteRoute(registrierung.route, this.fenster?.location.origin),
          mandant: benutzer.mandant!,
          person: kennung,
          erstellt: Date.now(),
          formular: registrierung.formular,
          werte,
          dateiAusgewaehlt,
          datensatzVersion: registrierung.datensatzVersion?.() ?? null,
        };
        this.schreiben(eintrag);
      })
      .catch(() => this.leeren());
  }

  async anmelden(ziel: string, benutzer: EingabenBenutzer | null): Promise<void> {
    await this.speichernLaufend;
    const eintrag = this.lesen();
    if (eintrag && !(await this.passt(eintrag, ziel, benutzer))) this.leeren();
  }

  async speichernAbwarten(): Promise<void> {
    await this.speichernLaufend;
  }

  leeren(): void {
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
    const eintrag = this.lesen();
    if (!eintrag) return;
    if (!(await this.passt(eintrag, registrierung.route, benutzer))) {
      this.leeren();
      return;
    }
    if (eintrag.ansicht !== registrierung.ansicht || eintrag.formular !== registrierung.formular) {
      this.leeren();
      return;
    }

    this.leeren();
    if (eintrag.datensatzVersion !== (registrierung.datensatzVersion?.() ?? null)) {
      registrierung.veraltet?.();
      return;
    }
    if (this.aktiveRegistrierung !== registrierung) return;
    registrierung.wiederherstellen(eintrag.werte, eintrag.dateiAusgewaehlt);
  }

  private async passt(
    eintrag: Eintrag,
    route: string,
    benutzer: EingabenBenutzer | null,
  ): Promise<boolean> {
    if (!benutzer?.id || !benutzer.mandant || !this.zeitlichGueltig(eintrag)) return false;
    if (eintrag.route !== normalisierteRoute(route, this.fenster?.location.origin)) return false;
    const person = await this.personKennung(benutzer.id);
    return person !== null && eintrag.mandant === benutzer.mandant && eintrag.person === person;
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

  private lesen(): Eintrag | null {
    try {
      const json = this.fenster?.sessionStorage.getItem(SCHLUESSEL);
      if (!json) return null;
      if (json.length > MAX_GROESSE) {
        this.leeren();
        return null;
      }
      const wert: unknown = JSON.parse(json);
      if (istEintrag(wert)) return wert;
      this.leeren();
      return null;
    } catch {
      this.leeren();
      return null;
    }
  }

  private schreiben(eintrag: Eintrag): void {
    try {
      const json = JSON.stringify(eintrag);
      if (json.length > MAX_GROESSE) {
        this.leeren();
        return;
      }
      this.fenster?.sessionStorage.setItem(SCHLUESSEL, json);
    } catch {
      this.leeren();
    }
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
