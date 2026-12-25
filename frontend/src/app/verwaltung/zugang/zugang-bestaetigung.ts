import { ChangeDetectionStrategy, Component, Inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { TEXTE } from '../../gemeinsam/texte.de-CH';

export interface ZugangBestaetigungDaten {
  readonly aenderung: 'einschalten' | 'ausschalten' | 'ausnahme';
  readonly ausnahmeWebseiten: boolean;
  readonly ausnahmeGeaendert: boolean;
}

@Component({
  selector: 'app-zugang-bestaetigung',
  imports: [MatButtonModule, MatDialogModule],
  templateUrl: './zugang-bestaetigung.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ZugangBestaetigung {
  protected readonly texte = TEXTE.zugang;

  constructor(@Inject(MAT_DIALOG_DATA) protected readonly daten: ZugangBestaetigungDaten) {}
}
