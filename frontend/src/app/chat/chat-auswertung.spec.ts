import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { ChatService } from '../gemeinsam/api/api/chat.service';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { ChatAuswertung } from './chat-auswertung';

describe('Chat-Auswertung', () => {
  const api = { apiV1ChatAuswertungGet: vi.fn(), apiV1ChatAuswertungExportPost: vi.fn() };
  const exportDialog = vi.fn();

  beforeEach(() => {
    api.apiV1ChatAuswertungGet.mockReset();
    api.apiV1ChatAuswertungExportPost.mockReset();
    exportDialog.mockReset();
    TestBed.configureTestingModule({
      imports: [ChatAuswertung],
      providers: [
        provideRouter([]),
        { provide: ChatService, useValue: api },
        { provide: MatDialog, useValue: { open: vi.fn() } },
        { provide: AnmeldungService, useValue: { anmelden: vi.fn() } },
      ],
    });
    TestBed.overrideProvider(MatDialog, { useValue: { open: exportDialog } });
  });

  it('zeigt geladene Bewertung und berechnet die Verteilung', async () => {
    api.apiV1ChatAuswertungGet.mockReturnValue(of({
      anzahl: 4, durchschnitt: 3.5, verteilung: [{ sterne: 5, anzahl: 3 }],
    }));
    const fixture = TestBed.createComponent(ChatAuswertung);
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.querySelector('[data-test=anzahl-bewertungen]')?.textContent?.trim()).toBe('4');
    expect(root.querySelector('progress')?.value).toBe(75);
  });

  it('leitet bei fehlendem Recht zur Nicht-gefunden-Seite', async () => {
    api.apiV1ChatAuswertungGet.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 403 })));
    const navigation = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(ChatAuswertung);
    await fixture.whenStable();
    expect(navigation).toHaveBeenCalledWith('/nicht-gefunden');
  });

  it.each([
    [403, TEXTE.httpFehler.keinZugriff],
    [404, TEXTE.httpFehler.nichtGefunden],
    [500, TEXTE.httpFehler.server],
  ])(
    'zeigt beim ZIP-Download bei HTTP %i einen Fehler statt einer Datei',
    async (status, meldung) => {
      api.apiV1ChatAuswertungGet.mockReturnValue(of({ anzahl: 0, verteilung: [] }));
      api.apiV1ChatAuswertungExportPost.mockReturnValue(
        throwError(() => new HttpErrorResponse({ status })),
      );
      exportDialog.mockReturnValue({
        afterClosed: () =>
          of({
            von: '2026-01-01',
            bis: '2026-12-31',
            minSterne: 1,
            maxSterne: 5,
            schwaerzen: true,
            klartextBestaetigt: false,
          }),
      });
      const objektUrl = vi.spyOn(URL, 'createObjectURL');
      const anklicken = vi.spyOn(HTMLAnchorElement.prototype, 'click');
      const fixture = TestBed.createComponent(ChatAuswertung);
      await fixture.whenStable();
      const root = fixture.nativeElement as HTMLElement;

      [...root.querySelectorAll('button')]
        .find((button) => button.textContent?.includes(TEXTE.chat.auswertung.exportOeffnen))!
        .click();
      await fixture.whenStable();
      fixture.detectChanges();

      expect(root.querySelector('[role=alert]')?.textContent).toContain(meldung);
      expect(objektUrl).not.toHaveBeenCalled();
      expect(anklicken).not.toHaveBeenCalled();
      objektUrl.mockRestore();
      anklicken.mockRestore();
    },
  );
});
