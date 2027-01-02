import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Observable, of, Subject, throwError } from 'rxjs';
import { ApiToken, APITokensService } from '../../gemeinsam/api';
import { AnmeldungService } from '../../gemeinsam/anmeldung/anmeldung.service';
import { TEXTE } from '../../gemeinsam/texte.de-CH';
import { ApiTokens } from './api-tokens';

const TOKEN: ApiToken = {
  id: 'a1b2c3d4e5f6',
  name: 'Rechnungsgenerator',
  scope: 'generator',
  aktiv: true,
  erstellt: '2026-11-13T08:00:00Z',
  zuletzt: null,
};

describe('API-Token-Übersicht', () => {
  let fixture: ComponentFixture<ApiTokens>;
  let element: HTMLElement;
  const service = {
    apiV1ApiTokensGet: vi.fn(),
    apiV1ApiTokensPost: vi.fn(),
    apiV1ApiTokensTokenIdDelete: vi.fn(),
    apiV1ApiTokensTokenIdGueltigBisPut: vi.fn(),
    apiV1ApiTokensTokenIdGueltigBisDelete: vi.fn(),
  };
  const anmeldung = {
    fortsetzungEntnehmen: vi.fn(),
    benutzer: vi.fn(() => ({ id: 'probe', mandant: 'probe' })),
    anmelden: vi.fn<(ziel: string, neu: boolean, fortsetzung: string, acr: string) => Promise<void>>()
      .mockResolvedValue(undefined),
  };

  async function starten(
    tokens: ApiToken[] = [TOKEN],
    antwort: Observable<ApiToken[]> = of(tokens),
    fortsetzung: string | null = null,
  ) {
    service.apiV1ApiTokensGet.mockReset().mockReturnValue(antwort);
    service.apiV1ApiTokensPost.mockReset().mockReturnValue(of({ token: 'synthetisches-geheimnis' }));
    service.apiV1ApiTokensTokenIdDelete.mockReset().mockReturnValue(of(undefined));
    service.apiV1ApiTokensTokenIdGueltigBisPut.mockReset().mockReturnValue(of(undefined));
    service.apiV1ApiTokensTokenIdGueltigBisDelete.mockReset().mockReturnValue(of(undefined));
    anmeldung.fortsetzungEntnehmen.mockReset().mockReturnValue(fortsetzung);
    anmeldung.anmelden.mockClear();
    TestBed.configureTestingModule({
      imports: [ApiTokens],
      providers: [{ provide: APITokensService, useValue: service }, { provide: AnmeldungService, useValue: anmeldung }],
    });
    fixture = TestBed.createComponent(ApiTokens);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function zeile(name = TOKEN.name!): HTMLElement {
    return [...element.querySelectorAll<HTMLElement>('[data-test=token]')].find(
      (eintrag) => eintrag.querySelector('bdi')?.textContent === name,
    )!;
  }

  function knopf(eintrag: HTMLElement, text: string): HTMLButtonElement {
    return [...eintrag.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => b.textContent?.trim() === text,
    )!;
  }

  async function aktion(text: string): Promise<void> {
    knopf(zeile(), TEXTE.apiTokens.spalteAktionen).click();
    fixture.detectChanges();
    await fixture.whenStable();
    const eintrag = [...document.querySelectorAll<HTMLButtonElement>('[role=menuitem]')]
      .find((button) => button.textContent?.trim() === text);
    expect(eintrag).toBeDefined();
    eintrag!.click();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('zeigt Token ohne Geheimnis, isoliert den Namen und meldet ungenutzte Tokens', async () => {
    await starten([{ ...TOKEN, name: '<img src=x>' }]);
    expect(zeile('<img src=x>').querySelector('bdi')?.textContent).toBe('<img src=x>');
    expect(element.querySelector('img')).toBeNull();
    expect(zeile('<img src=x>').textContent).toContain(TEXTE.apiTokens.nieGenutzt);
    expect(element.textContent).not.toContain('ua_');
  });

  it('zeigt einen eigenen Hinweis bei leerer Liste', async () => {
    await starten([]);
    expect(element.textContent).toContain(TEXTE.apiTokens.keine);
    expect(element.querySelector('[data-test=token]')).toBeNull();
    expect(element.querySelector('[data-test=listen-status]')?.textContent?.trim()).toBe(
      TEXTE.apiTokens.keine,
    );
  });

  it('kündigt Laden und Fehler an', async () => {
    const antwort = new Subject<ApiToken[]>();
    await starten([], antwort);
    const status = element.querySelector<HTMLElement>('[data-test=listen-status]')!;
    expect(status.getAttribute('role')).toBe('status');
    expect(status.getAttribute('aria-live')).toBe('polite');
    expect(
      status.textContent?.includes(TEXTE.apiTokens.laden),
    ).toBe(true);
    const ausstellen = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (button) => button.textContent?.trim() === TEXTE.apiTokens.tokenAusstellen,
    )!;
    ausstellen.focus();

    antwort.error(new HttpErrorResponse({ status: 503 }));
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(TEXTE.apiTokens.fehlerLaden);
    expect(element.querySelector('[data-test=listen-status]')).toBe(status);
    expect(status.textContent?.trim()).toBe('');
    expect(document.activeElement).toBe(ausstellen);
  });

  it('kündigt Laden und leeres Ergebnis je einmal im selben Livebereich an', async () => {
    const antwort = new Subject<ApiToken[]>();
    await starten([], antwort);
    const status = element.querySelector<HTMLElement>('[data-test=listen-status]')!;
    expect(status.getAttribute('role')).toBe('status');
    expect(status.getAttribute('aria-live')).toBe('polite');
    const ausstellen = [...element.querySelectorAll<HTMLButtonElement>('button')].find(
      (button) => button.textContent?.trim() === TEXTE.apiTokens.tokenAusstellen,
    )!;
    ausstellen.focus();

    expect(status.textContent?.trim()).toBe(TEXTE.apiTokens.laden);
    expect(
      [...element.querySelectorAll('[role=status]')].filter(
        (meldung) => meldung.textContent?.trim() === TEXTE.apiTokens.laden,
      ),
    ).toHaveLength(1);

    antwort.next([]);
    antwort.complete();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-test=listen-status]')).toBe(status);
    expect(status.textContent?.trim()).toBe(TEXTE.apiTokens.keine);
    expect(
      [...element.querySelectorAll('[role=status]')].filter(
        (meldung) => meldung.textContent?.trim() === TEXTE.apiTokens.keine,
      ),
    ).toHaveLength(1);
    expect(document.activeElement).toBe(ausstellen);
  });

  it('bricht das Laden der Tokenliste beim Verlassen der Seite ab', async () => {
    const antwort = new Subject<ApiToken[]>();
    await starten([], antwort);
    expect(antwort.observed).toBe(true);

    fixture.destroy();

    expect(antwort.observed).toBe(false);
  });

  it('schickt einen Widerruf auch nach dem Verlassen der Seite fertig', async () => {
    await starten([TOKEN]);
    const ausstehend = new Subject<void>();
    service.apiV1ApiTokensTokenIdDelete.mockReturnValue(ausstehend);
    await aktion(TEXTE.apiTokens.widerrufen);
    fixture.detectChanges();
    knopf(zeile(), TEXTE.apiTokens.widerrufBestaetigen).click();
    expect(ausstehend.observed).toBe(true);

    fixture.destroy();

    expect(ausstehend.observed).toBe(true);
  });

  it('übernimmt nach erneutem Laden keine verspätete alte Tokenliste', async () => {
    const veraltet = new Subject<ApiToken[]>();
    await starten([], veraltet);
    service.apiV1ApiTokensGet.mockReturnValueOnce(of([TOKEN]));

    knopf(element, TEXTE.apiTokens.tokenAusstellen).click();
    fixture.detectChanges();
    const name = element.querySelector<HTMLInputElement>('#neuer-name')!;
    const datum = element.querySelector<HTMLInputElement>('#neuer-ablauf')!;
    name.value = 'Probe';
    name.dispatchEvent(new Event('input'));
    datum.value = datum.min;
    datum.dispatchEvent(new Event('input'));
    element.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    knopf(element, TEXTE.apiTokens.leseTokenAusstellen).click();
    await fixture.whenStable();

    expect(zeile()).not.toBeNull();
    veraltet.next([{ ...TOKEN, id: 'alt', name: 'Veraltete Liste' }]);
    fixture.detectChanges();
    expect(element.textContent).not.toContain('Veraltete Liste');
    expect(zeile().querySelector('bdi')?.textContent).toBe(TOKEN.name);
  });

  it('stellt erst mit bestätigtem Umfang ein Token aus und zeigt das Geheimnis einmal', async () => {
    await starten([]);
    const ausloeser = knopf(element, TEXTE.apiTokens.tokenAusstellen);
    ausloeser.click();
    fixture.detectChanges();
    await fixture.whenStable();
    const name = element.querySelector<HTMLInputElement>('#neuer-name')!;
    expect(document.activeElement).toBe(name);
    const datum = element.querySelector<HTMLInputElement>('#neuer-ablauf')!;
    name.value = 'Synthetisch';
    name.dispatchEvent(new Event('input'));
    datum.value = datum.min;
    datum.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const ausstellen = knopf(element, TEXTE.apiTokens.leseTokenAusstellen);
    expect(ausstellen.disabled).toBe(true);
    const bestaetigung = element.querySelector<HTMLInputElement>('input[type=checkbox]')!;
    bestaetigung.click();
    fixture.detectChanges();
    ausstellen.click();
    fixture.detectChanges();
    expect(service.apiV1ApiTokensPost).toHaveBeenCalledExactlyOnceWith({
      name: 'Synthetisch', scope: 'lesen', gueltigBis: datum.min, umfangBestaetigt: true,
    });
    expect(element.querySelector('[data-test=geheimnis]')?.textContent).toContain('synthetisches-geheimnis');
    fixture.detectChanges();
    await fixture.whenStable();
    const hinweis = element.querySelector<HTMLElement>('.karte[role="status"] p[tabindex="-1"]')!;
    expect(document.activeElement).toBe(hinweis);
    const geheimnisSchliessen = knopf(element, TEXTE.apiTokens.geheimnisSchliessen);
    expect(document.activeElement).not.toBe(geheimnisSchliessen);
    geheimnisSchliessen.click();
    fixture.detectChanges();
    await fixture.whenStable();
    expect(document.activeElement).toBe(knopf(element, TEXTE.apiTokens.tokenAusstellen));
    expect(element.textContent).not.toContain('synthetisches-geheimnis');
  });

  it('fordert nach serverseitiger Ablehnung eine frische Passkey-Anmeldung an', async () => {
    await starten([]);
    service.apiV1ApiTokensPost.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 403, error: { fehlercode: 'ZWEITER_FAKTOR_NOETIG' },
    })));
    knopf(element, TEXTE.apiTokens.tokenAusstellen).click();
    fixture.detectChanges();
    const name = element.querySelector<HTMLInputElement>('#neuer-name')!;
    const datum = element.querySelector<HTMLInputElement>('#neuer-ablauf')!;
    name.value = 'Probe';
    name.dispatchEvent(new Event('input'));
    datum.value = datum.min;
    datum.dispatchEvent(new Event('input'));
    element.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    knopf(element, TEXTE.apiTokens.leseTokenAusstellen).click();
    expect(anmeldung.anmelden).toHaveBeenCalledOnce();
    const [ziel, neu, fortsetzung, acr] = anmeldung.anmelden.mock.calls[0];
    expect([ziel, neu, acr]).toEqual(['/verwaltung/api-tokens', true, '2']);
    expect(JSON.parse(fortsetzung)).toMatchObject({ name: 'Probe', scope: 'lesen', benutzer: 'probe' });
    expect(element.querySelector('[data-test=geheimnis]')).toBeNull();
  });

  it('meldet eine fehlgeschlagene Passkey-Anmeldung, ohne erneut auszustellen', async () => {
    await starten([]);
    anmeldung.anmelden.mockRejectedValueOnce(new Error('Anmeldung fehlgeschlagen'));
    service.apiV1ApiTokensPost.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 403, error: { fehlercode: 'ZWEITER_FAKTOR_NOETIG' },
    })));
    knopf(element, TEXTE.apiTokens.tokenAusstellen).click();
    fixture.detectChanges();
    const name = element.querySelector<HTMLInputElement>('#neuer-name')!;
    const datum = element.querySelector<HTMLInputElement>('#neuer-ablauf')!;
    name.value = 'Probe';
    name.dispatchEvent(new Event('input'));
    datum.value = datum.min;
    datum.dispatchEvent(new Event('input'));
    element.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    knopf(element, TEXTE.apiTokens.leseTokenAusstellen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.apiTokens.fehlerPasskey);
    expect(service.apiV1ApiTokensPost).toHaveBeenCalledOnce();
  });

  it('öffnet nach der Anmeldung den vorbereiteten Dialog, ohne automatisch auszustellen', async () => {
    await starten([], of([]), JSON.stringify({
      typ: 'api-token', benutzer: 'probe', mandant: 'probe', name: 'Probe',
      scope: 'generator', datum: '', bestaetigt: true,
    }));
    expect(element.querySelector<HTMLInputElement>('#neuer-name')?.value).toBe('Probe');
    expect(element.querySelector<HTMLInputElement>('input[value=generator]')?.checked).toBe(true);
    expect(service.apiV1ApiTokensPost).not.toHaveBeenCalled();
  });

  it.each([
    '{',
    JSON.stringify({
      typ: 'api-token', benutzer: 'andere-identitaet', mandant: 'probe', name: 'Probe',
      scope: 'generator', datum: '', bestaetigt: true,
    }),
    JSON.stringify({
      typ: 'api-token', benutzer: 'probe', mandant: 'anderer-mandant', name: 'Probe',
      scope: 'generator', datum: '', bestaetigt: true,
    }),
  ])('verwirft eine ungültige oder fremde Fortsetzung sichtbar', async (fortsetzung) => {
    await starten([], of([]), fortsetzung);
    expect(element.querySelector('#neuer-name')).toBeNull();
    expect(element.textContent).toContain(TEXTE.apiTokens.fehlerPasskey);
    expect(service.apiV1ApiTokensPost).not.toHaveBeenCalled();
  });

  it('stellt ein Generator-Token nach Bestätigung des Umfangs ohne Ablaufdatum aus', async () => {
    await starten([]);
    knopf(element, TEXTE.apiTokens.tokenAusstellen).click();
    fixture.detectChanges();
    const generator = element.querySelector<HTMLInputElement>('input[type=radio][value=generator]')!;
    generator.click();
    fixture.detectChanges();
    expect(element.querySelector('[data-test=umfang]')?.textContent).toContain('Dokumente einliefern');
    const name = element.querySelector<HTMLInputElement>('#neuer-name')!;
    name.value = 'Rechnungen';
    name.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    const ausstellen = knopf(element, TEXTE.apiTokens.generatorTokenAusstellen);
    expect(ausstellen.disabled).toBe(true);
    element.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    expect(ausstellen.disabled).toBe(false);
    ausstellen.click();
    fixture.detectChanges();
    expect(service.apiV1ApiTokensPost).toHaveBeenCalledExactlyOnceWith({
      name: 'Rechnungen', scope: 'generator', gueltigBis: null, umfangBestaetigt: true,
    });
    expect(element.querySelector('[data-test=geheimnis]')?.textContent).toContain('synthetisches-geheimnis');
  });

  it('stellt ein Token bei Doppelklick nur einmal aus und erlaubt nach Fehler den erneuten Versuch', async () => {
    await starten([]);
    knopf(element, TEXTE.apiTokens.tokenAusstellen).click();
    fixture.detectChanges();
    element.querySelector<HTMLInputElement>('input[type=radio][value=generator]')!.click();
    const name = element.querySelector<HTMLInputElement>('#neuer-name')!;
    name.value = 'Rechnungen';
    name.dispatchEvent(new Event('input'));
    element.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();

    const ausstellen = knopf(element, TEXTE.apiTokens.generatorTokenAusstellen);
    const ausgabe = new Subject<{ token: string }>();
    service.apiV1ApiTokensPost.mockReturnValue(ausgabe);
    const klick = () => ausstellen.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    klick();
    klick();
    expect(service.apiV1ApiTokensPost).toHaveBeenCalledTimes(1);
    fixture.detectChanges();
    expect(ausstellen.disabled).toBe(true);

    ausgabe.error(new HttpErrorResponse({ status: 503 }));
    fixture.detectChanges();
    expect(ausstellen.disabled).toBe(false);

    service.apiV1ApiTokensPost.mockReturnValue(of({ token: 'synthetisches-geheimnis' }));
    klick();
    expect(service.apiV1ApiTokensPost).toHaveBeenCalledTimes(2);
    fixture.detectChanges();
    expect(element.querySelector('[data-test=geheimnis]')?.textContent).toContain('synthetisches-geheimnis');
  });

  it('erlaubt beim Generator-Token höchstens fünf Jahre und setzt beim Wechsel die Bestätigung zurück', async () => {
    await starten([]);
    knopf(element, TEXTE.apiTokens.tokenAusstellen).click();
    fixture.detectChanges();
    element.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    element.querySelector<HTMLInputElement>('input[type=radio][value=generator]')!.click();
    fixture.detectChanges();
    expect(element.querySelector<HTMLInputElement>('input[type=checkbox]')!.checked).toBe(false);
    const datum = element.querySelector<HTMLInputElement>('#neuer-ablauf')!;
    expect(datum.max > datum.min).toBe(true);
    const name = element.querySelector<HTMLInputElement>('#neuer-name')!;
    name.value = 'Rechnungen';
    name.dispatchEvent(new Event('input'));
    datum.value = `${Number(datum.max.slice(0, 4)) + 1}${datum.max.slice(4)}`;
    datum.dispatchEvent(new Event('input'));
    element.querySelector<HTMLInputElement>('input[type=checkbox]')!.click();
    fixture.detectChanges();
    expect(knopf(element, TEXTE.apiTokens.generatorTokenAusstellen).disabled).toBe(true);
    datum.value = datum.max;
    datum.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(knopf(element, TEXTE.apiTokens.generatorTokenAusstellen).disabled).toBe(false);
  });

  it('zeigt Halter und bietet für Lese-Tokens kein Entfernen des Ablaufs an', async () => {
    await starten([{ ...TOKEN, scope: 'lesen', halter: 'kennung-synthetisch',
      gueltigBis: new Date(Date.now() + 86400000).toISOString() }]);
    expect(zeile().textContent).toContain('kennung-synthetisch');
    await aktion(TEXTE.apiTokens.ablaufAendern);
    expect(zeile().textContent).not.toContain(TEXTE.apiTokens.ablaufEntfernen);
  });

  it('markiert abgelaufene Tokens', async () => {
    await starten([{ ...TOKEN, gueltigBis: new Date(Date.now() - 1_000).toISOString() }]);
    expect(zeile().textContent).toContain(TEXTE.apiTokens.abgelaufen);
  });

  it('beschriftet das Datumsfeld aktiver Tokens', async () => {
    await starten();
    expect(zeile().querySelector('input[type=date]')).toBeNull();
    await aktion(TEXTE.apiTokens.ablaufAendern);
    const input = zeile().querySelector<HTMLInputElement>('input[type=date]');
    const label = zeile().querySelector<HTMLLabelElement>('label');
    expect(input).not.toBeNull();
    expect(label?.htmlFor).toBe(input?.id);
    expect(label?.textContent).toContain(TEXTE.apiTokens.ablaufdatumEingeben);
  });

  it('warnt bei lange ungenutzten Tokens ohne Ablaufdatum', async () => {
    await starten([
      { ...TOKEN, erstellt: new Date(Date.now() - 400 * 24 * 60 * 60 * 1_000).toISOString() },
    ]);
    expect(zeile().textContent).toContain(TEXTE.apiTokens.hinweisOhneAblauf);
  });

  it('setzt ein geprüftes Ablaufdatum über REST und lädt die Übersicht neu', async () => {
    await starten();
    await aktion(TEXTE.apiTokens.ablaufAendern);
    const input = zeile().querySelector<HTMLInputElement>('input[type=date]')!;
    input.value = input.min;
    input.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    knopf(zeile(), TEXTE.apiTokens.ablaufSpeichern).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(service.apiV1ApiTokensTokenIdGueltigBisPut).toHaveBeenCalledExactlyOnceWith(TOKEN.id, {
      gueltigBis: input.min,
    });
    expect(service.apiV1ApiTokensGet).toHaveBeenCalledTimes(2);
    expect(element.textContent).toContain(TEXTE.apiTokens.ablaufGespeichert);
  });

  it('fordert beim Verlängern ohne Passkey-Stufe die Passkey-Anmeldung an', async () => {
    await starten();
    service.apiV1ApiTokensTokenIdGueltigBisPut.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 403, error: { fehlercode: 'ZWEITER_FAKTOR_NOETIG' },
    })));
    await aktion(TEXTE.apiTokens.ablaufAendern);
    const input = zeile().querySelector<HTMLInputElement>('input[type=date]')!;
    input.value = input.min;
    input.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    knopf(zeile(), TEXTE.apiTokens.ablaufSpeichern).click();
    expect(anmeldung.anmelden).toHaveBeenCalledOnce();
    const [ziel, neu, fortsetzung, acr] = anmeldung.anmelden.mock.calls[0];
    expect([ziel, neu, acr]).toEqual(['/verwaltung/api-tokens', true, '2']);
    expect(JSON.parse(fortsetzung)).toEqual({
      typ: 'api-token-ablauf', id: TOKEN.id, datum: input.min, benutzer: 'probe', mandant: 'probe',
    });
    expect(element.textContent).not.toContain(TEXTE.apiTokens.fehlerRecht);
  });

  it('öffnet nach der Passkey-Anmeldung die Ablaufänderung mit dem gewählten Datum, ohne zu speichern', async () => {
    await starten([TOKEN], of([TOKEN]), JSON.stringify({
      typ: 'api-token-ablauf', id: TOKEN.id, datum: '2027-03-04', benutzer: 'probe', mandant: 'probe',
    }));
    expect(zeile().querySelector<HTMLInputElement>('input[type=date]')?.value).toBe('2027-03-04');
    expect(service.apiV1ApiTokensTokenIdGueltigBisPut).not.toHaveBeenCalled();
  });

  it('meldet eine Ablauf-Fortsetzung für ein widerrufenes Token als nicht mehr bearbeitbar', async () => {
    await starten([{ ...TOKEN, aktiv: false }], of([{ ...TOKEN, aktiv: false }]), JSON.stringify({
      typ: 'api-token-ablauf', id: TOKEN.id, datum: '2027-03-04', benutzer: 'probe', mandant: 'probe',
    }));
    expect(element.textContent).toContain(TEXTE.apiTokens.nichtMehrBearbeitbar);
    expect(element.textContent).not.toContain(TEXTE.apiTokens.nichtMehrVorhanden);
    expect(service.apiV1ApiTokensTokenIdGueltigBisPut).not.toHaveBeenCalled();
  });

  it('meldet eine Ablauf-Fortsetzung für ein nicht mehr vorhandenes Token', async () => {
    await starten([], of([]), JSON.stringify({
      typ: 'api-token-ablauf', id: 'weg', datum: null, benutzer: 'probe', mandant: 'probe',
    }));
    expect(element.textContent).toContain(TEXTE.apiTokens.nichtMehrVorhanden);
    expect(service.apiV1ApiTokensTokenIdGueltigBisDelete).not.toHaveBeenCalled();
  });

  it('entfernt ein Ablaufdatum erst durch die ausdrückliche Aktion', async () => {
    await starten([{ ...TOKEN, gueltigBis: new Date(Date.now() + 86400000).toISOString() }]);
    await aktion(TEXTE.apiTokens.ablaufAendern);
    knopf(zeile(), TEXTE.apiTokens.ablaufEntfernen).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(service.apiV1ApiTokensTokenIdGueltigBisDelete).toHaveBeenCalledExactlyOnceWith(TOKEN.id);
    expect(element.textContent).toContain(TEXTE.apiTokens.ablaufEntfernt);
  });

  it('bietet für abgelaufene Tokens keine Ablaufänderung an und verweist auf Neuausstellung', async () => {
    await starten([{ ...TOKEN, gueltigBis: '2020-01-02T00:00:00Z' }]);

    expect(zeile().querySelector('input[type=date]')).toBeNull();
    expect(zeile().textContent).toContain(TEXTE.apiTokens.hinweisAbgelaufen);
    knopf(zeile(), TEXTE.apiTokens.spalteAktionen).click();
    fixture.detectChanges();
    await fixture.whenStable();
    const aktionen = [...document.querySelectorAll<HTMLElement>('[role=menuitem]')].map((e) => e.textContent?.trim());
    expect(aktionen).not.toContain(TEXTE.apiTokens.ablaufAendern);
    expect(aktionen).toContain(TEXTE.apiTokens.widerrufen);
  });

  it('ordnet 409 API_TOKEN_ABGELAUFEN einer eigenen Meldung zu und lädt neu', async () => {
    await starten([{ ...TOKEN, gueltigBis: new Date(Date.now() + 86400000).toISOString() }]);
    service.apiV1ApiTokensTokenIdGueltigBisDelete.mockReturnValue(
      throwError(
        () => new HttpErrorResponse({ status: 409, error: { fehlercode: 'API_TOKEN_ABGELAUFEN' } }),
      ),
    );
    await aktion(TEXTE.apiTokens.ablaufAendern);
    knopf(zeile(), TEXTE.apiTokens.ablaufEntfernen).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.apiTokens.fehlerAblaufAbgelaufen,
    );
    expect(service.apiV1ApiTokensGet).toHaveBeenCalledTimes(2);
  });

  it('ermöglicht erneutes Laden nach einem Serverfehler', async () => {
    await starten(
      [TOKEN],
      throwError(() => new HttpErrorResponse({ status: 503 })),
    );

    expect(element.querySelector('[role=alert]')?.textContent).toBe(TEXTE.apiTokens.fehlerLaden);
    service.apiV1ApiTokensGet.mockReturnValue(of([TOKEN]));
    element.querySelector<HTMLButtonElement>('[data-test=erneut-laden]')!.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(element.querySelector('[data-test=erneut-laden]')).toBeNull();
    expect(element.querySelector('[data-test=token]')).not.toBeNull();
    expect(service.apiV1ApiTokensGet).toHaveBeenCalledTimes(2);
  });

  it('widerruft erst nach Bestätigung und lädt die Liste neu', async () => {
    await starten();
    service.apiV1ApiTokensGet.mockReturnValueOnce(of([]));
    await aktion(TEXTE.apiTokens.widerrufen);
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.apiTokens.widerrufFrage);
    knopf(zeile(), TEXTE.apiTokens.widerrufBestaetigen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(service.apiV1ApiTokensTokenIdDelete).toHaveBeenCalledExactlyOnceWith(TOKEN.id);
    expect(service.apiV1ApiTokensGet).toHaveBeenCalledTimes(2);
    expect(element.textContent).toContain(TEXTE.apiTokens.widerrufErfolgreich);
    expect(element.textContent).toContain(TEXTE.apiTokens.keine);
  });

  it('meldet NICHT_GEFUNDEN und lädt die Liste neu', async () => {
    await starten();
    service.apiV1ApiTokensGet.mockReturnValueOnce(of([]));
    service.apiV1ApiTokensTokenIdDelete.mockReturnValue(
      throwError(
        () => new HttpErrorResponse({ status: 404, error: { fehlercode: 'NICHT_GEFUNDEN' } }),
      ),
    );
    await aktion(TEXTE.apiTokens.widerrufen);
    fixture.detectChanges();
    knopf(zeile(), TEXTE.apiTokens.widerrufBestaetigen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.textContent).toContain(TEXTE.apiTokens.nichtMehrVorhanden);
    expect(service.apiV1ApiTokensGet).toHaveBeenCalledTimes(2);
  });

  it('meldet bei 403 das fehlende Recht', async () => {
    await starten();
    service.apiV1ApiTokensTokenIdDelete.mockReturnValue(
      throwError(
        () => new HttpErrorResponse({ status: 403, error: { fehlercode: 'NICHT_ERLAUBT' } }),
      ),
    );
    await aktion(TEXTE.apiTokens.widerrufen);
    fixture.detectChanges();
    knopf(zeile(), TEXTE.apiTokens.widerrufBestaetigen).click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(element.querySelector('[role=alert]')?.textContent).toContain(
      TEXTE.apiTokens.fehlerRecht,
    );
    expect(service.apiV1ApiTokensGet).toHaveBeenCalledTimes(1);
  });

  it('sendet bei einem Doppelklick nur eine Widerrufsanfrage', async () => {
    await starten();
    const wartend = new Subject<void>();
    service.apiV1ApiTokensTokenIdDelete.mockReturnValue(wartend);
    await aktion(TEXTE.apiTokens.widerrufen);
    fixture.detectChanges();
    const bestaetigen = knopf(zeile(), TEXTE.apiTokens.widerrufBestaetigen);
    bestaetigen.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    bestaetigen.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    expect(service.apiV1ApiTokensTokenIdDelete).toHaveBeenCalledExactlyOnceWith(TOKEN.id);
    wartend.next();
    wartend.complete();
  });
});
