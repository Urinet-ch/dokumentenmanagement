import { Observable } from 'rxjs';

// Schnittstelle des Chats nach Spec 02 design.md «Chat-Agent» (POST /api/v1/chat als SSE, Gesprächsliste); bis 7.3
// gemergt ist, von Hand geschrieben. HttpChatService setzt sie um, die Tests ersetzen sie durch eine Attrappe.

/** Quelle mit Dokumenttitel und relativem Link `/dokument/<id>` (Req 4.1). */
export interface DokumentQuelle {
  titel: string;
  link: string;
  seiten?: string;
}

/** Quelle «Datenstand: <Zeitpunkt>, <n> Belege» der zählenden Werkzeuge (Req 4.1). */
export interface DatenstandQuelle {
  datenstand: { zeitpunkt: string; anzahl: number };
}

export interface WissenQuelle {
  /** Ohne Freischaltung von Wissen ohne Titel und Link (Spec 04, Req 22.7). */
  wissen: { titel: string | null; link: string | null };
  dokumente: DokumentQuelle[];
}

export type Quelle = DokumentQuelle | DatenstandQuelle | WissenQuelle;

/** Ereignisse des Stroms (`event:`-Name und JSON aus `data:`); unbekannte Ereignisse lässt der Leser weg. */
export type ChatEreignis =
  | { typ: 'werkzeug'; name: string }
  | { typ: 'text'; delta: string }
  | { typ: 'quellen'; quellen: Quelle[] }
  | { typ: 'fertig'; gespraechId: string; nachrichtId?: string; laufId?: string }
  | { typ: 'fehler'; meldung: string; gespraechId?: string };

export type ChatModus = 'ARCHIV' | 'WISSEN';

export interface GespraechKopf {
  id: string;
  titel: string;
  geaendert: string;
  modus: ChatModus;
}

export type Rolle = 'BENUTZER' | 'ASSISTENT';
export type NachrichtStatus = 'OK' | 'FEHLER' | 'ABGEBROCHEN';

export interface GespeicherteNachricht {
  id?: string;
  analyseMoeglich?: boolean;
  rolle: Rolle;
  inhalt: string;
  quellen: Quelle[];
  status: NachrichtStatus | null;
  zeit: string;
}

/**
 * Fehler vor oder während des Stroms: Sitzung abgelaufen (401), Gespräch fremd oder unbekannt (404), zu viele Fragen
 * (429 mit `Retry-After` in Sekunden), Frage ungültig (400), keine Verbindung, unlesbare oder abgebrochene Antwort,
 * zum Idempotenzschlüssel keine Antwort gespeichert (409).
 */
export type ChatFehlerArt =
  'SITZUNG' | 'NICHT_GEFUNDEN' | 'ZU_VIELE' | 'UNGUELTIG' | 'VERBINDUNG' | 'ANTWORT' | 'ALLGEMEIN'
  | 'ANALYSE_NICHT_MOEGLICH' | 'NICHT_ERLAUBT' | 'KONFLIKT';

/** Grund eines 429 aus dem Feld `grund` der Problem Details, sofern das Backend ihn mitschickt. */
export type ZuVieleGrund = 'STUNDENLIMIT' | 'LAEUFT';

export class ChatFehler extends Error {
  constructor(
    readonly art: ChatFehlerArt,
    /** Nur bei `ZU_VIELE`: Sekunden aus `Retry-After`, `null` ohne lesbaren Wert. */
    readonly sekunden: number | null = null,
    /** Nur bei `ZU_VIELE`: `grund` der Problem Details, `null` ohne lesbaren Wert. */
    readonly grund: ZuVieleGrund | null = null,
  ) {
    super(art);
    this.name = 'ChatFehler';
  }
}

export abstract class ChatPort {
  /**
   * Stellt eine Frage; der Strom endet nach `fertig` oder `fehler`, Abmelden bricht die Anfrage ab. Derselbe `schluessel`
   * mit derselben Frage liefert die gespeicherte Antwort statt einer zweiten (Spec 01, Req 17.18).
   */
  abstract fragen(
    frage: string,
    gespraechId: string | null,
    schluessel: string,
  ): Observable<ChatEreignis>;
  abstract anlegen(modus: ChatModus): Observable<GespraechKopf>;
  /** Die letzten 20 eigenen Gespräche, neueste zuerst. */
  abstract gespraeche(): Observable<GespraechKopf[]>;
  abstract gespraech(id: string): Observable<GespeicherteNachricht[]>;
  /** Derselbe `schluessel` liefert denselben Entwurf statt eines zweiten (Spec 01, Req 17.18). */
  abstract analyseVorschlagen(nachrichtId: string, schluessel: string): Observable<string>;
}
