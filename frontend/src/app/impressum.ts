import { ChangeDetectionStrategy, Component } from '@angular/core';
import { TEXTE } from './gemeinsam/texte.de-CH';

@Component({
  selector: 'app-impressum',
  templateUrl: './impressum.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Impressum {
  protected readonly texte = TEXTE.impressum;
}
