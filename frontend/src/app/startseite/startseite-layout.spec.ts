import { MENUE } from '../gemeinsam/navigation';
import { StartseitenElementId } from '../gemeinsam/api/model/startseiten-element-id';
import { startseiteLayout } from './startseite-layout';
import { StartseiteDto } from './startseite-anpassung.service';

describe('Startseitenlayout (Req 1.1, 1.3, 2.2, 3.4, 7.2)', () => {
  const punkt = (id: string) => MENUE.find((eintrag) => eintrag.element === id)!;
  const heute = new Date('2026-12-06T12:00:00Z');

  it('gleicht den stabilen Katalog eindeutig mit MENUE ab', () => {
    expect(MENUE.map((eintrag) => eintrag.element)).toEqual(Object.values(StartseitenElementId));
  });

  it.each([
    ['inhaber', ['eingangskorb', 'erfassen', 'suche']],
    ['geschaeftsstelle', ['eingangskorb', 'erfassen', 'suche']],
    ['mitarbeiter', ['erfassen', 'eingangskorb']],
    ['treuhaender', ['suche', 'jahresexport']],
  ] as const)('zeigt Standard-Favoriten für %s', (rolle, ids) => {
    const layout = startseiteLayout(MENUE, null, rolle, heute);
    expect(layout.favoriten.map((kachel) => kachel.punkt.element)).toEqual(ids);
    const favoritIds = new Set<string>(ids);
    expect(
      layout.gruppen
        .flatMap((gruppe) => gruppe.punkte)
        .some((kachel) => favoritIds.has(kachel.punkt.element)),
    ).toBe(false);
  });

  it('wendet neue Standard-Favoriten nur ohne gespeicherte Anpassung an', () => {
    const ohneAnpassung = startseiteLayout(MENUE, null, 'inhaber', heute);
    const mitAnpassung: StartseiteDto = {
      angepasst: true,
      geaendertAm: '2026-12-01T12:00:00Z',
      elemente: [
        { id: 'chat', zustand: 'FAVORIT', position: 1 },
        { id: 'eingangskorb', zustand: 'AUSGEBLENDET', position: null },
      ],
      katalog: MENUE.map((eintrag) => ({ id: eintrag.element, eingefuehrt: 'Bestand' })),
    };
    const nachRelease = startseiteLayout(MENUE, mitAnpassung, 'inhaber', heute);

    expect(ohneAnpassung.favoriten.map((kachel) => kachel.punkt.element)).toEqual([
      'eingangskorb',
      'erfassen',
      'suche',
    ]);
    expect(nachRelease.favoriten.map((kachel) => kachel.punkt.element)).toEqual(['chat']);
    expect(nachRelease.ausgeblendet.map((kachel) => kachel.punkt.element)).toEqual([
      'eingangskorb',
    ]);
  });

  it('zeigt nur sichtbare Katalogelemente und lässt dadurch keine Rechte entstehen', () => {
    const stand: StartseiteDto = {
      angepasst: true,
      geaendertAm: '2026-12-01T12:00:00Z',
      elemente: [{ id: 'verwaltung-benutzer', zustand: 'FAVORIT', position: 1 }],
      katalog: [
        { id: 'verwaltung-benutzer', eingefuehrt: 'Bestand' },
        { id: 'suche', eingefuehrt: 'Bestand' },
      ],
    };
    const layout = startseiteLayout([punkt('suche')], stand, 'mitarbeiter', heute);
    expect(layout.sichtbar.map((kachel) => kachel.punkt.element)).toEqual(['suche']);
    expect(layout.favoriten).toHaveLength(0);
    expect(
      layout.gruppen.flatMap((gruppe) => gruppe.punkte).map((kachel) => kachel.punkt.element),
    ).toEqual(['suche']);
  });

  it('trennt Favoriten von Gruppen und erkennt neue Elemente höchstens 60 Tage lang', () => {
    const stand: StartseiteDto = {
      angepasst: true,
      geaendertAm: '2026-12-01T12:00:00Z',
      elemente: [{ id: 'suche', zustand: 'FAVORIT', position: 1 }],
      katalog: [
        { id: 'suche', eingefuehrt: 'Bestand' },
        { id: 'quellen', eingefuehrt: '2026-12-05T00:00:00Z' },
        { id: 'chat', eingefuehrt: '2026-09-01T00:00:00Z' },
      ],
    };
    const layout = startseiteLayout(
      [punkt('suche'), punkt('quellen'), punkt('chat')],
      stand,
      'inhaber',
      heute,
    );
    expect(layout.favoriten.map((kachel) => kachel.punkt.element)).toEqual(['suche']);
    expect(
      layout.gruppen.flatMap((gruppe) => gruppe.punkte).map((kachel) => kachel.punkt.element),
    ).toEqual(['chat', 'quellen']);
    expect(layout.sichtbar.find((kachel) => kachel.punkt.element === 'quellen')?.neu).toBe(true);
    expect(layout.sichtbar.find((kachel) => kachel.punkt.element === 'chat')?.neu).toBe(false);

    const erneutGespeichert = startseiteLayout(
      [punkt('suche'), punkt('quellen'), punkt('chat')],
      { ...stand, geaendertAm: '2026-12-06T11:00:00Z' },
      'inhaber',
      heute,
    );
    expect(erneutGespeichert.sichtbar.find((kachel) => kachel.punkt.element === 'quellen')?.neu).toBe(false);
  });

  it('schliesst den 60. Kalendertag ein', () => {
    const amRand: StartseiteDto = {
      angepasst: true,
      geaendertAm: '2026-10-06T12:00:00Z',
      elemente: [],
      katalog: [{ id: 'quellen', eingefuehrt: '2026-10-07' }],
    };
    const nachRand = startseiteLayout([punkt('quellen')], amRand, 'inhaber', heute);
    expect(nachRand.sichtbar[0].neu).toBe(true);
  });

  it('liefert einen Leerzustand, wenn alle sichtbaren Elemente ausgeblendet sind', () => {
    const stand: StartseiteDto = {
      angepasst: true,
      geaendertAm: '2026-12-01T12:00:00Z',
      elemente: [{ id: 'suche', zustand: 'AUSGEBLENDET', position: null }],
      katalog: [{ id: 'suche', eingefuehrt: 'Bestand' }],
    };
    const layout = startseiteLayout([punkt('suche')], stand, 'inhaber', heute);
    expect(layout.leer).toBe(true);
    expect(layout.ausgeblendet).toHaveLength(1);
  });
});
