# language: de
# API-Token-Verwaltung in der PWA gegen das echte Archiv im Testmodus. Alle Tokens und Dateien sind synthetisch.
@spec-01 @browser
Funktionalität: API-Tokens in der PWA

  @req-2.5 @passkey @infra-passkey-testaufraeumen
  Szenario: Passkey-Step-up meldet die Authentisierungsstufe im Access-Token
    Angenommen ein Testbenutzer hat einen Passkey eingerichtet
    Wenn er die Passkey-Stufe für die Token-Ausstellung anfordert
    Dann enthält das Access-Token die Passkey-Stufe und eine frische Anmeldezeit

  @req-2.5 @passkey @infra-passkey-testaufraeumen
  Szenario: Die gewöhnliche Anmeldung bleibt ohne Passkey-Stufe
    Angenommen ein Testbenutzer ist mit Passwort und TOTP angemeldet
    Dann meldet das Access-Token der gewöhnlichen Anmeldung nicht die Passkey-Stufe

  @req-2.5 @passkey @infra-passkey-testaufraeumen
  Szenario: Passwort und TOTP allein erreichen die Passkey-Stufe nicht
    Angenommen ein Testbenutzer ohne Passkey existiert
    Wenn er die Passkey-Stufe mit Passwort und TOTP anfordert
    Dann ist die Passkey-Anmeldung noch nicht abgeschlossen

  @req-2.5
  Szenariogrundriss: Inhaber sieht die Nutzung und widerruft ein API-Token bei <breite> Pixeln
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und ein Bildschirm mit <breite> Pixel Breite
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und im Mandanten «urinet» gibt es ein nie genutztes und ein einmal genutztes API-Token
    Und ich im Menü «API-Tokens» wähle
    Dann sehe ich das nie genutzte API-Token vor dem genutzten
    Und scrollt die Tokenliste innerhalb ihres Rahmens, ohne dass die Seite seitlich scrollt
    Und ragt nichts über den Bildschirm hinaus
    Wenn ich die Aktionen des genutzten API-Tokens öffne
    Und ich das genutzte API-Token mit Bestätigung widerrufe
    Dann das API-Token ist widerrufen und erhält bei Verwendung HTTP 401

    Beispiele:
      | breite |
      | 320    |
      | 375    |

  @req-2.5
  Szenario: Inhaber stellt nach Bestätigung des Umfangs ein Generator-Token aus
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und ein Bildschirm mit 375 Pixel Breite
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und ich im Menü «API-Tokens» wähle
    Wenn ich ein Generator-Token zur Ausstellung vorbereite
    Dann ist die Generator-Ausstellung bis zur ausdrücklichen Bestätigung gesperrt
    Wenn ich den Umfang des Generator-Tokens bestätige und es ohne Ablaufdatum ausstelle
    Dann wird das Generator-Token nur einmal angezeigt und anschliessend widerrufen

  @req-2.5
  Szenario: Ablaufdatum eines API-Tokens mit beschriftetem Datumsfeld setzen
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und ein Bildschirm mit 375 Pixel Breite
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und im Mandanten «urinet» gibt es ein nie genutztes und ein einmal genutztes API-Token
    Und ich im Menü «API-Tokens» wähle
    Wenn ich die Aktionen des nie genutzten API-Tokens öffne
    Und ich dem nie genutzten API-Token ein Ablaufdatum gebe
    Dann sehe ich das Ablaufdatum des API-Tokens und es ist gespeichert

  @req-2.5
  Szenario: Laden und Fehler der Tokenliste sind bei 320 Pixeln zugänglich
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und ein Bildschirm mit 320 Pixel Breite
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und die API-Token-Liste lädt verzögert und schlägt fehl
    Wenn ich im Menü «API-Tokens» wähle
    Dann sind Laden, Fehler und Wiederholen der API-Token-Liste zugänglich

  Szenariogrundriss: Aktionen sind auf verschiedenen Bildschirmen zugänglich
    Angenommen die PWA spricht mit dem Archiv im Testmodus
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und im Mandanten «urinet» gibt es ein nie genutztes und ein einmal genutztes API-Token
    Und ich im Menü «API-Tokens» wähle
    Dann ist das Token-Aktionsmenü mit Tastatur und ohne Sichtbefund zugänglich
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-2.20
  Szenariogrundriss: Andere Rollen können API-Tokens nicht verwalten (<rolle>)
    Angenommen Keycloak kennt mich als «<rolle>» im Mandanten «<mandant>»
    Wenn ich die Seite «/verwaltung/api-tokens» öffne
    Und ich mich anmelde
    Dann bin ich auf der Seite «/»
    Und sehe ich im Menü genau «<menü>»
    Und hat die PWA die API-Tokens nicht abgerufen

    Beispiele:
      | rolle            | mandant | menü                          |
      | mitarbeiter      | urinet  | Übersicht, Eingangskorb, Erfassen, Suche, Chat, Trennblätter, Wissen |
      | treuhaender      | urinet  | Übersicht, Eingangskorb, Suche, Chat, Stapel, Wissen, Vollständigkeit, Jahresexport, Quellen |
      | geschaeftsstelle | vhf-gsk | Übersicht, Eingangskorb, Erfassen, Suche, Chat, Trennblätter, Stapel, Kontakte, Wissen, Wissensentwürfe, Vollständigkeit, Quellen |
