import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Observable, Subject, of } from 'rxjs';
import { BenutzerAnsicht, BenutzerverwaltungService, Rolle } from '../../gemeinsam/api';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { BenutzerFortsetzen } from './benutzer-fortsetzung';
import { BenutzerListe } from './benutzer-liste';

describe('BenutzerListe', () => {
  let fixture: ComponentFixture<BenutzerListe>;
  let element: HTMLElement;
  const service = {
    apiV1BenutzerGet: vi.fn(),
    apiV1RollenGet: vi.fn(),
    apiV1BenutzerAntraegeGet: vi.fn(),
  };
  const benutzer: BenutzerAnsicht = {
    id: 'test-1',
    benutzername: 'test.person',
    vorname: 'Test',
    nachname: 'Person',
    rollen: new Set([Rolle.Mitarbeiter]),
  };

  async function starten(antwort: Observable<BenutzerAnsicht[]> = of([benutzer])): Promise<void> {
    service.apiV1BenutzerGet.mockReset().mockReturnValue(antwort);
    service.apiV1RollenGet.mockReset().mockReturnValue(of([]));
    service.apiV1BenutzerAntraegeGet.mockReset().mockReturnValue(of([]));
    TestBed.configureTestingModule({
      imports: [BenutzerListe],
      providers: [
        provideRouter([]),
        { provide: BenutzerverwaltungService, useValue: service },
        { provide: AnmeldungService, useValue: { darf: vi.fn(() => false) } },
        { provide: BenutzerFortsetzen, useValue: { uebernehmen: vi.fn(() => null) } },
      ],
    });
    fixture = TestBed.createComponent(BenutzerListe);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('wendet Suchbegriff und Passkey-Filter an und lädt die nächste Seite', async () => {
    await starten(
      of(Array.from({ length: 50 }, (_, index) => ({ ...benutzer, id: `test-${index}` }))),
    );

    expect(element.textContent).toContain('Test Person');
    const weiter = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (button) => button.textContent?.trim() === TEXTE.benutzer.weiter,
    )!;
    expect(weiter.disabled).toBe(false);
    weiter.click();
    fixture.detectChanges();
    expect(service.apiV1BenutzerGet).toHaveBeenLastCalledWith(50, undefined, undefined, 1);

    const filter = element.querySelector<HTMLSelectElement>('#benutzer-passkey-filter')!;
    filter.value = 'ja';
    filter.dispatchEvent(new Event('change', { bubbles: true }));
    const suche = element.querySelector<HTMLInputElement>('#benutzer-suche')!;
    suche.value = ' Test ';
    element
      .querySelector<HTMLFormElement>('form[role=search]')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));

    expect(service.apiV1BenutzerGet).toHaveBeenLastCalledWith(50, 'ja', 'Test', 0);
  });

  it('zeigt einen wiederholbaren Fehler und rendert die Liste nach erfolgreichem Retry', async () => {
    const antwort = new Subject<BenutzerAnsicht[]>();
    await starten(antwort);
    const status = element.querySelector<HTMLElement>('[data-test=listen-status]')!;
    expect(status.getAttribute('role')).toBe('status');
    expect(status.getAttribute('aria-live')).toBe('polite');
    const suchfeld = element.querySelector<HTMLInputElement>('#benutzer-suche')!;
    suchfeld.focus();
    expect(status.textContent?.trim()).toBe(TEXTE.benutzer.laden);

    antwort.error(new HttpErrorResponse({ status: 503 }));
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')).not.toBeNull();
    expect(element.querySelector('[role=alert]')?.textContent?.trim()).toBeTruthy();
    expect(element.querySelector('[data-test=listen-status]')).toBe(status);
    expect(status.textContent?.trim()).toBe('');
    expect(document.activeElement).toBe(suchfeld);

    service.apiV1BenutzerGet.mockReturnValue(of([benutzer]));
    [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.benutzer.erneut)!
      .click();
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=alert]')).toBeNull();
    expect(element.textContent).toContain('Test Person');
  });

  it('kündigt den Leerzustand einmal aus dem bestehenden Livebereich an', async () => {
    const antwort = new Subject<BenutzerAnsicht[]>();
    await starten(antwort);
    const status = element.querySelector<HTMLElement>('[data-test=listen-status]')!;
    expect(status.getAttribute('role')).toBe('status');
    expect(status.getAttribute('aria-live')).toBe('polite');
    const suchfeld = element.querySelector<HTMLInputElement>('#benutzer-suche')!;
    suchfeld.focus();

    expect(status.textContent?.trim()).toBe(TEXTE.benutzer.laden);
    antwort.next([]);
    antwort.complete();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-test=listen-status]')).toBe(status);
    expect(status.textContent?.trim()).toBe(TEXTE.benutzer.keine);
    expect(
      [...element.querySelectorAll('[role=status]')].filter(
        (meldung) => meldung.textContent?.trim() === TEXTE.benutzer.keine,
      ),
    ).toHaveLength(1);
    expect(document.activeElement).toBe(suchfeld);
  });

  it('bestellt eine überholte Listenanfrage ab und zeigt nur die neue Antwort', async () => {
    const alt = new Subject<BenutzerAnsicht[]>();
    await starten(alt);
    service.apiV1BenutzerGet.mockReturnValue(of([{ ...benutzer, vorname: 'Neu' }]));
    element.querySelector<HTMLFormElement>('form[role=search]')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    alt.next([{ ...benutzer, vorname: 'Alt' }]);
    fixture.detectChanges();

    expect(alt.observed).toBe(false);
    expect(element.textContent).toContain('Neu Person');
    expect(element.textContent).not.toContain('Alt Person');
  });

  it('zeigt beim Neuladen statt der bisherigen Liste den Ladezustand', async () => {
    await starten();
    const status = element.querySelector<HTMLElement>('[data-test=listen-status]')!;
    expect(status.getAttribute('role')).toBe('status');
    expect(status.getAttribute('aria-live')).toBe('polite');
    const suchfeld = element.querySelector<HTMLInputElement>('#benutzer-suche')!;
    suchfeld.focus();
    const antwort = new Subject<BenutzerAnsicht[]>();
    service.apiV1BenutzerGet.mockReturnValue(antwort);
    suchfeld.closest('form')!
      .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    fixture.detectChanges();

    expect(status.textContent?.trim()).toBe(TEXTE.benutzer.laden);
    expect(element.textContent).not.toContain('Test Person');
    expect(element.querySelector(`mat-progress-bar[aria-label="${TEXTE.benutzer.laden}"]`)).not.toBeNull();
    antwort.next([benutzer]);
    antwort.complete();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.textContent).toContain('Test Person');
    expect(element.querySelector('[data-test=listen-status]')).toBe(status);
    expect(status.textContent?.trim()).toBe(TEXTE.benutzer.seite(1));
    expect(
      [...element.querySelectorAll('[role=status]')].filter(
        (meldung) => meldung.textContent?.trim() === TEXTE.benutzer.seite(1),
      ),
    ).toHaveLength(1);
    expect(document.activeElement).toBe(suchfeld);
  });
});
