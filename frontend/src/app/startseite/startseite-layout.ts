import { abschnitte, Menuepunkt, StartseitenElementId } from '../gemeinsam/navigation';
import { Rolle } from '../gemeinsam/anmeldung/rechte';
import { StartseiteDto, StartseiteElement } from './startseite-anpassung.service';

export interface StartseitenKachel {
  punkt: Menuepunkt;
  zustand: 'FAVORIT' | 'AUSGEBLENDET' | 'SICHTBAR';
  position: number | null;
  neu: boolean;
}

export interface StartseiteLayout {
  sichtbar: StartseitenKachel[];
  favoriten: StartseitenKachel[];
  gruppen: { gruppe: string; titel: string; punkte: StartseitenKachel[] }[];
  ausgeblendet: StartseitenKachel[];
  leer: boolean;
}

const STANDARD_FAVORITEN: Record<Rolle, readonly StartseitenElementId[]> = {
  inhaber: ['eingangskorb', 'erfassen', 'suche'],
  geschaeftsstelle: ['eingangskorb', 'erfassen', 'suche'],
  mitarbeiter: ['erfassen', 'eingangskorb'],
  treuhaender: ['suche', 'jahresexport'],
};

export function startseiteLayout(
  sichtbareMenuepunkte: readonly Menuepunkt[],
  stand: StartseiteDto | null,
  rolle: Rolle | null,
  heute = new Date(),
): StartseiteLayout {
  const katalog = stand
    ? new Map(stand.katalog.map((eintrag) => [eintrag.id, eintrag.eingefuehrt]))
    : null;
  const menuepunkte = sichtbareMenuepunkte.filter(
    (punkt) => !katalog || katalog.has(punkt.element),
  );
  const gespeicherte = stand?.angepasst ? stand.elemente : standardElemente(rolle, menuepunkte);
  const zustaende = new Map(gespeicherte.map((element) => [element.id, element]));
  const neuGrenze = new Date(heute);
  neuGrenze.setUTCHours(0, 0, 0, 0);
  neuGrenze.setUTCDate(neuGrenze.getUTCDate() - 60);
  const sichtbar = menuepunkte.map((punkt) => {
    const zustand = zustaende.get(punkt.element);
    const eingefuehrt = katalog?.get(punkt.element);
    const datum = eingefuehrt ? Date.parse(eingefuehrt) : Number.NaN;
    const angepasstAm = stand?.geaendertAm ? Date.parse(stand.geaendertAm) : Number.NaN;
    return {
      punkt,
      zustand: zustand?.zustand ?? 'SICHTBAR',
      position: zustand?.position ?? null,
      neu:
        !!stand?.angepasst &&
        Number.isFinite(datum) &&
        Number.isFinite(angepasstAm) &&
        datum > angepasstAm &&
        datum >= neuGrenze.getTime() &&
        datum <= heute.getTime(),
    } satisfies StartseitenKachel;
  });
  const favoriten = sichtbar
    .filter((kachel) => kachel.zustand === 'FAVORIT')
    .sort(
      (a, b) => (a.position ?? Number.MAX_SAFE_INTEGER) - (b.position ?? Number.MAX_SAFE_INTEGER),
    );
  const ausgeblendet = sichtbar.filter((kachel) => kachel.zustand === 'AUSGEBLENDET');
  const gruppen = abschnitte(
    sichtbar.filter((kachel) => kachel.zustand === 'SICHTBAR').map((kachel) => kachel.punkt),
  ).map((abschnitt) => ({
    ...abschnitt,
    punkte: sichtbar.filter(
      (kachel) => kachel.zustand === 'SICHTBAR' && kachel.punkt.gruppe === abschnitt.gruppe,
    ),
  }));
  return {
    sichtbar,
    favoriten,
    gruppen,
    ausgeblendet,
    leer: sichtbar.length > 0 && favoriten.length === 0 && gruppen.length === 0,
  };
}

function standardElemente(
  rolle: Rolle | null,
  menuepunkte: readonly Menuepunkt[],
): StartseiteElement[] {
  if (!rolle) return [];
  const sichtbareIds = new Set(menuepunkte.map((punkt) => punkt.element));
  return STANDARD_FAVORITEN[rolle]
    .filter((id) => sichtbareIds.has(id))
    .map((id, position) => ({ id, zustand: 'FAVORIT', position: position + 1 }));
}
