import { routes } from '../app.routes';
import { Aktion, Rolle } from '../gemeinsam/anmeldung/rechte';
import { MENUE } from '../gemeinsam/navigation';
import { TEXTE } from '../gemeinsam/texte.de-CH';
import { FRAGE_MAX } from '../chat/chat-logik';
import { MAX_GROESSE } from '../importe/import-logik';
import {
  MAX_AUFNAHME_BYTES,
  MAX_AUFNAHME_SEITEN,
  MAX_BILD_PIXEL,
} from '../erfassen/handy/aufnahme-grenzen';
import { WARTESCHLANGE_MAX_ALTER_TAGE } from '../erfassen/handy/warteschlange/warteschlange.service';
import { MAX_BLAETTER, TITEL_MAX } from '../trennblaetter/trennblaetter-logik';
import { Anleitungsteil, anleitungMarkdown } from './anleitung-markdown';
import { istAppPfad } from './app-pfade';
import {
  HILFE_GRUPPEN,
  HILFE_KATALOG,
  HilfeEintrag,
  HilfeGruppe,
  bedingungErfuellt,
  hilfeEintrag,
} from './hilfe-katalog';
import { gruppierteHilfeEintraege, sichtbareAbschnitte } from './hilfe-sichtbar';

// Abschnitte der Anleitung gegen Spec 07, Req 6.1 und design.md «Hilfe-Katalog» (Aufgabe 22.5): Reihenfolge, Titel,
// Bedingungen, Verweise zwischen Abschnitten und die Namen aus texte.de-CH.ts. Gelesen wird wie in
// anleitung-inhalt.spec.ts ohne @types/node, Arbeitsverzeichnis frontend/.
interface Dateisystem {
  readdirSync(pfad: string): string[];
  readFileSync(pfad: string): Uint8Array;
}
const fs = (
  globalThis as unknown as { process: { getBuiltinModule(name: string): Dateisystem } }
).process.getBuiltinModule('node:fs');
const lesen = (pfad: string) => new TextDecoder().decode(fs.readFileSync(pfad));

interface Soll {
  anker: string;
  titel: string;
  eltern?: string;
  eine?: Aktion[];
  ohne?: Aktion[];
  pfade?: string[];
  abgemeldet?: boolean;
}

/** Die Tabelle aus design.md «Hilfe-Katalog» in Lesereihenfolge (Abschnitte nach Req 6.1), mit den dort nachgetragenen Abweichungen. */
const SOLL: readonly Soll[] = [
  {
    anker: 'erste-schritte',
    titel: 'Erste Schritte',
    pfade: ['/', '/anmeldung'],
    abgemeldet: true,
  },
  // Aufgabe 24.3 (Spec 06, Req 10): für alle angemeldeten Rollen, ohne Pfad
  { anker: 'erste-schritte-passkey', titel: 'Mit Passkey anmelden', eltern: 'erste-schritte' },
  {
    anker: 'erste-schritte-geraet-verloren',
    titel: 'Verlorenes oder gestohlenes Gerät',
    eltern: 'erste-schritte',
    abgemeldet: true,
  },
  // Aufgabe 26.4 (Spec 06, Req 11): für alle angemeldeten Rollen, Seite /konto
  {
    anker: 'erste-schritte-konto',
    titel: 'Mein Konto',
    eltern: 'erste-schritte',
    pfade: ['/konto'],
  },
  { anker: 'startseite', titel: 'Startseite anpassen', pfade: ['/'] },
  { anker: 'erfassen', titel: 'Erfassen', eine: ['A1'], pfade: ['/erfassen'] },
  {
    anker: 'erfassen-handy',
    titel: 'Mit dem Handy fotografieren',
    eltern: 'erfassen',
    eine: ['A1'],
  },
  { anker: 'erfassen-dateien', titel: 'Dateien hochladen', eltern: 'erfassen', eine: ['A1'] },
  {
    anker: 'erfassen-offline',
    titel: 'Ohne Netz erfassen',
    eltern: 'erfassen',
    eine: ['A1'],
    abgemeldet: true,
  },
  // Spec 09, Aufgabe 27.5: Seite /trennblaetter mit A1 wie der Menüpunkt
  {
    anker: 'erfassen-trennblaetter',
    titel: 'Trennblätter drucken',
    eltern: 'erfassen',
    eine: ['A1'],
    pfade: ['/trennblaetter'],
  },
  { anker: 'eingangskorb', titel: 'Eingangskorb', eine: ['A5'], pfade: ['/eingangskorb'] },
  {
    anker: 'eingangskorb-lokal-vorbereitet',
    titel: 'Lokal vorbereitete Vorschläge',
    eltern: 'eingangskorb',
    eine: ['A5'],
  },
  {
    anker: 'eingangskorb-scanqualitaet',
    titel: 'Scanqualität prüfen',
    eltern: 'eingangskorb',
    eine: ['A5'],
  },
  {
    anker: 'eingangskorb-bestaetigen',
    titel: 'Prüfen, korrigieren und bestätigen',
    eltern: 'eingangskorb',
    eine: ['A7'],
  },
  {
    anker: 'eingangskorb-probe',
    titel: 'KI-Probe bewerten',
    eltern: 'eingangskorb',
    eine: ['A7'],
  },
  {
    anker: 'eingangskorb-eigene',
    titel: 'Ihre erfassten Dokumente verfolgen',
    eltern: 'eingangskorb',
    eine: ['A1'],
    ohne: ['A7'],
  },
  { anker: 'stapel', titel: 'Stapel', eine: ['A25'], pfade: ['/stapel'] },
  { anker: 'suche', titel: 'Suche', eine: ['A2'], pfade: ['/suche'] },
  { anker: 'suche-wissen', titel: 'Wissen in der Suche', eltern: 'suche', eine: ['A15'] },
  { anker: 'chat', titel: 'Chat', eine: ['A2'], pfade: ['/chat'] },
  { anker: 'chat-bewerten', titel: 'Antworten bewerten', eltern: 'chat', eine: ['A2'] },
  { anker: 'chat-wissen', titel: 'Wissen im Chat', eltern: 'chat', eine: ['A15'] },
  {
    anker: 'chat-auswertung',
    titel: 'Chat-Auswertung',
    eltern: 'chat',
    eine: ['A24'],
    pfade: ['/chat/auswertung'],
  },
  { anker: 'chat-steuer', titel: 'Steuerfragen im Chat', eltern: 'chat', eine: ['A2'] },
  { anker: 'dokument', titel: 'Dokumentansicht', eine: ['A2'], pfade: ['/dokument'] },
  { anker: 'dokument-aendern', titel: 'Angaben ändern', eltern: 'dokument', eine: ['A6'] },
  { anker: 'kontakte', titel: 'Kontakte', eine: ['A6'], pfade: ['/kontakte'] },
  // Pfade abweichend von der Tabelle, design.md «Umsetzung (Aufgabe 22.6)»
  {
    anker: 'wissen',
    titel: 'Wissen',
    eine: ['A15'],
    pfade: ['/wissen', '/wissen/entwuerfe/meine', '/wissensbasis'],
  },
  {
    anker: 'wissen-entwuerfe',
    titel: 'Wissensentwürfe',
    eltern: 'wissen',
    eine: ['A17'],
    pfade: ['/wissen/entwuerfe'],
  },
  {
    anker: 'wissen-quellen',
    titel: 'Wissensquellen markieren und verwalten',
    eltern: 'wissen',
    eine: ['A16'],
  },
  { anker: 'importe', titel: 'Importe', eine: ['A12'], pfade: ['/importe'] },
  { anker: 'quellen', titel: 'Quellen', eine: ['A27'], pfade: ['/quellen'] },
  {
    anker: 'vollstaendigkeit',
    titel: 'Vollständigkeit',
    eine: ['VOLLSTAENDIGKEIT'],
    pfade: ['/vollstaendigkeit'],
  },
  { anker: 'steuer', titel: 'Steuerübersicht', eine: ['A32'], pfade: ['/steuer'] },
  { anker: 'jahresexport', titel: 'Jahresexport', eine: ['EXPORT'], pfade: ['/export'] },
  {
    anker: 'jahresexport-steuer',
    titel: 'Steuerzugriff für Treuhänder',
    eltern: 'jahresexport',
    eine: ['EXPORT'],
  },
  {
    anker: 'verwaltung',
    titel: 'Verwaltung',
    eine: ['A11', 'A13', 'A14', 'A37'],
    pfade: ['/verwaltung/benutzer', '/verwaltung/einstellungen'],
  },
  {
    anker: 'verwaltung-zugang',
    titel: 'Zugang',
    eltern: 'verwaltung',
    eine: ['A14'],
    pfade: ['/verwaltung/einstellungen/zugang'],
  },
  {
    anker: 'verwaltung-dokumentarten',
    titel: 'Dokumentarten',
    eltern: 'verwaltung',
    eine: ['A11'],
    pfade: ['/verwaltung/dokumentarten'],
  },
  {
    anker: 'verwaltung-mail',
    titel: 'E-Mail-Eingang',
    eltern: 'verwaltung',
    eine: ['A20'],
    pfade: ['/verwaltung/einstellungen'],
  },
  {
    anker: 'verwaltung-erstklassifizierung',
    titel: 'Erstklassifizierung je Mandant',
    eltern: 'verwaltung',
    eine: ['A20'],
    pfade: ['/verwaltung/einstellungen'],
  },
  {
    anker: 'verwaltung-steuerkategorien',
    titel: 'Steuerfunktion und Kategorien',
    eltern: 'verwaltung',
    eine: ['A11'],
    pfade: ['/verwaltung/einstellungen'],
  },
  {
    anker: 'verwaltung-protokoll',
    titel: 'Zugriffsprotokoll',
    eltern: 'verwaltung',
    eine: ['A13'],
    pfade: ['/verwaltung/protokoll'],
  },
  {
    anker: 'verwaltung-api-tokens',
    titel: 'API-Tokens',
    eltern: 'verwaltung',
    eine: ['A14'],
    pfade: ['/verwaltung/api-tokens'],
  },
  { anker: 'verwaltung-steuer', titel: 'Steuerbereich', eltern: 'verwaltung', eine: ['A11'] },
  {
    anker: 'probleme',
    titel: 'Wenn etwas nicht klappt',
    pfade: ['/nicht-gefunden'],
    abgemeldet: true,
  },
];

const GRUPPEN_SOLL: readonly [HilfeGruppe, readonly string[]][] = [
  [
    'einstieg',
    [
      'erste-schritte',
      'erste-schritte-passkey',
      'erste-schritte-geraet-verloren',
      'erste-schritte-konto',
      'startseite',
    ],
  ],
  [
    'erfassen',
    [
      'erfassen',
      'erfassen-handy',
      'erfassen-dateien',
      'erfassen-offline',
      'erfassen-trennblaetter',
    ],
  ],
  [
    'pruefen',
    [
      'eingangskorb',
      'eingangskorb-lokal-vorbereitet',
      'eingangskorb-scanqualitaet',
      'eingangskorb-bestaetigen',
      'eingangskorb-probe',
      'eingangskorb-eigene',
      'stapel',
    ],
  ],
  [
    'suchen',
    [
      'suche',
      'suche-wissen',
      'chat',
      'chat-bewerten',
      'chat-wissen',
      'chat-auswertung',
      'chat-steuer',
    ],
  ],
  [
    'dokumente',
    ['dokument', 'dokument-aendern', 'kontakte', 'wissen', 'wissen-entwuerfe', 'wissen-quellen'],
  ],
  ['importe', ['importe', 'quellen', 'vollstaendigkeit']],
  ['steuern', ['steuer', 'jahresexport', 'jahresexport-steuer']],
  [
    'verwaltung',
    [
      'verwaltung',
      'verwaltung-zugang',
      'verwaltung-dokumentarten',
      'verwaltung-mail',
      'verwaltung-erstklassifizierung',
      'verwaltung-steuerkategorien',
      'verwaltung-protokoll',
      'verwaltung-api-tokens',
      'verwaltung-steuer',
    ],
  ],
  ['probleme', ['probleme']],
];

/** Die Dateien der Aufgabe 22.5. */
const AUFGABE_22_5 = [
  'erste-schritte',
  'erfassen',
  'erfassen-handy',
  'erfassen-dateien',
  'erfassen-offline',
  'eingangskorb',
  'eingangskorb-bestaetigen',
  'eingangskorb-probe',
  'eingangskorb-eigene',
  'dokument',
  'dokument-aendern',
];

const FUNKTIONSABGLEICH = [
  {
    anker: 'erfassen-dateien',
    beschriftungen: [
      TEXTE.upload.fortschrittTitel,
      TEXTE.upload.fortschrittStatus['NEU'],
      TEXTE.upload.fortschrittStatus['VERARBEITUNG'],
      TEXTE.upload.fortschrittStatus['EINGANGSKORB'],
      TEXTE.upload.fortschrittStatus['FEHLER'],
    ],
  },
  {
    anker: 'eingangskorb',
    beschriftungen: [
      TEXTE.eingangskorb.grossansicht.oeffnen,
      TEXTE.eingangskorb.grossansicht.zurueck,
      TEXTE.eingangskorb.grossansicht.weiter,
      TEXTE.eingangskorb.grossansicht.dateiOeffnen,
      TEXTE.eingangskorb.grossansicht.schliessen,
      TEXTE.eingangskorb.grossansicht.vergroessern,
      TEXTE.eingangskorb.grossansicht.verkleinern,
      TEXTE.eingangskorb.partnerNeuOeffnen,
      TEXTE.eingangskorb.partnerNeuPruefen,
      TEXTE.eingangskorb.partnerNeuSpeichern,
    ],
  },
  {
    anker: 'erfassen-offline',
    beschriftungen: [
      TEXTE.handy.unzugeordnetTitel,
      TEXTE.handy.unzugeordnetUebernehmen,
      TEXTE.handy.unzugeordnetAblehnen,
    ],
  },
  {
    anker: 'steuer',
    beschriftungen: [
      TEXTE.eingangskorb.steuerjahr,
      TEXTE.eingangskorb.steuerBegruendung,
      TEXTE.steuer.mappeTitel,
      TEXTE.steuer.mappeAnfordern,
      TEXTE.steuer.mappeAktualisieren,
      TEXTE.steuer.mappeDownload,
    ],
  },
  {
    anker: 'verwaltung-mail',
    beschriftungen: [
      TEXTE.mailAbsender.titel,
      TEXTE.mailAbsender.adresse,
      TEXTE.mailAbsender.hinzufuegen,
      TEXTE.mailAbsender.entfernen,
      TEXTE.mailAbsender.bestaetigen,
      TEXTE.mailAbsender.abbrechen,
      TEXTE.mailAbsender.nichtEingerichtet,
    ],
  },
  {
    anker: 'verwaltung-zugang',
    beschriftungen: [
      TEXTE.zugang.titel,
      TEXTE.zugang.nurTailnet,
      TEXTE.zugang.ausnahmeWebseiten,
      TEXTE.zugang.bestaetigen,
    ],
  },
  {
    anker: 'verwaltung',
    beschriftungen: [TEXTE.benutzerEinladen.titel, TEXTE.benutzerEinladen.senden],
  },
  {
    anker: 'stapel',
    beschriftungen: [TEXTE.stapel.vorschauFehler],
  },
] as const;

/** Namen in Guillemets, die nicht aus der App stammen: Menüs der Browser (erfassen-handy.md). */
const FREMDE_NAMEN = ['Zum Home-Bildschirm', 'App installieren', 'Zum Startbildschirm hinzufügen'];

const SICHTEN: readonly (Rolle | null)[] = [
  'inhaber',
  'geschaeftsstelle',
  'mitarbeiter',
  'treuhaender',
  null,
];

/** Sichtbarkeit nach Req 6.2 und 6.3: mit Rolle nach Bedingung und nur mit dem Abschnitt; ohne Rolle nur «abgemeldet». */
function sichtbar(eintrag: HilfeEintrag, rolle: Rolle | null): boolean {
  if (rolle === null) return eintrag.abgemeldet === true;
  if (!bedingungErfuellt(eintrag.bedingung, rolle)) return false;
  const eltern = eintrag.eltern ? hilfeEintrag(eintrag.eltern) : undefined;
  return !eltern || sichtbar(eltern, rolle);
}

function verweise(teile: readonly Anleitungsteil[]): string[] {
  return teile.flatMap((teil) => [
    ...(teil.art === 'abschnitt' && teil.anker ? [teil.anker] : []),
    ...verweise(teil.kinder ?? []),
  ]);
}

describe('Abschnitte der Anleitung (Spec 07, Req 6.1)', () => {
  it('ordnet jeden Abschnitt genau einer Gruppe zu und bewahrt die Katalogreihenfolge', () => {
    const gruppen = gruppierteHilfeEintraege(HILFE_KATALOG);
    expect(gruppen.map(({ id }) => id)).toEqual(HILFE_GRUPPEN);
    expect(gruppen.map(({ id, eintraege }) => [id, eintraege.map(({ anker }) => anker)])).toEqual(
      GRUPPEN_SOLL,
    );
    expect(gruppen.flatMap(({ eintraege }) => eintraege.map(({ anker }) => anker))).toEqual(
      HILFE_KATALOG.map(({ anker }) => anker),
    );
  });

  it('der Katalog folgt der Reihenfolge aus Req 6.1 und design.md', () => {
    const reihenfolge = SOLL.map((soll) => soll.anker);
    const positionen = HILFE_KATALOG.map((eintrag) => reihenfolge.indexOf(eintrag.anker));
    expect(positionen, 'unbekannter Anker').not.toContain(-1);
    expect(positionen).toEqual([...positionen].sort((a, b) => a - b));
  });

  it('jeder Eintrag hat Titel, Abschnitt, Bedingung, Pfade und «abgemeldet» wie in design.md', () => {
    for (const eintrag of HILFE_KATALOG) {
      const soll = SOLL.find((s) => s.anker === eintrag.anker);
      if (!soll) continue;
      expect(eintrag.titel, eintrag.anker).toBe(soll.titel);
      expect(eintrag.eltern, eintrag.anker).toBe(soll.eltern);
      expect(eintrag.bedingung?.eine ?? [], eintrag.anker).toEqual(soll.eine ?? []);
      expect(eintrag.bedingung?.ohne ?? [], eintrag.anker).toEqual(soll.ohne ?? []);
      expect(eintrag.pfade ?? [], eintrag.anker).toEqual(soll.pfade ?? []);
      expect(eintrag.abgemeldet === true, eintrag.anker).toBe(soll.abgemeldet === true);
    }
  });

  it('enthält alle Abschnitte der Aufgabe 22.5', () => {
    for (const anker of AUFGABE_22_5) expect(hilfeEintrag(anker), anker).toBeDefined();
  });

  it('führt die neuen Funktionen im Hilfe-Katalog mit den Beschriftungen der App', () => {
    for (const { anker, beschriftungen } of FUNKTIONSABGLEICH) {
      expect(hilfeEintrag(anker), anker).toBeDefined();
      const inhalt = lesen(`public/anleitung/${anker}.md`);
      for (const beschriftung of beschriftungen) {
        expect(inhalt, `${anker}: ${beschriftung}`).toContain(beschriftung);
      }
    }

    expect(lesen('public/anleitung/erfassen-dateien.md')).toContain(
      '«Geschäftsjahr» aus dem Rechnungs- oder Belegdatum',
    );
    expect(lesen('public/anleitung/eingangskorb-bestaetigen.md')).toContain(
      'nicht aus dem Eingangsdatum',
    );
    expect(lesen('public/anleitung/eingangskorb.md')).toContain('«aus QR-Rechnung» gekennzeichnet');
    expect(lesen('public/anleitung/steuer.md')).toContain('mit einer «Begründung» ändern');
    expect(lesen('public/anleitung/stapel.md')).toContain('höchstens 24 MiB');

    const apiTokens = lesen('public/anleitung/verwaltung-api-tokens.md');
    expect(apiTokens).toContain('Im Tailnet kann ein Lese-Token Dokumente');
    expect(apiTokens).toContain('Suche nach aktiven Kontakten');
    expect(apiTokens).toContain('«Personal»-Dokumente und der Eingangskorb');
    expect(apiTokens).not.toContain('Bis zur Freischaltung der Lese-Endpunkte');
  });

  it('nennt bei jedem Menüpunkt die aktuelle Bezeichnung aus der App', () => {
    for (const punkt of MENUE) {
      const eintrag = HILFE_KATALOG.find((hilfe) => hilfe.pfade?.includes(punkt.pfad));
      expect(eintrag, punkt.pfad).toBeDefined();
      expect(lesen(`public/anleitung/${eintrag!.anker}.md`), punkt.pfad).toContain(punkt.text);
    }
  });

  it('gleicht Hilfsangaben zu Grenzwerten mit den UI-Grenzen ab', () => {
    const handy = lesen('public/anleitung/erfassen-handy.md');
    expect(lesen('public/anleitung/erfassen-dateien.md')).toContain(TEXTE.upload.einleitung);
    expect(handy).toContain(`höchstens ${MAX_AUFNAHME_SEITEN} Seiten`);
    expect(handy).toContain(`${MAX_AUFNAHME_BYTES / (1024 * 1024)} MiB`);
    expect(handy).toContain(`${MAX_BILD_PIXEL / 1_000_000} Megapixel`);
    expect(lesen('public/anleitung/erfassen-offline.md')).toContain(
      `${WARTESCHLANGE_MAX_ALTER_TAGE} Tage`,
    );
    expect(lesen('public/anleitung/erfassen-trennblaetter.md')).toContain(`${TITEL_MAX} Zeichen`);
    expect(lesen('public/anleitung/erfassen-trennblaetter.md')).toContain(
      `${MAX_BLAETTER} Blätter`,
    );
    expect(lesen('public/anleitung/importe.md')).toContain(`${MAX_GROESSE / (1024 * 1024)} MiB`);
    expect(lesen('public/anleitung/chat.md').replace(/['’]/g, '')).toContain(
      `höchstens ${FRAGE_MAX} Zeichen`,
    );
  });

  it('beschreibt die Einschränkungen von Steuerbewertung und Scan-Eingang', () => {
    expect(lesen('public/anleitung/chat-steuer.md')).toContain(
      'Ein Freitextfeld gibt es hier nicht.',
    );
    for (const anker of ['erfassen', 'erfassen-trennblaetter', 'stapel']) {
      expect(lesen(`public/anleitung/${anker}.md`), anker).toContain(
        'beim Start noch nicht in Gebrauch',
      );
    }
  });

  it('verwendet für die Startseiten-Anleitung die tatsächlichen Beschriftungen', () => {
    const text = lesen('public/anleitung/startseite.md');
    const anpassen = TEXTE.start.anpassen;

    for (const beschriftung of [
      anpassen.knopf,
      anpassen.favoriten,
      anpassen.favorit,
      anpassen.ausgeblendet,
      anpassen.favoritSetzen('Suche'),
      anpassen.ausblenden('Suche'),
      anpassen.einblenden('Suche'),
      anpassen.nachOben('Suche'),
      anpassen.nachUnten('Suche'),
      anpassen.speichern,
      anpassen.abbrechen,
      anpassen.zuruecksetzen,
      anpassen.neu,
      anpassen.offline,
    ]) {
      expect(text, beschriftung).toContain(beschriftung);
    }
  });

  it('erwähnt die Startseitenanpassung in «Erste Schritte»', () => {
    expect(lesen('public/anleitung/erste-schritte.md')).toContain(
      'Während «Startseite anpassen» geöffnet ist',
    );
  });

  it('nennt in keiner Anleitungsdatei interne Rechtecodes', () => {
    for (const name of fs
      .readdirSync('public/anleitung')
      .filter((datei) => datei.endsWith('.md'))) {
      expect(lesen(`public/anleitung/${name}`), name).not.toMatch(/\bA[0-9]{1,2}\b/);
    }
  });

  it('verwendet Schweizer Rechtschreibung und die formelle Anrede', () => {
    const dateien = [
      'src/app/gemeinsam/texte.de-CH.ts',
      ...fs
        .readdirSync('public/anleitung')
        .filter((datei) => datei.endsWith('.md'))
        .map((datei) => `public/anleitung/${datei}`),
    ];
    const text = dateien.map((datei) => lesen(datei)).join('\n');

    expect(text).not.toContain('ß');
    expect(text).not.toMatch(
      /\b(?:du|dir|dich|dein(?:e|en|em|er|es)?|euch|euer(?:e|en|em|er|es)?)\b/i,
    );
  });

  it('hält die Protokollmeldung in der Anleitung mit der App synchron', () => {
    const meldung = TEXTE.protokoll.vonNachBis.replace('«Von»', '‹Von›').replace('«Bis»', '‹Bis›');

    expect(lesen('public/anleitung/verwaltung-protokoll.md')).toContain(`«${meldung}»`);
  });

  it('beschreibt Wissen in Suche und Chat nur in eigenen Abschnitten mit Bedingung A15 (Spec 04, Req 22.5)', () => {
    for (const anker of ['suche', 'chat']) {
      expect(lesen(`public/anleitung/${anker}.md`), anker).not.toMatch(
        /wissen|analyse vorschlagen/i,
      );
    }
    for (const anker of ['suche-wissen', 'chat-wissen']) {
      expect(hilfeEintrag(anker)?.bedingung?.eine, anker).toEqual(['A15']);
      expect(lesen(`public/anleitung/${anker}.md`), anker).toMatch(/Wissensbasis/);
    }
  });

  it('verweist nur auf Abschnitte, die jeder sieht, der den verweisenden Abschnitt sieht (Req 6.2, 6.3)', () => {
    for (const eintrag of HILFE_KATALOG) {
      const { teile } = anleitungMarkdown(lesen(`public${eintrag.datei}`), {
        istAppPfad: (pfad) => istAppPfad(pfad, routes),
      });
      for (const ziel of verweise(teile)) {
        for (const rolle of SICHTEN) {
          if (sichtbar(eintrag, rolle)) {
            expect(
              sichtbar(hilfeEintrag(ziel)!, rolle),
              `${eintrag.anker} → ${ziel}, ${rolle ?? 'abgemeldet'}`,
            ).toBe(true);
          }
        }
      }
    }
  });

  it('beschreibt Steuerzugriffe und kennzeichnet fehlende Bedienflächen', () => {
    const inhaber = hilfeEintrag('verwaltung-steuer')!;
    const treuhaender = hilfeEintrag('jahresexport-steuer')!;
    const steuer = hilfeEintrag('steuer')!;
    const chat = hilfeEintrag('chat-steuer')!;

    expect(sichtbar(inhaber, 'inhaber')).toBe(true);
    expect(sichtbar(inhaber, 'treuhaender')).toBe(false);
    expect(sichtbar(treuhaender, 'treuhaender')).toBe(true);
    expect(sichtbar(steuer, 'treuhaender')).toBe(true);
    expect(lesen('public/anleitung/verwaltung-steuer.md')).toContain('keine Steuerberatung');
    const jahresexportSteuer = lesen('public/anleitung/jahresexport-steuer.md');
    expect(jahresexportSteuer).toContain('Jahresfreigabe');
    expect(jahresexportSteuer).toContain('Nur Inhaberinnen und Inhaber können ein Steuerjahr');
    expect(jahresexportSteuer).toContain('Karte «Freigaben für den Treuhänder»');
    expect(jahresexportSteuer).toContain('mit aktiver Freigabe für das betreffende Jahr');
    expect(jahresexportSteuer).toContain(
      'ausschliesslich Dokumente, die der Treuhänder sehen darf',
    );
    expect(jahresexportSteuer).toContain('Steuerjahr vom 01.01. bis zum 31.12.');
    expect(jahresexportSteuer).toContain('bestätigte Markierung für dieses Steuerjahr');
    expect(jahresexportSteuer).toContain('aktive Jahresfreigabe');
    expect(jahresexportSteuer).toContain('Steuerübersicht und PDF-Steuermappe');
    expect(lesen('public/anleitung/jahresexport.md')).toContain('nur eigene Jahresexporte');
    expect(lesen('public/anleitung/jahresexport.md')).toContain(
      'nur Dokumente, die der Treuhänder auch sonst sehen darf',
    );
    expect(lesen('public/anleitung/jahresexport-steuer.md')).toContain('keine Steuerberatung');
    expect(lesen('public/anleitung/chat-steuer.md')).toContain(
      'nicht im Gesprächsverlauf gespeichert',
    );
    expect(lesen('public/anleitung/chat-steuer.md')).toContain(
      'nur Fragen zu Jahren mit aktiver Jahresfreigabe',
    );
    expect(lesen('public/anleitung/chat-steuer.md')).toContain('keine Steuerberatung');
    expect(sichtbar(chat, 'inhaber')).toBe(true);
    expect(sichtbar(chat, 'treuhaender')).toBe(true);
  });

  it('beschreibt den vorhandenen Kategorieneditor und kennzeichnet ausstehende Steuerbedienwege', () => {
    const text = lesen('public/anleitung/verwaltung-steuer.md');
    const kategorienEintrag = hilfeEintrag('verwaltung-steuerkategorien')!;
    expect(kategorienEintrag.titel).toBe('Steuerfunktion und Kategorien');
    expect(kategorienEintrag.pfade).toContain('/verwaltung/einstellungen');
    expect(lesen('public/anleitung/steuer.md').replace(/\s+/g, ' ')).toContain(
      'Bei Urinet ist die Steuerfunktion aktiv, sofern die Steuerkonfiguration nicht individuell angepasst wurde',
    );
    expect(text).toContain(
      'Bei Urinet ist die Steuerfunktion aktiv, sofern die Steuerkonfiguration nicht individuell angepasst wurde',
    );
    expect(lesen('public/anleitung/verwaltung-steuerkategorien.md')).toContain(
      'Bei Urinet ist die Steuerfunktion aktiv, sofern die Steuerkonfiguration nicht individuell angepasst wurde',
    );
    expect(text).toContain('«Steuerfunktion für diesen Mandanten aktivieren»');
    expect(text).toContain('«Steuerkonfiguration speichern»');
    expect(text).toContain('Private Kategorien sind nur für Privatmandanten zulässig');
    const kategorien = lesen('public/anleitung/verwaltung-steuerkategorien.md');
    expect(kategorien.replace(/\s+/g, ' ')).toContain(
      'Der Code steht als Überschrift bei jeder Kategorie und lässt sich dort nicht ändern',
    );
    expect(kategorien).toContain('im Feld «Stabiler Code»');
    expect(text).not.toContain('Platzhalter: Bildschirmbezug für den Steuerschalter');
    expect(text).not.toContain('Platzhalter: Bildschirmbezug für die Pflege');
    expect(text).toContain(
      'Die Steuerübersicht ist für Inhaberinnen und Inhaber sowie für Treuhänder mit aktiver Jahresfreigabe',
    );
    expect(text).toContain(
      'Inhaberinnen und Inhaber können CSV und XLSX über die Schnittstelle direkt herunterladen',
    );
    expect(text).toContain('wird nicht im Archiv abgelegt');
    expect(text).toContain('Eine Export-Bedienfläche in der App gibt es noch nicht');
    expect(text).toContain('«KI-Steuervorschläge erstellen»');
    expect(text).toContain('ohne Auswahl wird keine bestätigt');
    expect(text).toContain(
      'Eine freie Bedienfläche zum manuellen Anlegen oder Ändern einzelner Markierungen ist noch nicht vorhanden',
    );
    expect(text).toContain('PDF-Steuermappe anfordern');
    expect(text).toContain(
      'Jahresfreigaben für Treuhänder dürfen nur Inhaberinnen und Inhaber erteilen oder widerrufen',
    );
    expect(text).toContain('Karte «Freigaben für den Treuhänder»');
    expect(text).toContain('Neben jedem Namen steht die Treuhänder-ID');
    expect(text).toContain('nennt für Hilfsmittel die Zielperson samt ID und Steuerjahr');
    const uebersicht = lesen('public/anleitung/steuer.md');
    expect(uebersicht.replace(/\s+/g, ' ')).toContain(
      'Inhaberinnen und Inhaber können die Übersicht öffnen. Treuhänder können sie für Jahre mit aktiver Jahresfreigabe öffnen',
    );
    expect(uebersicht).toContain(
      'Inhaberinnen und Inhaber können bis zu 100 Markierungen auswählen',
    );
    expect(uebersicht).toContain('CSV und XLSX über die Schnittstelle direkt herunterladen');
    expect(uebersicht).toContain('nicht als Datei im Archiv abgelegt');
    expect(uebersicht).toContain(
      'Inhaberinnen und Inhaber sowie Treuhänder mit aktiver Jahresfreigabe',
    );
    expect(uebersicht).toContain('«PDF-Steuermappe»');
    for (const aktion of [
      'PDF-Steuermappe',
      'Mappe anfordern',
      'Status aktualisieren',
      'Mappe herunterladen',
    ]) {
      expect(uebersicht).toContain(`«${aktion}»`);
    }
    expect(uebersicht).toContain('24 Stunden');
    expect(uebersicht).toContain('Link in der Benachrichtigung');
    expect(uebersicht).toContain('«Nachlauf fortsetzen»');
    expect(uebersicht).toContain('«Markierung bestätigen»');
    expect(uebersicht).toContain('«Markierung ablehnen»');
    expect(uebersicht).toContain('Monatsbudget');
    expect(uebersicht).not.toContain('PDF-Mappe folgt');
    expect(lesen('public/anleitung/jahresexport-steuer.md')).not.toContain('folgen.');
    expect(lesen('public/anleitung/chat-steuer.md')).toContain(
      'Wird das Steuerwerkzeug eingesetzt',
    );
    expect(lesen('public/anleitung/chat-steuer.md')).toContain(
      'Ihre Bewertung wird ohne Frage und Antwort gespeichert.',
    );
  });

  it('zeigt die Markierung einer Wissensquelle nur Rollen mit diesem Recht', () => {
    const text = (rolle: Rolle) =>
      sichtbareAbschnitte(HILFE_KATALOG, rolle)
        .flatMap(({ eintrag, unter }) => [eintrag, ...unter])
        .map((eintrag) => lesen(`public${eintrag.datei}`))
        .join('\n');
    for (const rolle of ['inhaber', 'geschaeftsstelle'] as const) {
      expect(text(rolle)).toContain('«Als Wissensquelle verwenden»');
    }
    for (const rolle of ['mitarbeiter', 'treuhaender'] as const) {
      expect(text(rolle)).not.toContain('«Als Wissensquelle verwenden»');
    }
  });

  it('nennt Knöpfe und Meldungen mit dem Wortlaut aus texte.de-CH.ts (Req 6.6, 9.3)', () => {
    const texte = lesen('src/app/gemeinsam/texte.de-CH.ts');
    for (const anker of [...AUFGABE_22_5, 'verwaltung-mail']) {
      const inhalt = lesen(`public/anleitung/${anker}.md`);
      for (const [, name] of inhalt.matchAll(/«([^«»]+)»/g)) {
        if (FREMDE_NAMEN.includes(name)) continue;
        expect(texte.includes(name), `${anker}: «${name}»`).toBe(true);
      }
    }
  });
});
