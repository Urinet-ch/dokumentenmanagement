import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { EingangskorbEntwurfSpeicher } from '../eingangskorb/entwurf-speicher';
import { Entwurf } from '../eingangskorb/entwurf';
import { AnmeldungService } from '../gemeinsam/anmeldung/anmeldung.service';
import { Abmeldung, WarteschlangeAbmeldung } from './abmeldung';

describe('Abmeldung', () => {
  const anmeldung = { abmelden: vi.fn() };

  beforeEach(() => {
    sessionStorage.clear();
    anmeldung.abmelden.mockClear();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), { provide: AnmeldungService, useValue: anmeldung }],
    });
  });

  function warteschlange(ids: string[]): WarteschlangeAbmeldung {
    return {
      eigeneIds: vi.fn(() => ids),
      eigeneLoeschen: vi.fn(async () => undefined),
      bereinigungAbwarten: vi.fn(async () => undefined),
    };
  }

  it('meldet ohne eigene Aufnahmen direkt ab und entfernt die Entwürfe des Eingangskorbs', async () => {
    TestBed.inject(EingangskorbEntwurfSpeicher).speichern('u', 'd1', { tags: [] } as unknown as Entwurf, {});
    expect(sessionStorage.getItem('archiv.eingangskorb.entwurf.v1:u:d1')).not.toBeNull();

    await TestBed.inject(Abmeldung).anfragen(warteschlange([]));

    expect(sessionStorage.getItem('archiv.eingangskorb.entwurf.v1:u:d1')).toBeNull();
    expect(anmeldung.abmelden).toHaveBeenCalledOnce();
  });

  it('lässt die eigenen Aufnahmen bewusst stehen, wenn beim Abmelden «Behalten» gewählt wird', async () => {
    const abmeldung = TestBed.inject(Abmeldung);
    const schlange = warteschlange(['aufnahme-1']);
    await abmeldung.anfragen(schlange);

    expect(abmeldung.frage()).toEqual({ anzahl: 1 });
    abmeldung.behalten();

    expect(schlange.eigeneLoeschen).not.toHaveBeenCalled();
    expect(anmeldung.abmelden).toHaveBeenCalledOnce();
    expect(abmeldung.frage()).toBeNull();
  });

  it('löscht vor der Abmeldung nur die zuvor angezeigten eigenen Aufnahmen', async () => {
    const abmeldung = TestBed.inject(Abmeldung);
    const schlange = warteschlange(['aufnahme-1', 'aufnahme-2']);
    await abmeldung.anfragen(schlange);

    await abmeldung.loeschen();

    expect(schlange.eigeneLoeschen).toHaveBeenCalledExactlyOnceWith(['aufnahme-1', 'aufnahme-2']);
    expect(anmeldung.abmelden).toHaveBeenCalledOnce();
    expect(abmeldung.frage()).toBeNull();
  });

  it('bleibt angemeldet und zeigt einen Fehler, wenn die Aufnahmen nicht gelöscht werden können', async () => {
    const abmeldung = TestBed.inject(Abmeldung);
    const schlange = warteschlange(['aufnahme-1']);
    vi.mocked(schlange.eigeneLoeschen).mockRejectedValueOnce(new Error('Speicher nicht verfügbar'));
    await abmeldung.anfragen(schlange);

    await abmeldung.loeschen();

    expect(abmeldung.fehler()).toBe(true);
    expect(abmeldung.frage()).toEqual({ anzahl: 1 });
    expect(anmeldung.abmelden).not.toHaveBeenCalled();
  });
});
