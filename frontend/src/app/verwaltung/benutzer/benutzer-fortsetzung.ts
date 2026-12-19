import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, Injector, inject } from '@angular/core';
import {
  AnmeldungService,
  BENUTZER_FORTSETZUNG_SCHLUESSEL,
  FENSTER,
} from '../../gemeinsam/anmeldung/anmeldung.service';
import { zufall } from '../../gemeinsam/anmeldung/pkce';
import { benutzernameGueltig, emailGueltig, nameGueltig } from './benutzer-formregeln';

/**
 * Aktionen, die nach `STEP_UP_NOETIG` fortgesetzt werden können. Die ersten (Status, Rolle) tragen nur Codes und werden
 * nach der frischen Anmeldung genau einmal selbst gesendet; Löschen und Profil werden mit neu erfassten Eingaben
 * wieder geöffnet. Die Einladung stellt ihre Formularwerte aus der einmaligen Fortsetzung wieder her.
 */
export type FortsetzungAktion =
  | 'sperren' | 'entsperren' | 'deaktivieren' | 'reaktivieren' | 'zugangZuruecksetzen' | 'einladung' | 'googleLoesen'
  | 'rolle' | 'loeschen' | 'profil' | 'einladen';

export interface BenutzerFortsetzung {
  id: string;
  benutzer: string;
  mandant: string;
  aktion: FortsetzungAktion;
  /** Kennung des Ziel-Benutzers; leer beim Einladen. */
  ziel: string;
  etag?: string;
  grund?: string;
  rolle?: string;
  einladung?: BenutzerEinladung;
  erstellt: number;
}

export interface BenutzerEinladung {
  benutzername: string;
  email: string;
  vorname: string;
  nachname: string;
  rolle: string;
}

export type FortsetzungEingabe = Pick<BenutzerFortsetzung, 'aktion' | 'ziel' | 'etag' | 'grund' | 'rolle'>;

const MAX_ALTER_MS = 10 * 60 * 1000;
const MAX_BYTES = 2048;
const AKTIONEN: readonly string[] = ['sperren', 'entsperren', 'deaktivieren', 'reaktivieren', 'zugangZuruecksetzen',
  'einladung', 'googleLoesen', 'rolle', 'loeschen', 'profil', 'einladen'];
const KENNUNG = /^[A-Za-z0-9._-]{1,64}$/;

function objekt(wert: unknown): wert is Record<string, unknown> {
  return wert !== null && typeof wert === 'object' && !Array.isArray(wert);
}

function text(wert: unknown, muster: RegExp): wert is string {
  return typeof wert === 'string' && muster.test(wert);
}

function gueltigeEinladung(wert: unknown): wert is BenutzerEinladung {
  if (!objekt(wert) || Object.keys(wert).some((schluessel) =>
    !['benutzername', 'email', 'vorname', 'nachname', 'rolle'].includes(schluessel))) return false;
  const benutzername = wert['benutzername'];
  const email = wert['email'];
  const vorname = wert['vorname'];
  const nachname = wert['nachname'];
  const rolle = wert['rolle'];
  return typeof benutzername === 'string' && benutzernameGueltig(benutzername)
    && typeof email === 'string' && emailGueltig(email)
    && typeof vorname === 'string' && nameGueltig(vorname)
    && typeof nachname === 'string' && nameGueltig(nachname)
    && text(rolle, /^[a-z_]{1,40}$/);
}

function gueltig(wert: unknown): wert is BenutzerFortsetzung {
  if (!objekt(wert)) return false;
  const erlaubt = ['id', 'benutzer', 'mandant', 'aktion', 'ziel', 'etag', 'grund', 'rolle', 'einladung', 'erstellt'];
  if (Object.keys(wert).some((schluessel) => !erlaubt.includes(schluessel))) return false;
  const aktion = wert['aktion'];
  const einladen = aktion === 'einladen';
  return text(wert['id'], KENNUNG) && text(wert['benutzer'], KENNUNG) && text(wert['mandant'], /^[\w.:@-]{1,128}$/)
    && typeof aktion === 'string' && AKTIONEN.includes(aktion)
    && (einladen ? wert['ziel'] === '' : text(wert['ziel'], KENNUNG))
    && (wert['einladung'] === undefined || einladen && gueltigeEinladung(wert['einladung']))
    && (wert['etag'] === undefined || text(wert['etag'], /^[a-f0-9]{64}$/))
    && (wert['grund'] === undefined || text(wert['grund'], /^[A-Z_a-z]{1,40}$/))
    && (wert['rolle'] === undefined || text(wert['rolle'], /^[a-z_]{1,40}$/))
    && (aktion !== 'rolle' || (wert['etag'] !== undefined && wert['rolle'] !== undefined))
    && typeof wert['erstellt'] === 'number' && Number.isFinite(wert['erstellt']);
}

export function istStepUp(fehler: unknown): boolean {
  return fehler instanceof HttpErrorResponse && fehler.status === 401
    && (fehler.error as { fehlercode?: unknown } | null)?.fehlercode === 'STEP_UP_NOETIG';
}

export function zielPfad(ziel: string): string {
  return ziel ? `/verwaltung/benutzer/${encodeURIComponent(ziel)}` : '/verwaltung/benutzer';
}

@Injectable({ providedIn: 'root' })
export class BenutzerFortsetzen {
  private readonly injector = inject(Injector);
  private readonly speicher = inject(FENSTER).sessionStorage;

  /**
   * Merkt Aktion, Ziel-Kennung, ETag und Codes und leitet zur frischen Anmeldung. Nur für eine Einladung werden die
   * Formularfelder kurzzeitig im Tab-Speicher gehalten; sie werden nach dem geprüften Rückruf einmalig entnommen.
   * `false`, wenn das nicht möglich ist; die Aufrufer zeigen dann die Fehlermeldung. Scheitert der Start der Anmeldung
   * erst asynchron (vor der Weiterleitung), ruft der Dienst `beiFehler` auf.
   */
  starten(eingabe: FortsetzungEingabe, beiFehler: () => void = () => undefined,
          einladung?: BenutzerEinladung): boolean {
    const anmeldung = this.injector.get(AnmeldungService);
    const benutzer = anmeldung.benutzer();
    if (!benutzer?.id || !benutzer.mandant) return false;
    if (einladung && (eingabe.aktion !== 'einladen' || !gueltigeEinladung(einladung))) return false;
    const fortsetzung: BenutzerFortsetzung = { id: zufall(), benutzer: benutzer.id, mandant: benutzer.mandant,
      erstellt: Date.now(), ...eingabe, ...(einladung ? { einladung } : {}) };
    const serialisiert = JSON.stringify(fortsetzung);
    if (!gueltig(fortsetzung) || new TextEncoder().encode(serialisiert).length > MAX_BYTES) return false;
    try {
      this.speicher.setItem(BENUTZER_FORTSETZUNG_SCHLUESSEL, serialisiert);
    } catch (fehler: unknown) {
      if (!(fehler instanceof DOMException)) throw fehler;
      return false;
    }
    void anmeldung.anmelden(zielPfad(fortsetzung.ziel), true, fortsetzung.id).catch((fehler: unknown) => {
      if (!(fehler instanceof Error)) throw fehler;
      this.verwerfen();
      beiFehler();
    });
    return true;
  }

  /**
   * Übernimmt die Fortsetzung des erfolgreich geprüften OIDC-Rückrufs, genau einmal (der Speicher wird dabei geleert).
   * `null`: keine Fortsetzung; `'ungueltig'`: abgelaufen, fremder Benutzer oder Mandant, beschädigt.
   */
  uebernehmen(jetzt = Date.now()): BenutzerFortsetzung | 'ungueltig' | null {
    const anmeldung = this.injector.get(AnmeldungService);
    const id = anmeldung.fortsetzungEntnehmen();
    if (!id) {
      this.verwerfen();
      return null;
    }
    const gespeichert = this.speicher.getItem(BENUTZER_FORTSETZUNG_SCHLUESSEL);
    this.verwerfen();
    if (gespeichert === null || new TextEncoder().encode(gespeichert).length > MAX_BYTES) return 'ungueltig';
    let gelesen: unknown;
    try {
      gelesen = JSON.parse(gespeichert);
    } catch (fehler: unknown) {
      if (!(fehler instanceof SyntaxError)) throw fehler;
      return 'ungueltig';
    }
    const benutzer = anmeldung.benutzer();
    if (!gueltig(gelesen) || gelesen.id !== id || !benutzer || gelesen.benutzer !== benutzer.id
        || gelesen.mandant !== benutzer.mandant || gelesen.erstellt > jetzt || jetzt - gelesen.erstellt > MAX_ALTER_MS) {
      return 'ungueltig';
    }
    return gelesen;
  }

  verwerfen(): void {
    try {
      this.speicher.removeItem(BENUTZER_FORTSETZUNG_SCHLUESSEL);
    } catch (fehler: unknown) {
      if (!(fehler instanceof DOMException)) throw fehler;
    }
  }
}
