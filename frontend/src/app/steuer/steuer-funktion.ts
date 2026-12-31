import { Injectable, inject } from '@angular/core';
import { MandantFunktionen } from '../gemeinsam/mandant-funktionen';

@Injectable({ providedIn: 'root' })
export class SteuerFunktion {
  private readonly funktionen = inject(MandantFunktionen);
  readonly verfuegbar = this.funktionen.steuerVerfuegbar;
}
