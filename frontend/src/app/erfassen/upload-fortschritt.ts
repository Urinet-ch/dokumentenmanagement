import { HttpErrorResponse } from '@angular/common/http';
import { Injectable, Signal, inject, signal } from '@angular/core';
import { EMPTY, Observable, ReplaySubject, Subscription, catchError, defer, exhaustMap, from, mergeMap, tap, timer } from 'rxjs';
import { DokumenteService } from '../gemeinsam/api';
import { Dokument } from '../gemeinsam/api/model/dokument';
import { Benutzer, FENSTER } from '../gemeinsam/anmeldung/anmeldung.service';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { UploadEreignis, UploadErgebnis } from './upload-port';
import { gesamtMeldung, uploadProblem } from './upload-problem';

const ABFRAGE_PAUSE_MS = 3_000;
const MAX_EINTRAEGE = 100;
const MAX_ABFRAGEN = 4;

export type UploadStatus = Dokument.StatusEnum | 'DUBLETTE' | 'ABGELEHNT' | 'UEBERTRAGUNG';

export interface UploadFortschrittEintrag {
  schluessel: string;
  id?: string;
  datei: string;
  status: UploadStatus;
  fehler?: string | null;
  abfrageFehler: boolean;
  prozent?: number;
}

export interface UploadInhaber {
  benutzer: string;
  mandant: string;
}

export class UploadUnterbrochen extends Error {}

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
  private abfrage?: Subscription;
  private readonly uebertragungen = new Set<Subscription>();
  private schluessel: string | null = null;
  private naechsteNummer = 0;

  readonly eintraege: Signal<readonly UploadFortschrittEintrag[]> = this.liste.asReadonly();
  readonly speicherFehler: Signal<boolean> = this.speicherProblem.asReadonly();

  benutzerWechsel(inhaber: UploadInhaber | null): void {
    const neuerSchluessel = inhaber ? storageSchluessel(inhaber) : null;
    if (neuerSchluessel === this.schluessel) {
      return;
    }
    this.abfrage?.unsubscribe();
    this.abfrage = undefined;
    this.uebertragungen.forEach((uebertragung) => uebertragung.unsubscribe());
    this.uebertragungen.clear();
    this.schluessel = neuerSchluessel;
    this.speicherProblem.set(false);
    this.liste.set(neuerSchluessel ? this.lesen(neuerSchluessel) : []);
    this.abfragenStarten();
  }

  verfolgen(dateien: readonly string[], quelle: Observable<UploadEreignis>): Observable<UploadEreignis> {
    if (!this.schluessel) {
      return quelle;
    }
    const schluessel = dateien.map(() => `${Date.now()}-${++this.naechsteNummer}`);
    this.liste.set([
      ...dateien.map((datei, index): UploadFortschrittEintrag => ({
        schluessel: schluessel[index], datei, status: 'UEBERTRAGUNG', prozent: 0, abfrageFehler: false,
      })),
      ...this.liste(),
    ].slice(0, MAX_EINTRAEGE));
    this.speichern();
    const ausgabe = new ReplaySubject<UploadEreignis>(1);
    const subscription = new Subscription();
    this.uebertragungen.add(subscription);
    let beendet = false;
    subscription.add(() => {
      if (!beendet) {
        this.uebertragungFehler(schluessel, TEXTE.upload.fortschrittUnterbrochen);
        ausgabe.error(new UploadUnterbrochen());
      }
      this.uebertragungen.delete(subscription);
    });
    subscription.add(quelle.subscribe({
      next: (ereignis) => {
        if (ereignis.typ === 'fortschritt') {
          this.liste.update((werte) => werte.map((eintrag) =>
            schluessel.includes(eintrag.schluessel) ? { ...eintrag, prozent: ereignis.prozent } : eintrag));
          this.speichern();
        } else {
          beendet = true;
          if (ereignis.typ === 'fertig') {
            this.liste.update((werte) => werte.filter((eintrag) => !schluessel.includes(eintrag.schluessel)));
            this.uebernehmen(ereignis.ergebnisse);
          } else {
            this.uebertragungFehler(schluessel, gesamtMeldung(ereignis.fehler));
          }
        }
        ausgabe.next(ereignis);
        if (beendet) {
          ausgabe.complete();
          subscription.unsubscribe();
        }
      },
      error: (fehler: unknown) => {
        beendet = true;
        this.uebertragungFehler(schluessel, gesamtMeldung(uploadProblem(fehler)));
        ausgabe.error(fehler);
        subscription.unsubscribe();
      },
      complete: () => {
        if (!beendet) {
          this.uebertragungFehler(schluessel, TEXTE.upload.fortschrittUnterbrochen);
          beendet = true;
          ausgabe.error(new UploadUnterbrochen());
        } else {
          ausgabe.complete();
        }
        subscription.unsubscribe();
      },
    }));
    return ausgabe.asObservable();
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
    this.abfragenStarten();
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
    this.abfragenStarten();
  }

  aktiv(eintrag: UploadFortschrittEintrag): boolean {
    return laeuft(eintrag) && !eintrag.abfrageFehler;
  }

  private abfragenStarten(): void {
    if (this.abfrage || !this.liste().some(abfragbar)) {
      return;
    }
    this.abfrage = timer(0, ABFRAGE_PAUSE_MS)
      .pipe(
        exhaustMap(() => from([...new Set(this.liste()
          .filter(abfragbar)
          .map((eintrag) => eintrag.id!))]).pipe(
          mergeMap((id) => defer(() => this.liste().some((eintrag) => eintrag.id === id && abfragbar(eintrag))
            ? this.dokumente.apiV1DokumenteIdGet(id).pipe(
              tap((dokument) => this.aendern(id, (eintrag) => ({
                ...eintrag, status: dokument.status, fehler: dokument.fehler, abfrageFehler: false,
              }))),
              catchError((fehler: unknown) => {
                if (fehler instanceof HttpErrorResponse && fehler.status === 404) {
                  this.ausblenden(id);
                } else {
                  this.aendern(id, (eintrag) => ({ ...eintrag, abfrageFehler: true }));
                }
                return EMPTY;
              }),
            )
            : EMPTY), MAX_ABFRAGEN),
        )),
      )
      .subscribe();
  }

  private uebertragungFehler(schluessel: readonly string[], fehler: string): void {
    this.liste.update((werte) => werte.map((eintrag) => schluessel.includes(eintrag.schluessel)
      ? { ...eintrag, status: 'ABGELEHNT', prozent: undefined, fehler }
      : eintrag));
    this.speichern();
  }

  private abfragenStoppenWennLeer(): void {
    if (!this.liste().some(abfragbar)) {
      this.abfrage?.unsubscribe();
      this.abfrage = undefined;
    }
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
      this.abfragenStoppenWennLeer();
    }
  }

  private ausblenden(id: string): void {
    this.liste.update((werte) => werte.filter((eintrag) => eintrag.id !== id));
    this.speichern();
    this.abfragenStoppenWennLeer();
  }

  private lesen(schluessel: string): readonly UploadFortschrittEintrag[] {
    let daten: unknown;
    try {
      const gespeichert = this.fenster.sessionStorage.getItem(schluessel);
      if (!gespeichert) {
        return [];
      }
      daten = JSON.parse(gespeichert);
    } catch {
      this.speicherProblem.set(true);
      return [];
    }
    if (!Array.isArray(daten) || !daten.every(istEintrag)) {
      this.speicherProblem.set(true);
      return [];
    }
    return daten.map((eintrag) => eintrag.status === 'UEBERTRAGUNG'
      ? { ...eintrag, status: 'ABGELEHNT', prozent: undefined, fehler: TEXTE.upload.fortschrittUnterbrochen, abfrageFehler: false }
      : { ...eintrag, abfrageFehler: false });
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
  return eintrag.status === 'UEBERTRAGUNG' || (!!eintrag.id && laeuftStatus(eintrag.status));
}

function laeuftStatus(status: UploadStatus): boolean {
  return status === 'NEU' || status === 'VERARBEITUNG';
}

function abfragbar(eintrag: UploadFortschrittEintrag): boolean {
  return !!eintrag.id && laeuftStatus(eintrag.status) && !eintrag.abfrageFehler;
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
    && (eintrag['prozent'] === undefined || (typeof eintrag['prozent'] === 'number'
      && Number.isFinite(eintrag['prozent']) && eintrag['prozent'] >= 0 && eintrag['prozent'] <= 100))
    && typeof eintrag['abfrageFehler'] === 'boolean';
}

const statusWerte = new Set<string>([
  ...Object.values(Dokument.StatusEnum),
  'DUBLETTE',
  'ABGELEHNT',
  'UEBERTRAGUNG',
]);
