import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MailAbsender } from './mail-absender';

describe('MailAbsender', () => {
  const pfad = '/api/v1/einstellungen/mail-absender';
  let http: HttpTestingController;

  function starten(adressen: string[] = [], sammeladresse: string | null = null) {
    TestBed.configureTestingModule({
      imports: [MailAbsender],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(MailAbsender);
    http = TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(pfad).flush({ mandant: 'probe', sammeladresse, adressen });
    fixture.detectChanges();
    return fixture;
  }

  afterEach(() => http?.verify());

  it('zeigt die Sammeladresse nur lesend und speichert eine neue Adresse', () => {
    const fixture = starten();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.textContent).toContain('Nicht eingerichtet');
    expect(element.textContent).toContain('probe');
    const feld = element.querySelector<HTMLInputElement>('input')!;
    feld.value = 'probe@example.invalid';
    feld.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    [...element.querySelectorAll('button')].find((button) => button.textContent?.includes('hinzufügen'))!.click();
    const anfrage = http.expectOne(pfad);
    expect(anfrage.request.method).toBe('POST');
    expect(anfrage.request.body).toEqual({ adresse: 'probe@example.invalid' });
    anfrage.flush(null);
    http.expectOne(pfad).flush({ mandant: 'probe', sammeladresse: null, adressen: ['probe@example.invalid'] });
    fixture.detectChanges();
    expect(element.textContent).toContain('probe@example.invalid');
  });

  it('zeigt die eingerichtete Sammeladresse nur als Text', () => {
    const fixture = starten([], 'sammelpost@example.invalid');
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('dd')?.textContent).toContain('sammelpost@example.invalid');
    expect(element.querySelectorAll('input')).toHaveLength(1);
  });

  it('sendet eine neue Adresse bei synchronem Doppelklick nur einmal', () => {
    const fixture = starten();
    const element = fixture.nativeElement as HTMLElement;
    const feld = element.querySelector<HTMLInputElement>('input')!;
    feld.value = 'probe@example.invalid';
    feld.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const hinzufuegen = [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes('hinzufügen'))!;
    hinzufuegen.click();
    hinzufuegen.click();
    const anfrage = http.expectOne(pfad);
    expect(anfrage.request.method).toBe('POST');
    anfrage.flush(null);
    http.expectOne(pfad).flush({ mandant: 'probe', sammeladresse: null, adressen: ['probe@example.invalid'] });
  });

  it('verlangt eine Bestätigung vor dem Entfernen', () => {
    const fixture = starten(['probe@example.invalid']);
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector<HTMLButtonElement>('[aria-label^="Entfernen"]')!.click();
    fixture.detectChanges();
    expect(element.textContent).toContain('Diesen Absender aus der Zulassungsliste entfernen?');
    [...element.querySelectorAll('button')].find((button) => button.textContent?.includes('Ja, entfernen'))!.click();
    const anfrage = http.expectOne(pfad);
    expect(anfrage.request.method).toBe('DELETE');
    expect(anfrage.request.body).toEqual({ adresse: 'probe@example.invalid' });
    anfrage.flush(null);
    http.expectOne(pfad).flush({ mandant: 'probe', sammeladresse: null, adressen: [] });
  });

  it('zeigt die neutrale Meldung bei einer anderweitig vergebenen Adresse', () => {
    const fixture = starten();
    const element = fixture.nativeElement as HTMLElement;
    const feld = element.querySelector<HTMLInputElement>('input')!;
    feld.value = 'probe@example.invalid';
    feld.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    [...element.querySelectorAll('button')].find((button) => button.textContent?.includes('hinzufügen'))!.click();
    http.expectOne(pfad).flush({ befunde: [{ code: 'BELEGT' }] }, { status: 422, statusText: 'Unprocessable Entity' });
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain('Adresse kann nicht zugelassen werden');
    expect(feld.value).toBe('probe@example.invalid');
    const hinzufuegen = [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes('hinzufügen'))!;
    expect(hinzufuegen.disabled).toBe(false);
    expect(feld.disabled).toBe(false);
    hinzufuegen.click();
    http.expectOne(pfad).flush(null);
    http.expectOne(pfad).flush({ mandant: 'probe', sammeladresse: null, adressen: ['probe@example.invalid'] });
  });

  it('bietet nach einem fehlgeschlagenen Neuladen einen erneuten Abruf an', () => {
    const fixture = starten(['probe@example.invalid']);
    const element = fixture.nativeElement as HTMLElement;
    element.querySelector<HTMLButtonElement>('[aria-label^="Entfernen"]')!.click();
    fixture.detectChanges();
    [...element.querySelectorAll('button')].find((button) => button.textContent?.includes('Ja, entfernen'))!.click();
    http.expectOne(pfad).flush(null);
    http.expectOne(pfad).flush(null, { status: 500, statusText: 'Server Error' });
    fixture.detectChanges();
    [...element.querySelectorAll('button')].find((button) => button.textContent?.includes('Erneut versuchen'))!.click();
    http.expectOne(pfad).flush({ mandant: 'probe', sammeladresse: null, adressen: [] });
    fixture.detectChanges();
    expect(element.textContent).not.toContain('probe@example.invalid');
  });
});
