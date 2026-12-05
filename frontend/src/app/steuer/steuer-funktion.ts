import { HttpClient } from '@angular/common/http';
import { DestroyRef, Injectable, effect, inject, signal, untracked } from '@angular/core';
import { Subscription } from 'rxjs';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';

@Injectable({ providedIn: 'root' })
export class SteuerFunktion {
  private readonly http = inject(HttpClient);
  private readonly anmeldung = inject(AnmeldungService);
  private readonly stand = signal(false);
  private schluessel: string | null = null;
  private anfrage?: Subscription;
  private folge = 0;
  readonly verfuegbar = this.stand.asReadonly();

  constructor() {
    effect(() => {
      const benutzer = this.anmeldung.benutzer();
      const schluessel = this.anmeldung.darf('A32') && this.anmeldung.darf('A2') && benutzer?.mandant
        ? `${benutzer.mandant}|${benutzer.id}` : null;
      untracked(() => this.fuer(schluessel));
    });
    const timer = setInterval(() => {
      if (this.schluessel) this.abfragen();
    }, 30_000);
    inject(DestroyRef).onDestroy(() => {
      clearInterval(timer);
      this.anfrage?.unsubscribe();
    });
  }

  private fuer(schluessel: string | null): void {
    if (this.schluessel === schluessel) return;
    this.schluessel = schluessel;
    this.anfrage?.unsubscribe();
    this.folge++;
    this.stand.set(false);
    if (schluessel) this.abfragen();
  }

  private abfragen(): void {
    this.anfrage?.unsubscribe();
    const folge = ++this.folge;
    this.anfrage = this.http.get<{ aktiv: boolean }>('/api/v1/steuer/uebersicht/verfuegbar').subscribe({
      next: antwort => {
        if (folge === this.folge) this.stand.set(antwort.aktiv === true);
      },
      error: () => {
        if (folge === this.folge) this.stand.set(false);
      },
    });
  }
}
