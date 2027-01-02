import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { BehaviorSubject, Subject, of, throwError } from 'rxjs';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { Ansicht, BenutzerAnsicht, BenutzerverwaltungService, SteuerunterlagenService, VerwaltungRolle } from '../../gemeinsam/api';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { BenutzerDetail } from './benutzer-detail';
import { BenutzerListe } from './benutzer-liste';
import { BenutzerStatusaktionen } from './benutzer-statusaktionen';

const PERSON: BenutzerAnsicht = JSON.parse(`{
  "id":"probe", "benutzername":"probe", "vorname":"Alex", "nachname":"Beispiel",
  "rollen":["MITARBEITER"], "status":"AKTIV", "totp":true, "google":false,
  "einladungOffenSeit":"2026-11-22T20:00:00Z"
}`);
const ROLLE: VerwaltungRolle = {
  code: 'mitarbeiter',
  beschreibung: 'Mitarbeiterin oder Mitarbeiter',
  rechte: [
    { aktion: 'A2', bezeichnung: 'Dokumente lesen', ergebnis: 'NUR_EIGENE', fussnoten: [{ zeichen: '1', text: 'Nur eigene Dokumente' }] },
    { aktion: 'A7', bezeichnung: 'Bestätigen', ergebnis: 'VERBOTEN', fussnoten: [] },
    { aktion: 'A21', bezeichnung: 'Benutzer ansehen', ergebnis: 'VERBOTEN', fussnoten: [] },
  ],
};
const anmeldung = {
  benutzer: vi.fn((): { id: string; name: string; mandant: string; rolle: 'inhaber' } | null => null),
  darf: vi.fn().mockReturnValue(false),
  fortsetzungEntnehmen: vi.fn((): string | null => null),
};

describe('Benutzerübersicht (Spec 06, Req 8.1, 8.3, 8.7)', () => {
  const service = {
    apiV1BenutzerGet: vi.fn(),
    apiV1BenutzerPost: vi.fn(),
    apiV1RollenGet: vi.fn(),
    apiV1BenutzerAntraegeGet: vi.fn(),
    apiV1BenutzerBenutzerIdGet: vi.fn(),
    apiV1BenutzerBenutzerIdRechteGet: vi.fn(),
  };
  const steuerService = {
    apiV1SteuerJahresfreigabenPost: vi.fn(),
    apiV1SteuerJahresfreigabenJahrTreuhaenderIdWiderrufenPost: vi.fn(),
  };
  let fixture: ComponentFixture<BenutzerListe>;
  let element: HTMLElement;

  async function starten(vorbereiten?: () => void): Promise<void> {
    service.apiV1BenutzerGet.mockReset().mockReturnValue(of([PERSON]));
    service.apiV1RollenGet.mockReset().mockReturnValue(of([ROLLE]));
    service.apiV1BenutzerAntraegeGet.mockReset().mockReturnValue(of([
      { id: 'antrag', art: 'INHABER_ROLLE', ziel: 'probe', beantragtVon: 'andere', gueltigBis: '2026-11-24T20:00:00Z' },
    ]));
    anmeldung.benutzer.mockReturnValue(null);
    anmeldung.darf.mockReset().mockReturnValue(false);
    vorbereiten?.();
    TestBed.configureTestingModule({
      imports: [BenutzerListe],
      providers: [
        provideRouter([]),
        { provide: BenutzerverwaltungService, useValue: service },
        { provide: SteuerunterlagenService, useValue: steuerService },
        { provide: AnmeldungService, useValue: anmeldung },
      ],
    });
    fixture = TestBed.createComponent(BenutzerListe);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  it('zeigt Benutzer, Status, Antrag und Rechte aus dem REST-Vertrag', async () => {
    await starten();
    expect(element.textContent).toContain('Alex Beispiel');
    expect(element.textContent).toContain('Mitarbeiter');
    expect(element.textContent).toContain('Aktiv');
    expect(element.textContent).toContain('Rolle Inhaber vergeben');
    expect(element.textContent).toContain('24.11.2026');
    expect(element.textContent).toContain('Nur eigene Dokumente');
    expect(element.textContent).toContain(TEXTE.benutzer.gruppen.lesen);
    expect(element.textContent).toContain(TEXTE.benutzer.gruppen.bestaetigen);
    expect(element.textContent).toContain(TEXTE.benutzer.gruppen.verwalten);
    expect(element.querySelector('a[href="/verwaltung/benutzer/probe"]')).not.toBeNull();
    expect([...element.querySelectorAll('h1, h2')]
      .filter((heading) => heading.textContent?.trim() === TEXTE.benutzer.titel)).toHaveLength(1);
    const rechte = [...element.querySelectorAll('app-benutzer-rechte tbody tr')];
    expect(rechte.find((zeile) => zeile.querySelector('th')?.textContent?.includes('Dokumente lesen'))
      ?.querySelectorAll('td')[0].textContent).toContain('Nur eigene');
    expect(rechte.find((zeile) => zeile.querySelector('th')?.textContent?.includes('Benutzer ansehen'))
      ?.querySelectorAll('td')[0].textContent).toContain('Nicht erlaubt');
  });

  it('zeigt die Jahresfreigabe als Bedingung für Steuerrechte', async () => {
    await starten(() => service.apiV1RollenGet.mockReturnValue(of([{
      ...ROLLE,
      rechte: [{ aktion: 'A32', bezeichnung: 'Steuerübersicht lesen',
        ergebnis: 'NUR_MIT_JAHRESFREIGABE', fussnoten: [] }],
    }])));
    const zeile = [...element.querySelectorAll('app-benutzer-rechte tbody tr')]
      .find((eintrag) => eintrag.querySelector('th')?.textContent?.includes('Steuerübersicht lesen'));
    expect(zeile?.querySelector('td')?.textContent).toContain('Nur mit Jahresfreigabe');
  });

  it('zeigt je Benutzer «Passkey eingerichtet» mit Anzahl, aber keine Gerätedaten (Req 10.6)', async () => {
    await starten(() => service.apiV1BenutzerGet.mockReturnValue(of([
      { ...PERSON, id: 'a', passkey: true, passkeyAnzahl: 2 },
      { ...PERSON, id: 'b', passkey: false, passkeyAnzahl: 0 },
      { ...PERSON, id: 'c', passkey: true, passkeyAnzahl: 1 },
    ])));
    const werte = [...element.querySelectorAll('[data-test=benutzer-liste] [data-test=passkey]')]
      .map((knoten) => knoten.textContent?.trim());
    expect(werte).toEqual(['Ja, 2 Passkeys', 'Nein', 'Ja, 1 Passkey']);
  });

  it('zeigt bei offenen Einladungen den letzten Versand und einen unbekannten Ablauf', async () => {
    await starten(() => service.apiV1BenutzerGet.mockReturnValue(of([
      { ...PERSON, status: 'EINGELADEN' },
      { ...PERSON, id: 'ohne-datum', status: 'EINGELADEN', einladungOffenSeit: undefined },
      { ...PERSON, id: 'aktiv', status: 'AKTIV' },
    ])));
    const karten = [...element.querySelectorAll('[data-test=benutzer-liste] li')];
    expect(karten[0].textContent).toContain('22.11.2026');
    expect(karten[0].textContent).toContain(TEXTE.benutzer.einladungOffenSeit);
    expect(karten[1].textContent).toContain(TEXTE.benutzer.unbekannt);
    expect(karten.slice(0, 2).map((karte) => karte.querySelector('[data-test=einladung-ablauf]')?.textContent?.trim()))
      .toEqual([TEXTE.benutzer.einladungAblaufUnbekannt, TEXTE.benutzer.einladungAblaufUnbekannt]);
    expect(karten[0].textContent?.match(/Ablauf nicht bekannt/g)).toHaveLength(1);
    expect(karten[2].querySelector('[data-test=einladung-ablauf]')).toBeNull();
  });

  it('zeigt für gespeicherte Ablaufgrenzen Datum und Status', async () => {
    await starten(() => service.apiV1BenutzerGet.mockReturnValue(of([
      { ...PERSON, id: 'abgelaufen', status: 'EINGELADEN', einladungGueltigBis: '2000-01-01T00:00:00Z' },
      { ...PERSON, id: 'gueltig', status: 'EINGELADEN', einladungGueltigBis: '2099-01-01T00:00:00Z' },
    ])));
    const karten = [...element.querySelectorAll('[data-test=benutzer-liste] li')];
    expect(karten.map((karte) => karte.querySelector('[data-test=einladung-ablauf]')?.textContent?.trim()))
      .toEqual([TEXTE.benutzer.einladungAbgelaufen, TEXTE.benutzer.einladungNichtAbgelaufen]);
    expect([...element.querySelectorAll('[data-test=benutzer-liste] time')])
      .toHaveLength(2);
  });

  it('filtert die Liste serverseitig nach Passkey ja oder nein und beginnt wieder bei Seite 1 (Req 10.6)', async () => {
    await starten();
    const filter = element.querySelector<HTMLSelectElement>('#benutzer-passkey-filter')!;
    expect([...filter.options].map((option) => option.textContent?.trim())).toEqual(
      [TEXTE.benutzer.passkeyFilterAlle, TEXTE.benutzer.passkeyFilterJa, TEXTE.benutzer.passkeyFilterNein]);
    filter.value = 'ja';
    filter.dispatchEvent(new Event('change'));
    expect(service.apiV1BenutzerGet).toHaveBeenLastCalledWith(50, 'ja', undefined, 0);
    filter.value = 'nein';
    filter.dispatchEvent(new Event('change'));
    expect(service.apiV1BenutzerGet).toHaveBeenLastCalledWith(50, 'nein', undefined, 0);
    filter.value = '';
    filter.dispatchEvent(new Event('change'));
    expect(service.apiV1BenutzerGet).toHaveBeenLastCalledWith(50, undefined, undefined, 0);
  });

  it('zeigt das Einladungsformular nur bei A22 und A23', async () => {
    await starten(() => anmeldung.darf.mockImplementation((aktion: string) => aktion === 'A22' || aktion === 'A23'));
    expect(element.querySelector('app-benutzer-einladen')).not.toBeNull();
  });

  it('zeigt unbekannte Rechte-Ergebnisse mit dem sicheren Fallbacktext', async () => {
    await starten(() => service.apiV1RollenGet.mockReturnValueOnce(of([JSON.parse(`{
      "code":"inhaber", "beschreibung":"Inhaberin oder Inhaber",
      "rechte":[{"aktion":"A21","bezeichnung":"Benutzer ansehen","ergebnis":"ZUKUENFTIG","fussnoten":[]}]
    }`)])));
    expect(element.textContent).toContain(TEXTE.benutzer.unbekannt);
    expect(element.textContent).not.toContain('ZUKUENFTIG');
  });

  it('verwirft eine veraltete Suchantwort und setzt die Seitennummer zurück', async () => {
    await starten();
    const alt = new Subject<BenutzerAnsicht[]>();
    service.apiV1BenutzerGet.mockReturnValueOnce(alt).mockReturnValueOnce(of([]));
    const input = element.querySelector<HTMLInputElement>('#benutzer-suche')!;
    const form = element.querySelector<HTMLFormElement>('form')!;
    input.value = 'alte Suche';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    input.value = 'neue Suche';
    form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
    alt.next([PERSON]);
    fixture.detectChanges();
    expect(service.apiV1BenutzerGet).toHaveBeenLastCalledWith(50, undefined, 'neue Suche', 0);
    expect(element.textContent).toContain(TEXTE.benutzer.keine);
    expect(element.querySelector('.leer')?.textContent).toContain(TEXTE.benutzer.keine);
    expect(element.textContent).not.toContain('Alex Beispiel');
  });

  it('zeigt einen Fehler getrennt von einer leeren Liste und erlaubt erneutes Laden', async () => {
    await starten();
    service.apiV1BenutzerGet.mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 503 })));
    element.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.httpFehler.server);
    expect(element.textContent).not.toContain(TEXTE.benutzer.keine);
    service.apiV1BenutzerGet.mockReturnValueOnce(of([PERSON]));
    element.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    fixture.detectChanges();
    expect(element.textContent).toContain('Alex Beispiel');
  });

  it('wiederholt nach einem Fehler die angeforderte Seite', async () => {
    await starten();
    service.apiV1BenutzerGet.mockReturnValueOnce(of(Array.from({ length: 50 }, (_, i) => ({ ...PERSON, id: `${i}` }))));
    element.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
    service.apiV1BenutzerGet.mockReturnValueOnce(throwError(() => new HttpErrorResponse({ status: 503 })));
    const weiter = [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.benutzer.weiter)!;
    weiter.click();
    fixture.detectChanges();
    service.apiV1BenutzerGet.mockReturnValueOnce(of([PERSON]));
    element.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    fixture.detectChanges();
    expect(service.apiV1BenutzerGet).toHaveBeenLastCalledWith(50, undefined, undefined, 1);
    expect(element.textContent).toContain('Seite 2');
    const vorher = [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.benutzer.vor)!;
    const weiterNachSeite2 = [...element.querySelectorAll<HTMLButtonElement>('button')]
      .find((button) => button.textContent?.trim() === TEXTE.benutzer.weiter)!;
    expect(vorher.disabled).toBe(false);
    expect(weiterNachSeite2.disabled).toBe(true);
    vorher.click();
    fixture.detectChanges();
    expect(service.apiV1BenutzerGet).toHaveBeenLastCalledWith(50, undefined, undefined, 0);
    expect(element.textContent).toContain('Seite 1');
  });

  it('leitet bei fehlendem Listenzugriff zu «Nicht gefunden» weiter', async () => {
    await starten();
    const router = TestBed.inject(Router);
    const navigieren = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    service.apiV1BenutzerGet.mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 403 })),
    );
    element.querySelector<HTMLFormElement>('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
    fixture.detectChanges();
    expect(navigieren).toHaveBeenCalledWith('/nicht-gefunden');
  });

  it('wiederholt das Laden der Anträge nach einem Fehler', async () => {
    await starten(() => service.apiV1BenutzerAntraegeGet.mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 503 })),
    ));
    const antraege = element.querySelector('section[aria-labelledby="antraege-titel"]')!;
    expect(antraege.querySelector('[role=alert]')?.textContent).toContain(TEXTE.httpFehler.server);
    service.apiV1BenutzerAntraegeGet.mockReturnValueOnce(of([]));
    antraege.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    fixture.detectChanges();
    expect(antraege.textContent).toContain(TEXTE.benutzer.keineAntraege);
  });

  it('wiederholt das Laden der Rollen nach einem Fehler', async () => {
    await starten(() => service.apiV1RollenGet.mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 503 })),
    ));
    const rollen = element.querySelector('section[aria-labelledby="rollen-titel"]')!;
    expect(rollen.querySelector('[role=alert]')?.textContent).toContain(TEXTE.httpFehler.server);
    service.apiV1RollenGet.mockReturnValueOnce(of([ROLLE]));
    rollen.querySelector<HTMLButtonElement>('[role=alert] button')!.click();
    fixture.detectChanges();
    expect(rollen.querySelector('[role=alert]')).toBeNull();
    expect(rollen.textContent).toContain(ROLLE.beschreibung);
  });

  it('zeigt Leerzustände für Anträge und Rollen mit dem globalen Baustein', async () => {
    await starten(() => {
      service.apiV1BenutzerAntraegeGet.mockReturnValueOnce(of([]));
      service.apiV1RollenGet.mockReturnValueOnce(of([]));
    });
    expect(element.querySelector('section[aria-labelledby="antraege-titel"] .leer')?.textContent)
      .toContain(TEXTE.benutzer.keineAntraege);
    expect(element.querySelector('section[aria-labelledby="rollen-titel"] .leer')?.textContent)
      .toContain(TEXTE.benutzer.keineRollen);
  });

  it('kündigt leere Anträge und Rollen aus bestehenden Livebereichen an', async () => {
    const antraege = new Subject<Ansicht[]>();
    const rollen = new Subject<VerwaltungRolle[]>();
    await starten(() => {
      service.apiV1BenutzerAntraegeGet.mockReturnValueOnce(antraege);
      service.apiV1RollenGet.mockReturnValueOnce(rollen);
    });

    const antraegeStatus = element.querySelector<HTMLElement>('[data-test=antraege-status]')!;
    const rollenStatus = element.querySelector<HTMLElement>('[data-test=rollen-status]')!;
    expect(antraegeStatus.getAttribute('role')).toBe('status');
    expect(antraegeStatus.getAttribute('aria-live')).toBe('polite');
    expect(antraegeStatus.textContent?.trim()).toBe(TEXTE.benutzer.antraegeLaden);
    expect(rollenStatus.getAttribute('role')).toBe('status');
    expect(rollenStatus.getAttribute('aria-live')).toBe('polite');
    expect(rollenStatus.textContent?.trim()).toBe(TEXTE.benutzer.rollenLaden);

    const suchfeld = element.querySelector<HTMLInputElement>('#benutzer-suche')!;
    suchfeld.focus();
    antraege.next([]);
    antraege.complete();
    rollen.next([]);
    rollen.complete();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-test=antraege-status]')).toBe(antraegeStatus);
    expect(antraegeStatus.textContent?.trim()).toBe(TEXTE.benutzer.keineAntraege);
    expect(element.querySelector('[data-test=rollen-status]')).toBe(rollenStatus);
    expect(rollenStatus.textContent?.trim()).toBe(TEXTE.benutzer.keineRollen);
    expect(
      [...element.querySelectorAll('[role=status]')].filter(
        (meldung) => meldung.textContent?.trim() === TEXTE.benutzer.keineAntraege,
      ),
    ).toHaveLength(1);
    expect(
      [...element.querySelectorAll('[role=status]')].filter(
        (meldung) => meldung.textContent?.trim() === TEXTE.benutzer.keineRollen,
      ),
    ).toHaveLength(1);
    expect(
      element.querySelector('section[aria-labelledby="antraege-titel"] .leer')?.getAttribute('aria-hidden'),
    ).toBe('true');
    expect(
      element.querySelector('section[aria-labelledby="rollen-titel"] .leer')?.getAttribute('aria-hidden'),
    ).toBe('true');
    expect(document.activeElement).toBe(suchfeld);
  });

  it('zeigt Fortschrittsbalken, solange Liste, Anträge und Rollen laden', async () => {
    await starten(() => {
      service.apiV1BenutzerGet.mockReturnValueOnce(new Subject<BenutzerAnsicht[]>());
      service.apiV1BenutzerAntraegeGet.mockReturnValueOnce(new Subject<Ansicht[]>());
      service.apiV1RollenGet.mockReturnValueOnce(new Subject<VerwaltungRolle[]>());
    });
    expect(element.querySelectorAll('mat-progress-bar')).toHaveLength(3);
  });
});

describe('Benutzerdetail (Spec 06, Req 8.7)', () => {
  const service = {
    apiV1BenutzerBenutzerIdGet: vi.fn(),
    apiV1BenutzerBenutzerIdRechteGet: vi.fn(),
    apiV1RollenGet: vi.fn(),
  };
  const parameter = new BehaviorSubject(convertToParamMap({ id: 'probe' }));

  async function starten(person: BenutzerAnsicht = PERSON, vorbereiten?: () => void) {
    service.apiV1BenutzerBenutzerIdGet.mockReset().mockReturnValue(of(person));
    service.apiV1BenutzerBenutzerIdRechteGet.mockReset().mockReturnValue(of(ROLLE));
    service.apiV1RollenGet.mockReset().mockReturnValue(of([ROLLE]));
    anmeldung.benutzer.mockReturnValue(null);
    anmeldung.darf.mockReset().mockReturnValue(false);
    vorbereiten?.();
    parameter.next(convertToParamMap({ id: 'probe' }));
    TestBed.configureTestingModule({
      imports: [BenutzerDetail],
      providers: [
        provideRouter([]),
        { provide: BenutzerverwaltungService, useValue: service },
        { provide: AnmeldungService, useValue: anmeldung },
        { provide: ActivatedRoute, useValue: { paramMap: parameter } },
      ],
    });
    const fixture = TestBed.createComponent(BenutzerDetail);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('zeigt Rechte, Anmeldeverfahren und den Hinweis auf separat verwaltete API-Tokens', async () => {
    const fixture = await starten();
    const element = fixture.nativeElement as HTMLElement;
    expect(service.apiV1BenutzerBenutzerIdRechteGet).toHaveBeenCalledWith('probe');
    expect(element.textContent).toContain('Nur eigene Dokumente');
    expect(element.textContent).toContain(TEXTE.benutzer.apiTokenHinweis);
    expect(element.querySelector('a[href="/verwaltung/api-tokens"]')).not.toBeNull();
  });

  it('stellt Rechte je Gruppe als semantische Tabelle mit Text-Ergebnissen und Fussnoten dar', async () => {
    const element = (await starten()).nativeElement as HTMLElement;
    const tabellen = [...element.querySelectorAll('app-benutzer-rechte table')];
    expect(tabellen).toHaveLength(3);

    for (const tabelle of tabellen) {
      expect(tabelle.querySelector('caption')?.textContent?.trim()).not.toBe('');
      expect([...tabelle.querySelectorAll('thead th')].map((kopf) => ({
        text: kopf.textContent?.trim(),
        scope: kopf.getAttribute('scope'),
      }))).toEqual([
        { text: TEXTE.benutzer.tabellenkoepfe.recht, scope: 'col' },
        { text: TEXTE.benutzer.tabellenkoepfe.ergebnis, scope: 'col' },
        { text: TEXTE.benutzer.tabellenkoepfe.hinweis, scope: 'col' },
      ]);
    }

    const leserecht = tabellen[0].querySelector('tbody tr')!;
    expect(leserecht.querySelector('th[scope="row"]')?.textContent).toContain('Dokumente lesen');
    expect(leserecht.querySelector('td')?.textContent).toContain('Nur eigene');
    expect(leserecht.querySelectorAll('td')[1].textContent).toContain('Nur eigene Dokumente');
  });

  it('zeigt den letzten Einladungsversand und einen unbekannten Ablauf im Detail', async () => {
    const element = (await starten({ ...PERSON, status: 'EINGELADEN' })).nativeElement as HTMLElement;
    expect(element.textContent).toContain('22.11.2026');
    expect(element.textContent).toContain(TEXTE.benutzer.einladungOffenSeit);
    expect(element.querySelector('[data-test=einladung-ablauf]')?.textContent?.trim())
      .toBe(TEXTE.benutzer.einladungAblaufUnbekannt);
  });

  it('zeigt den gespeicherten Ablauf im Detail als abgelaufen', async () => {
    const person: BenutzerAnsicht = {
      ...PERSON, status: 'EINGELADEN', einladungGueltigBis: '2000-01-01T00:00:00Z',
    };
    const element = (await starten(person)).nativeElement as HTMLElement;
    expect(element.querySelector('time')?.getAttribute('datetime')).toBe(person.einladungGueltigBis);
    expect(element.querySelector('[data-test=einladung-ablauf]')?.textContent?.trim())
      .toBe(TEXTE.benutzer.einladungAbgelaufen);
  });

  it('zeigt im Detail «Passkey eingerichtet» mit Anzahl oder Nein, ohne Gerätedaten (Req 10.6)', async () => {
    const mit = (await starten({ ...PERSON, passkey: true, passkeyAnzahl: 2 })).nativeElement as HTMLElement;
    expect(mit.querySelector('[data-test=passkey]')?.textContent?.trim()).toBe('Ja, 2 Passkeys');
    expect(mit.textContent).toContain(TEXTE.benutzer.passkey);
    TestBed.resetTestingModule();
    const ohne = (await starten({ ...PERSON, passkey: false, passkeyAnzahl: 0 })).nativeElement as HTMLElement;
    expect(ohne.querySelector('[data-test=passkey]')?.textContent?.trim()).toBe('Nein');
    TestBed.resetTestingModule();
    const unbekannt = (await starten()).nativeElement as HTMLElement;
    expect(unbekannt.querySelector('[data-test=passkey]')?.textContent?.trim()).toBe(TEXTE.benutzer.unbekannt);
  });

  it('bindet Profil-, Status- und Rollenaktionen nur mit den passenden Rechten ein', async () => {
    const fixture = await starten(PERSON, () => {
      anmeldung.benutzer.mockReturnValue({ id: 'inhaber', name: 'Inhaberin', mandant: 'urinet', rolle: 'inhaber' });
      anmeldung.darf.mockReturnValue(true);
    });
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('app-benutzer-profil')).not.toBeNull();
    expect(element.querySelector('app-benutzer-statusaktionen')).not.toBeNull();
    expect(element.querySelector('app-benutzer-rollenaktion')).not.toBeNull();
    expect(service.apiV1RollenGet).toHaveBeenCalledOnce();
  });

  it('zeigt bei veralteter Ansicht einen Hinweis und lädt die Angaben neu (Req 3.19)', async () => {
    const fixture = await starten(PERSON, () => anmeldung.darf.mockReturnValue(true));
    const abfragen = service.apiV1BenutzerBenutzerIdGet.mock.calls.length;
    fixture.debugElement.query(By.directive(BenutzerStatusaktionen)).componentInstance.veraltet.emit();
    fixture.detectChanges();
    expect(service.apiV1BenutzerBenutzerIdGet).toHaveBeenCalledTimes(abfragen + 1);
    expect(fixture.nativeElement.querySelector('[data-test=veraltet]')?.textContent)
      .toContain(TEXTE.benutzerStatusaktionen.veraltet);

    fixture.debugElement.query(By.directive(BenutzerStatusaktionen))
      .componentInstance.veraltetZuruecksetzen.emit();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('[data-test=veraltet]')).toBeNull();
  });

  it('fragt bei Rollenkonflikt keine falschen Rechte ab', async () => {
    const fixture = await starten({ ...PERSON, rollenkonflikt: true });
    expect(service.apiV1BenutzerBenutzerIdRechteGet).not.toHaveBeenCalled();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain(TEXTE.benutzer.rollenkonflikt);
  });

  it('verwirft das vorherige Detail und zeigt bei 404 die Nicht-gefunden-Seite', async () => {
    const fixture = await starten();
    const router = TestBed.inject(Router);
    const navigieren = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    service.apiV1BenutzerBenutzerIdGet.mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 404 })),
    );
    parameter.next(convertToParamMap({ id: 'fremd' }));
    fixture.detectChanges();
    expect(navigieren).toHaveBeenCalledWith('/nicht-gefunden');
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Alex Beispiel');
  });

  it('verwirft ausstehende Detail- und Rechteanfragen beim Benutzerwechsel', async () => {
    const alteRechte = new Subject<VerwaltungRolle>();
    const altePerson = new Subject<BenutzerAnsicht>();
    const fixture = await starten(PERSON, () => {
      service.apiV1BenutzerBenutzerIdRechteGet.mockReturnValueOnce(alteRechte);
    });
    service.apiV1BenutzerBenutzerIdGet.mockReturnValueOnce(altePerson);
    parameter.next(convertToParamMap({ id: 'zweite' }));
    expect(alteRechte.observed).toBe(false);
    expect(altePerson.observed).toBe(true);

    service.apiV1BenutzerBenutzerIdGet.mockReturnValueOnce(of({ ...PERSON, id: 'dritte', vorname: 'Robin' }));
    parameter.next(convertToParamMap({ id: 'dritte' }));
    expect(altePerson.observed).toBe(false);
    altePerson.next({ ...PERSON, id: 'zweite', vorname: 'Veraltet' });
    alteRechte.next(ROLLE);
    fixture.detectChanges();
    expect(service.apiV1BenutzerBenutzerIdRechteGet).toHaveBeenLastCalledWith('dritte');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Robin Beispiel');
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Veraltet');
  });

  it('zeigt einen Rechtefehler getrennt vom Benutzerdetail und erlaubt erneutes Laden', async () => {
    const fixture = await starten(PERSON, () => service.apiV1BenutzerBenutzerIdRechteGet.mockReturnValueOnce(
      throwError(() => new HttpErrorResponse({ status: 503 })),
    ));
    const element = fixture.nativeElement as HTMLElement;
    const warnung = element.querySelector('[role=alert]')!;
    expect(warnung.textContent).toContain(TEXTE.httpFehler.server);
    expect(element.textContent).toContain('Alex Beispiel');
    service.apiV1BenutzerBenutzerIdRechteGet.mockReturnValueOnce(of(ROLLE));
    warnung.querySelector<HTMLButtonElement>('button')!.click();
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')).toBeNull();
    expect(element.textContent).toContain('Nur eigene Dokumente');
  });
});
