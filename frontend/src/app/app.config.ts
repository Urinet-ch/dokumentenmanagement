import { FetchBackend, HttpBackend, HttpEvent, HttpRequest, HttpXhrBackend, provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, inject, provideBrowserGlobalErrorListeners, isDevMode } from '@angular/core';
import { provideRouter, TitleStrategy, withComponentInputBinding } from '@angular/router';
import { provideServiceWorker } from '@angular/service-worker';
import { Observable } from 'rxjs';
import { routes } from './app.routes';
import { MIT_UPLOAD_FORTSCHRITT } from './erfassen/upload-port';
import { provideApi } from './gemeinsam/api/provide-api';
import { anmeldungInterceptor } from './gemeinsam/anmeldung/anmeldung.interceptor';
import { BrandingTitelStrategie } from './gemeinsam/branding-titel.strategie';
import { EingangskorbZaehler, HttpEingangskorbZaehler } from './gemeinsam/eingangskorb-zaehler';
import { provideMandantFunktionen } from './gemeinsam/mandant-funktionen';
import { wissenSperreInterceptor } from './gemeinsam/wissen-sperre.interceptor';

class UploadBackend implements HttpBackend {
  private readonly fetch = inject(FetchBackend);
  private readonly xhr = inject(HttpXhrBackend);

  handle(anfrage: HttpRequest<unknown>): Observable<HttpEvent<unknown>> {
    return (anfrage.context.get(MIT_UPLOAD_FORTSCHRITT) ? this.xhr : this.fetch).handle(anfrage);
  }
}

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    { provide: TitleStrategy, useExisting: BrandingTitelStrategie },
    provideHttpClient(withInterceptors([anmeldungInterceptor, wissenSperreInterceptor])),
    { provide: HttpBackend, useClass: UploadBackend },
    provideMandantFunktionen(),
    // Relative Pfade, damit der Interceptor das Token nur an die eigene API hängt
    provideApi(''),
    { provide: EingangskorbZaehler, useClass: HttpEingangskorbZaehler },
    provideServiceWorker('ngsw-worker.js', {
      enabled: !isDevMode(),
      registrationStrategy: 'registerWhenStable:30000',
    }),
  ],
};
