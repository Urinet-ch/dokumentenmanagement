import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { aufnahmeZeit } from '../../gemeinsam/aufnahme-name';
import { Symbol } from '../../gemeinsam/symbol';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { WarteschlangeService } from './warteschlange/warteschlange.service';

@Component({
  selector: 'app-unzugeordnet-frage',
  imports: [MatButtonModule, Symbol],
  templateUrl: './unzugeordnet-frage.html',
  styleUrl: './unzugeordnet-frage.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UnzugeordnetFrage {
  protected readonly warteschlange = inject(WarteschlangeService);
  protected readonly texte = TEXTE.handy;
  protected readonly laeuft = signal(false);
  protected readonly meldung = signal<string | null>(null);
  protected readonly zeitpunkte = (iso: string[]) => iso.map((z) => aufnahmeZeit(new Date(z))).join(', ');

  protected async uebernehmen(ids: string[]): Promise<void> {
    this.laeuft.set(true);
    try {
      this.meldung.set(
        (await this.warteschlange.unzugeordnetUebernehmen(ids)) > 0 ? this.texte.unzugeordnetUebernommen : null,
      );
    } catch {
      this.meldung.set(this.texte.unzugeordnetFehler);
    } finally {
      this.laeuft.set(false);
    }
  }

  protected async ablehnen(ids: string[]): Promise<void> {
    this.laeuft.set(true);
    try {
      this.meldung.set(
        (await this.warteschlange.unzugeordnetAblehnen(ids)) > 0 ? this.texte.unzugeordnetAbgelehnt : null,
      );
    } catch {
      this.meldung.set(this.texte.loeschenFehler);
    } finally {
      this.laeuft.set(false);
    }
  }
}
