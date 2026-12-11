import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, Signal, inject, signal } from '@angular/core';
import { EMPTY, Subscription, catchError, exhaustMap, finalize, takeWhile, tap, timer } from 'rxjs';
import { DokumenteService } from '../gemeinsam/api';
import { Dokument } from '../gemeinsam/api/model/dokument';
import { Benutzer, FENSTER } from '../gemeinsam/anmeldung/anmeldung.service';
import { UploadErgebnis } from './upload-port';

const ABFRAGE_PAUSE_MS = 3_000;
const MAX_EINTRAEGE = 100;

export type UploadStatus = Dokument.StatusEnum | 'DUBLETTE' | 'ABGELEHNT';

export interface UploadFortschrittEintrag {
  schluessel: string;
  id?: string;
  datei: string;
  status: UploadStatus;
  fehler?: string | null;
  abfrageFehler: boolean;
}

export interface UploadInhaber {
  benutzer: string;
  mandant: string;
}

export function uploadInhaber(benutzer: Benutzer | null): UploadInhaber | null {
  return benutzer?.id && benutzer.mandant
    ? { benutzer: benutzer.id, mandant: benutzer.mandant }
    : null;
}

@Injectable({ providedIn: 'root' })
export class UploadFortschritt {
  private readonly dokumente = inject(DokumenteService);
  private readonly fenster = inject(FENSTER);
  private readonly liste = signal<readonly UploadFortschrittEintrag[]>([]);
  private readonly speicherProblem = signal(false);
  private readonly abfragen = new Map<string, Subscription>();
  private schluessel: string | null = null;
  private naechsteNummer = 0;

  readonly eintraege: Signal<readonly UploadFortschrittEintrag[]> = this.liste.asReadonly();
  readonly speicherFehler: Signal<boolean> = this.speicherProblem.asReadonly();

  benutzerWechsel(inhaber: UploadInhaber | null): void {
    const neuerSchluessel = inhaber ? storageSchluessel(inhaber) : null;
    if (neuerSchluessel === this.schluessel) {
      return;
    }
    this.abfragen.forEach((abfrage) => abfrage.unsubscribe());
    this.abfragen.clear();
    this.schluessel = neuerSchluessel;
    this.speicherProblem.set(false);
    this.liste.set(neuerSchluessel ? this.lesen(neuerSchluessel) : []);
    this.liste().filter(laeuft).forEach((eintrag) => {
      if (eintrag.id) {
        this.abfragenStarten(eintrag.id);
      }
    });
  }

  uebernehmen(ergebnisse: readonly UploadErgebnis[]): void {
    if (!this.schluessel) {
      return;
    }
    const neueEintraege = ergebnisse.map((ergebnis) => ({
      schluessel: `${Date.now()}-${++this.naechsteNummer}`,
      ...(ergebnis.id ? { id: ergebnis.id } : {}),
      datei: ergebnis.datei,
      status: statusAusErgebnis(ergebnis),
      fehler: ergebnis.fehler?.detail ?? null,
      abfrageFehler: false,
    }));
    this.liste.set([...neueEintraege, ...this.liste()].slice(0, MAX_EINTRAEGE));
    this.speichern();
    for (const eintrag of neueEintraege) {
      if (eintrag.id && laeuft(eintrag)) {
        this.abfragenStarten(eintrag.id);
      }
    }
  }

  entfernen(schluessel: string): void {
    const eintrag = this.liste().find((wert) => wert.schluessel === schluessel);
    if (!eintrag || laeuft(eintrag)) {
      return;
    }
    this.liste.update((werte) => werte.filter((wert) => wert.schluessel !== schluessel));
    this.speichern();
  }

  erneutAbfragen(id: string | undefined): void {
    if (!id || !this.liste().some((eintrag) => eintrag.id === id && eintrag.abfrageFehler && laeuft(eintrag))) {
      return;
    }
    this.aendern(id, (eintrag) => ({ ...eintrag, abfrageFehler: false }));
    this.abfragenStarten(id);
  }

  aktiv(eintrag: UploadFortschrittEintrag): boolean {
    return laeuft(eintrag) && !eintrag.abfrageFehler;
  }

  private abfragenStarten(id: string): void {
    if (this.abfragen.has(id)) {
      return;
    }
    const subscription = timer(0, ABFRAGE_PAUSE_MS)
      .pipe(
        exhaustMap(() => this.dokumente.apiV1DokumenteIdGet(id)),
        tap((dokument) => this.aendern(id, (eintrag) => ({
          ...eintrag,
          status: dokument.status,
          fehler: dokument.fehler,
          abfrageFehler: false,
        }))),
        takeWhile((dokument) => laeuftStatus(dokument.status), true),
        catchError((fehler: unknown) => {
          if (fehler instanceof HttpErrorResponse && fehler.status === 404) {
            this.ausblenden(id);
          } else {
            this.aendern(id, (eintrag) => ({ ...eintrag, abfrageFehler: true }));
          }
          return EMPTY;
        }),
        finalize(() => this.abfragen.delete(id)),
      )
      .subscribe();
    this.abfragen.set(id, subscription);
  }

  private aendern(id: string, aendern: (eintrag: UploadFortschrittEintrag) => UploadFortschrittEintrag): void {
    let geaendert = false;
    const neueListe = this.liste().map((eintrag) => {
      if (eintrag.id !== id) {
        return eintrag;
      }
      const neu = aendern(eintrag);
      geaendert ||= neu.status !== eintrag.status || neu.fehler !== eintrag.fehler
        || neu.abfrageFehler !== eintrag.abfrageFehler;
      return neu;
    });
    if (geaendert) {
      this.liste.set(neueListe);
      this.speichern();
    }
  }

  private ausblenden(id: string): void {
    this.liste.update((werte) => werte.filter((eintrag) => eintrag.id !== id));
    this.speichern();
  }

  private lesen(schluessel: string): readonly UploadFortschrittEintrag[] {
    const gespeichert = this.fenster.sessionStorage.getItem(schluessel);
    if (!gespeichert) {
      return [];
    }
    let daten: unknown;
    try {
      daten = JSON.parse(gespeichert);
    } catch {
      this.speicherProblem.set(true);
      return [];
    }
    if (!Array.isArray(daten) || !daten.every(istEintrag)) {
      this.speicherProblem.set(true);
      return [];
    }
    return daten.map((eintrag) => ({ ...eintrag, abfrageFehler: false }));
  }

  private speichern(): void {
    if (!this.schluessel) {
      return;
    }
    try {
      this.fenster.sessionStorage.setItem(this.schluessel, JSON.stringify(this.liste()));
      this.speicherProblem.set(false);
    } catch {
      this.speicherProblem.set(true);
    }
  }
}

function storageSchluessel(inhaber: UploadInhaber): string {
  return `archiv.upload-fortschritt.v1:${encodeURIComponent(inhaber.mandant)}:${encodeURIComponent(inhaber.benutzer)}`;
}

function statusAusErgebnis(ergebnis: UploadErgebnis): UploadStatus {
  if (ergebnis.status === 'NEU' && ergebnis.id) {
    return 'NEU';
  }
  if (ergebnis.status === 'DUBLETTE') {
    return 'DUBLETTE';
  }
  if (ergebnis.status === 'ABGELEHNT') {
    return 'ABGELEHNT';
  }
  return 'FEHLER';
}

function laeuft(eintrag: UploadFortschrittEintrag): boolean {
  return !!eintrag.id && laeuftStatus(eintrag.status);
}

function laeuftStatus(status: UploadStatus): boolean {
  return status === 'NEU' || status === 'VERARBEITUNG';
}

function istEintrag(wert: unknown): wert is UploadFortschrittEintrag {
  if (!wert || typeof wert !== 'object') {
    return false;
  }
  const eintrag = wert as Record<string, unknown>;
  return typeof eintrag['schluessel'] === 'string'
    && (eintrag['id'] === undefined || typeof eintrag['id'] === 'string')
    && typeof eintrag['datei'] === 'string'
    && typeof eintrag['status'] === 'string'
    && statusWerte.has(eintrag['status'])
    && (eintrag['fehler'] === undefined || eintrag['fehler'] === null || typeof eintrag['fehler'] === 'string')
    && typeof eintrag['abfrageFehler'] === 'boolean';
}

const statusWerte = new Set<string>([
  ...Object.values(Dokument.StatusEnum),
  'DUBLETTE',
  'ABGELEHNT',
]);
