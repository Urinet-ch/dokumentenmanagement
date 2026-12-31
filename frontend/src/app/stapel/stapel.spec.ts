import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideApi } from '../gemeinsam/api';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { Rolle, darf } from '../gemeinsam/anmeldung/rechte';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { Stapel } from './stapel';

describe('Stapel', () => {
  let fixture: ComponentFixture<Stapel>;
  let element: HTMLElement;
  let http: HttpTestingController;
  let rolle: Rolle;

  beforeEach(() => {
    rolle = 'treuhaender';
    TestBed.configureTestingModule({
      imports: [Stapel],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideApi(''),
        {
          provide: AnmeldungService,
          useValue: { darf: (aktion: Parameters<typeof darf>[1]) => darf(rolle, aktion) },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    fixture?.destroy();
    http.verify();
  });

  async function detailLaden(): Promise<void> {
    fixture = TestBed.createComponent(Stapel);
    fixture.componentRef.setInput('id', 'stapel-1');
    fixture.detectChanges();
    element = fixture.nativeElement as HTMLElement;
    http.expectOne('/api/v1/stapel').flush([]);
    http.expectOne('/api/v1/stapel/stapel-1').flush({
      stapel: { id: 'stapel-1', status: 'ANGEHALTEN', seiten: 2, dokumente: 1 },
      seiten: [
        { nummer: 1, typ: 'INHALT', knappLeer: true },
        { nummer: 2, typ: 'LEER', knappLeer: false },
      ],
      meldungen: [
        { code: 'SEITE_KNAPP_LEER', seite: 1 },
        { code: 'SEITENINHALT_MIT_CODE', seite: 2 },
      ],
      dokumente: [{ id: 'dokument-1', von: 1, bis: 2 }],
    });
    const urlApi = URL as typeof URL & { createObjectURL: (obj: Blob) => string };
    vi.spyOn(urlApi, 'createObjectURL').mockReturnValue('blob:stapel-vorschau');
    http.expectOne('/api/v1/stapel/stapel-1/seiten/1/vorschau').flush(new Blob(['bild']));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('zeigt Laden, Berechtigungsfehler, Wiederholen und danach den Leerzustand', async () => {
    fixture = TestBed.createComponent(Stapel);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.stapel.laden);

    http.expectOne('/api/v1/stapel').flush(null, { status: 403, statusText: 'Forbidden' });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('[data-test=fehler-liste]')?.textContent).toContain(
      TEXTE.httpFehler.keinZugriff,
    );

    element.querySelector<HTMLButtonElement>('[data-test=fehler-liste] button')!.click();
    http.expectOne('/api/v1/stapel').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('.liste .leer')?.textContent).toContain(TEXTE.stapel.leer);
  });

  it('verwirft eine verspätete Antwort der alten Stapelliste', async () => {
    fixture = TestBed.createComponent(Stapel);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    const alt = http.expectOne('/api/v1/stapel');

    element.querySelector<HTMLButtonElement>('.seitenkopf button')!.click();
    fixture.detectChanges();
    const neu = http.expectOne('/api/v1/stapel');
    neu.flush([{ id: 'stapel-neu', status: 'ANGEHALTEN' }]);
    await fixture.whenStable();
    fixture.detectChanges();

    alt.flush([{ id: 'stapel-alt', status: 'ANGEHALTEN' }]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.textContent).toContain('stapel-neu');
    expect(element.textContent).not.toContain('stapel-alt');
  });

  it('markiert knapp leere Seiten und zeigt die Vorschau, ohne Bearbeitungsaktionen für Treuhänder', async () => {
    await detailLaden();
    expect(element.querySelector('[data-test=stapel-meldungen]')?.textContent).toContain('Seite 1');
    expect(element.querySelector('[data-test=stapel-meldungen]')?.textContent).toContain(
      'Die Seite mit Trennblatt-Code enthält weiteren Inhalt und wurde als Inhaltsseite übernommen. (Seite 2)',
    );
    expect(element.querySelectorAll('.pille.warnung').length).toBeGreaterThan(0);
    expect(element.querySelector('[data-test=seitenvorschau]')?.getAttribute('src')).toBe(
      'blob:stapel-vorschau',
    );
    expect(element.querySelector('[data-test=neu-analysieren]')).toBeNull();
    expect(element.querySelector('[data-test=als-ein-dokument]')).toBeNull();
  });

  it('lädt das bereits angemeldet geladene Stapelprotokoll als JSON herunter', async () => {
    await detailLaden();
    const createObjectURL = vi.mocked(URL.createObjectURL);
    createObjectURL.mockClear();
    let dateiname = '';
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      dateiname = this.download;
    });

    element.querySelector<HTMLButtonElement>('[data-test=protokoll-herunterladen]')!.click();

    expect(dateiname).toBe('stapelprotokoll.json');
    expect(createObjectURL).toHaveBeenCalledOnce();
    const heruntergeladen = createObjectURL.mock.calls[0][0];
    expect(heruntergeladen).toBeInstanceOf(Blob);
    if (!(heruntergeladen instanceof Blob))
      throw new Error('Der Download muss eine JSON-Datei sein.');
    const json = await heruntergeladen.text();
    expect(JSON.parse(json)).toMatchObject({
      stapel: { id: 'stapel-1', status: 'ANGEHALTEN' },
      meldungen: [
        { code: 'SEITE_KNAPP_LEER', seite: 1 },
        { code: 'SEITENINHALT_MIT_CODE', seite: 2 },
      ],
    });
  });

  it('lädt Protokoll und Vorschau neu, wenn sich die Stapel-ID ändert', async () => {
    await detailLaden();

    fixture.componentRef.setInput('id', 'stapel-2');
    fixture.detectChanges();

    http.expectOne('/api/v1/stapel').flush([]);
    http.expectOne('/api/v1/stapel/stapel-2').flush({
      stapel: { id: 'stapel-2', status: 'ANGEHALTEN', seiten: 1, dokumente: 1 },
      seiten: [{ nummer: 1, typ: 'INHALT', knappLeer: false }],
      meldungen: [],
      dokumente: [{ id: 'dokument-2', von: 1, bis: 1 }],
    });
    http.expectOne('/api/v1/stapel/stapel-2/seiten/1/vorschau').flush(new Blob(['neues bild']));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('.dokumente')?.textContent).toContain('dokument-2');
  });

  it('erlaubt das Überspringen einer fehlerhaften Vorschauseite', async () => {
    await detailLaden();
    element.querySelector<HTMLButtonElement>('.seitensteuerung button:last-child')!.click();
    http.expectOne('/api/v1/stapel/stapel-1/seiten/2/vorschau').error(new ProgressEvent('error'));
    await fixture.whenStable();
    fixture.detectChanges();

    const vorherigeSeite = element.querySelector<HTMLButtonElement>(
      '.seitensteuerung button:first-child',
    )!;
    expect(vorherigeSeite.getAttribute('aria-disabled')).toBe('false');
    vorherigeSeite.click();
    http.expectOne('/api/v1/stapel/stapel-1/seiten/1/vorschau').flush(new Blob(['erste Seite']));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-test=seitenvorschau]')?.getAttribute('alt')).toBe(
      'Vorschau von Seite 1',
    );
  });

  it('behält den Tastaturfokus auf aria-deaktivierter Vorschau-Navigation', async () => {
    await detailLaden();
    const vorherigeSeite = element.querySelector<HTMLButtonElement>(
      '.seitensteuerung button:first-child',
    )!;
    expect(vorherigeSeite.getAttribute('aria-disabled')).toBe('true');
    expect(vorherigeSeite.disabled).toBe(false);
    vorherigeSeite.focus();
    vorherigeSeite.click();
    http.expectNone('/api/v1/stapel/stapel-1/seiten/0/vorschau');
    expect(document.activeElement).toBe(vorherigeSeite);
  });

  it('stellt die A26-Aktionen dem Inhaber für angehaltene Stapel bereit', async () => {
    rolle = 'inhaber';
    await detailLaden();
    const aktion = element.querySelector<HTMLButtonElement>('[data-test=als-ein-dokument]')!;
    aktion.click();
    http
      .expectOne({
        method: 'POST',
        url: '/api/v1/stapel/stapel-1/als-ein-dokument',
      })
      .flush(null);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('[role=status]')?.textContent).toContain('Auftrag');
    expect(aktion.disabled).toBe(true);
  });

  it('verwirft eine verspätete Aktionsantwort nach einem Stapel-ID-Wechsel', async () => {
    rolle = 'inhaber';
    await detailLaden();
    element.querySelector<HTMLButtonElement>('[data-test=als-ein-dokument]')!.click();
    const aktion = http.expectOne({
      method: 'POST',
      url: '/api/v1/stapel/stapel-1/als-ein-dokument',
    });

    fixture.componentRef.setInput('id', 'stapel-2');
    fixture.detectChanges();
    http.expectOne('/api/v1/stapel').flush([]);
    http.expectOne('/api/v1/stapel/stapel-2').flush({
      stapel: { id: 'stapel-2', status: 'ANGEHALTEN', seiten: 1, dokumente: 1 },
      seiten: [{ nummer: 1, typ: 'INHALT', knappLeer: false }],
      meldungen: [],
      dokumente: [{ id: 'dokument-2', von: 1, bis: 1 }],
    });
    http.expectOne('/api/v1/stapel/stapel-2/seiten/1/vorschau').flush(new Blob(['neues Bild']));
    aktion.flush(null);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=status]')?.textContent).toBe('');
    expect(element.querySelector<HTMLButtonElement>('[data-test=als-ein-dokument]')?.disabled).toBe(
      false,
    );
  });

  it('lässt einen Stapelauftrag nach dem Verlassen der Ansicht fertig laufen', async () => {
    rolle = 'inhaber';
    await detailLaden();
    element.querySelector<HTMLButtonElement>('[data-test=als-ein-dokument]')!.click();
    const aktion = http.expectOne({
      method: 'POST',
      url: '/api/v1/stapel/stapel-1/als-ein-dokument',
    });

    fixture.destroy();
    expect(aktion.cancelled).toBe(false);
    fixture = TestBed.createComponent(Stapel);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    http.expectOne('/api/v1/stapel').flush([]);
    aktion.flush(null);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=status]')?.textContent).toBe('');
  });
});
