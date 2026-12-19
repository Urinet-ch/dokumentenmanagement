# language: de
# Browser-Teilnachweis für das Schema-gesteuerte Erfassen im Eingangskorb. Die API-Attrappe liefert synthetische Daten.
@spec-05 @browser @attrappe
Funktionalität: Felder je Dokumentart im Eingangskorb

  Grundlage:
    Angenommen das Archiv kennt die Dokumentart «Bulletin» mit dem Pflichtfeld «verband» als Mehrfachauswahl «vhf, gsk» mit den Beschriftungen «VHF, GSK»
    Und der Eingangskorb enthält:
      | titel      | art      | datum      |
      | Merkblatt  | QUITTUNG | 2026-11-02 |

  @req-7.5
  Szenario: Beim Artwechsel erscheinen die Zusatzfelder der neuen Dokumentart
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Und ich beim Eintrag «Merkblatt» auf «Angaben ändern» tippe
    Und ich beim Eintrag «Merkblatt» die Art «Bulletin» wähle
    Und ich beim Eintrag «Merkblatt» im Feld «Verband» «VHF» ankreuze
    Dann ist beim Eintrag «Merkblatt» im Feld «Verband» «VHF» angekreuzt
    Wenn ich beim Eintrag «Merkblatt» auf «Bestätigen» tippe
    Dann hat das Archiv für «Merkblatt» die Zusatzangabe «verband» als Liste «vhf» gespeichert und bestätigt

  @req-8.11 @req-8.12
  Szenario: Probe bleibt markiert und wird nur mit vollständigen Feldbewertungen bestätigt
    Angenommen der Eingangskorb enthält:
      | titel       | art      | datum      |
      | Probe-Beleg | QUITTUNG | 2026-11-02 |
    Und der Vorschlag «Probe-Beleg» ist eine Probe aus Lauf «lauf-beendet»
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eintrag «Probe-Beleg» den Probelaufvorschlag dauerhaft als «Probe»
    Wenn ich beim Eintrag «Probe-Beleg» auf «Probe bewerten und erfassen» tippe
    Dann sind beim Probe-Eintrag «Probe-Beleg» Art und Belegdatum nicht vorbelegt
    Und ist die Probenbewertung bei 375 und 1280 px in beiden Farbschemata barrierefrei
    Wenn ich beim Eintrag «Probe-Beleg» auf «Bestätigen» tippe
    Dann ist die Probenbewertung unvollständig
    Und hat das Archiv nichts bestätigt
    Wenn ich alle Felder der Probe bewerte
    Und ich beim Eintrag «Probe-Beleg» die Art «Quittung» wähle
    Und ich beim Eintrag «Probe-Beleg» in «Belegdatum» «2026-11-02» eingebe
    Und ich beim Eintrag «Probe-Beleg» auf «Bestätigen» tippe
    Dann hat das Archiv «Probe-Beleg» bestätigt
    Und hat die Attrappe die Probenbewertungen je Feld erhalten

  @req-8.11 @req-8.12
  Szenario: Artkorrektur mit abweichenden Feldern, Bestätigung gelingt, Bewertungen gehören zur Probe-Art
    Angenommen der Eingangskorb enthält:
      | titel          | art                 | datum      |
      | Korrigierte Probe | LIEFERANTENRECHNUNG | 2026-11-02 |
    Und der Vorschlag «Korrigierte Probe» ist eine Probe aus Lauf «lauf-beendet»
    Und die Probe-Art und die korrigierte Art haben unterschiedliche KI-Felder
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Und ich beim Eintrag «Korrigierte Probe» auf «Probe bewerten und erfassen» tippe
    Und ich beim Eintrag «Korrigierte Probe» die Art «Quittung» wähle
    Und ich alle Felder der Probe bewerte
    Und ich beim Eintrag «Korrigierte Probe» in «Belegdatum» «2026-11-02» eingebe
    Und ich beim Eintrag «Korrigierte Probe» auf «Bestätigen» tippe
    Dann hat das Archiv «Korrigierte Probe» bestätigt
    Und gehören die gesendeten Bewertungen zur ursprünglichen Probe-Art

  @req-8.11
  Szenario: Reguläre Bestätigung sendet keine Probenbewertungen
    Angenommen der Eingangskorb enthält:
      | titel          | art      | datum      |
      | Normales Dokument | QUITTUNG | 2026-11-02 |
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Und ich beim Eintrag «Normales Dokument» auf «Bestätigen» tippe
    Dann hat das Archiv «Normales Dokument» bestätigt
    Und hat die Bestätigung keine Probenbewertungen

  @req-8.11
  Szenario: Laufende Probelaufvorschläge sind bereits als Probe gekennzeichnet
    Angenommen der Eingangskorb enthält:
      | titel       | art      | datum      |
      | Laufende Probe | QUITTUNG | 2026-11-02 |
    Und der Vorschlag «Laufende Probe» ist eine Probe aus Lauf «lauf-aktiv»
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eintrag «Laufende Probe» den Probelaufvorschlag dauerhaft als «Probe»

  @req-8.11
  Szenario: Probelauf-Einträge bleiben nach Mandanten getrennt
    Angenommen das Archiv hat getrennte Probelauf-Einträge je Mandant
    Wenn ich als «inhaber» im Mandanten «urinet» den Eingangskorb auf dem Handy öffne
    Dann zeigt der Eingangskorb nur den Probe-Eintrag «Probe UriNet»
    Wenn ich in einem neuen Browser-Tab als «inhaber» im Mandanten «vhf-gsk» den Eingangskorb öffne
    Dann zeigt der Eingangskorb nur den Probe-Eintrag «Probe VHF»
