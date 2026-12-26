# language: de
@spec-09
Funktionalität: Zugriff auf die lokale Klassifizierung
  Abholen und Zurückschreiben sind auf das Token des Mandanten und den Scope «klassifizieren» beschränkt.
  Alle Testdaten sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und alle Logeinträge werden mitgeschnitten

  @req-18.10
  Szenario: Nur ein Klassifizierungstoken erreicht den Abhol-Endpunkt über Tailnet
    Angenommen für «urinet» gibt es das Token «klassifizieren» mit Scope «klassifizieren» und Ablauf in 30 Tagen
    Und für «urinet» gibt es das Token «generator» mit Scope «generator»
    Und für «urinet» gibt es das Token «import» mit Scope «import»
    Und für «urinet» gibt es das Klassifizierungs-Gegenprobe-Lese-Token «lesen»
    Wenn das Klassifizierungstoken «klassifizieren» mit Tailnet den Abhol-Endpunkt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 200
    Wenn das Klassifizierungstoken «generator» mit Tailnet den Abhol-Endpunkt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403
    Wenn das Klassifizierungstoken «import» mit Tailnet den Abhol-Endpunkt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403
    Wenn das Klassifizierungstoken «lesen» mit Tailnet den Abhol-Endpunkt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403

  @req-18.10
  Szenario: Öffentlicher Zugriff auf die Klassifizierung wird mit 401 abgewiesen
    Wenn der öffentliche Zugang den Klassifizierungs-Endpunkt ohne Token aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401
