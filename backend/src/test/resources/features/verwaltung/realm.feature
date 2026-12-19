# language: de
@spec-06
Funktionalität: Realm-Konfiguration für die Benutzerverwaltung
  Teilprüfungen zu 4.9 und 7.4: Die Szenarien weisen weder den Token-Widerruf noch den vollständigen Einladungsablauf nach.
  Die weiteren Wirkungen der Benutzerverwaltung folgen in den Aufgaben 19.7 bis 19.10.

  @teilnachweis-4.9
  Szenario: Der Realm begrenzt die Lebensdauer von Access-Tokens auf fünf Minuten
    Dann beträgt die Access-Token-Lebensdauer des Realm-Exports 300 Sekunden

  @teilnachweis-7.4
  Szenario: Der Realm schützt Passwörter und versendet Einladungen mit TOTP-Einrichtung
    Dann verlangt der Realm-Export Passwörter mit mindestens 12 Zeichen ohne Benutzername oder E-Mail
    Und jeder neue Benutzer muss TOTP einrichten
    Und sendet Keycloak eine Einladung ohne Passwort und mit TOTP-Einrichtung an Mailpit

  @req-10.9
  Szenario: Google bleibt auf verknüpfte Konten mit TOTP beschränkt
    Dann verweigert der Google-Erstlogin unbekannte Konten
    Und ist die Google-Verknüpfung nur administrativ möglich
    Und verlangt die Google-Anmeldung weiterhin TOTP

  @req-9.5
  Szenariogrundriss: Inhaber-Tokens tragen nur den zugewiesenen Mandanten
    Wenn sich «<benutzer>» mit Passwort und TOTP anmeldet
    Dann enthält das Token die Rolle «inhaber» und den Mandanten «<mandant>»

    Beispiele:
      | benutzer             | mandant           |
      | inhaber-urinet       | urinet            |
      | inhaber-privat-test  | verwaltung-isolation |
