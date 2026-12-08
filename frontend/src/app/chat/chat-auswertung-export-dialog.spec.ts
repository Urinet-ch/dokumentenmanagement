import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import {
  ChatBewertungExportDaten,
  ChatBewertungExportDialog,
} from './chat-auswertung-export-dialog';

describe('ChatBewertungExportDialog', () => {
  let fixture: ComponentFixture<ChatBewertungExportDialog>;
  let element: HTMLElement;
  let schliessen: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    schliessen = vi.fn();
    TestBed.configureTestingModule({
      imports: [ChatBewertungExportDialog],
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: { von: '2026-11-01', bis: '2026-11-30' } },
        { provide: MatDialogRef, useValue: { close: schliessen } },
      ],
    });
    fixture = TestBed.createComponent(ChatBewertungExportDialog);
    element = fixture.nativeElement as HTMLElement;
    fixture.detectChanges();
  });

  function exportKnopf(): HTMLButtonElement {
    return [...element.querySelectorAll<HTMLButtonElement>('button')].find((button) =>
      button.textContent?.trim().includes(TEXTE.chat.auswertung.exportStarten),
    )!;
  }

  it('exportiert die gewählten Grenzen mit standardmässiger Schwärzung', () => {
    expect(exportKnopf().disabled).toBe(false);
    exportKnopf().click();

    expect(schliessen).toHaveBeenCalledWith({
      von: '2026-11-01',
      bis: '2026-11-30',
      minSterne: 1,
      maxSterne: 5,
      schwaerzen: true,
      klartextBestaetigt: false,
    } satisfies ChatBewertungExportDaten);
  });

  it('verlangt eine ausdrückliche Bestätigung, bevor Klartext exportiert wird', () => {
    const schwaerzen = element.querySelector<HTMLInputElement>('.schwaerzen input')!;
    schwaerzen.checked = false;
    schwaerzen.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();

    expect(element.querySelector('[role=status]')).not.toBeNull();
    expect(exportKnopf().disabled).toBe(true);

    const bestaetigung = element.querySelector<HTMLInputElement>('.bestaetigung input')!;
    bestaetigung.checked = true;
    bestaetigung.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();
    expect(exportKnopf().disabled).toBe(false);
    exportKnopf().click();

    expect(schliessen).toHaveBeenCalledWith({
      von: '2026-11-01',
      bis: '2026-11-30',
      minSterne: 1,
      maxSterne: 5,
      schwaerzen: false,
      klartextBestaetigt: true,
    } satisfies ChatBewertungExportDaten);
  });

  it('verhindert den Export bei einem ungültigen Zeitraum', () => {
    const bis = element.querySelector<HTMLInputElement>('input[name=bis]')!;
    bis.value = '2026-10-31';
    bis.dispatchEvent(new Event('change', { bubbles: true }));
    fixture.detectChanges();

    expect(exportKnopf().disabled).toBe(true);
    exportKnopf().click();
    expect(schliessen).not.toHaveBeenCalled();
  });
});
