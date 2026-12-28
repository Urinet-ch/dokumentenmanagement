import { CanDeactivateFn } from '@angular/router';
import type { Start } from './start';

export function startseiteAenderungPruefen(komponente: Start): boolean {
  return komponente.darfVerlassen();
}

export const startseiteAenderungGuard: CanDeactivateFn<Start> = startseiteAenderungPruefen;
