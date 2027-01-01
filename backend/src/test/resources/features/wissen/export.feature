# language: de
@spec-04
@wissen-export
@infra-wissen-export-testaufraeumen
Funktionalität: Export der Wissensbasis

  @req-17.1
  Szenario: Eine aktuelle Wissensseite wird im OKF-Format exportiert
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und eine synthetische freigegebene Wissensseite ist vorhanden
    Wenn der Inhaber einen Wissensexport anfordert und ausführen lässt
    Dann enthält das ZIP die Seite mit OKF-Frontmatter sowie Index und Log

  @req-17.1
  Szenario: Mehr als 200 aktuelle Wissensseiten werden exportiert
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und 201 synthetische freigegebene Wissensseiten sind vorhanden
    Wenn der Inhaber einen Wissensexport anfordert und ausführen lässt
    Dann enthält das ZIP jede dieser Seiten genau einmal sowie Index, Log und Paketkopf

  @req-17.2
  Szenario: Quellen und interne Links werden als Verweise exportiert
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und eine synthetische Wissensseite verweist auf ein Dokument und eine andere Seite
    Wenn der Inhaber einen Wissensexport anfordert und ausführen lässt
    Dann enthält das ZIP URN und Seitenpfad statt Dokumentdateien und schreibt den Markdown-Link um

  @req-17.3
  Szenario: Der OKF-Export ist strukturell gültig und interne Links bleiben innerhalb des Bundles
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und eine synthetische Wissensseite verweist auf ein Dokument und eine andere Seite
    Wenn der Inhaber einen Wissensexport anfordert und ausführen lässt
    Dann enthält das ZIP die Seite mit OKF-Frontmatter sowie Index und Log
    Und enthält das ZIP URN und Seitenpfad statt Dokumentdateien und schreibt den Markdown-Link um

  @req-17.4
  Szenario: Ein fertiger Wissensexport kann 24 Stunden lang heruntergeladen werden
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Wenn der Inhaber einen Wissensexport anfordert und ausführen lässt
    Dann ist der Download 24 Stunden ab Fertigstellung gültig und seine Prüfsumme protokolliert

  @req-14.4
  Szenario: Ein unbekannter OKF-Export wird als verweigerter Zugriff protokolliert
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Wenn der Inhaber einen unbekannten Wissensexport abruft
    Dann wird die unbekannte Export-ID mit 404 beantwortet und genau einmal als verweigert protokolliert
    Und eine ungültige Export-ID wird ebenfalls als 404 protokolliert
    Und ein Mitarbeiter erhält bei einem Exportabruf genau einen verweigerten Protokolleintrag

  @req-18.5
  Szenario: Ein Export ist für andere Rollen und Mandanten nicht abrufbar
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und eine synthetische freigegebene Wissensseite ist vorhanden
    Und der Mandant «vhf-gsk» hat eine freigegebene und eine interne Wissensseite
    Wenn der Inhaber einen Wissensexport anfordert und ausführen lässt
    Dann ist der Export nur für den Inhaber seines Mandanten abrufbar
    Und enthält das ZIP die Seite mit OKF-Frontmatter sowie Index und Log
    Und enthält das ZIP keine Seite und keinen Inhalt des Mandanten «vhf-gsk»

  @req-17.5
  Szenario: Der Vollexport enthält die Wissensbasis des Mandanten
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und eine synthetische freigegebene Wissensseite ist vorhanden
    Wenn ein Vollexport des Mandanten «urinet» mit seiner Wissensbasis erstellt wird
    Dann enthält der Vollexport ein Wissenspaket mit dieser Seite

  @req-17.18
  Szenario: Derselbe Wissensexportversuch liefert nacheinander dieselbe Export-ID
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000101» an
    Dann die Wissensexportantwort hat Status 202
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000101» an
    Dann die Wissensexportantwort hat Status 202
    Und die letzte Exportantwort hat dieselbe ID wie die erste
    Und für den Export gibt es genau einen Eintrag und einen Auftrag

  @req-17.18
  Szenario: Gleichzeitige gleiche Wissensexportversuche starten nur einen Auftrag
    Wenn «inhaber-urinet» fordert denselben Wissensexport zweimal gleichzeitig mit Idempotency-Key «00000000-0000-4000-8000-000000000102» an
    Dann die letzte Exportantwort hat dieselbe ID wie die erste
    Und für den Export gibt es genau einen Eintrag und einen Auftrag

  @req-17.18
  Szenario: Wiederholungsschlüssel sind je Person und Mandant getrennt
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000103» an
    Dann die Wissensexportantwort hat Status 202
    Wenn «zwei-rollen-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000103» an
    Dann die Wissensexportantwort hat Status 202
    Und die letzte Exportantwort hat eine andere ID als die erste
    Wenn «inhaber-vhf-gsk» fordert im Mandanten «vhf-gsk» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000103» an
    Dann die Wissensexportantwort hat Status 202
    Und für alle Export-IDs gibt es je einen Eintrag und Auftrag

  @req-17.18
  Szenario: Ein fehlgeschlagener Wissensexport-Erstversuch hinterlässt keinen Schlüssel
    Angenommen der Export-Erstversuch in «urinet» schlägt vorübergehend fehl
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000104» an
    Dann die Wissensexportantwort hat Status 500
    Und für den fehlgeschlagenen Schlüssel ist kein Wiederholungseintrag gespeichert
    Wenn die vorübergehende Exportstörung in «urinet» entfernt wird
    Und «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000104» an
    Dann die Wissensexportantwort hat Status 202
    Und für den Export gibt es genau einen Eintrag und einen Auftrag

  @req-17.18
  Szenario: Ein neuer Schlüssel startet bewusst einen zweiten Wissensexport
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000105» an
    Dann die Wissensexportantwort hat Status 202
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «00000000-0000-4000-8000-000000000106» an
    Dann die Wissensexportantwort hat Status 202
    Und die letzte Exportantwort hat eine andere ID als die erste
    Und für alle Export-IDs gibt es je einen Eintrag und Auftrag

  @req-17.18
  Szenario: Ein ungültiger Idempotenzschlüssel verhindert den Wissensexport
    Wenn «inhaber-urinet» fordert im Mandanten «urinet» einen Wissensexport mit Idempotency-Key «kein-uuid» an
    Dann die Wissensexportantwort hat Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
