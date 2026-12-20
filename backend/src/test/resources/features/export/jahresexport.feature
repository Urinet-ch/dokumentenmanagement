# language: de
@spec-02 @infra-export-mail-testaufraeumen
Funktionalität: Jahresexport für den Treuhänder (Aufgabe 6.5)
  «POST /api/v1/exporte» reiht für Inhaber und Treuhänder den Auftrag EXPORT_JAHR ein; der Worker schreibt das ZIP
  stromweise nach «exporte/<id>.zip» (ohne Sperre, Lebenszyklus 7 Tage): die PDF/A-Fassungen der Belege des
  Geschäftsjahres im Status ARCHIVIERT (bei pdfa_fehlt das Original), «belegliste.csv», «pruefsummen.sha256» und die
  Manifeste des Jahres. «GET /api/v1/exporte/{id}» liefert die vorsignierte Adresse, gültig bis 24 Stunden nach der
  Fertigstellung. Belege, Dateien und Manifeste sind synthetisch und liegen in MinIO.

 Hintergrund:
  Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
  Und im Mandanten «urinet» gibt es keinen offenen Export
  Und im Mandanten «urinet» liegen diese Belege:
   | name | art | datum | jahr | status | partner | belegnummer | richtung | betrag | vertraulichkeit | pdfa_fehlt |
   | B_RECHNUNG | AUSGANGSRECHNUNG | 2025-03-14 | 2025 | ARCHIVIERT | Müller & Söhne AG | 2025-007 | EINNAHME | 1250.50 | NORMAL | nein |
   | B_LOHN | LOHNABRECHNUNG | 2025-06-30 | 2025 | ARCHIVIERT | | | AUSGABE | 4200.00 | PERSONAL | nein |
   | B_ORIGINAL | LIEFERANTENBELEG | 2025-09-01 | 2025 | ARCHIVIERT | =HYPERLINK("x") | F0003 | AUSGABE | 99.90 | INTERN | ja |
   | B_EINGANG | QUITTUNG | 2025-10-01 | 2025 | EINGANGSKORB | Bäckerei Beispiel | | AUSGABE | 12.00 | NORMAL | nein |
   | B_VORJAHR | QUITTUNG | 2024-12-31 | 2024 | ARCHIVIERT | Bäckerei Beispiel | | AUSGABE | 8.50 | NORMAL | nein |
  Und im Mandanten «vhf-gsk» liegen diese Belege:
   | name | art | datum | jahr | status | partner | belegnummer | richtung | betrag | vertraulichkeit | pdfa_fehlt |
   | V_FREMD | BULLETIN | 2025-05-05 | 2025 | ARCHIVIERT | Fremder Verein | | AUSGABE | 1.00 | NORMAL | nein |
  Und im Mandanten «urinet» liegen die Manifeste vom 2025-03-14 und vom 2024-06-01 mit Zeitstempel «sgpki»

  @req-7.1 @req-7.4
  Szenario: Das ZIP enthält genau die archivierten Belege des Geschäftsjahres, Belegliste, Prüfsummen und Manifeste
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 202 und Status «OFFEN»
    Und für «urinet» ist ein Auftrag «EXPORT_JAHR» eingereiht
    Wenn der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 3 Belegen
    Und das ZIP enthält genau diese Dateien:
      | datei |
      | belege/2025-03-14_AUSGANGSRECHNUNG_2025-007_Mueller-Soehne-AG.pdf |
      | belege/2025-06-30_LOHNABRECHNUNG_{B_LOHN}_ohne-partner.pdf |
      | belege/2025-09-01_LIEFERANTENBELEG_F0003_HYPERLINK-x.pdf |
      | manifeste/2025-03-14.json |
      | manifeste/2025-03-14.sig |
      | manifeste/2025-03-14.sgpki.tsr |
      | manifeste/2025-03-14.sgpki.kette.pem |
      | belegliste.csv |
      | vollstaendigkeit.json |
      | vollstaendigkeit.pdf |
      | pruefsummen.sha256 |
    Und im ZIP hat «belege/2025-03-14_AUSGANGSRECHNUNG_2025-007_Mueller-Soehne-AG.pdf» den Inhalt «PDF/A B_RECHNUNG»
    Und im ZIP hat «belege/2025-09-01_LIEFERANTENBELEG_F0003_HYPERLINK-x.pdf» den Inhalt «Original B_ORIGINAL»
    Und im ZIP hat «manifeste/2025-03-14.json» den Inhalt «Manifest 2025-03-14 json»
    Und «belegliste.csv» im ZIP ist UTF-8 mit BOM, Semikolon und CRLF und hat diese Zeilen:
      | ID | Art | Datum | Partner | Belegnummer | Richtung | Betrag | Währung | SHA-256 | Dateiname |
      | {B_RECHNUNG} | AUSGANGSRECHNUNG | 2025-03-14 | Müller & Söhne AG | 2025-007 | EINNAHME | 1250.50 | CHF | {sha B_RECHNUNG} | belege/2025-03-14_AUSGANGSRECHNUNG_2025-007_Mueller-Soehne-AG.pdf |
      | {B_LOHN} | LOHNABRECHNUNG | 2025-06-30 | | | AUSGABE | 4200.00 | CHF | {sha B_LOHN} | belege/2025-06-30_LOHNABRECHNUNG_{B_LOHN}_ohne-partner.pdf |
      | {B_ORIGINAL} | LIEFERANTENBELEG | 2025-09-01 | '=HYPERLINK("x") | F0003 | AUSGABE | 99.90 | CHF | {sha B_ORIGINAL} | belege/2025-09-01_LIEFERANTENBELEG_F0003_HYPERLINK-x.pdf |
    Und «pruefsummen.sha256» im ZIP nennt jede andere Datei des ZIP mit ihrer SHA-256

  @req-7.7
  Szenario: Im Firmenmandanten kann der Treuhänder ohne Jahresfreigabe exportieren
    Wenn «treuhaender-urinet» fragt die Funktionen des Mandanten ab
    Dann ist der Steuerjahr-Export in den Funktionen nicht verfügbar
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 202 und Status «OFFEN»
    Wenn der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 3 Belegen
    Und das ZIP enthält diese Dateien:
      | datei |
      | belege/2025-03-14_AUSGANGSRECHNUNG_2025-007_Mueller-Soehne-AG.pdf |
      | belege/2025-06-30_LOHNABRECHNUNG_{B_LOHN}_ohne-partner.pdf |
      | belege/2025-09-01_LIEFERANTENBELEG_F0003_HYPERLINK-x.pdf |

  @req-7.7 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Der private Treuhänder exportiert nach bestätigtem Steuerjahr statt Geschäftsjahr
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Wenn «treuhaender-urinet» fragt die Funktionen des Mandanten ab
    Dann ist der Steuerjahr-Export in den Funktionen verfügbar
    Und «B_VORJAHR» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und «B_RECHNUNG» hat eine private Steuermarkierung im Status «VORGESCHLAGEN» für das Jahr 2025
    Und «B_LOHN» hat eine bestätigte private Steuermarkierung für das Jahr 2025 mit einer später abgelehnten Version
    Und der Inhaber hat dem Treuhänder die Jahresfreigabe für 2025 erteilt
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 1 Belegen
    Und das ZIP enthält diese Dateien:
      | datei |
      | belege/2024-12-31_QUITTUNG_{B_VORJAHR}_Baeckerei-Beispiel.pdf |
    Und die Belegliste enthält das Dokument «B_VORJAHR»
    Und die Belegliste enthält das Dokument «B_RECHNUNG» nicht
    Und die Belegliste enthält das Dokument «B_LOHN» nicht
    Und die Belegliste enthält das Dokument «B_ORIGINAL» nicht
    Und das ZIP verrät nichts über das Dokument «B_RECHNUNG»
    Und das ZIP verrät nichts über das Dokument «B_LOHN»
    Und das ZIP enthält keine Tages-Manifeste und keine Verweise darauf in den Prüfsummen

  @req-7.7 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Die Markierung des Folgejahres nimmt den Beleg nicht in den Export des Vorjahres auf
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Und «B_VORJAHR» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und der Inhaber hat dem Treuhänder die Jahresfreigabe für 2024 erteilt
    Wenn «treuhaender-urinet» den Jahresexport 2024 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 0 Belegen
    Und die Belegliste enthält das Dokument «B_VORJAHR» nicht

  @req-7.7
  Szenario: Der Inhaber exportiert weiterhin nach Geschäftsjahr
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Und «B_VORJAHR» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Wenn «inhaber-urinet» den Jahresexport 2024 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 1 Belegen
    Und die Belegliste enthält das Dokument «B_VORJAHR»

  @req-7.7
  Szenario: Im Privatmandanten fehlen ohne Jahresfreigabe Anforderung, Status und Download
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Und der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den Export abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»
    Und die Antwort verrät keine Export- oder Dokumentdaten
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»
    Angenommen der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den geschützten Download des Exports abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»
    Und die Antwort verrät keine Export- oder Dokumentdaten
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 403 «NICHT_ERLAUBT»
    Und die Antwort verrät keine Export- oder Dokumentdaten

  @req-7.7 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Eine sichtbare Beilage nennt im Privat-Treuhänder-Export keine gesperrte Hauptfassung
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Und «B_LOHN» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und «B_RECHNUNG» ist Hauptfassung von «B_LOHN»
    Und der Inhaber hat dem Treuhänder die Jahresfreigabe für 2025 erteilt
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 0 Belegen
    Und das ZIP enthält diese Dateien:
      | datei |
      | beilagen/zuordnung-offen/{B_LOHN}.pdf |
    Und das ZIP verrät nichts über das Dokument «B_RECHNUNG»

  @req-7.7 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Eine Hauptfassung im Vorjahr wird über ihr Steuerjahr der sichtbaren Beilage zugeordnet
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Und «B_VORJAHR» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und «B_LOHN» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und «B_VORJAHR» ist Hauptfassung von «B_LOHN»
    Und der Inhaber hat dem Treuhänder die Jahresfreigabe für 2025 erteilt
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 1 Belegen
    Und das ZIP enthält diese Dateien:
      | datei |
      | beilagen/{B_VORJAHR}/{B_LOHN}.pdf |
    Und die Belegliste enthält das Dokument «B_VORJAHR»

  @req-7.7
  Szenario: Der Inhaber-Export behält die Zuordnung zur Hauptfassung
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Und «B_LOHN» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und «B_RECHNUNG» ist Hauptfassung von «B_LOHN»
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 2 Belegen
    Und das ZIP enthält diese Dateien:
      | datei |
      | beilagen/{B_RECHNUNG}/{B_LOHN}.pdf |

  @req-7.7 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Im Privatmandanten enthält der Export nur sichtbare Dokumente und ein Widerruf sperrt die Adresse
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Und «B_RECHNUNG» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und «B_LOHN» hat eine bestätigte private Steuermarkierung für das Jahr 2025
    Und der Inhaber hat dem Treuhänder die Jahresfreigabe für 2025 erteilt
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 202 und Status «OFFEN»
    Wenn der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 2 Belegen
    Und das ZIP enthält nur die sichtbaren Belege «B_RECHNUNG» und «B_LOHN», nicht aber «B_ORIGINAL»
    Und das ZIP enthält keine Tages-Manifeste und keine Verweise darauf in den Prüfsummen
    Wenn «treuhaender-urinet» den Export abruft
    Und die Adresse verweist auf den geschützten API-Download
    Und der Privatmandanten-Download liefert das ZIP
    Wenn der Inhaber die Jahresfreigabe für 2025 widerruft
    Und der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» die Liste der Exporte abruft
    Dann die Exportliste enthält den aktuellen Export nicht
    Und die Exportliste hat keinen Protokolleintrag erzeugt
    Angenommen der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den Export abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»
    Und die Antwort verrät keine Export- oder Dokumentdaten
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»
    Angenommen der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» die zuvor ausgegebene Download-Adresse abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»
    Und die Antwort verrät keine Export- oder Dokumentdaten
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»

  @req-7.7 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Ein Privat-Treuhänder kann den Inhaber-Export trotz aktiver Jahresfreigabe nicht sehen
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Und der Inhaber hat dem Treuhänder die Jahresfreigabe für 2025 erteilt
    Und der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» die Liste der Exporte abruft
    Dann die Exportliste enthält den aktuellen Export nicht
    Und die Exportliste hat keinen Protokolleintrag erzeugt
    Angenommen der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den Export abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»
    Und die Antwort verrät keine Export- oder Dokumentdaten
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»
    Und «treuhaender-urinet» erhält für einen unbekannten Export dieselbe Antwort beim «Status»
    Angenommen der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den geschützten Download des Exports abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»
    Und die Antwort verrät keine Export- oder Dokumentdaten
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»
    Und «treuhaender-urinet» erhält für einen unbekannten Export dieselbe Antwort beim «Download»
    Und Mitarbeiter und Geschäftsstelle erhalten beim Exportabruf dieselbe Rollenverweigerung

  @req-7.7 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Ein Privat-Treuhänder kann den Export eines anderen Treuhänders nicht sehen
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Und der Inhaber hat dem Treuhänder die Jahresfreigabe für 2025 erteilt
    Und ein Export eines anderen Treuhänders für Jahr 2025
    Und der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» die Liste der Exporte abruft
    Dann die Exportliste enthält den aktuellen Export nicht
    Und die Exportliste hat keinen Protokolleintrag erzeugt
    Angenommen der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den Export abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»
    Und die Antwort verrät keine Export- oder Dokumentdaten
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»
    Angenommen der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den geschützten Download des Exports abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»
    Und die Antwort verrät keine Export- oder Dokumentdaten
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag VERWEIGERT von «treuhaender-urinet»

  @req-7.4
  Szenario: Dateinamen im ZIP folgen dem Muster, nur ASCII und ohne Leerzeichen
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann folgt jeder Name unter «belege/» im ZIP dem Muster «<datum>_<art>_<belegnummer|id>_<partner>.pdf» nur mit ASCII ohne Leerzeichen

  Szenariogrundriss: Eine archivierte Fassung bleibt beim Wechsel im Geschäftsjahr erhalten (<jahr>)
    Angenommen «B_EINGANG» ist die unbestätigte Hauptfassung von «B_RECHNUNG» mit Geschäftsjahr <jahr>
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 2 Belegen
    Und das ZIP enthält diese Dateien:
      | datei |
      | beilagen/zuordnung-offen/{B_RECHNUNG}.pdf |
    Und im ZIP hat «beilagen/zuordnung-offen/{B_RECHNUNG}.pdf» den Inhalt «PDF/A B_RECHNUNG»
    Und die Belegliste enthält das Dokument «B_RECHNUNG» nicht
    Und das ZIP verrät nichts über das Dokument «B_EINGANG»
    Und «pruefsummen.sha256» im ZIP nennt jede andere Datei des ZIP mit ihrer SHA-256

    Beispiele:
      | jahr |
      | 2025 |
      | 2024 |
      | 0    |

  @req-7.2 @req-7.6
  Szenario: Der fertige Export ist 24 Stunden lang über eine Adresse abrufbar und wird ohne Inhalte per E-Mail gemeldet
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Und «treuhaender-urinet» den Export abruft
    Dann liefert das Archiv eine Adresse, die höchstens bis 24 Stunden nach der Fertigstellung gilt und nicht zwischengespeichert wird
    Und die Adresse liefert das ZIP mit der SHA-256 des Exports
    Und hat der Inhaber eine Mail zum Export erhalten, die nur den Link auf die Seite «Export» und die Export-ID nennt

  @req-7.2
  Szenario: Nach 24 Stunden ist der Download-Link abgelaufen
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Und der Export vor 25 Stunden fertig geworden ist
    Und «inhaber-urinet» den Export abruft
    Dann liefert das Archiv den Export mit Status «ABGELAUFEN» ohne Adresse

  @req-7.3
  Szenario: Anforderung, Abschluss mit Prüfsumme und Download stehen im Zugriffsprotokoll
    Angenommen der Stand des Zugriffsprotokolls für den Export von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Und «inhaber-urinet» den Export abruft
    Dann enthält das Zugriffsprotokoll von «urinet» für den Export genau diese neuen Einträge:
      | benutzer | rolle | aktion | sha256 |
      | treuhaender-urinet | TREUHAENDER | EXPORTIEREN | |
      | treuhaender-urinet | TREUHAENDER | EXPORTIEREN | ZIP |
      | inhaber-urinet | INHABER | HERUNTERLADEN | ZIP |

  @req-7.5
  Szenariogrundriss: Ohne Rolle inhaber oder treuhaender gibt es weder Export noch Auftrag (<benutzer>)
    Angenommen der Stand des Zugriffsprotokolls für den Export von «<mandant>» ist gemerkt
    Wenn «<benutzer>» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 403 «NICHT_ERLAUBT»
    Und für «<mandant>» ist kein Auftrag «EXPORT_JAHR» eingereiht
    Und das Zugriffsprotokoll von «<mandant>» hat genau einen neuen Eintrag VERWEIGERT von «<benutzer>»
    Wenn «<benutzer>» die Liste der Exporte abruft
    Dann antwortet das Archiv auf die Anforderung mit 403 «NICHT_ERLAUBT»
    # erst das Recht, dann die Eingabe: auch eine ungültige ID oder ein falscher Body ergibt 403 mit VERWEIGERT
    Angenommen der Stand des Zugriffsprotokolls für den Export von «<mandant>» ist gemerkt
    Wenn «<benutzer>» den Export «keine-uuid» abruft
    Dann antwortet das Archiv auf die Anforderung mit 403 «NICHT_ERLAUBT»
    Und das Zugriffsprotokoll von «<mandant>» hat genau einen neuen Eintrag VERWEIGERT von «<benutzer>»
    Angenommen der Stand des Zugriffsprotokolls für den Export von «<mandant>» ist gemerkt
    Wenn «<benutzer>» den Jahresexport mit dem Body «{"geschaeftsjahr":"x"}» anfordert
    Dann antwortet das Archiv auf die Anforderung mit 403 «NICHT_ERLAUBT»
    Und das Zugriffsprotokoll von «<mandant>» hat genau einen neuen Eintrag VERWEIGERT von «<benutzer>»
    Und für «<mandant>» ist kein Auftrag «EXPORT_JAHR» eingereiht

    Beispiele:
      | benutzer                       | mandant |
      | mitarbeiter-urinet             | urinet  |
      | geschaeftsstelle-vhf-gsk       | vhf-gsk |
      | mitarbeiter-treuhaender-urinet | urinet  |

  @req-7.5
  Szenario: Einen fertigen Export kann nur abrufen, wer exportieren darf, und nur im eigenen Mandanten
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann antwortet der Abruf des Exports so:
      | benutzer                 | status | fehlercode    |
      | mitarbeiter-urinet       | 403    | NICHT_ERLAUBT |
      | geschaeftsstelle-vhf-gsk | 403    | NICHT_ERLAUBT |
      | inhaber-vhf-gsk          | 404    | NICHT_GEFUNDEN |
      | treuhaender-urinet       | 200    |               |

  @req-7.1
  Szenario: Je Mandant läuft höchstens ein Export zugleich; ungültige Jahre lehnt das Archiv ab
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und «treuhaender-urinet» den Jahresexport 2024 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 409 «STATUS_KONFLIKT»
    Wenn «inhaber-urinet» den Jahresexport 1899 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 400 «ANFRAGE_UNGUELTIG»
    Wenn «inhaber-urinet» den Jahresexport mit dem Body «{"geschaeftsjahr":"2025"}» anfordert
    Dann antwortet das Archiv auf die Anforderung mit 400 «ANFRAGE_UNGUELTIG»
    Wenn «inhaber-urinet» den Jahresexport mit dem Body «{"geschaeftsjahr":2025.5}» anfordert
    Dann antwortet das Archiv auf die Anforderung mit 400 «ANFRAGE_UNGUELTIG»
    Wenn «treuhaender-urinet» den Export «keine-uuid» abruft
    Dann antwortet das Archiv auf die Anforderung mit 404 «NICHT_GEFUNDEN»

  @req-7.1
  Szenario: Ein vor Beginn des Geschäftsjahres archivierter Beleg bringt das Manifest seines Archivierungstags mit
    Angenommen im Mandanten «urinet» wurde «B_LOHN» am 2024-12-20 archiviert
    Und im Mandanten «urinet» liegt das Manifest vom 2024-12-20 mit Zeitstempel «sgpki»
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 3 Belegen
    Und das ZIP enthält diese Dateien:
      | datei |
      | manifeste/2024-12-20.json |
      | manifeste/2024-12-20.sig |
      | manifeste/2024-12-20.sgpki.tsr |
      | manifeste/2025-03-14.json |
    Und das ZIP enthält keine Datei «manifeste/2024-06-01.json»

  @req-7.1
  Szenario: Das ZIP liegt ohne Sperre unter «exporte/», und der Bucket entfernt es nach 7 Tagen
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker die Aufträge abarbeitet
    Dann liegt das ZIP ohne Sperre unter «exporte/<id>.zip» im Bucket von «urinet»
    Und der Bucket von «urinet» entfernt alles unter «exporte/» nach 7 Tagen

  @req-7.1
  Szenario: Ein Export, dessen Worker mitten im Lauf abstürzt, wird nach der Zeitgrenze wieder aufgenommen
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker mitten im Export abstürzt und seit 31 Minuten kein Lebenszeichen mehr gab
    Und das Archiv verwaiste Aufträge aufräumt
    Dann steht der Export «OFFEN» ohne Fehler-ID in der Liste
    Wenn die Wartezeit des Auftrags abgelaufen ist
    Und der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 3 Belegen

  @req-7.1
  Szenario: Ein Export, dessen Worker wiederholt abstürzt, endet mit Fehler-ID und lässt sich erneut anfordern
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker mitten im Export abstürzt und seit 31 Minuten kein Lebenszeichen mehr gab
    Und das Archiv verwaiste Aufträge aufräumt
    Und die Wartezeit des Auftrags abgelaufen ist
    Und der Worker mitten im Export abstürzt und seit 31 Minuten kein Lebenszeichen mehr gab
    Und das Archiv verwaiste Aufträge aufräumt
    Und die Wartezeit des Auftrags abgelaufen ist
    Und der Worker mitten im Export abstürzt und seit 31 Minuten kein Lebenszeichen mehr gab
    Und das Archiv verwaiste Aufträge aufräumt
    Dann steht der Export «FEHLER» mit der Fehlerart «VERWAIST» und der Fehler-ID des Auftrags in der Liste
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Dann antwortet das Archiv auf die Anforderung mit 202 und Status «OFFEN»
    Wenn der Worker die Aufträge abarbeitet
    Dann ist der Export «FERTIG» mit 3 Belegen

  @req-7.1
  Szenario: Ein Export, dessen Worker noch ein Lebenszeichen gibt, bleibt unangetastet
    Wenn «inhaber-urinet» den Jahresexport 2025 anfordert
    Und der Worker mitten im Export abstürzt und seit 5 Minuten kein Lebenszeichen mehr gab
    Und das Archiv verwaiste Aufträge aufräumt
    Dann steht der Export «OFFEN» ohne Fehler-ID in der Liste
    Und der Auftrag «EXPORT_JAHR» läuft weiter

