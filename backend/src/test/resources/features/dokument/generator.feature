# language: de
@spec-01
Funktionalität: Generator-Schnittstelle für Skripte
  Ein Skript (rechnung_gen.py, urinet_pdf.py) legt über «POST /api/v1/dokumente/generator» eine PDF mit fertigen
  Metadaten ab, angemeldet mit einem API-Token vom Scope generator. Das Archiv prüft synchron, antwortet 202 und
  verarbeitet und archiviert ohne KI-Vorschlag (Aufgabe 4.7, design.md «Generator-Pfad»). Nur synthetische
  Testdaten (Req 16.15).

  Hintergrund:
    Angenommen der Generator ist bereit
    Und der Generator von «urinet» hat ein API-Token
    Und im Mandanten «urinet» gibt es den CRM-Kontakt «Probe AG» mit der crmId «K-PROBE-4711»

  @req-11.1 @req-11.2 @req-10.2
  Szenario: Eine Ausgangsrechnung des Generators wird ohne KI archiviert
    Wenn der Generator die PDF «R1» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-PROBE-4711", "name": "Probe AG"},
        "finanz": {"belegnummer": "2026-901", "richtung": "EINNAHME", "betrag": "408.00", "waehrung": "CHF"},
        "tags": ["Probe"] }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «R1»
    Und steht im Zugriffsprotokoll von «urinet» 1 Mal «ERFASSEN» vom Generator, ohne Rolle und Dokument-ID
    Und hat das Generator-Dokument «R1» diese Werte:
      | status          | NEU              |
      | quelle          | GENERATOR        |
      | art             | AUSGANGSRECHNUNG |
      | vertraulichkeit | INTERN           |
      | partner_name    | Probe AG         |
      | geschaeftsjahr  | 2026             |
      | aufbewahren_bis | 2036-12-31       |
      | erstellt_von    | TOKEN            |
      | bestaetigt_von  | TOKEN            |
    Und ist für das Generator-Dokument «R1» ein Auftrag «VERARBEITEN» ohne KI eingereiht
    Wenn der Worker die Generator-Aufträge abarbeitet
    Dann ist das Generator-Dokument «R1» archiviert, ohne KI-Vorschlag

  @req-11.1
  Szenario: Ein angemeldeter Benutzer erreicht den Generator nicht, die Verweigerung wird protokolliert
    Angenommen der Stand des Zugriffsprotokolls von «urinet» ist gemerkt
    Wenn «inhaber-urinet» die PDF «B1» mit diesen Metadaten an den Generator sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "Probe" }
      """
    Dann antwortet der Generator mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «B1»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer       | rolle   | aktion     | dokument | ip | grund | fehlercode    |
      | inhaber-urinet | INHABER | VERWEIGERT |          | 127.0.0.1 | A1    | NICHT_ERLAUBT |

  @req-11.3
  Szenario: Eine eigene Belegnummer mit anderer PDF ergibt 409 und überschreibt nichts
    Wenn der Generator die PDF «R1» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-PROBE-4711"},
        "finanz": {"belegnummer": "2026-902", "richtung": "EINNAHME", "betrag": "100.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «R1»
    Wenn der Generator die PDF «R2» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Andere Probe-Rechnung", "datum": "2026-03-11",
        "partner": {"crmId": "K-PROBE-4711"},
        "finanz": {"belegnummer": "2026-902", "richtung": "EINNAHME", "betrag": "200.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 409 und Fehlercode «BELEGNUMMER_VERGEBEN»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «R2»
    Und hat das Generator-Dokument «R1» diese Werte:
      | titel | Probe-Rechnung |

  @req-11.8
  Szenario: Dieselbe PDF erneut gesendet ergibt 200 mit der vorhandenen ID
    Wenn der Generator die PDF «R1» mit diesen Metadaten sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "Probe" }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «R1»
    Wenn der Generator die PDF «R1» mit diesen Metadaten sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe, zweiter Versuch", "projekt": "Probe" }
      """
    Dann antwortet der Generator mit 200 und dem vorhandenen Dokument «R1» im Status «NEU»
    Und gibt es im Mandanten «urinet» genau ein Dokument zur PDF «R1»
    Und hat das Generator-Dokument «R1» diese Werte:
      | titel | Probe |

  @req-11.6
  Szenariogrundriss: Fehlende Pflichtfelder ergeben 422 mit Liste, nichts wird angelegt
    Wenn der Generator die PDF «P1» mit diesen Metadaten sendet:
      """
      <metadaten>
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PFLICHTFELD_FEHLT»
    Und nennt die Generator-Antwort die fehlenden Felder "<felder>"
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P1»

    Beispiele:
      | metadaten                                                             | felder                           |
      | { "titel": "Ohne Art" }                                               | art                              |
      | { "art": "PROJEKTDOKUMENT", "titel": "Probe" }                        | projekt                          |
      | { "art": "AUSGANGSRECHNUNG", "titel": "Probe", "datum": "2026-03-10" } | partner, belegnummer, richtung, betrag, waehrung |

  @req-11.7
  Szenario: Eine unbekannte crmId ergibt 422, nichts wird angelegt
    Wenn der Generator die PDF «P1» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-UNBEKANNT-0000"},
        "finanz": {"belegnummer": "2026-903", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PARTNER_UNBEKANNT»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P1»

  @req-11.7 @req-11.13
  Szenario: Eine unbekannte crmId bleibt trotz Name und UID unbekannt
    Wenn der Generator die PDF «P21» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-UNBEKANNT-0001", "name": "Nicht anlegen AG", "uid": "CHE-111.222.333"},
        "finanz": {"belegnummer": "2026-931", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PARTNER_UNBEKANNT»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P21»
    Und gibt es im Mandanten «urinet» genau 1 Kontakte

  @req-11.7 @req-17.12
  Szenario: Die crmId eines inaktiven Kontakts gilt als unbekannt, nichts wird angelegt
    Angenommen im Mandanten «urinet» gibt es den CRM-Kontakt «Ruhende Probe AG» mit der crmId «K-INAKTIV-4713»
    Und der Kontakt «Ruhende Probe AG» im Mandanten «urinet» ist inaktiv
    Wenn der Generator die PDF «P3» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-INAKTIV-4713"},
        "finanz": {"belegnummer": "2026-907", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PARTNER_UNBEKANNT»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P3»

  @req-11.7
  Szenario: Eine crmId aus einem anderen Mandanten gilt als unbekannt, nichts wird angelegt
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und im Mandanten «vhf-gsk» gibt es den CRM-Kontakt «Fremde Probe AG» mit der crmId «K-FREMD-4712»
    Wenn der Generator die PDF «P2» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-FREMD-4712"},
        "finanz": {"belegnummer": "2026-906", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PARTNER_UNBEKANNT»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P2»
    Und gibt es im Mandanten «vhf-gsk» kein Dokument zur PDF «P2»

  @req-11.10
  Szenario: Bei Standard PERSONAL sind Vertraulichkeit und Person Pflicht, sonst gilt der Standard der Art
    Wenn der Generator die PDF «L1» mit diesen Metadaten sendet:
      """
      { "art": "LOHNABRECHNUNG", "titel": "Probe-Lohnabrechnung", "datum": "2026-03-25",
        "finanz": {"richtung": "AUSGABE", "betrag": "1000.00", "waehrung": "CHF"},
        "zusatz": {"periode": "2026-03", "person": "Probe Person"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PFLICHTFELD_FEHLT»
    Und nennt die Generator-Antwort die fehlenden Felder "vertraulichkeit, person_benutzer"
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «L1»
    Wenn der Generator die PDF «L1» mit diesen Metadaten sendet:
      """
      { "art": "LOHNABRECHNUNG", "titel": "Probe-Lohnabrechnung", "datum": "2026-03-25",
        "vertraulichkeit": "PERSONAL", "personBenutzer": "6f1d1c52-0000-4000-8000-000000004711",
        "finanz": {"richtung": "AUSGABE", "betrag": "1000.00", "waehrung": "CHF"},
        "zusatz": {"periode": "2026-03", "person": "Probe Person"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «L1»
    Und hat das Generator-Dokument «L1» diese Werte:
      | vertraulichkeit | PERSONAL                             |
      | person_benutzer | 6f1d1c52-0000-4000-8000-000000004711 |
    Wenn der Generator die PDF «D1» mit diesen Metadaten sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "Probe" }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «D1»
    Und hat das Generator-Dokument «D1» diese Werte:
      | vertraulichkeit | NORMAL |
      | person_benutzer | null   |

  @req-11.11
  Szenario: Nach dem Verwerfen wird dieselbe Belegnummer wieder angenommen
    Wenn der Generator die PDF «R1» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-PROBE-4711"},
        "finanz": {"belegnummer": "2026-904", "richtung": "EINNAHME", "betrag": "100.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «R1»
    Angenommen die Verarbeitung des Generator-Dokuments «R1» ist gescheitert
    Wenn «inhaber-urinet» das Generator-Dokument «R1» verwirft
    Dann ist das Generator-Dokument «R1» im Status «VERWORFEN»
    Wenn der Generator die PDF «R1» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung korrigiert", "datum": "2026-03-10",
        "partner": {"crmId": "K-PROBE-4711"},
        "finanz": {"belegnummer": "2026-904", "richtung": "EINNAHME", "betrag": "110.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «R1-neu»

  @req-11.1
  Szenariogrundriss: Ungültige Metadaten ergeben 400, nichts wird angelegt
    Wenn der Generator die PDF «U1» mit diesen Metadaten sendet:
      """
      <metadaten>
      """
    Dann antwortet der Generator mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «U1»

    Beispiele:
      | metadaten                                                                  | fall                |
      | { "art": "PROJEKTDOKUMENT", "titel": "Probe"                               | kein JSON           |
      | { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "P", "tittel": "x" } | unbekanntes Feld    |
      | { "art": "GIBT_ES_NICHT", "titel": "Probe" }                               | unbekannte Art      |
      | { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "P", "zusatz": [] } | zusatz kein Objekt  |
      | { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "P", "zusatz": {"x": NaN} } | zusatz mit NaN |
      | { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "P", "zusatz": {"x": "a", "x": 5} } | zusatz mit doppeltem Feld |

  @req-9.5
  Szenario: Eine nicht endliche Zahl in den Zusatzfeldern ergibt 422, eine grosse endliche Zahl gilt
    Angenommen «inhaber-urinet» eine Dokumentart anlegt:
      """
      {"code": "PROBE_DA_ZAHL", "name": "Probe Zahl", "zusatzSchema": {"type": "object"}, "vertraulichkeit": "NORMAL",
       "aufbewahrungJahre": null, "gesetzlichePflicht": false}
      """
    Und antwortet die Dokumentart-Verwaltung mit Status 201
    Wenn der Generator die PDF «Z1» mit diesen Metadaten sendet:
      """
      { "art": "PROBE_DA_ZAHL", "titel": "Probe", "zusatz": {"x": 1e400} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «ZUSATZ_UNGUELTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «Z1»
    Wenn der Generator die PDF «Z1» mit diesen Metadaten sendet:
      """
      { "art": "PROBE_DA_ZAHL", "titel": "Probe", "zusatz": {"x": 1e300} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «Z1»
    Und hat das Generator-Dokument «Z1» im Zusatzfeld «x» die Zahl 1e300

  @req-9.5
  Szenariogrundriss: Zahlen im Zusatz gelten genau, nicht speicherbare ergeben 422: <fall>
    Angenommen «inhaber-urinet» eine Dokumentart anlegt:
      """
      {"code": "PROBE_DA_GENAU", "name": "Probe genau", "vertraulichkeit": "NORMAL", "aufbewahrungJahre": null,
       "gesetzlichePflicht": false,
       "zusatzSchema": {"type": "object", "properties": {"i": {"type": "integer", "maximum": 1}}}}
      """
    Und antwortet die Dokumentart-Verwaltung mit Status 201
    Wenn der Generator die PDF «Z2» mit diesen Metadaten sendet:
      """
      { "art": "PROBE_DA_GENAU", "titel": "Probe", "zusatz": <zusatz> }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «ZUSATZ_UNGUELTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «Z2»
    Wenn der Generator die PDF «Z2» mit diesen Metadaten sendet:
      """
      { "art": "PROBE_DA_GENAU", "titel": "Probe", "zusatz": {"i": 1, "x": 0.12345678901234567890} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «Z2»
    Und hat das Generator-Dokument «Z2» im Zusatzfeld «x» die Zahl 0.12345678901234567890

    Beispiele:
      | fall                                | zusatz                        |
      | Ganzzahl knapp über maximum         | {"i": 1.00000000000000000001} |
      | Unterlauf                           | {"x": 1e-400}                 |
      | zu viele Stellen ohne Exponent      | {"x": 1e-1200}                |
      | ausserhalb von numeric              | {"x": 1e-20000}               |

  @req-11.2
  Szenario: Eine abgelaufene Aufbewahrungsfrist ergibt 409, nichts wird angelegt
    Wenn der Generator die PDF «A1» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Alte Probe-Rechnung", "datum": "2010-05-01",
        "partner": {"crmId": "K-PROBE-4711"},
        "finanz": {"belegnummer": "2010-901", "richtung": "EINNAHME", "betrag": "10.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 409 und Fehlercode «FRIST_ABGELAUFEN»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «A1»

  @req-11.4
  Szenario: Ein Skript legt eine PDF mit einem Aufruf des Python-Clients ab
    Wenn das Skript die PDF «C1» mit dem Python-Client und diesen Metadaten ablegt:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe aus dem Skript", "projekt": "Probe" }
      """
    Dann meldet der Python-Client «ANGENOMMEN» für das Dokument «C1»
    Und hat das Generator-Dokument «C1» diese Werte:
      | quelle | GENERATOR            |
      | titel  | Probe aus dem Skript |

  @req-11.5
  Szenario: Ist das Archiv nicht erreichbar, stellt der Client die PDF zurück und sendet sie beim nächsten Aufruf
    Wenn das Skript bei nicht erreichbarem Archiv die PDF «C1» mit dem Python-Client und diesen Metadaten ablegt:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe zurückgestellt", "projekt": "Probe" }
      """
    Dann meldet der Python-Client «AUSSTEHEND»
    Und liegt die PDF «C1» im Ordner «archiv-ausstehend» des Skripts
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «C1»
    Wenn das Skript die PDF «C2» mit dem Python-Client und diesen Metadaten ablegt:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe danach", "projekt": "Probe" }
      """
    Dann meldet der Python-Client «ANGENOMMEN» für das Dokument «C2»
    Und liegt im Ordner «archiv-ausstehend» des Skripts keine PDF mehr
    Und gibt es im Mandanten «urinet» genau ein Dokument zur PDF «C1»

  @req-11.9
  Szenario: Bei 409 verschiebt der Client die PDF nach archiv-konflikt und sendet sie nicht erneut
    Wenn das Skript die PDF «C1» mit dem Python-Client und diesen Metadaten ablegt:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-PROBE-4711"},
        "finanz": {"belegnummer": "2026-905", "richtung": "EINNAHME", "betrag": "100.00", "waehrung": "CHF"} }
      """
    Dann meldet der Python-Client «ANGENOMMEN» für das Dokument «C1»
    Wenn das Skript die PDF «C2» mit dem Python-Client und diesen Metadaten ablegt:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Andere Probe-Rechnung", "datum": "2026-03-11",
        "partner": {"crmId": "K-PROBE-4711"},
        "finanz": {"belegnummer": "2026-905", "richtung": "EINNAHME", "betrag": "200.00", "waehrung": "CHF"} }
      """
    Dann meldet der Python-Client «KONFLIKT»
    Und liegt die PDF «C2» im Ordner «archiv-konflikt» des Skripts und nicht mehr neben dem Skript
    Wenn das Skript die PDF «C3» mit dem Python-Client und diesen Metadaten ablegt:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe danach", "projekt": "Probe" }
      """
    Dann meldet der Python-Client «ANGENOMMEN» für das Dokument «C3»
    Und liegt die PDF «C2» im Ordner «archiv-konflikt» des Skripts und nicht mehr neben dem Skript
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «C2»

  @req-11.6
  Szenario: Lehnt das Archiv die Metadaten ab, meldet der Python-Client Status und Fehlercode
    Wenn das Skript die PDF «C1» mit dem Python-Client und diesen unvollständigen Metadaten ablegt:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe ohne Projekt" }
      """
    Dann meldet der Python-Client den Fehler 422 «PFLICHTFELD_FEHLT»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «C1»

  @req-11.12 @req-3.9 @req-3.11
  Szenariogrundriss: Der Generator speichert den Dateinamen des Teils «datei», ein fehlender oder ungültiger Name hält das PDF nicht auf: <fall>
    Wenn der Generator die PDF «N1» unter dem Namen «<name>» mit diesen Metadaten sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "Probe" }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «N1»
    Und hat das Generator-Dokument «N1» diese Werte:
      | dateiname | <gespeichert> |
      | titel     | Probe         |

    Beispiele:
      | name                         | gespeichert           | fall                       |
      | Rechnung_2026-901.pdf        | Rechnung_2026-901.pdf | mit Namen                  |
      | ablage/Rechnung_2026-902.pdf | Rechnung_2026-902.pdf | Pfadanteil fällt weg       |
      | {ohne}                       | null                  | ohne Namen                 |
      | Rechnung{U+202E}fdp.pdf      | null                  | Richtungsumkehr (Req 3.10) |
      | Rechnung{U+2028}2026.pdf     | null                  | Zeilentrenner (Req 3.10)   |

  @req-11.12 @req-11.8
  Szenario: Dieselbe PDF unter anderem Namen ergibt 200 und ändert den Dateinamen nicht
    Wenn der Generator die PDF «N2» unter dem Namen «Erster_Name.pdf» mit diesen Metadaten sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "Probe" }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «N2»
    Wenn der Generator die PDF «N2» unter dem Namen «Zweiter_Name.pdf» mit diesen Metadaten sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "Probe" }
      """
    Dann antwortet der Generator mit 200 und dem vorhandenen Dokument «N2» im Status «NEU»
    Und hat das Generator-Dokument «N2» diese Werte:
      | dateiname | Erster_Name.pdf |

  @req-3.14
  Szenario: Die Generator-Metadaten setzen keinen Dateinamen
    Wenn der Generator die PDF «N3» mit diesen Metadaten sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe", "projekt": "Probe", "dateiname": "anders.pdf" }
      """
    Dann antwortet der Generator mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «N3»

  @req-11.13
  Szenario: CRM-ID hat Vorrang vor UID, IBAN und Name
    Angenommen im Mandanten «urinet» gibt es den Kontakt «UID Vorrang AG» mit UID «CHE-111.222.333 MWST» und IBAN «»
    Wenn der Generator die PDF «P11» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-PROBE-4711", "name": "UID Vorrang AG", "uid": "CHE-111.222.333 MWST"},
        "finanz": {"belegnummer": "2026-919", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «P11»
    Und hat das Generator-Dokument «P11» diese Werte:
      | partner_name | Probe AG |

  @req-11.13
  Szenario: UID hat Vorrang vor IBAN und exaktem Namen
    Angenommen im Mandanten «urinet» gibt es den Kontakt «UID Vorrang AG» mit UID «CHE-111.222.333 MWST» und IBAN «»
    Und im Mandanten «urinet» gibt es den Kontakt «IBAN Treffer AG» mit UID «» und IBAN «CH93 0076 2011 6238 5295 7»
    Wenn der Generator die PDF «P12» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "  ", "name": "IBAN Treffer AG", "uid": "che 111.222.333 mwst",
          "iban": "CH93 0076 2011 6238 5295 7"},
        "finanz": {"belegnummer": "2026-920", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «P12»
    Und hat das Generator-Dokument «P12» diese Werte:
      | partner_name | UID Vorrang AG |

  @req-11.13
  Szenario: IBAN hat Vorrang vor dem exakten Namen
    Angenommen im Mandanten «urinet» gibt es den Kontakt «IBAN Treffer AG» mit UID «» und IBAN «CH93 0076 2011 6238 5295 7»
    Wenn der Generator die PDF «P13» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Probe AG", "iban": "CH93 0076 2011 6238 5295 7"},
        "finanz": {"belegnummer": "2026-921", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «P13»
    Und hat das Generator-Dokument «P13» diese Werte:
      | partner_name | IBAN Treffer AG |

  @req-11.13
  Szenario: Exakter Name gleicht Grossschreibung und Leerraum ab
    Wenn der Generator die PDF «P14» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "  pRoBe   AG  "},
        "finanz": {"belegnummer": "2026-922", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «P14»
    Und hat das Generator-Dokument «P14» diese Werte:
      | partner_name | Probe AG |

  @req-11.13
  Szenario: Eine Person wird über den exakten normalisierten Vor- und Nachnamen gefunden
    Angenommen im Mandanten «urinet» gibt es eine Person mit Vorname «Ada» und Name «Beispiel»
    Wenn der Generator die PDF «P26» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "  aDA   beispiel  "},
        "finanz": {"belegnummer": "2026-936", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «P26»
    Und ist das Generator-Dokument «P26» mit dem Personenkontakt Vorname «Ada» Name «Beispiel» verknüpft
    Und gibt es im Mandanten «urinet» genau 2 Kontakte

  @req-11.13
  Szenario: Mehrere Personen mit demselben Vor- und Nachnamen ergeben PARTNER_MEHRDEUTIG
    Angenommen im Mandanten «urinet» gibt es eine Person mit Vorname «Ada» und Name «Beispiel»
    Und im Mandanten «urinet» gibt es eine Person mit Vorname «Ada» und Name «Beispiel»
    Wenn der Generator die PDF «P27» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Ada Beispiel"},
        "finanz": {"belegnummer": "2026-937", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PARTNER_MEHRDEUTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P27»
    Und gibt es im Mandanten «urinet» genau 3 Kontakte

  @req-11.13 @req-11.14
  Szenario: Ein unbekannter Partner ohne CRM-ID wird zusammen mit Quelle und Protokoll angelegt
    Wenn der Generator die PDF «P15» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Neuer Generator Kontakt AG", "uid": "CHE-333.444.555 MWST",
          "iban": "CH93 0076 2011 6238 5295 7", "strasse": "Synthetische Privatstrasse 1",
          "plz": "6460", "ort": "Altdorf", "email": "generator-kontakt@example.invalid"},
        "finanz": {"belegnummer": "2026-923", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «P15»
    Und hat das Generator-Dokument «P15» diese Werte:
      | partner_name | Neuer Generator Kontakt AG |
    Und hat das Generator-Dokument «P15» einen Kontakt aus Quelle «GENERATOR»
    Und gibt es im Mandanten «urinet» genau 2 Kontakte

  @req-11.8 @req-11.13
  Szenario: Eine Dublette legt keinen neuen Partner an
    Wenn der Generator die PDF «P20» mit diesen Metadaten sendet:
      """
      { "art": "PROJEKTDOKUMENT", "titel": "Probe ohne Partner", "projekt": "Probe" }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «P20»
    Wenn der Generator die PDF «P20» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Nicht anlegen bei Dublette AG", "uid": "CHE-777.888.999 MWST"},
        "finanz": {"belegnummer": "2026-927", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 200 und dem vorhandenen Dokument «P20» im Status «NEU»
    Und ist die Zahl der Kontakte in «urinet» genau 1

  @req-11.13
  Szenario: Mehrere Treffer auf der UID-Stufe werden abgelehnt und es wird kein Kontakt angelegt
    Angenommen im Mandanten «urinet» gibt es den Kontakt «UID Mehrdeutig A AG» mit UID «CHE-444.555.666 MWST» und IBAN «»
    Und im Mandanten «urinet» gibt es den Kontakt «UID Mehrdeutig B AG» mit UID «CHE-444.555.666 MWST» und IBAN «»
    Wenn der Generator die PDF «P16» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Wird nicht angelegt AG", "uid": "CHE-444.555.666 MWST"},
        "finanz": {"belegnummer": "2026-924", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PARTNER_MEHRDEUTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P16»
    Und gibt es im Mandanten «urinet» genau 3 Kontakte

  @req-11.13
  Szenario: Ungültige UID und IBAN oder zu lange Partnerangaben ergeben 400
    Wenn der Generator die PDF «P17» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Ungültige UID AG", "uid": "CHE-12"},
        "finanz": {"belegnummer": "2026-925", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P17»
    Wenn der Generator die PDF «P18» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Ungültige IBAN AG", "iban": "CH0000000000000000000"},
        "finanz": {"belegnummer": "2026-926", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn der Generator sendet Partnerangaben mit Feld «name» und 201 Zeichen für PDF «P19»
    Dann antwortet der Generator mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P19»
    Und ist die Zahl der Kontakte in «urinet» genau 1

  @req-11.14
  Szenario: Eine ungültige E-Mail des neuen Partners ergibt 400
    Wenn der Generator die PDF «P22» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Ungültige E-Mail AG", "email": "kein-email-format"},
        "finanz": {"belegnummer": "2026-932", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P22»
    Und gibt es im Mandanten «urinet» genau 1 Kontakte

  @req-11.13
  Szenario: Mehrere Treffer auf der IBAN-Stufe werden abgelehnt
    Angenommen im Mandanten «urinet» gibt es den Kontakt «IBAN Mehrdeutig A AG» mit UID «» und IBAN «CH93 0076 2011 6238 5295 7»
    Und im Mandanten «urinet» gibt es den Kontakt «IBAN Mehrdeutig B AG» mit UID «» und IBAN «CH93 0076 2011 6238 5295 7»
    Wenn der Generator die PDF «P23» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Wird nicht angelegt AG", "iban": "CH93 0076 2011 6238 5295 7"},
        "finanz": {"belegnummer": "2026-933", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PARTNER_MEHRDEUTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P23»
    Und gibt es im Mandanten «urinet» genau 3 Kontakte

  @req-11.13
  Szenario: Mehrere Treffer auf der Namensstufe werden abgelehnt
    Angenommen im Mandanten «urinet» gibt es den Kontakt «Namensgleich Probe AG» mit UID «» und IBAN «»
    Und im Mandanten «urinet» gibt es den Kontakt «Namensgleich Probe AG» mit UID «» und IBAN «»
    Wenn der Generator die PDF «P24» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Namensgleich Probe AG"},
        "finanz": {"belegnummer": "2026-934", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 422 und Fehlercode «PARTNER_MEHRDEUTIG»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P24»
    Und gibt es im Mandanten «urinet» genau 3 Kontakte

  @req-11.13 @req-11.14
  Szenario: Ein späterer Konflikt rollt die neue Partneranlage und ihr Protokoll zurück
    Wenn der Generator die PDF «P25» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"crmId": "K-PROBE-4711"},
        "finanz": {"belegnummer": "2026-935", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit 202 und dem neuen Dokument «P25»
    Und die Zahl der Kontaktprotokolle zur Generator-Anlage in «urinet» wird gespeichert
    Wenn der Generator die PDF «P26» mit diesen Metadaten sendet:
      """
      { "art": "AUSGANGSRECHNUNG", "titel": "Probe-Rechnung", "datum": "2026-03-10",
        "partner": {"name": "Rollback Generator Partner AG"},
        "finanz": {"belegnummer": "2026-935", "richtung": "EINNAHME", "betrag": "50.00", "waehrung": "CHF"} }
      """
    Dann antwortet der Generator mit Status 409 und Fehlercode «BELEGNUMMER_VERGEBEN»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P26»
    Und gibt es im Mandanten «urinet» genau 1 Kontakte
    Und ist die Zahl der Kontaktprotokolle zur Generator-Anlage in «urinet» unverändert

  @req-11.13 @req-11.14
  Szenario: Gleichzeitige Generator-Aufrufe legen nur einen Kontakt mit gleichem Namen an
    Wenn der Generator die PDFs «P27» und «P28» gleichzeitig mit dem neuen Partner «Gleichzeitig Probe AG» sendet
    Dann antworten beide Generator-Aufrufe mit 202 und verknüpfen denselben Kontakt für die PDFs «P27» und «P28»
    Und hat das Generator-Dokument «P27» einen Kontakt aus Quelle «GENERATOR»
    Und hat das Generator-Dokument «P28» einen Kontakt aus Quelle «GENERATOR»
    Und gibt es im Mandanten «urinet» genau 2 Kontakte

  @req-11.15
  Szenario: Eine zu lange gehaltene Namenssperre ergibt 503 ohne Kontakt- oder Dokumentanlage
    Angenommen die Zahl der Kontaktprotokolle zur Generator-Anlage in «urinet» wird gespeichert
    Wenn der Generator unter gehaltener Namenssperre für «Sperre Probe AG» die PDF «P29» sendet
    Dann antwortet der Generator mit Status 503 und «Retry-After»
    Und gibt es im Mandanten «urinet» kein Dokument zur PDF «P29»
    Und wurde für die gehaltene Generator-Namenssperre kein Kontakt angelegt
    Und ist die Zahl der Kontaktprotokolle zur Generator-Anlage in «urinet» unverändert
