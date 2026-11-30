# language: de
@spec-09
Funktionalität: Fachliche Dubletten und Hauptfassung

  @req-11.1 @req-11.2 @req-11.3 @req-11.4 @req-11.5 @req-11.6 @req-11.7 @req-11.9 @req-11.10
  Szenario: Alias wird erkannt, bessere Quelle vorgeschlagen und Hauptfassung versioniert gewechselt
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und im Mandanten «urinet» gibt es den CRM-Kontakt «Synthetischer Dublettenpartner» mit der crmId «K-SYNTH-DUBLETTE-295»
    Und der Dublettentest hat einen Alias zu einer synthetischen Rechnungsnummer
    Wenn der Generator legt beide Dublettenkandidaten ab
    Und der Worker die Generator-Aufträge abarbeitet
    Dann wird ein sicherer Dublettentreffer mit Hauptfassungswechsel vorgeschlagen
    Und sind Alias und Dublettenentscheid vom anderen Mandanten getrennt
    Und weist das Archiv unerlaubte A7- und A9-Entscheide ab
    Und zeigt das Archiv unsichtbare Dubletten ohne Gegenstück-ID
    Und verweigert das Archiv die Bestätigung mit DUBLETTE_OFFEN
    Wenn der Inhaber den Hauptfassungswechsel entscheidet
    Dann sind die Hauptfassungen und Metadatenversionen korrekt gespeichert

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
