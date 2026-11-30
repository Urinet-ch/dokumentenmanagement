# language: de
@spec-09
Funktionalität: Hauptfassungen in Auswertungen

  @req-11.8
  Szenario: Derselbe Beleg aus drei Quellen wird einmal gezählt und exportiert
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Angenommen im Mandanten «urinet» liegen diese Chat-Dokumente:
      | name            | art               | titel                           | text                            | datum      | quelle    | partner                 | belegnummer | betrag | faelligkeit | vertraulichkeit | bestaetigt | erfasser      | status     |
      | QUELLE_GENERATOR | AUSGANGSRECHNUNG | Synthetische Rechnung Hauptteil | Synthetische Rechnung Hauptteil | 2076-05-01 | GENERATOR | Synthetischer Aussteller | 2076-001    | 100.00 | 2076-05-30  | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |
      | QUELLE_DRIVE     | AUSGANGSRECHNUNG | Synthetische Rechnung Hauptteil | Synthetische Rechnung Hauptteil | 2076-05-01 | DRIVE     | Synthetischer Aussteller | 2076-001    | 100.00 | 2076-05-30  | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |
      | QUELLE_SCAN      | AUSGANGSRECHNUNG | Synthetische Rechnung Hauptteil | Synthetische Rechnung Hauptteil | 2076-05-01 | SCAN      | Synthetischer Aussteller | 2076-001    | 100.00 | 2076-05-30  | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |
    Und die Chat-Dokumente «QUELLE_DRIVE,QUELLE_SCAN» sind Fassungen von «QUELLE_GENERATOR»
    Wenn «inhaber-urinet» im Chat die Kennzahl «EINNAHMEN» von «2076-01-01» bis «2076-12-31» nach «KEINE» auf Basis «BELEGDATUM» abfragt
    Dann ist die Summe der Kennzahl «CHF 100.00» bei 1 Belegen und der Datenstand lautet «nach Rechnungsdatum, 1 Rechnung»
    Und die Kennzahl nennt 0 ausgeschlossene Fremdwährungsbelege und die Belege «QUELLE_GENERATOR»
    Dann findet «inhaber-urinet» mit dokumente_suchen diese Treffer:
      | frage                            | partner | art               | neueste | treffer           |
      | Synthetische Rechnung Hauptteil |         | AUSGANGSRECHNUNG |         | QUELLE_GENERATOR |
    Wenn «inhaber-urinet» im Chat die offenen Posten zum Stichtag «2076-06-01» für «EINNAHME» abfragt
    Dann lauten die offenen Posten der Reihe nach:
      | dokument         | belegnummer | partner                  | betrag       | faelligkeit | ueberfaellig | zahlstatus |
      | QUELLE_GENERATOR | 2076-001    | Synthetischer Aussteller | CHF 100.00   | 30.05.2076  | ja           | UNBEKANNT  |

  Szenario: Ein Suchbegriff nur in der Nebenfassung bleibt unter Wahrung der Sichtrechte auffindbar
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Angenommen im Mandanten «urinet» liegen diese Chat-Dokumente:
      | name          | art      | titel               | text                 | datum      | vertraulichkeit | bestaetigt | erfasser       | status     |
      | HAUPT         | QUITTUNG | Hauptdokument       | Synthetischer Beleg  | 2076-01-01 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |
      | NEBEN         | QUITTUNG | Weitere Fassung     | Zirbelanmerkung      | 2076-01-01 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |
      | GEHEIM        | QUITTUNG | Vertrauliche Anlage | Eibenanmerkung       | 2076-01-01 | INTERN          | ja         | inhaber-urinet | ARCHIVIERT |
    Und im Mandanten «vhf-gsk» liegen diese Chat-Dokumente:
      | name   | art      | titel           | text            | datum      | vertraulichkeit | bestaetigt | erfasser           | status     |
      | FREMD  | BULLETIN | Fremder Treffer | Zirbelanmerkung | 2076-01-01 | NORMAL          | ja         | inhaber-vhf-gsk    | ARCHIVIERT |
    Und die Chat-Dokumente «NEBEN,GEHEIM» sind Fassungen von «HAUPT»
    Dann findet «inhaber-urinet» im Volltext zu «Zirbelanmerkung» genau den Treffer «NEBEN»
    Und findet «mitarbeiter-urinet» im Volltext zu «Eibenanmerkung» keine Treffer

  Szenario: Eine sichtbare Nebenfassung verrät keine unsichtbare Hauptfassung
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Angenommen im Mandanten «urinet» liegen diese Chat-Dokumente:
      | name          | art      | titel               | text                 | datum      | vertraulichkeit | bestaetigt | erfasser       | status     |
      | HAUPT         | QUITTUNG | Vertraulicher Beleg | Anderer Text         | 2076-01-01 | INTERN          | ja         | inhaber-urinet | ARCHIVIERT |
      | NEBEN         | QUITTUNG | Sichtbare Anlage    | Eschenanmerkung      | 2076-01-01 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |
    Und die Chat-Dokumente «NEBEN» sind Fassungen von «HAUPT»
    Dann findet «mitarbeiter-urinet» im Volltext zu «Eschenanmerkung» genau den Treffer «NEBEN»

  Szenario: Filter ohne Suchbegriff zeigen eine sichtbare Nebenfassung bei unsichtbarer Hauptfassung
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und im Mandanten «urinet» liegen diese Suchdokumente:
      | name   | art      | titel               | text              | datum      | vertraulichkeit | bestaetigt | erfasser       | status     |
      | HAUPT  | QUITTUNG | Vertraulicher Beleg | Anderer Text      | 2076-01-01 | INTERN          | ja         | inhaber-urinet | ARCHIVIERT |
      | NEBEN  | QUITTUNG | Sichtbare Anlage    | Synthetischer Text | 2076-01-02 | NORMAL         | ja         | inhaber-urinet | ARCHIVIERT |
      | NEBEN2 | QUITTUNG | Weitere Anlage      | Synthetischer Text | 2076-01-03 | NORMAL         | ja         | inhaber-urinet | ARCHIVIERT |
    Und die Suchdokumente «NEBEN» sind Fassungen von «HAUPT»
    Und die Suchdokumente «NEBEN2» sind Fassungen von «NEBEN»
    Wenn «mitarbeiter-urinet» sucht mit:
      | geschaeftsjahr | 2076 |
    Dann ist die Gesamtzahl 1
    Und lauten die Treffer der Reihe nach «NEBEN2»
    Und die Treffer enthalten «HAUPT» nicht
    Wenn «inhaber-urinet» sucht mit:
      | geschaeftsjahr | 2076 |
    Dann ist die Gesamtzahl 1
    Und lauten die Treffer der Reihe nach «HAUPT»

  Szenariogrundriss: Gefilterte Suche wählt und zählt passende sichtbare Fassungen
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Wenn «inhaber-urinet» legt die Klassifikation mit dem aktuellen Stand an:
      """
      {"code":"fachgebiet","name":"Fachgebiet","werte":[{"code":"bau","name":"Bau"}],
       "mehrfach":true,"kiVorschlag":false,"suchfilter":true,"oeffentlichFilter":false}
      """
    Dann antwortet die Klassifikationsverwaltung mit Status 201
    Wenn «inhaber-urinet» ordnet die Klassifikation «fachgebiet» der Dokumentart «PROJEKTDOKUMENT» mit dem Standardwert «bau» zu
    Dann antwortet die Klassifikationsverwaltung mit Status 201
    Angenommen im Mandanten «urinet» liegen diese Suchdokumente:
      | name  | art             | titel         | text            | datum        | vertraulichkeit | bestaetigt | erfasser       | status     | klassifikationen | belegnummer |
      | HAUPT | PROJEKTDOKUMENT | Hauptdokument | Zirbelanmerkung | <hauptdatum> | <stufe>         | ja         | inhaber-urinet | ARCHIVIERT | fachgebiet=bau   |             |
      | NEBEN | PROJEKTDOKUMENT | Nebenfassung  | Zirbelanmerkung | 2076-01-02   | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT | fachgebiet=bau   |             |
    Und die Suchdokumente «NEBEN» sind Fassungen von «HAUPT»
    Wenn «<benutzer>» sucht mit:
      | geschaeftsjahr | 2076 |
    Dann ist die Gesamtzahl 1
    Und lauten die Treffer der Reihe nach «<treffer>»
    Und zeigt die Suche diese Klassifikationsfacetten:
      | klassifikation | name       | wert | wertName | anzahl |
      | fachgebiet     | Fachgebiet | bau  | Bau      | 1      |
    Wenn «<benutzer>» sucht mit:
      | q              | Zirbelanmerkung |
      | geschaeftsjahr | 2076            |
    Dann ist die Gesamtzahl 1
    Und lauten die Treffer der Reihe nach «<treffer>»
    Und zeigt die Suche diese Klassifikationsfacetten:
      | klassifikation | name       | wert | wertName | anzahl |
      | fachgebiet     | Fachgebiet | bau  | Bau      | 1      |

    Beispiele:
      | hauptdatum | stufe  | benutzer           | treffer |
      | 2075-01-01 | NORMAL | inhaber-urinet     | NEBEN   |
      | 2076-01-01 | NORMAL | inhaber-urinet     | HAUPT   |
      | 2076-01-01 | INTERN | mitarbeiter-urinet | NEBEN   |

  Szenario: Exakter Belegnummerntreffer in der Nebenfassung bleibt vor konkurrierenden Volltexttreffern
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und im Mandanten «urinet» liegen diese Suchdokumente:
      | name        | art      | titel            | text                   | datum      | vertraulichkeit | bestaetigt | erfasser       | status     | belegnummer |
      | HAUPT       | QUITTUNG | Hauptdokument    | Rechnung 2076-001      | 2076-01-01 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |             |
      | NEBEN       | QUITTUNG | Nebenfassung     | Abweichender Inhalt    | 2076-01-02 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT | 2076-001    |
      | KONKURRENT  | QUITTUNG | Konkurrenzbeleg  | Hinweis zu 2076-001    | 2076-01-03 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |             |
    Und die Suchdokumente «NEBEN» sind Fassungen von «HAUPT»
    Wenn «inhaber-urinet» sucht mit:
      | q | 2076-001 |
    Dann ist die Gesamtzahl 2
    Und lauten die Treffer der Reihe nach «NEBEN,KONKURRENT»

  Szenario: Exakter Belegnummerntreffer in der Nebenfassung bleibt bei Datumssortierung erhalten
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und im Mandanten «urinet» liegen diese Suchdokumente:
      | name        | art      | titel            | text                   | datum      | vertraulichkeit | bestaetigt | erfasser       | status     | belegnummer |
      | HAUPT_DATUM | QUITTUNG | Hauptdokument    | Rechnung 2076-001      | 2076-01-01 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |             |
      | NEBEN_DATUM | QUITTUNG | Nebenfassung     | Abweichender Inhalt    | 2076-01-02 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT | 2076-001    |
      | NEU_DATUM   | QUITTUNG | Konkurrenzbeleg  | Hinweis zu 2076-001    | 2076-01-03 | NORMAL          | ja         | inhaber-urinet | ARCHIVIERT |             |
    Und die Suchdokumente «NEBEN_DATUM» sind Fassungen von «HAUPT_DATUM»
    Wenn «inhaber-urinet» sucht mit:
      | q          | 2076-001 |
      | sortierung | DATUM    |
    Dann ist die Gesamtzahl 2
    Und lauten die Treffer der Reihe nach «NEU_DATUM,NEBEN_DATUM»
