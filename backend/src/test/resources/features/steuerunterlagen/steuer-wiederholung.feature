# language: de
@spec-01 @infra-steuermappe-testsetup @infra-steuermappe-freigabe-test
Funktionalität: Wiederholungsschutz für Steuermarkierungen und Steuermappen
  Die API wiederverwendet Ergebnisse nur für denselben logischen Versuch.

  @req-17.18
  Szenario: Eine Steuermarkierung wird bei gleicher Anfrage wiederverwendet
    Angenommen zwei freie Dokumente für Markierungs-Wiederholungen liegen vor
    Wenn «inhaber-urinet» die Markierung am ersten Dokument zweimal mit Idempotency-Key «10000000-0000-4000-8000-000000000001» anlegt
    Dann liefern beide Markierungsanfragen dieselbe ID und es gibt genau eine Markierung
    Wenn «inhaber-urinet» dieselbe Markierung mit geändertem Inhalt und demselben Schlüssel anlegt
    Dann antwortet die Markierungsanfrage mit 409 und Fehlercode «STATUS_KONFLIKT»
    Wenn «inhaber-urinet» dieselbe Markierung am zweiten Dokument mit demselben Schlüssel anlegt
    Dann antwortet die Markierungsanfrage mit 409 und Fehlercode «STATUS_KONFLIKT»
    Wenn «inhaber-urinet» dieselbe Markierung mit einem neuen Idempotency-Key «10000000-0000-4000-8000-000000000002» anlegt
    Dann entsteht eine zweite Markierung

  @req-17.18
  Szenario: Gleichzeitige Markierungsanfragen mit gleichem Schlüssel legen nur einen Eintrag an
    Angenommen zwei freie Dokumente für Markierungs-Wiederholungen liegen vor
    Wenn «inhaber-urinet» die Markierung am ersten Dokument zweimal gleichzeitig mit Idempotency-Key «10000000-0000-4000-8000-000000000003» anlegt
    Dann liefern beide Markierungsanfragen dieselbe ID und es gibt genau eine Markierung

  @req-17.18
  Szenario: Ungültige Idempotency-Keys werden bei beiden Steuer-Endpunkten abgewiesen
    Angenommen zwei freie Dokumente für Markierungs-Wiederholungen liegen vor
    Wenn «inhaber-urinet» eine Markierung am ersten Dokument mit Idempotency-Key «kein-uuid» anlegt
    Dann antwortet die Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Angenommen ein freies Steuerjahr für Mappen-Wiederholungen liegt vor
    Wenn «inhaber-urinet» eine Mappe mit Idempotency-Key «kein-uuid» anfordert
    Dann antwortet die Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»

  @req-17.18
  Szenario: Eine Mappe bleibt nach Fehler und Wiederholung dieselbe und erzeugt keinen zweiten Auftrag
    Angenommen ein freies Steuerjahr für Mappen-Wiederholungen liegt vor
    Wenn «inhaber-urinet» eine Mappe ohne Idempotency-Key anfordert
    Dann wird die Mappe mit Status 202 angelegt
    Wenn «inhaber-urinet» mit Idempotency-Key «20000000-0000-4000-8000-000000000001» eine Mappe für dieses Jahr anfordert
    Dann antwortet die Mappenanfrage mit Status 409 und der Schlüssel bleibt ungespeichert
    Wenn die offene Mappe für dieses Jahr fehlschlägt
    Und «inhaber-urinet» mit demselben Idempotency-Key erneut eine Mappe für dieses Jahr anfordert
    Dann wird die Mappe mit Status 202 angelegt
    Wenn die angelegte Mappe fehlschlägt
    Und «inhaber-urinet» dieselbe Mappe mit demselben Idempotency-Key wiederholt anfordert
    Dann bleibt die Mappe dieselbe und es gibt genau einen Mappenauftrag

  @req-17.18
  Szenario: Gleichzeitige Mappenanfragen mit gleichem Schlüssel legen nur eine Mappe an
    Angenommen ein freies Steuerjahr für Mappen-Wiederholungen liegt vor
    Wenn «inhaber-urinet» mit Idempotency-Key «20000000-0000-4000-8000-000000000005» zweimal gleichzeitig eine Mappe für dieses Jahr anfordert
    Dann bleibt die Mappe dieselbe und es gibt genau einen Mappenauftrag
    Wenn «inhaber-urinet» mit demselben Idempotency-Key eine Mappe für ein anderes Jahr anfordert
    Dann antwortet die Anfrage mit Status 409 und Fehlercode «STATUS_KONFLIKT»

  @req-17.18
  Szenario: Eine abgeschlossene Mappe bleibt bei Wiederholung dieselbe
    Angenommen ein freies Steuerjahr für Mappen-Wiederholungen liegt vor
    Wenn «inhaber-urinet» mit Idempotency-Key «20000000-0000-4000-8000-000000000004» eine Mappe für dieses Jahr anfordert
    Dann wird die Mappe mit Status 202 angelegt
    Wenn die angelegte Mappe abgeschlossen ist
    Und «inhaber-urinet» dieselbe Mappe mit demselben Idempotency-Key wiederholt anfordert
    Dann bleibt die Mappe dieselbe und es gibt genau einen Mappenauftrag

  @req-17.18 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Eine Wiederholung prüft die Jahresfreigabe des Treuhänders erneut
    Angenommen ein freies Steuerjahr für Mappen-Wiederholungen liegt vor
    Und der Inhaber gibt dieses Jahr dem Treuhänder frei
    Wenn «treuhaender-urinet» mit Idempotency-Key «20000000-0000-4000-8000-000000000002» eine Mappe für dieses Jahr anfordert
    Dann wird die Mappe mit Status 202 angelegt
    Wenn der Inhaber die Testfreigabe für diese Wiederholungsprobe widerruft
    Und «treuhaender-urinet» dieselbe Mappe mit demselben Idempotency-Key wiederholt anfordert
    Dann antwortet die Mappenanfrage mit Status 403

  @req-17.18 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Schlüssel einer anderen Person und eines anderen Mandanten teilen kein Ergebnis
    Angenommen ein freies Steuerjahr für Mappen-Wiederholungen liegt vor
    Und der Inhaber gibt dieses Jahr dem Treuhänder frei
    Wenn «inhaber-urinet» mit Idempotency-Key «20000000-0000-4000-8000-000000000003» eine Mappe für dieses Jahr anfordert
    Dann wird die Mappe mit Status 202 angelegt
    Wenn die angelegte Mappe fehlschlägt
    Und «treuhaender-urinet» im Mandanten «urinet» dieselbe Mappe mit Idempotency-Key «20000000-0000-4000-8000-000000000003» anfordert
    Dann erhält eine andere Person eine neue Mappe mit demselben Schlüssel
    Wenn «inhaber-vhf-gsk» im Mandanten «vhf-gsk» dieselbe Mappe mit Idempotency-Key «20000000-0000-4000-8000-000000000003» anfordert
    Dann erhält ein anderer Mandant eine neue Mappe mit demselben Schlüssel
