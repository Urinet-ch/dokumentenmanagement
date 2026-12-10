import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule } from '@angular/material/dialog';
import { TEXTE } from '../gemeinsam/texte.de-CH';

@Component({
  selector: 'app-startseite-zuruecksetzen-dialog',
  imports: [MatButtonModule, MatDialogModule],
  template: `
    <h2 mat-dialog-title>{{ texte.zuruecksetzen }}</h2>
    <mat-dialog-content>{{ texte.zuruecksetzenFrage }}</mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button type="button" mat-dialog-close>{{ texte.abbrechen }}</button>
      <button mat-flat-button type="button" [mat-dialog-close]="true">
        {{ texte.zuruecksetzenBestaetigen }}
      </button>
    </mat-dialog-actions>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StartseiteZuruecksetzenDialog {
  protected readonly texte = TEXTE.start.anpassen;
}
