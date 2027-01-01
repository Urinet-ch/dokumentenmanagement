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
