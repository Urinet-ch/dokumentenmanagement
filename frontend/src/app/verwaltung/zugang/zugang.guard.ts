import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { MandantFunktionen, funktionenSchluessel } from '../../gemeinsam/mandant-funktionen';

export const zugangGuard: CanActivateFn = async (_route, zustand) => {
  const anmeldung = inject(AnmeldungService);
  const funktionen = inject(MandantFunktionen);
  const router = inject(Router);
  if (!anmeldung.angemeldet()) {
    return router.createUrlTree(['/'], { queryParams: { ziel: zustand.url } });
  }
  const schluessel = funktionenSchluessel(anmeldung.benutzer());
  if (schluessel) funktionen.fuer(schluessel);
  await funktionen.bereit();
  const benutzer = anmeldung.benutzer();
  return !!schluessel &&
    schluessel === funktionenSchluessel(benutzer) &&
    funktionen.darfZugang(benutzer)
    ? true
    : router.createUrlTree(['/nicht-gefunden']);
};
