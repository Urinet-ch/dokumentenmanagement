# language: de
@spec-15
Funktionalität: Missbrauchsfälle für Lese-Tokens (Aufgabe 51.3, design.md «Prüfbereich B16»)
  Ergänzt lesen.feature, protokoll-grenzen.feature, hybrid.feature und ausstellung.feature um die Leitfragen von B16,
  die dort noch keinen Nachweis haben: rohe Pfadschreibweisen, HEAD und OPTIONS an allen übrigen Endpunkten,
  Inhaber-Rechte mit Zustandsprüfung, Widerruf und Ablauf bei offenem Stream, verborgene Dokumente in Facetten,
  Auszügen und beim Reranker, Kosten der hybriden Suche an der Suchgrenze, Zugangsweg an allen Lese-Endpunkten sowie
  Log und Kennzahlen ohne Token. Alle Dokumente, Dateien und Tokens sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und für «urinet» gibt es das Lese-Token «mac»
    Und im Mandanten «urinet» liegen für das Lese-Token diese Dokumente:
      | name        | vertraulichkeit | bestaetigt | erfasser       | person | status     | dateien                      |
      | L_NORMAL    | NORMAL          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa,original,arbeitsfassung |
      | L_INTERN    | INTERN          | ja         | inhaber-urinet |        | ARCHIVIERT | pdfa                         |
      | L_VERWORFEN | NORMAL          | ja         | inhaber-urinet |        | VERWORFEN  | pdfa,original                |
    Und im Mandanten «vhf-gsk» liegen für das Lese-Token diese Dokumente:
      | name    | vertraulichkeit | bestaetigt | erfasser        | person | status     | dateien |
      | V_FREMD | NORMAL          | ja         | inhaber-vhf-gsk |        | ARCHIVIERT | pdfa    |

  @req-1.2 @req-1.3 @req-4.3
  Szenario: Rohe Schreibweisen mit Punktsegmenten, Kodierung und Grossschreibung öffnen nichts Zusätzliches
    Dann antwortet das Archiv dem Lese-Token «mac» auf diese rohen Pfade, mit «L_NORMAL» als id und «L_VERWORFEN» als verworfen:
      | pfad                                                             | erwartet   |
      | /api/v1/dokumente/{id}                                           | 200        |
      | /api/v1/dokumente/{ID}                                           | 200        |
      | /api/v1/dokumente/{VERWORFEN}                                    | abgewiesen |
      | /api/v1/dokumente/{VERWORFEN}/datei                              | abgewiesen |
      | /api/v1/dokumente/{id}/../{verworfen}                            | abgewiesen |
      | /api/v1/dokumente/{id}/%2e%2e/{verworfen}                        | abgewiesen |
      | /api/v1/dokumente/{id}/datei/../../{verworfen}/datei             | abgewiesen |
      | /api/v1/dokumente/{verworfen}?id={id}                            | abgewiesen |
      | /api/v1/dokumente/{id}%2Fvorschau                                | abgewiesen |
      | /api/v1/dokumente/{id}/datei%2F..%2Fvorschau                     | abgewiesen |
      | /api/v1/dokumente/{id}/datei/..;/vorschau                        | abgewiesen |
      | /api/v1/dokumente/{id}/datei?variante=pdfa&variante=arbeitsfassung | 200      |
      | /api/v1/dokumente/{id}/datei?variante=arbeitsfassung&variante=pdfa | abgewiesen |
      | /api/v1/dokumente/{id}/datei?ansicht=vorschau&ansicht=download   | abgewiesen |
      | /api/v1/./eingangskorb                                           | abgewiesen |
      | /api/v1/dokumente/../eingangskorb                                | abgewiesen |
      | /api/v1/%65ingangskorb                                           | abgewiesen |
      | /api/v1/dokumentarten/../api-tokens                              | abgewiesen |
      | //api/v1/api-tokens                                              | abgewiesen |
      | /api/v1/api-tokens/                                              | abgewiesen |
      | /api/v1/protokoll;x=y                                            | abgewiesen |
      | /public/v1/../../api/v1/eingangskorb                             | abgewiesen |
      | /API/v1/dokumente                                                | abgewiesen |
      | /api/V1/dokumente/{id}                                           | abgewiesen |
      | /api/v1/Dokumente/{id}                                           | abgewiesen |
      | /api/v1/dokumente/{id}/DATEI                                     | abgewiesen |
      | /api/v1/DOKUMENTARTEN                                            | abgewiesen |

  @req-1.2 @req-1.3 @req-10.2
  Szenario: HEAD wird abgewiesen; OPTIONS legt nur die neutrale Methodenliste offen
    Dann prüft das Lese-Token «mac» HEAD und OPTIONS ohne Ressourceninhalt, mit Dokument «L_NORMAL»

  @req-1.5 @req-10.2 @req-2.5
  Szenario: Die Inhaber-Sicht gibt keine Rechte, Tokens zu verlängern, zu widerrufen oder auszustellen
    Angenommen für «urinet» gibt es das Lese-Token «zweites»
    Wenn das Lese-Token «mac» versucht, sich selbst zu verlängern, das Token «zweites» zu widerrufen und ein neues Token auszustellen
    Dann weist das Archiv jeden Versuch mit 403 ab, und die Tokens von «mac» und «zweites» bleiben unverändert
    Wenn das Lese-Token «zweites» die Dokumente sucht mit «»
    Dann findet die Suche genau «L_NORMAL, L_INTERN»

  @req-2.3 @req-3.5 @req-7.2
  Szenario: Nach dem Widerruf weist das Archiv neben einem offenen Stream jede weitere Anfrage ab
    Angenommen «L_INTERN» hat eine Datei von 32 MB
    Wenn das Lese-Token «mac» einen Stream für «L_INTERN» öffnet und nur den Anfang liest
    Dann liefert der Stream des Lese-Tokens Status 200
    Wenn das Lese-Token «mac» widerrufen wird
    Und das Lese-Token «mac» einen Stream für «L_INTERN» öffnet und nur den Anfang liest
    Dann lehnt der Stream des Lese-Tokens mit 401 «NICHT_ANGEMELDET» ab
    Wenn das Lese-Token «mac» die Dokumente sucht mit «»
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Wenn das Lese-Token «mac» die Metadaten von «L_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Wenn der Client den ersten offenen Stream des Lese-Tokens schliesst
    Dann belegen die Lese-Tokens nach höchstens 2 Sekunden noch 0 Plätze für Streams

  @req-2.3 @req-3.5
  Szenario: Nach dem Ablauf weist das Archiv neben einem offenen Stream jede weitere Anfrage ab
    Angenommen «L_INTERN» hat eine Datei von 32 MB
    Wenn das Lese-Token «mac» einen Stream für «L_INTERN» öffnet und nur den Anfang liest
    Dann liefert der Stream des Lese-Tokens Status 200
    Wenn das Ablaufdatum des Lese-Tokens «mac» vorbei ist
    Und das Lese-Token «mac» einen Stream für «L_INTERN» öffnet und nur den Anfang liest
    Dann lehnt der Stream des Lese-Tokens mit 401 «NICHT_ANGEMELDET» ab
    Wenn das Lese-Token «mac» die Dokumentarten liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Wenn der Client den ersten offenen Stream des Lese-Tokens schliesst
    Dann belegen die Lese-Tokens nach höchstens 2 Sekunden noch 0 Plätze für Streams

  @req-8.1
  Szenario: Ohne gültiges Merkmal des Zugangswegs liefert kein Lese-Endpunkt Daten
    Dann erhält das Lese-Token «mac» ohne gültigen Zugangsweg an keinem Lese-Endpunkt Daten, mit Dokument «L_NORMAL»

  @req-8.2
  Szenario: Die Lese-API-Anfrage wird direkt beantwortet
    Wenn das Lese-Token «mac» die Dokumentarten mit Herkunft «https://cross-origin.example.invalid» liest
    Dann erhält die Anfrage eine direkte Antwort ohne Zusatzfreigabe

  @req-8.1 @req-2.3
  Szenario: SR-B16-01 Einheitliche Antwort des öffentlichen Zugangswegs
    Angenommen für «urinet» gibt es das Lese-Token «widerrufen»
    Und für «urinet» gibt es das Lese-Token «abgelaufen»
    Wenn das Lese-Token «widerrufen» widerrufen wird
    Und das Ablaufdatum des Lese-Tokens «abgelaufen» vorbei ist
    Dann sind die Antworten für SR-B16-01 mit «mac», «widerrufen» und «abgelaufen» gleich, mit Dokument «L_NORMAL»

  @req-2.4 @req-6.1
  Szenario: Weder Log noch Kennzahlen noch Fehlerantworten enthalten das Token
    Angenommen die Logausgabe der Lese-Tokens wird mitgeschnitten
    Und für «urinet» gibt es das Lese-Token «widerrufen»
    Wenn das Lese-Token «mac» den Pfad «/api/v1/eingangskorb» mit Zugangsweg «tailnet» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Wenn das Lese-Token «mac» die Dokumentarten ohne Zugangsweg liest
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Wenn das Lese-Token «mac» die Metadaten von «V_FREMD» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Wenn das Lese-Token «mac» die Datei von «L_NORMAL» mit «variante=arbeitsfassung» holt
    Dann antwortet das Archiv dem Lese-Token mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn das Lese-Token «mac» mit falschem Geheimnis die Dokumente sucht
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Wenn das Lese-Token «widerrufen» widerrufen wird
    Und das Lese-Token «widerrufen» die Dokumente sucht mit «»
    Dann antwortet das Archiv dem Lese-Token mit Status 401 und Fehlercode «NICHT_ANGEMELDET»
    Wenn das Lese-Token «mac» die Dokumente sucht, bis eine Anfrage abgelehnt wird
    Dann ist die Ablehnung 429 «ZU_VIELE_ANFRAGEN» mit «Retry-After» und dem Grund «SUCHE», ohne das Token zu nennen
    Angenommen im Schema von «urinet» scheitert jeder neue Eintrag ins Zugriffsprotokoll beim Festschreiben
    Wenn das Lese-Token «mac» die Metadaten von «L_NORMAL» liest
    Dann antwortet das Archiv dem Lese-Token mit Status 500 und Fehlercode «INTERNER_FEHLER»
    Und enthalten weder Log noch Kennzahlen einen Lese-Token-Wert, ein Geheimnis oder eine Token-ID
