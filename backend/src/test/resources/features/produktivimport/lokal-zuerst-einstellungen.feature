# language: de
@spec-09 @infra-konfigurationsgrenzen-testsetup @infra-einstellungen-rest-testaufraeumen
Funktionalität: Erstklassifizierung je Mandant einstellen
  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und die Ausgangsstände der Einstellungen sind gemerkt

  @req-18.1
  Szenario: Nur der Inhaber schaltet den eigenen Mandanten auf lokale Erstklassifizierung
    Dann zeigt der Katalog den Standard und die Auswahlwerte der Erstklassifizierung
    Wenn der Inhaber die Erstklassifizierung auf «lokal-zuerst» setzt
    Dann ist nur der eigene Mandant auf «lokal-zuerst» und ein Mitarbeiter darf nicht umstellen
    Und ist der zweite Einstellungsstand unverändert
