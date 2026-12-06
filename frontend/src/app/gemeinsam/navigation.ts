import { Aktion } from './anmeldung/rechte';
import { SymbolName } from './symbol';
import { TEXTE } from './texte.de-CH';

export type Menuegruppe = keyof typeof TEXTE.menueGruppen;

export const STARTSEITEN_ELEMENTE = [
  'eingangskorb',
  'erfassen',
  'suche',
  'chat',
  'trennblaetter',
  'stapel',
  'kontakte',
  'wissen',
  'wissen-entwuerfe',
  'importe',
  'steuer',
  'vollstaendigkeit',
  'jahresexport',
  'verwaltung-einstellungen',
  'verwaltung-benutzer',
  'verwaltung-dokumentarten',
  'verwaltung-protokoll',
  'chat-auswertung',
  'verwaltung-api-tokens',
  'quellen',
] as const;

export type StartseitenElementId = (typeof STARTSEITEN_ELEMENTE)[number];

export interface Menuepunkt {
  element: StartseitenElementId;
  pfad: string;
  text: string;
  aktion: Aktion;
  gruppe: Menuegruppe;
  symbol: SymbolName;
  eingangskorbZaehler?: boolean;
  wissensentwurfZaehler?: boolean;
}

// Routen aus design.md «Frontend»; sichtbar nur mit dem Recht der Rechtematrix (Req 2.6).
// Gruppen und Reihenfolge nach dem Prototyp der Oberfläche (docs/oberflaeche/, Entscheid Fabian 20.11.2026).
export const MENUE: readonly Menuepunkt[] = [
  {
    element: 'eingangskorb',
    pfad: '/eingangskorb',
    text: TEXTE.menue.eingangskorb,
    aktion: 'A5',
    gruppe: 'archiv',
    symbol: 'eingangskorb',
    eingangskorbZaehler: true,
  },
  {
    element: 'erfassen',
    pfad: '/erfassen',
    text: TEXTE.menue.erfassen,
    aktion: 'A1',
    gruppe: 'archiv',
    symbol: 'erfassen',
  },
  {
    element: 'suche',
    pfad: '/suche',
    text: TEXTE.menue.suche,
    aktion: 'A2',
    gruppe: 'archiv',
    symbol: 'suche',
  },
  {
    element: 'chat',
    pfad: '/chat',
    text: TEXTE.menue.chat,
    aktion: 'A2',
    gruppe: 'archiv',
    symbol: 'chat',
  },
  // Spec 09, Aufgabe 27.5: Trennblätter erzeugen gehört zu A1 (Req 15.1)
  {
    element: 'trennblaetter',
    pfad: '/trennblaetter',
    text: TEXTE.menue.trennblaetter,
    aktion: 'A1',
    gruppe: 'archiv',
    symbol: 'dokument',
  },
  {
    element: 'stapel',
    pfad: '/stapel',
    text: TEXTE.menue.stapel,
    aktion: 'A25',
    gruppe: 'archiv',
    symbol: 'dokument',
  },
  {
    element: 'kontakte',
    pfad: '/kontakte',
    text: TEXTE.menue.kontakte,
    aktion: 'A6',
    gruppe: 'bestand',
    symbol: 'kontakte',
  },
  {
    element: 'wissen',
    pfad: '/wissen',
    text: TEXTE.menue.wissen,
    aktion: 'A15',
    gruppe: 'bestand',
    symbol: 'wissen',
  },
  {
    element: 'wissen-entwuerfe',
    pfad: '/wissen/entwuerfe',
    text: TEXTE.wissen.entwuerfe.titel,
    aktion: 'A17',
    gruppe: 'bestand',
    symbol: 'wissen',
    wissensentwurfZaehler: true,
  },
  {
    element: 'importe',
    pfad: '/importe',
    text: TEXTE.menue.importe,
    aktion: 'A12',
    gruppe: 'bestand',
    symbol: 'importe',
  },
  {
    element: 'steuer',
    pfad: '/steuer',
    text: TEXTE.steuer.titel,
    aktion: 'A32',
    gruppe: 'bestand',
    symbol: 'dokument',
  },
  {
    element: 'vollstaendigkeit',
    pfad: '/vollstaendigkeit',
    text: TEXTE.menue.vollstaendigkeit,
    aktion: 'VOLLSTAENDIGKEIT',
    gruppe: 'bestand',
    symbol: 'dokument',
  },
  {
    element: 'jahresexport',
    pfad: '/export',
    text: TEXTE.menue.export,
    aktion: 'EXPORT',
    gruppe: 'bestand',
    symbol: 'export',
  },
  {
    element: 'verwaltung-einstellungen',
    pfad: '/verwaltung/einstellungen',
    text: TEXTE.menue.einstellungen,
    aktion: 'A20',
    gruppe: 'verwaltung',
    symbol: 'dokumentarten',
  },
  {
    element: 'verwaltung-benutzer',
    pfad: '/verwaltung/benutzer',
    text: TEXTE.menue.benutzer,
    aktion: 'A21',
    gruppe: 'verwaltung',
    symbol: 'kontakte',
  },
  {
    element: 'verwaltung-dokumentarten',
    pfad: '/verwaltung/dokumentarten',
    text: TEXTE.menue.dokumentarten,
    aktion: 'A11',
    gruppe: 'verwaltung',
    symbol: 'dokumentarten',
  },
  {
    element: 'verwaltung-protokoll',
    pfad: '/verwaltung/protokoll',
    text: TEXTE.menue.protokoll,
    aktion: 'A13',
    gruppe: 'verwaltung',
    symbol: 'protokoll',
  },
  {
    element: 'chat-auswertung',
    pfad: '/chat/auswertung',
    text: TEXTE.chat.auswertung.titel,
    aktion: 'A24',
    gruppe: 'verwaltung',
    symbol: 'chat',
  },
  {
    element: 'verwaltung-api-tokens',
    pfad: '/verwaltung/api-tokens',
    text: TEXTE.menue.apiTokens,
    aktion: 'A14',
    gruppe: 'verwaltung',
    symbol: 'schluessel',
  },
  {
    element: 'quellen',
    pfad: '/quellen',
    text: TEXTE.menue.quellen,
    aktion: 'A27',
    gruppe: 'verwaltung',
    symbol: 'importe',
  },
];

export interface Menueabschnitt {
  gruppe: Menuegruppe;
  titel: string;
  punkte: Menuepunkt[];
}

/** Teilt die sichtbaren Menüpunkte in Abschnitte; leere Abschnitte entfallen. */
export function abschnitte(punkte: readonly Menuepunkt[]): Menueabschnitt[] {
  return (Object.keys(TEXTE.menueGruppen) as Menuegruppe[])
    .map((gruppe) => ({
      gruppe,
      titel: TEXTE.menueGruppen[gruppe],
      punkte: punkte.filter((p) => p.gruppe === gruppe),
    }))
    .filter((a) => a.punkte.length > 0);
}

/**
 * Der Menüpunkt zur aktuellen Adresse: der längste Pfad, der die Adresse ist oder ihr Anfang bis zu «/», «?» oder «#».
 * So bleibt «Wissen» auf einer Wissensseite aktiv, auf «/wissen/entwuerfe» aber nur «Wissensentwürfe».
 */
export function aktiverPfad(url: string, pfade: readonly string[]): string | null {
  const passend = pfade.filter(
    (pfad) =>
      url === pfad || (['/', '?', '#'].includes(url.charAt(pfad.length)) && url.startsWith(pfad)),
  );
  return passend.reduce<string | null>(
    (laengster, pfad) => (laengster === null || pfad.length > laengster.length ? pfad : laengster),
    null,
  );
}
