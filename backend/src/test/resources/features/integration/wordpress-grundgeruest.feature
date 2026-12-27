# language: de
@spec-03 @wordpress
Funktionalität: WordPress-Grundgerüst
  Die Webseite verwendet das Archiv nur serverseitig und trennt ihre Ergebnisse nach Zugriffsstufe.

  @req-7.1
  Szenario: Beide Webseiten-Schlüssel bleiben auf dem Server
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn die Webseiten-Schlüssel und die Rolle der Geschäftsstelle eingestellt werden
    Dann sind die Schlüssel verschlüsselt gespeichert und auf der Einstellungsseite nicht sichtbar

  @req-7.1
  Szenario: Die Einstellungsseite zeigt Rollennamen als Text
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn ein Rollenname auf der Einstellungsseite angezeigt wird
    Dann bleibt der Rollenname Text und der Schlüssel verborgen

  @req-7.1
  Szenario: Die Dateiansicht prüft den dokumentbezogenen Nonce
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn die Dateiansicht mit verschiedenen Nonces aufgerufen wird
    Dann prüft das Plugin den Nonce für das angeforderte Dokument

  @req-7.1
  Szenario: Die Einstellungsanfrage ohne Content-Length bleibt begrenzt
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn die Einstellungsdaten ohne Längenangabe als Eingabestrom eintreffen
    Dann prüft das Plugin die Grösse und das feste Schema der Anfrage

  @req-7.2
  Szenario: Shortcodes und Gutenberg-Blöcke sind registriert
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn alle Archiv-Shortcodes und Gutenberg-Blöcke eingerichtet sind
    Dann sind alle Archiv-Shortcodes und Gutenberg-Blöcke registriert

  @req-7.3 @req-7.4
  Szenario: Die höchste WordPress-Rolle bestimmt den getrennten Cache
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn Gäste, Mitglieder und Personen mit beiden Rollen Dokumente abrufen
    Dann meldet das Plugin die jeweilige höchste Stufe und trennt die Cache-Einträge

  @req-7.5
  Szenario: Ein nicht erreichbares Archiv bricht die Webseite nicht ab
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn das Archiv nicht erreichbar ist
    Dann liefert das Plugin eine freundliche Meldung ohne technische Einzelheiten

  @req-7.9
  Szenario: Der Änderungs-Feed invalidiert alte Dokumente sofort
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn ein Dokument im Lese-Feed zurückgezogen wird oder der Feed ausfällt
    Dann gibt das Plugin keinen veralteten Cache aus und bricht bei Feed-Ausfall geschlossen ab

  @req-5.8 @req-6.2 @req-7.6
  Szenario: Die Liste filtert nach öffentlichen Werten und zeigt Chatquellen und Hinweis
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn Besucher die Archivliste und den Chat öffnen
    Dann zeigt das Plugin dynamische Filter, Seitennavigation und lesbare Chatquellen
    Und übernimmt die Plugin-Ausgabe die Theme-Schrift und besteht WCAG 2.1 AA

  @req-7.8
  Szenario: Download-Sperren laufen ab und grosse Streams melden ihre Länge
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn Download-Sperren ausfallen und ein grosser Download gestreamt wird
    Dann prüft das Plugin ablaufende Sperren und die Länge eines Teil-Streams

  @req-7.8
  Szenario: Ein Besucher kann die gemeinsame Suchgrenze nicht aufbrauchen
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn ein Besucher im selben Zeitfenster zu oft sucht
    Dann lehnt das Plugin weitere Suchen ohne Archivaufruf ab, bis das Zeitfenster abgelaufen ist

  @req-7.10
  Szenario: Das Erfassungsformular folgt dem Art-Schema
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn die Geschäftsstelle die Erfassungsseite öffnet
    Dann zeigt das Plugin Schema-Felder und sperrt die öffentliche Zugriffsstufe

  @req-7.7
  Szenario: Das Plugin funktioniert mit unterstütztem WordPress und PHP
    Angenommen ein WordPress mit dem Archiv-Plugin
    Wenn das Plugin mit der unterstützten PHP-Version und WordPress geprüft wird
    Dann bestehen die Plugin-Tests und die WordPress-Coding-Standards-Prüfung
