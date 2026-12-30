import { HttpErrorResponse } from '@angular/common/http';
import { DestroyRef, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Subscription, firstValueFrom } from 'rxjs';
import { MeinKontoService } from '../gemeinsam/api';
import { Startseite as StartseiteDto } from '../gemeinsam/api/model/startseite';
import { StartseitenElement as StartseiteElement } from '../gemeinsam/api/model/startseiten-element';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { ONLINE } from '../gemeinsam/online';

export type { Startseite as StartseiteDto } from '../gemeinsam/api/model/startseite';
export type { StartseitenElement as StartseiteElement } from '../gemeinsam/api/model/startseiten-element';
export type { StartseitenZustand } from '../gemeinsam/api/model/startseiten-zustand';

export type StartseiteAktionsergebnis =
  'gespeichert' | 'konflikt' | 'rechte' | 'fehler' | 'nicht-verfuegbar';

@Injectable({ providedIn: 'root' })
export class StartseiteAnpassungService {
  private readonly api = inject(MeinKontoService);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly online = inject(ONLINE);
  private readonly standIntern = signal<StartseiteDto | null>(null);
  private readonly etagIntern = signal<string | null>(null);
  private readonly geladenIntern = signal(true);
  private readonly verfuegbarIntern = signal(false);
  private readonly ladefehlerIntern = signal(false);
  private readonly speichertIntern = signal(false);
  private readonly zeitueberschrittenIntern = signal(false);
  private schluessel: string | null = null;
  private abfrageGestartet = false;
  private ladeTimer?: ReturnType<typeof setTimeout>;
  private spaetererStand: { stand: StartseiteDto; etag: string } | null = null;
  private folge = 0;
  private benutzerfolge = 0;
  private anfrage?: Subscription;
  private ladeAbbrechen?: () => void;

  readonly stand = this.standIntern.asReadonly();
  readonly etag = this.etagIntern.asReadonly();
  readonly geladen = this.geladenIntern.asReadonly();
  readonly verfuegbar = this.verfuegbarIntern.asReadonly();
  readonly ladefehler = this.ladefehlerIntern.asReadonly();
  readonly speichert = this.speichertIntern.asReadonly();
  readonly zeitueberschritten = this.zeitueberschrittenIntern.asReadonly();
  readonly bereit = computed(
    () => this.geladenIntern() && this.verfuegbarIntern() && !this.ladefehlerIntern(),
  );

  constructor() {
    effect(() => {
      const benutzer = this.anmeldung.benutzer();
      const schluessel =
        this.anmeldung.angemeldet() && benutzer?.mandant && benutzer.id
          ? `${benutzer.mandant}|${benutzer.id}`
          : null;
      const online = this.online();
      untracked(() => this.fuer(schluessel, online));
    });
    inject(DestroyRef).onDestroy(() => {
      this.benutzerfolge++;
      clearTimeout(this.ladeTimer);
      this.anfrage?.unsubscribe();
      this.ladeAbbrechen?.();
    });
  }

  erneutLaden(): void {
    if (this.schluessel && this.online()) void this.abfragen();
  }

  oeffnen(): void {
    if (!this.zeitueberschrittenIntern() || !this.schluessel || !this.online()) return;
    if (this.spaetererStand) {
      this.standIntern.set(this.spaetererStand.stand);
      this.etagIntern.set(this.spaetererStand.etag);
      this.spaetererStand = null;
      this.verfuegbarIntern.set(true);
      this.ladefehlerIntern.set(false);
      this.geladenIntern.set(true);
      this.zeitueberschrittenIntern.set(false);
      return;
    }
    void this.abfragen();
  }

  async speichern(elemente: StartseiteElement[]): Promise<StartseiteAktionsergebnis> {
    const etag = this.etagIntern();
    if (!this.bereit() || !etag || !this.online()) return 'nicht-verfuegbar';
    const benutzerfolge = this.benutzerfolge;
    this.speichertIntern.set(true);
    try {
      const antwort = await firstValueFrom(
        this.api.apiV1IchStartseitePut(etag, { elemente }, 'response', false, {
          transferCache: false,
        }),
      );
      if (benutzerfolge !== this.benutzerfolge) return 'nicht-verfuegbar';
      const neuerEtag = antwort.headers.get('ETag');
      if (!antwort.body || !neuerEtag) return 'fehler';
      this.standIntern.set(antwort.body);
      this.etagIntern.set(neuerEtag);
      return 'gespeichert';
    } catch (fehler) {
      if (benutzerfolge !== this.benutzerfolge) return 'nicht-verfuegbar';
      return this.mutationsfehler(fehler, benutzerfolge);
    } finally {
      if (benutzerfolge === this.benutzerfolge) this.speichertIntern.set(false);
    }
  }

  async zuruecksetzen(): Promise<StartseiteAktionsergebnis> {
    const etag = this.etagIntern();
    if (!this.bereit() || !etag || !this.online()) return 'nicht-verfuegbar';
    const benutzerfolge = this.benutzerfolge;
    this.speichertIntern.set(true);
    try {
      await firstValueFrom(
        this.api.apiV1IchStartseiteDelete(etag, 'response', false, { transferCache: false }),
      );
      if (benutzerfolge !== this.benutzerfolge) return 'nicht-verfuegbar';
      const katalog = this.standIntern()?.katalog ?? [];
      this.standIntern.set({ angepasst: false, geaendertAm: null, elemente: [], katalog });
      this.etagIntern.set('"0"');
      return 'gespeichert';
    } catch (fehler) {
      if (benutzerfolge !== this.benutzerfolge) return 'nicht-verfuegbar';
      return this.mutationsfehler(fehler, benutzerfolge);
    } finally {
      if (benutzerfolge === this.benutzerfolge) this.speichertIntern.set(false);
    }
  }

  private fuer(schluessel: string | null, online: boolean): void {
    if (schluessel !== this.schluessel) {
      this.benutzerfolge++;
      this.speichertIntern.set(false);
      this.anfrage?.unsubscribe();
      this.ladeAbbrechen?.();
      clearTimeout(this.ladeTimer);
      this.spaetererStand = null;
      this.ladeAbbrechen = undefined;
      this.folge++;
      this.schluessel = schluessel;
      this.standIntern.set(null);
      this.etagIntern.set(null);
      this.geladenIntern.set(!online || !schluessel);
      this.verfuegbarIntern.set(false);
      this.ladefehlerIntern.set(false);
      this.abfrageGestartet = false;
      this.zeitueberschrittenIntern.set(false);
      if (schluessel && online) void this.abfragen();
    } else if (schluessel && online && !this.abfrageGestartet) {
      void this.abfragen();
    }
  }

  private abfragen(): Promise<boolean> {
    clearTimeout(this.ladeTimer);
    this.anfrage?.unsubscribe();
    this.ladeAbbrechen?.();
    this.spaetererStand = null;
    this.abfrageGestartet = true;
    this.zeitueberschrittenIntern.set(false);
    const folge = ++this.folge;
    this.geladenIntern.set(false);
    this.ladefehlerIntern.set(false);
    return new Promise((resolve) => {
      this.ladeAbbrechen = () => resolve(false);
      this.anfrage = this.api
        .apiV1IchStartseiteGet('response', false, { transferCache: false })
        .subscribe({
          next: (antwort) => {
            if (folge !== this.folge) {
              resolve(false);
              return;
            }
            clearTimeout(this.ladeTimer);
            this.ladeTimer = undefined;
            this.ladeAbbrechen = undefined;
            const etag = antwort.headers.get('ETag');
            if (!antwort.body || !etag) {
              if (this.zeitueberschrittenIntern()) {
                resolve(false);
                return;
              }
              this.verfuegbarIntern.set(true);
              this.ladefehlerIntern.set(true);
            } else if (this.zeitueberschrittenIntern()) {
              this.spaetererStand = { stand: antwort.body, etag };
              resolve(true);
              return;
            } else {
              this.standIntern.set(antwort.body);
              this.etagIntern.set(etag);
              this.verfuegbarIntern.set(true);
            }
            this.geladenIntern.set(true);
            resolve(!!antwort.body && !!etag);
          },
          error: () => {
            if (folge !== this.folge) {
              resolve(false);
              return;
            }
            clearTimeout(this.ladeTimer);
            this.ladeTimer = undefined;
            this.ladeAbbrechen = undefined;
            if (this.zeitueberschrittenIntern()) {
              resolve(false);
              return;
            }
            this.standIntern.set(null);
            this.etagIntern.set(null);
            this.verfuegbarIntern.set(false);
            this.ladefehlerIntern.set(true);
            this.geladenIntern.set(true);
            resolve(false);
          },
        });
      this.ladeTimer = setTimeout(() => {
        if (folge !== this.folge) return;
        this.zeitueberschrittenIntern.set(true);
        this.ladefehlerIntern.set(false);
        this.geladenIntern.set(true);
      }, 1500);
    });
  }

  private async mutationsfehler(
    fehler: unknown,
    benutzerfolge: number,
  ): Promise<StartseiteAktionsergebnis> {
    if (fehler instanceof HttpErrorResponse) {
      if (fehler.status === 412) {
        return (await this.abfragen()) ? 'konflikt' : 'fehler';
      }
      if (fehler.status === 403) {
        await this.anmeldung.rechteAktualisieren();
        if (benutzerfolge !== this.benutzerfolge) return 'nicht-verfuegbar';
        void this.abfragen();
        return 'rechte';
      }
      if (fehler.status === 428) {
        console.error('Startseite: If-Match fehlt (HTTP 428).');
      }
    }
    return 'fehler';
  }
}
