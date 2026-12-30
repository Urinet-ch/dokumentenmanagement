# language: de
@spec-15
Funktionalität: Lese-Tokens ausstellen und verwalten
  Was ein Lese-Token lesen darf, beschreibt lesen.feature (Welle 50).

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und alle Logeinträge werden mitgeschnitten

  @req-1.1 @req-2.1 @req-2.4 @req-2.7 @req-6.3
  Szenario: Inhaber stellt nach Bestätigung ein Lese-Token aus
    Angenommen im Benutzerverzeichnis von «urinet» steht «inhaber-urinet» zuletzt als «inhaber-urinet» mit Rolle «INHABER»
    Wenn «inhaber-urinet» das Lese-Token «lesen» mit Ablauf «morgen» und Bestätigung true anlegt
    Dann enthält die Antwort das Token «lesen» genau dieses eine Mal, nicht zwischenspeicherbar
    Und der Alarm für Token «lesen» ist für den Überwachungstakt vorgemerkt
    Und für das Token «lesen» wurde 1 Alarm an «inhaber-urinet» zugestellt
    Und das Lese-Token «lesen» ist dem Inhaber «inhaber-urinet» zugeordnet und nur als Prüfwert gespeichert
    Wenn «inhaber-urinet» die Tokens auflistet
    Dann die Lese-Token-Liste enthält «lesen» mit Halter «inhaber-urinet» und ohne Geheimnis
    Und die Protokolleinsicht von «inhaber-urinet» nennt das Lese-Token «lesen» ohne Geheimnis
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-2.2 @req-2.7
  Szenario: Ohne Bestätigung oder mit ungültigem Ablauf wird nicht ausgestellt
    Wenn «inhaber-urinet» das Lese-Token «unbestaetigt» mit Ablauf «morgen» und Bestätigung false anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und in «urinet» ist kein Lese-Token «unbestaetigt» angelegt
    Wenn «inhaber-urinet» das Lese-Token «fehlt» mit Ablauf «morgen» und Bestätigung fehlt anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und in «urinet» ist kein Lese-Token «fehlt» angelegt
    Wenn «inhaber-urinet» das Lese-Token «ohne» mit Ablauf «ohne» und Bestätigung true anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und in «urinet» ist kein Lese-Token «ohne» angelegt
    Wenn «inhaber-urinet» das Lese-Token «spaet» mit Ablauf «zu-spaet» und Bestätigung true anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und in «urinet» ist kein Lese-Token «spaet» angelegt

  @req-2.5 @req-2.8
  Szenario: Ablauf ändern und Lese-Token widerrufen
    Wenn «inhaber-urinet» das Lese-Token «verwaltung» mit Ablauf «morgen» und Bestätigung true anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 201
    Und das Lese-Token «verwaltung» hat im Protokoll von «urinet» die Aktion «SCHLUESSEL_ANLEGEN» mit Halter und Ablauf
    Und Alarm und Protokoll «SCHLUESSEL_ANLEGEN» von Token «verwaltung» enthalten dieselbe Quelladresse
    Wenn «inhaber-urinet» den Ablauf des Tokens «verwaltung» auf «zu-spaet» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn «inhaber-urinet» den Ablauf des Tokens «verwaltung» entfernt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn «inhaber-urinet» den Ablauf des Tokens «verwaltung» auf «in-einem-jahr» setzt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Und das Lese-Token «verwaltung» hat im Protokoll von «urinet» die Aktion «SCHLUESSEL_AENDERN» mit Halter und Ablauf
    Und Alarm und Protokoll «SCHLUESSEL_AENDERN» von Token «verwaltung» enthalten dieselbe Quelladresse
    Und für das Token «verwaltung» wurden 2 Alarme an «inhaber-urinet» zugestellt
    Wenn «inhaber-urinet» das Token «verwaltung» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Und das Lese-Token «verwaltung» hat im Protokoll von «urinet» die Aktion «SCHLUESSEL_WIDERRUF» mit Halter und Ablauf
    Wenn das Token «verwaltung» die Tokens auflistet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401 und Fehlercode «NICHT_ANGEMELDET»

  @req-2.5
  Szenario: Die Verwaltungsliste enthält die letzte Verwendung
    Angenommen für «urinet» gibt es das Lese-Token «verwendung»
    Und das Lese-Token «verwendung» die Dokumentarten liest
    Und «inhaber-urinet» die Lese-Tokens auflistet
    Dann enthält die Verwaltungsliste das Lese-Token «verwendung» mit Halter, Ablauf und letzter Verwendung

  @req-2.3
  Szenario: Ablauf wird bei jeder Anfrage geprüft
    Wenn «inhaber-urinet» das Lese-Token «ablauf» mit Ablauf «morgen» und Bestätigung true anlegt
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 201
    Angenommen das Ablaufdatum des Tokens «ablauf» liegt in der Vergangenheit
    Wenn das Token «ablauf» die Tokens auflistet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 401 und Fehlercode «NICHT_ANGEMELDET»

  @req-2.1
  Szenario: Ein Lese-Token entsteht auch per Kommando
    Wenn das Lese-Kommando für «urinet» das Token «kommando» mit Ablauf «morgen» ausstellt
    Dann das Lese-Kommando endet mit Exit 0
    Und für das Token «kommando» wurde 1 Alarm an «system-kommando» zugestellt
    Und das Lese-Token «kommando» hat im Protokoll von «urinet» die Aktion «SCHLUESSEL_ANLEGEN» mit Halter und Ablauf
    Und kein Logeintrag enthält das Geheimnis eines Tokens

  @req-2.2
  Szenario: Das Kommando verlangt einen begrenzten Ablauf
    Wenn das Lese-Kommando für «urinet» das Token «kommandoohne» mit Ablauf «ohne» ausstellt
    Dann das Lese-Kommando endet mit Exit 1
    Und in «urinet» ist kein Lese-Token «kommandoohne» angelegt
    Wenn das Lese-Kommando für «urinet» das Token «kommandospaet» mit Ablauf «zu-spaet» ausstellt
    Dann das Lese-Kommando endet mit Exit 1
    Und in «urinet» ist kein Lese-Token «kommandospaet» angelegt

  @teilnachweis-5.3 @infra-privat-konfiguration-testaufraeumen
  Szenario: Ein Lese-Token kann für den Privatmandanten ausgestellt werden
    Angenommen der Mandant «urinet» ist privat konfiguriert
    Wenn das Lese-Kommando für «urinet» das Token «privat» mit Ablauf «morgen» ausstellt
    Dann das Lese-Kommando endet mit Exit 0
