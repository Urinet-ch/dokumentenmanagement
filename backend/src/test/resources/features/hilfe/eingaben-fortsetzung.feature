# language: de
@spec-07 @browser @attrappe
Funktionalität: Formulareingaben nach abgelaufener Anmeldung

  @req-4.8
  Szenario: Eine Chatfrage bleibt nach erneuter Anmeldung im selben Tab erhalten und wird nicht gesendet
    Angenommen die Chat-Schnittstelle ist eine Attrappe
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Und Keycloak stellt Tokens mit 300 Sekunden Gültigkeit aus
    Wenn ich die Seite «/chat» öffne
    Und die Uhr der Anmeldung ist steuerbar
    Und ich mich anmelde
    Und ich «Welche Fristen gelten?» in das Eingabefeld schreibe
    Und Keycloak die Erneuerung der Sitzung ablehnt
    Und ich auf den Ablauf der Sitzung warte
    Wenn ich mich anmelde
    Dann ist die Chatfrage wiederhergestellt und wurde nicht gesendet

  @req-4.8
  Szenario: Geänderte Metadaten in der Dokumentansicht bleiben nach erneuter Anmeldung erhalten und werden nicht gespeichert
    Angenommen das Archiv liefert synthetische Suchtreffer
    Und die Uhr der Anmeldung ist steuerbar
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und ich die Suche über das Menü öffne
    Wenn ich nach «Seedorf» suche
    Und ich den Treffer «Rechnung Vereinsfest Seedorf» öffne
    Und ich den Knopf «Metadaten bearbeiten» wähle
    Und ich den Titel auf «Noch nicht gespeichert» ändere
    Und Keycloak die Erneuerung der Sitzung ablehnt
    Und ich auf den Ablauf der Sitzung warte
    Wenn ich mich anmelde
    Dann ist der geänderte Titel «Noch nicht gespeichert» wiederhergestellt und nichts gespeichert

  @req-4.8
  Szenario: Geänderte Angaben in zwei offenen Karten des Eingangskorbs bleiben nach erneuter Anmeldung erhalten
    Angenommen der Eingangskorb enthält:
      | titel         | art      | datum      |
      | Beispielbeleg | QUITTUNG | 2026-11-03 |
      | Zweiter Beleg | QUITTUNG | 2026-11-04 |
    Und die Uhr der Anmeldung ist steuerbar
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Und ich beim Eintrag «Beispielbeleg» auf «Angaben ändern» tippe
    Und ich beim Eintrag «Beispielbeleg» in «Titel» «Erster offener Titel» eingebe
    Und ich beim Eintrag «Zweiter Beleg» auf «Angaben ändern» tippe
    Und ich beim Eintrag «Zweiter Beleg» in «Titel» «Zweiter offener Titel» eingebe
    Und Keycloak die Erneuerung der Sitzung ablehnt
    Und ich auf den Ablauf der Sitzung warte
    Wenn ich mich anmelde
    Dann ist der geänderte Titel «Erster offener Titel» wiederhergestellt und nichts gespeichert
    Und ist der geänderte Titel «Zweiter offener Titel» wiederhergestellt und nichts gespeichert
