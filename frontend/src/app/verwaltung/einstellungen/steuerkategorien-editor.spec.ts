import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SteuerkategorienEditor } from './steuerkategorien-editor';

describe('SteuerkategorienEditor', () => {
  const datei = {
    format: 1,
    basisVersion: 3,
    einstellungen: { branding: { name: 'Urinet' } },
    steuer: {
      mandantenart: 'FIRMA',
      funktionAktiv: true,
      kategorien: [{
        code: 'FIRMA_AUFWAND',
        name: 'Aufwand',
        beschreibung: 'Betrieblicher Aufwand',
        bereich: 'FIRMA',
        status: 'AKTIV',
        mindestVertraulichkeit: 'INTERN',
        besondersSchuetzenswert: false,
        reihenfolge: 10,
      }, {
        code: 'FIRMA_LOHN',
        name: 'Löhne',
        beschreibung: 'Lohndaten',
        bereich: 'FIRMA',
        status: 'GESPERRT_SCHUTZ_33_3',
        mindestVertraulichkeit: 'PERSONAL',
        besondersSchuetzenswert: true,
        reihenfolge: 20,
      }],
    },
  };

  let http: HttpTestingController;

  function starten() {
    TestBed.configureTestingModule({
      imports: [SteuerkategorienEditor],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(SteuerkategorienEditor);
    fixture.detectChanges();
    http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/konfiguration').flush(datei);
    fixture.detectChanges();
    return fixture;
  }

  afterEach(() => http?.verify());

  it('zeigt Kategorien und lässt die besonders schützenswerte Kategorie gesperrt', () => {
    const element = starten().nativeElement as HTMLElement;
    expect(element.textContent).toContain('FIRMA_AUFWAND');
    expect(element.textContent).toContain('FIRMA_LOHN');
    expect(element.textContent).toContain('bis zur Umsetzung des Schutzes in Aufgabe 33.3 gesperrt');
    const gesperrteAuswahl = element.querySelectorAll('article.kategorie')[1].querySelectorAll('select');
    expect([...gesperrteAuswahl].some((auswahl) =>
      [...auswahl.options].some((option) => option.value === 'AKTIV'))).toBe(false);
  });

  it('speichert Änderungen als neue versionierte Mandantenkonfiguration', () => {
    const fixture = starten();
    const element = fixture.nativeElement as HTMLElement;
    const name = element.querySelector<HTMLInputElement>('article.kategorie input')!;
    name.value = 'Betrieblicher Aufwand';
    name.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    const speichern = [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes('Steuerkonfiguration speichern'))!;
    expect(speichern.disabled).toBe(false);
    speichern.click();

    const anfrage = http.expectOne('/api/v1/konfiguration');
    expect(anfrage.request.method).toBe('PUT');
    expect(anfrage.request.headers.get('X-Aenderungsgrund')).toBe('Steuerkategorien in der App angepasst');
    expect(anfrage.request.body.basisVersion).toBe(3);
    expect(anfrage.request.body.einstellungen).toEqual(datei.einstellungen);
    expect(anfrage.request.body.steuer.kategorien[0].name).toBe('Betrieblicher Aufwand');
    anfrage.flush({ version: 4, geaendert: true, aenderungen: [] });
    fixture.detectChanges();
    expect(element.querySelector('[role=status]')?.textContent).toContain('wurde gespeichert');
  });

  it('lässt die Konfigurationsänderung nach dem Verlassen fertig speichern', () => {
    const fixture = starten();
    const element = fixture.nativeElement as HTMLElement;
    const name = element.querySelector<HTMLInputElement>('article.kategorie input')!;
    name.value = 'Betrieblicher Aufwand';
    name.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes('Steuerkonfiguration speichern'))!.click();
    const anfrage = http.expectOne('/api/v1/konfiguration');

    fixture.destroy();
    expect(anfrage.cancelled).toBe(false);
    anfrage.flush({ version: 4, geaendert: true, aenderungen: [] });
    http.expectNone('/api/v1/konfiguration');
  });

  it('nimmt neu gesetzten Schutz vor dem Speichern zurück, aber nicht gespeicherten Schutz', () => {
    const fixture = starten();
    const element = fixture.nativeElement as HTMLElement;
    const artikel = element.querySelectorAll('article.kategorie');
    const schutz = artikel[0].querySelector<HTMLInputElement>('input[type=checkbox]')!;
    const gespeichert = artikel[1].querySelector<HTMLInputElement>('input[type=checkbox]')!;
    expect(gespeichert.checked).toBe(true);
    expect(gespeichert.disabled).toBe(true);

    schutz.click();
    fixture.detectChanges();
    expect(schutz.checked).toBe(true);
    expect(schutz.disabled).toBe(false);
    expect(artikel[0].textContent).toContain('bis zur Umsetzung des Schutzes');
    schutz.click();
    fixture.detectChanges();
    const status = [...artikel[0].querySelectorAll('select')]
      .find((auswahl) => [...auswahl.options].some((option) => option.value === 'AKTIV'))!;
    expect(status.value).toBe('AKTIV');

    element.querySelector<HTMLInputElement>('section.karte input[type=checkbox]')!.click();
    schutz.click();
    fixture.detectChanges();
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent?.includes('Steuerkonfiguration speichern'))!.click();
    const anfrage = http.expectOne('/api/v1/konfiguration');
    expect(anfrage.request.body.steuer.kategorien[0].besondersSchuetzenswert).toBe(true);
    anfrage.flush({ version: 4, geaendert: true, aenderungen: [] });
    fixture.detectChanges();
    expect(schutz.disabled).toBe(true);
  });

  it('setzt eine neu hinzugefügte geschützte Kategorie beim Zurücknehmen auf inaktiv', () => {
    const fixture = starten();
    const element = fixture.nativeElement as HTMLElement;
    const formular = [...element.querySelectorAll('section.karte')]
      .find((abschnitt) => abschnitt.querySelector('h3')?.textContent?.includes('Kategorie hinzufügen'))!;
    const eingaben = formular.querySelectorAll<HTMLInputElement>('input:not([type=checkbox])');
    eingaben[0].value = 'NEU_TEST';
    eingaben[0].dispatchEvent(new Event('input'));
    eingaben[1].value = 'Neue Kategorie';
    eingaben[1].dispatchEvent(new Event('input'));
    formular.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    formular.querySelector<HTMLButtonElement>('button')!.click();
    fixture.detectChanges();

    const kategorie = [...element.querySelectorAll('article.kategorie')]
      .find((artikel) => artikel.querySelector('h3')?.textContent?.includes('NEU_TEST'))!;
    kategorie.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    const status = [...kategorie.querySelectorAll('select')]
      .find((auswahl) => [...auswahl.options].some((option) => option.value === 'INAKTIV'))!;
    expect(status.value).toBe('INAKTIV');
  });
});
