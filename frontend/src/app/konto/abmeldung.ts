import { Injectable, inject, signal } from '@angular/core';
import { EingangskorbEntwurfSpeicher } from '../eingangskorb/entwurf-speicher';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';

export interface WarteschlangeAbmeldung {
  eigeneIds(): string[];
  eigeneLoeschen(ids: readonly string[]): Promise<void>;
  bereinigungAbwarten(): Promise<void>;
}

/**
 * Gemeinsamer Abmeldefluss für «Mein Konto» und die Kopfzeile bei abgelaufener Sitzung (Spec 06, Req 11.2, 11.10).
 */
@Injectable({ providedIn: 'root' })
export class Abmeldung {
  private readonly anmeldung = inject(AnmeldungService);
  private readonly entwurfSpeicher = inject(EingangskorbEntwurfSpeicher);
  private warteschlange: WarteschlangeAbmeldung | null = null;
  private eigeneIds: readonly string[] = [];

  readonly frage = signal<{ anzahl: number } | null>(null);
  readonly laeuft = signal(false);
  readonly fehler = signal(false);

  async anfragen(warteschlange: WarteschlangeAbmeldung): Promise<void> {
    this.warteschlange = warteschlange;
    this.frage.set(null);
    this.fehler.set(false);
    try {
      await warteschlange.bereinigungAbwarten();
    } catch {
      this.fehler.set(true);
      return;
    }
    this.eigeneIds = warteschlange.eigeneIds();
    if (this.eigeneIds.length === 0) {
      this.abmelden();
      return;
    }
    this.frage.set({ anzahl: this.eigeneIds.length });
  }

  behalten(): void {
    if (this.laeuft()) return;
    this.frage.set(null);
    this.fehler.set(false);
    this.abmelden();
  }

  async loeschen(): Promise<void> {
    if (!this.frage() || !this.warteschlange || this.laeuft()) return;
    this.laeuft.set(true);
    this.fehler.set(false);
    try {
      await this.warteschlange.eigeneLoeschen(this.eigeneIds);
    } catch {
      this.fehler.set(true);
      this.laeuft.set(false);
      return;
    }
    this.frage.set(null);
    this.laeuft.set(false);
    this.abmelden();
  }

  abbrechen(): void {
    if (this.laeuft()) return;
    this.frage.set(null);
    this.fehler.set(false);
  }

  private abmelden(): void {
    this.entwurfSpeicher.alleLoeschen();
    this.anmeldung.abmelden();
  }
}
