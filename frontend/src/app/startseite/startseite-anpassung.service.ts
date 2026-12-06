import { HttpErrorResponse } from '@angular/common/http';
import { DestroyRef, Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { Subscription, firstValueFrom, timeout } from 'rxjs';
import { MeinKontoService } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { StartseitenElementId } from '../gemeinsam/navigation';
import { ONLINE } from '../gemeinsam/online';

export type StartseitenZustand = 'FAVORIT' | 'AUSGEBLENDET';

export interface StartseiteElement {
  id: StartseitenElementId;
  zustand: StartseitenZustand;
  position?: number | null;
}

export interface StartseiteDto {
  angepasst: boolean;
  geaendertAm: string | null;
  elemente: StartseiteElement[];
  katalog: { id: StartseitenElementId; eingefuehrt: string }[];
}

export interface StartseiteAenderungDto {
  elemente: StartseiteElement[];
}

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
  private schluessel: string | null = null;
  private abfrageGestartet = false;
  private folge = 0;
  private anfrage?: Subscription;

  readonly stand = this.standIntern.asReadonly();
  readonly etag = this.etagIntern.asReadonly();
  readonly geladen = this.geladenIntern.asReadonly();
  readonly verfuegbar = this.verfuegbarIntern.asReadonly();
  readonly ladefehler = this.ladefehlerIntern.asReadonly();
  readonly speichert = this.speichertIntern.asReadonly();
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
    inject(DestroyRef).onDestroy(() => this.anfrage?.unsubscribe());
  }

  erneutLaden(): void {
    if (this.schluessel && this.online()) this.abfragen();
  }

  async speichern(elemente: StartseiteElement[]): Promise<StartseiteAktionsergebnis> {
    const etag = this.etagIntern();
    if (!this.bereit() || !etag || !this.online()) return 'nicht-verfuegbar';
    this.speichertIntern.set(true);
    try {
      const antwort = await firstValueFrom(
        this.api.apiV1IchStartseitePut(etag, { elemente }, 'response', false, {
          transferCache: false,
        }),
      );
      const neuerEtag = antwort.headers.get('ETag');
      if (!antwort.body || !neuerEtag) return 'fehler';
      this.standIntern.set(antwort.body);
      this.etagIntern.set(neuerEtag);
      return 'gespeichert';
    } catch (fehler) {
      return this.mutationsfehler(fehler);
    } finally {
      this.speichertIntern.set(false);
    }
  }

  async zuruecksetzen(): Promise<StartseiteAktionsergebnis> {
    const etag = this.etagIntern();
    if (!this.bereit() || !etag || !this.online()) return 'nicht-verfuegbar';
    this.speichertIntern.set(true);
    try {
      await firstValueFrom(
        this.api.apiV1IchStartseiteDelete(etag, 'response', false, { transferCache: false }),
      );
      const katalog = this.standIntern()?.katalog ?? [];
      this.standIntern.set({ angepasst: false, geaendertAm: null, elemente: [], katalog });
      this.etagIntern.set('"0"');
      return 'gespeichert';
    } catch (fehler) {
      return this.mutationsfehler(fehler);
    } finally {
      this.speichertIntern.set(false);
    }
  }

  private fuer(schluessel: string | null, online: boolean): void {
    if (schluessel !== this.schluessel) {
      this.anfrage?.unsubscribe();
      this.folge++;
      this.schluessel = schluessel;
      this.standIntern.set(null);
      this.etagIntern.set(null);
      this.geladenIntern.set(!online || !schluessel);
      this.verfuegbarIntern.set(false);
      this.ladefehlerIntern.set(false);
      this.abfrageGestartet = false;
      if (schluessel && online) this.abfragen();
    } else if (schluessel && online && !this.abfrageGestartet) {
      this.abfragen();
    }
  }

  private abfragen(): void {
    this.anfrage?.unsubscribe();
    this.abfrageGestartet = true;
    const folge = ++this.folge;
    this.geladenIntern.set(false);
    this.ladefehlerIntern.set(false);
    this.anfrage = this.api
      .apiV1IchStartseiteGet('response', false, { transferCache: false })
      .pipe(timeout({ first: 1500 }))
      .subscribe({
        next: (antwort) => {
          if (folge !== this.folge) return;
          const etag = antwort.headers.get('ETag');
          if (!antwort.body || !etag) {
            this.verfuegbarIntern.set(true);
            this.ladefehlerIntern.set(true);
          } else {
            this.standIntern.set(antwort.body);
            this.etagIntern.set(etag);
            this.verfuegbarIntern.set(true);
          }
          this.geladenIntern.set(true);
        },
        error: (fehler: unknown) => {
          if (folge !== this.folge) return;
          this.standIntern.set(null);
          this.etagIntern.set(null);
          this.verfuegbarIntern.set(false);
          this.ladefehlerIntern.set(
            !(fehler instanceof HttpErrorResponse && fehler.status === 404),
          );
          this.geladenIntern.set(true);
        },
      });
  }

  private async mutationsfehler(fehler: unknown): Promise<StartseiteAktionsergebnis> {
    if (fehler instanceof HttpErrorResponse) {
      if (fehler.status === 412 || fehler.status === 428) {
        this.abfragen();
        return 'konflikt';
      }
      if (fehler.status === 403) {
        this.abfragen();
        return 'rechte';
      }
    }
    return 'fehler';
  }
}
