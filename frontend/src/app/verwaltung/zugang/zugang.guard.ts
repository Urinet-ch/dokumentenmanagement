import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';

export const zugangGuard: CanActivateFn = (_route, zustand) => {
  const anmeldung = inject(AnmeldungService);
  const router = inject(Router);
  if (!anmeldung.angemeldet()) {
    return router.createUrlTree(['/'], { queryParams: { ziel: zustand.url } });
  }
  const benutzer = anmeldung.benutzer();
  return benutzer?.rolle === 'inhaber' && benutzer.mandant === 'urinet'
    ? true
    : router.createUrlTree(['/nicht-gefunden']);
};
