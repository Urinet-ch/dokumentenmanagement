# language: de
@spec-09
Funktionalität: Fachliche Dubletten und Hauptfassung

  @req-10.3 @req-11.1 @req-11.2 @req-11.3 @req-11.4 @req-11.5 @req-11.6 @req-11.7 @req-11.9 @req-11.10
  Szenario: Alias wird erkannt, bessere Quelle vorgeschlagen und Hauptfassung versioniert gewechselt
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und im Mandanten «urinet» gibt es den CRM-Kontakt «Synthetischer Dublettenpartner» mit der crmId «K-SYNTH-DUBLETTE-295»
    Und der Dublettentest hat einen Alias zu einer synthetischen Rechnungsnummer
    Wenn der Generator legt beide Dublettenkandidaten ab
    Und die Quellläufe der Dubletten sind vorbereitet
    Dann zeigt der Quelllauf des alten Dublettenkandidaten 0 fachliche Dubletten
    Und der Worker die Generator-Aufträge abarbeitet
    Dann wird ein sicherer Dublettentreffer mit Hauptfassungswechsel vorgeschlagen
    Und sind Alias und Dublettenentscheid vom anderen Mandanten getrennt
    Und weist das Archiv unerlaubte A7- und A9-Entscheide ab
    Und zeigt das Archiv unsichtbare Dubletten ohne Gegenstück-ID
    Und verweigert das Archiv die Bestätigung mit DUBLETTE_OFFEN
    Wenn der Inhaber den Hauptfassungswechsel entscheidet
    Dann sind die Hauptfassungen und Metadatenversionen korrekt gespeichert
    Und zeigt der Quelllauf des alten Dublettenkandidaten 1 fachliche Dubletten
    Und zeigt der Quelllauf des anderen Mandanten 1 fachliche Dubletten
    Und bleibt der Zähler nach einem wiederholten Entscheid bei 1
    Wenn der Inhaber die Hauptfassung zum Quelllauf-Dokument zurückwechselt
    Dann zeigt der Quelllauf des alten Dublettenkandidaten 0 fachliche Dubletten
    Und bleibt die Nebenfassung ohne Quelllauf ungezählt

  @req-11.1 @req-11.2 @req-11.10
  Szenario: KI-Vorschläge werden verglichen und ein verzögerter Vergleich sperrt die Bestätigung
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit
    Wenn zwei synthetische Belege denselben KI-Vorschlag erhalten und der Vergleich verzögert wird
    Dann erkennt das Archiv den archivierten und den unbestätigten Beleg als sichere Dubletten

  @req-11.1 @req-11.2
  Szenario: Betrag und Datum aus zwei KI-Vorschlägen ergeben eine wahrscheinliche Dublette
    Angenommen die Verarbeitung ist bereit
    Und das Sprachmodell ist bereit
    Wenn zwei synthetische Belege mit gleichem Partner und unterschiedlichen Nummern KI-Vorschläge erhalten
    Dann erkennt das Archiv die unbestätigten Belege als wahrscheinliche Dubletten

  @req-11.6 @req-11.7
  Szenariogrundriss: Verknüpfungen werden versioniert und nur einmal entschieden
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und ein verwerfbarer synthetischer Dublettentreffer liegt vor
    Wenn der Inhaber den Dublettentreffer als «<aktion>» entscheidet
    Dann ist die Verknüpfung «<aktion>» mit Grund und Nebenfassung gespeichert
    Und ein zweiter Dublettenentscheid ergibt DUBLETTE_STATUS

    Beispiele:
      | aktion        |
      | FASSUNG       |
      | UNTERSCHRIEBEN |
      | ANHANG        |

  @req-11.6
  Szenario: Ein Inhaber verwirft eine fachliche Dublette
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und ein verwerfbarer synthetischer Dublettentreffer liegt vor
    Wenn der Inhaber den Dublettentreffer als «VERWERFEN» entscheidet
    Dann ist das Dokument mit Grund verworfen und die Dublettenbeziehung gespeichert
    Und ein zweiter Dublettenentscheid ergibt DUBLETTE_STATUS

  @req-11.3
  Szenario: Aliasse bilden keine Ketten
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und der Dublettentest hat einen Alias zu einer synthetischen Rechnungsnummer
    Dann lehnt das Archiv einen Alias vom bisherigen Ziel zu einer weiteren Nummer ab

  @req-11.3
  Szenario: Nur der Inhaber kann einen Alias entfernen
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und der Dublettentest hat einen Alias zu einer synthetischen Rechnungsnummer
    Wenn der Mitarbeiter den Alias zu löschen versucht
    Dann wird das Löschen des Alias mit 403 abgelehnt
    Wenn der Inhaber den unveränderten Alias löscht
    Dann ist der Alias gelöscht

  @req-11.3 @alias-put-fremdmandant
  Szenario: Schreibzugriffe auf Alias bleiben je Mandant getrennt
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und der Dublettentest hat einen Alias zu einer synthetischen Rechnungsnummer
    Wenn der Inhaber des anderen Mandanten denselben Alias anders zuordnet
    Dann bleibt die Alias-Zuordnung je Mandant getrennt
