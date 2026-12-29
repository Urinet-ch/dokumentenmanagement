# language: de
@spec-01
Funktionalität: Einsicht ins Zugriffsprotokoll und Benutzerverzeichnis (Aufgabe 5.1)
  Nur der Inhaber sieht das Zugriffsprotokoll seines Mandanten (A13) und kann es nach Zeitraum, Benutzer, Dokument und
  Aktion filtern. Das Benutzerverzeichnis ordnet jede Kennung im Protokoll (Keycloak-sub, token:<id>) Name und Rolle
  zu, zur Zeit des Eintrags. Es ist wie das Protokoll nur Einfügen: Name- oder Rollenwechsel, Austritt und Widerruf
  eines API-Tokens sind neue Zeilen. Frühere Namen und Rollen legen die Szenarien als synthetische Zeilen an.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und der Stand des Zugriffsprotokolls von «urinet» ist gemerkt
    Und der Stand des Benutzerverzeichnisses von «urinet» ist gemerkt

  @req-2.19 @req-10.7
  Szenariogrundriss: Ohne A13 gibt es keine Einsicht, und die Verweigerung wird protokolliert
    Wenn «<benutzer>» das Zugriffsprotokoll abfragt
    Dann antwortet das Archiv auf die Einsicht mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer   | rolle   | aktion     | dokument | ip | grund | fehlercode    |
      | <benutzer> | <rolle> | VERWEIGERT |          | 127.0.0.1 | A13   | NICHT_ERLAUBT |

    Beispiele:
      | benutzer           | rolle       |
      | mitarbeiter-urinet | MITARBEITER |
      | treuhaender-urinet | TREUHAENDER |
      | ohne-rolle-urinet  |             |

  @req-2.19
  Szenariogrundriss: Auch Benutzerverzeichnis und Austritt verlangen A13
    Wenn «mitarbeiter-urinet» <anfrage>
    Dann antwortet das Archiv auf die Einsicht mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer           | rolle       | aktion     | dokument | ip | grund | fehlercode    |
      | mitarbeiter-urinet | MITARBEITER | VERWEIGERT |          | 127.0.0.1 | A13   | NICHT_ERLAUBT |

    Beispiele:
      | anfrage                                         |
      | das Benutzerverzeichnis abfragt                 |
      | den Austritt von «treuhaender-urinet» erfasst   |

  @req-2.19
  Szenario: Ein API-Token sieht das Zugriffsprotokoll nicht
    Angenommen «inhaber-urinet» ein Token «Einsichtprobe» mit Scope «import» anlegt
    Wenn das Token «Einsichtprobe» GET «/api/v1/protokoll» mit einem leeren JSON-Objekt aufruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403

  @req-2.19 @req-10.5
  Szenario: Der Inhaber sieht die Einträge seines Mandanten, neueste zuerst, und die Einsicht wird festgehalten
    Angenommen «treuhaender-urinet» das Probe-Dokument «NORMAL» über die IP «203.0.113.7» liest
    Und «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer           | name               | rolle       | aktion   | dokument | ip          |
      | mitarbeiter-urinet | mitarbeiter-urinet | MITARBEITER | ANZEIGEN | NORMAL   | 127.0.0.1 |
      | treuhaender-urinet | treuhaender-urinet | TREUHAENDER | ANZEIGEN | NORMAL   | 203.0.113.7 |
    Und das Protokoll von «urinet» enthält 1 Einsicht mit 2 Treffern und Filter «von»

  @req-10.5
  Szenario: Die Einsicht ins Benutzerverzeichnis wird mit Identitätsrolle und IP protokolliert
    Wenn «inhaber-urinet» das Benutzerverzeichnis mit IP «192.0.2.1» abfragt
    Dann antwortet das Archiv auf die Einsicht mit Status 200
    Und das Protokoll von «urinet» enthält genau 1 Protokolleinsichten mit Rolle «INHABER» und IP «192.0.2.1»
    Wenn «inhaber-urinet» das Zugriffsprotokoll mit IP «192.0.2.1» abfragt
    Dann antwortet das Archiv auf die Einsicht mit Status 200
    Und das Protokoll von «urinet» enthält genau 2 Protokolleinsichten mit Rolle «INHABER» und IP «192.0.2.1»

  @req-10.5
  Szenario: Eine gefilterte Einsicht hält keine Filterwerte fest und erzeugt nur einen Eintrag je Anfrage
    Angenommen «treuhaender-urinet» das Probe-Dokument «NORMAL» liest
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand für «treuhaender-urinet» und das Probe-Dokument «NORMAL» abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer           | name               | rolle       | aktion   | dokument | ip |
      | treuhaender-urinet | treuhaender-urinet | TREUHAENDER | ANZEIGEN | NORMAL   | 127.0.0.1 |
    Und das Protokoll von «urinet» enthält 1 Einsicht mit 1 Treffern und Filter «von,benutzer,dokument»
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer           | name               | rolle       | aktion   | dokument | ip |
      | inhaber-urinet     | inhaber-urinet     | INHABER     | PROTOKOLL_EINSICHT |          | 127.0.0.1 |
      | treuhaender-urinet | treuhaender-urinet | TREUHAENDER | ANZEIGEN | NORMAL   | 127.0.0.1 |
    Und das Protokoll von «urinet» enthält 2 Einsicht mit 2 Treffern und Filter «von»

  @req-10.5
  Szenario: Der Inhaber exportiert nur die Protokolleinträge der betroffenen Person
    Angenommen Protokolleinträge von «betroffene-person» und «andere-person» sind angelegt
    Und die Hashes der vorhandenen Protokollzeilen von «urinet» sind gemerkt
    Wenn «inhaber-urinet» den Protokollexport für «betroffene-person» abruft
    Dann enthält der Auskunftsexport für «betroffene-person» nur die passenden Einträge:
      | rolle       | aktion        | ip         |
      | MITARBEITER | ANZEIGEN      | 192.0.2.42 |
      | MITARBEITER | HERUNTERLADEN | 192.0.2.42 |
    Und die gespeicherten Zeilen des Zugriffsprotokolls von «urinet» behalten ihre Hashes
    Und das Protokoll von «urinet» enthält 1 Einsicht mit 2 Treffern und Filter «benutzer»

  @req-10.5
  Szenario: Der Inhaber exportiert Webseiten-Einträge nur für die betroffene Bearbeiterkennung
    Angenommen Webseiten-Erfassungseinträge für «web-bearbeiter» und «anderer-web-bearbeiter» sind angelegt
    Wenn «inhaber-urinet» den Protokollexport für «web-bearbeiter» abruft
    Dann enthält der Auskunftsexport für «web-bearbeiter» nur die passenden Einträge:
      | benutzer       | bearbeiter      | name                                 | rolle             | aktion   | ip         |
      | webseiten-token | web-bearbeiter | Synthetische Webseiten-Bearbeitung | GESCHAEFTSSTELLE | ERFASSEN | 192.0.2.42 |
    Und das Protokoll von «urinet» enthält 1 Einsicht mit 1 Treffern und Filter «benutzer»
    Und das Protokoll von «urinet» kennzeichnet den Export ohne die Kennung von «web-bearbeiter»

  @req-2.19
  Szenario: Eine andere Rolle erhält keinen Protokollexport
    Angenommen Protokolleinträge von «betroffene-person» und «andere-person» sind angelegt
    Wenn «mitarbeiter-urinet» den Protokollexport für «betroffene-person» abruft
    Dann antwortet das Archiv auf die Einsicht mit Status 403

  @req-10.5
  Szenario: Ein Webseiten-Bearbeiter ohne Verzeichniseintrag erhält keinen Protokollexport
    Angenommen ein Webseiten-Erfassungseintrag für «bearbeiter-ohne-verzeichnis» ohne Verzeichniseintrag ist angelegt
    Wenn «inhaber-urinet» den Protokollexport für «bearbeiter-ohne-verzeichnis» abruft
    Dann antwortet das Archiv auf die Einsicht mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Und das Zugriffsprotokoll von «urinet» hat keinen neuen Eintrag für die Aktion «PROTOKOLL_EINSICHT»

  @req-10.5
  Szenario: Ein Webseiten-Bearbeiter aus einem anderen Mandanten erhält keinen Protokollexport
    Angenommen Webseiten-Erfassungseinträge für «web-bearbeiter» und «anderer-web-bearbeiter» sind angelegt
    Wenn «inhaber-vhf-gsk» den Protokollexport für «web-bearbeiter» abruft
    Dann antwortet das Archiv auf die Einsicht mit Status 404 und Fehlercode «NICHT_GEFUNDEN»

  @req-2.19
  Szenario: Ein Benutzer aus einem fremden Mandanten ergibt beim Protokollexport 404
    Wenn «inhaber-urinet» den Protokollexport für «inhaber-vhf-gsk» abruft
    Dann antwortet das Archiv auf die Einsicht mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Wenn «inhaber-urinet» den Protokollexport mit einer zufälligen, nicht existierenden Kennung abruft
    Dann antwortet das Archiv auf die Einsicht gleich wie für eine Kennung aus dem fremden Mandanten

  @req-10.5
  Szenario: Die Auskunft kann die Benutzer- und Bearbeiterindizes verwenden
    Dann die Auskunft kann die Benutzer- und Bearbeiterindizes verwenden

  @req-10.5
  Szenario: Eine fehlende Kennung ergibt keinen Protokollexport
    Wenn «inhaber-urinet» den Protokollexport ohne Kennung abruft
    Dann antwortet das Archiv auf die Einsicht mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Und das Zugriffsprotokoll von «urinet» hat keinen neuen Eintrag für die Aktion «PROTOKOLL_EINSICHT»

  @req-10.5
  Szenariogrundriss: Ungültige Kennungen ergeben keinen Protokollexport
    Wenn «inhaber-urinet» den Protokollexport mit Kennung der Länge <laenge> abruft
    Dann antwortet das Archiv auf die Einsicht mit Status 404 und Fehlercode «NICHT_GEFUNDEN»

    Beispiele:
      | laenge |
      | 0      |
      | 201    |

  @req-10.8
  Szenario: Ein Protokollexport wird bei fehlgeschlagenem Protokolleintrag nicht ausgeliefert
    Angenommen Protokolleinträge von «betroffene-person» und «andere-person» sind angelegt
    Und im Schema von «urinet» scheitert jeder neue Eintrag ins Zugriffsprotokoll beim Festschreiben
    Wenn «inhaber-urinet» den Protokollexport für «betroffene-person» abruft
    Dann antwortet das Archiv auf die Einsicht mit Status 500
    Und das Zugriffsprotokoll von «urinet» hat keinen neuen Eintrag für die Aktion «PROTOKOLL_EINSICHT»

  @req-10.8
  Szenario: Eine Einsicht wird bei fehlgeschlagenem Protokolleintrag nicht ausgeliefert
    Angenommen im Schema von «urinet» scheitert jeder neue Eintrag ins Zugriffsprotokoll beim Festschreiben
    Wenn «inhaber-urinet» das Zugriffsprotokoll abfragt
    Dann antwortet das Archiv auf die Einsicht mit Status 500
    Und das Zugriffsprotokoll von «urinet» hat keinen neuen Eintrag für die Aktion «PROTOKOLL_EINSICHT»

  @req-10.5
  Szenario: Der Inhaber filtert nach Benutzer und Dokument
    Angenommen «treuhaender-urinet» das Probe-Dokument «NORMAL» über die IP «203.0.113.7» liest
    Und «treuhaender-urinet» das Probe-Dokument «INTERN» liest
    Und «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand für «treuhaender-urinet» und das Probe-Dokument «NORMAL» abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer           | name               | rolle       | aktion   | dokument | ip          |
      | treuhaender-urinet | treuhaender-urinet | TREUHAENDER | ANZEIGEN | NORMAL   | 203.0.113.7 |

  @req-10.5
  Szenario: Der Inhaber filtert nach Aktion
    Angenommen «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Und «mitarbeiter-urinet» das Zugriffsprotokoll abfragt
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand mit Aktion «VERWEIGERT» abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer           | name               | rolle       | aktion     | dokument | ip |
      | mitarbeiter-urinet | mitarbeiter-urinet | MITARBEITER | VERWEIGERT |          | 127.0.0.1 |

  @req-10.5
  Szenario: Ein Zeitraum enthält genau die Einträge ab «von» und vor «bis»
    Angenommen «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Und ein zweiter Stand des Zugriffsprotokolls ist gemerkt
    Und «treuhaender-urinet» das Probe-Dokument «NORMAL» liest
    Wenn «inhaber-urinet» das Zugriffsprotokoll zwischen den gemerkten Ständen abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer           | name               | rolle       | aktion   | dokument | ip |
      | mitarbeiter-urinet | mitarbeiter-urinet | MITARBEITER | ANZEIGEN | NORMAL   | 127.0.0.1 |

  @req-10.5
  Szenario: Die Einsicht blättert seitenweise und nennt die Zahl aller Treffer
    Angenommen «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Und «treuhaender-urinet» das Probe-Dokument «NORMAL» liest
    Und «inhaber-urinet» das Probe-Dokument «NORMAL» liest
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand auf Seite 1 mit Grösse 1 abfragt
    Dann enthält die Einsicht auf Seite 1 mit Grösse 1 von 3 Treffern genau diese Einträge:
      | benutzer           | name               | rolle       | aktion   | dokument | ip |
      | treuhaender-urinet | treuhaender-urinet | TREUHAENDER | ANZEIGEN | NORMAL   | 127.0.0.1 |
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand auf Seite 3 mit Grösse 1 abfragt
    Dann enthält die Einsicht auf Seite 3 mit Grösse 1 von 4 Treffern genau diese Einträge:
      | benutzer           | name               | rolle       | aktion   | dokument | ip |
      | mitarbeiter-urinet | mitarbeiter-urinet | MITARBEITER | ANZEIGEN | NORMAL   | 127.0.0.1 |

  @req-10.5
  Szenario: Der Inhaber eines anderen Mandanten sieht die Einträge von «urinet» nicht
    Angenommen «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Wenn «inhaber-vhf-gsk» das Zugriffsprotokoll seit dem gemerkten Stand für «mitarbeiter-urinet» abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer | name | rolle | aktion | dokument | ip |
    Und das Protokoll von «vhf-gsk» enthält 1 Einsicht mit 0 Treffern und Filter «von,benutzer»

  @req-10.5
  Szenariogrundriss: Ungültige Filter ergeben 400
    Wenn «inhaber-urinet» das Zugriffsprotokoll mit dem Parameter «<parameter>» = «<wert>» abfragt
    Dann antwortet das Archiv auf die Einsicht mit Status 400 und Fehlercode «ANFRAGE_UNGUELTIG»

    Beispiele:
      | parameter | wert                    |
      | von       | 01.11.2026              |
      | bis       | gestern                 |
      | dokument  | kein-uuid               |
      | aktion    | LESEN                   |
      | seite     | -1                      |
      | groesse   | 101                     |
      | groesse   | 0                       |
      | von       | +300000-01-01T00:00:00Z |
      | bis       | 0000-12-31T23:59:59Z    |

  @req-10.10
  Szenario: Wechselt der Name oder die Rolle, entsteht eine neue Zeile; frühere Einträge behalten Name und Rolle von damals
    Angenommen im Benutzerverzeichnis von «urinet» steht «treuhaender-urinet» zuletzt als «Früherer Name» mit Rolle «MITARBEITER»
    Und im Zugriffsprotokoll von «urinet» steht danach ein Eintrag ANZEIGEN von «treuhaender-urinet» als «MITARBEITER» zum Probe-Dokument «NORMAL»
    Wenn «treuhaender-urinet» das Probe-Dokument «NORMAL» liest
    Und «treuhaender-urinet» das Probe-Dokument «NORMAL» liest
    Dann hat das Benutzerverzeichnis von «urinet» genau diese neuen Zeilen:
      | benutzer           | name               | rolle       | anlass | beendet | erfasst_von |
      | treuhaender-urinet | treuhaender-urinet | TREUHAENDER | AKTION | nein    |             |
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand für «treuhaender-urinet» abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer           | name               | rolle       | aktion   | dokument | ip |
      | treuhaender-urinet | treuhaender-urinet | TREUHAENDER | ANZEIGEN | NORMAL   | 127.0.0.1 |
      | treuhaender-urinet | treuhaender-urinet | TREUHAENDER | ANZEIGEN | NORMAL   | 127.0.0.1 |
      | treuhaender-urinet | Früherer Name      | MITARBEITER | ANZEIGEN | NORMAL   | -  |

  @req-10.10
  Szenario: Der Inhaber erfasst einen Austritt; die Zuordnung endet mit einer neuen Zeile, nicht durch Ändern
    Angenommen «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Und der Stand des Benutzerverzeichnisses von «urinet» ist gemerkt
    Wenn «inhaber-urinet» den Austritt von «mitarbeiter-urinet» erfasst
    Dann antwortet das Archiv auf die Einsicht mit Status 204
    Und hat das Benutzerverzeichnis von «urinet» genau diese neuen Zeilen:
      | benutzer           | name               | rolle       | anlass   | beendet | erfasst_von    |
      | mitarbeiter-urinet | mitarbeiter-urinet | MITARBEITER | AUSTRITT | ja      | inhaber-urinet |
    Und beginnt die Austritt-Zeile von «mitarbeiter-urinet» in «urinet» mit der Zeile davor
    Wenn «inhaber-urinet» den Austritt von «mitarbeiter-urinet» erfasst
    Dann antwortet das Archiv auf die Einsicht mit Status 409 und Fehlercode «STATUS_KONFLIKT»
    Wenn «inhaber-urinet» das Benutzerverzeichnis abfragt
    Dann liefert das Benutzerverzeichnis für «mitarbeiter-urinet» als letzte Zeile «mitarbeiter-urinet» mit Rolle «MITARBEITER» und Anlass «AUSTRITT»
    Und scheitert im Schema von «urinet» jeder Versuch, das Benutzerverzeichnis zu ändern, zu löschen oder zu leeren

  @req-10.10
  Szenario: Kehrt eine ausgetretene Person zurück, beginnt mit ihrer nächsten Aktion eine neue Zeile
    Angenommen «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Und «inhaber-urinet» den Austritt von «mitarbeiter-urinet» erfasst
    Und der Stand des Benutzerverzeichnisses von «urinet» ist gemerkt
    Wenn «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Dann hat das Benutzerverzeichnis von «urinet» genau diese neuen Zeilen:
      | benutzer           | name               | rolle       | anlass | beendet | erfasst_von |
      | mitarbeiter-urinet | mitarbeiter-urinet | MITARBEITER | AKTION | nein    |             |

  @req-10.10
  Szenario: Ein verweigerter Versuch nach dem Austritt öffnet die Zuordnung nicht wieder
    Angenommen «mitarbeiter-urinet» das Probe-Dokument «NORMAL» liest
    Und «inhaber-urinet» den Austritt von «mitarbeiter-urinet» erfasst
    Und der Stand des Benutzerverzeichnisses von «urinet» ist gemerkt
    Wenn «mitarbeiter-urinet» das Zugriffsprotokoll abfragt
    Dann antwortet das Archiv auf die Einsicht mit Status 403 und Fehlercode «NICHT_ERLAUBT»
    Und hat das Benutzerverzeichnis von «urinet» keine neue Zeile
    Wenn «inhaber-urinet» das Zugriffsprotokoll seit dem gemerkten Stand für «mitarbeiter-urinet» abfragt
    Dann enthält die Einsicht genau diese Einträge:
      | benutzer           | name               | rolle       | aktion     | dokument | ip |
      | mitarbeiter-urinet | mitarbeiter-urinet | MITARBEITER | VERWEIGERT |          | 127.0.0.1 |

  @req-10.10
  Szenariogrundriss: Eine unbekannte Kennung oder ein API-Token lässt sich nicht als Austritt erfassen
    Angenommen «inhaber-urinet» ein Token «Austrittprobe» mit Scope «import» anlegt
    Und das Token «Austrittprobe» die Tokens auflistet
    Wenn «inhaber-urinet» <anfrage>
    Dann antwortet das Archiv auf die Einsicht mit Status <status> und Fehlercode «<fehlercode>»

    Beispiele:
      | anfrage                                                                   | status | fehlercode      |
      | den Austritt der Kennung «unbekannt-probe» erfasst                        | 404    | NICHT_GEFUNDEN  |
      | den Austritt des Tokens «Austrittprobe» im Mandanten «urinet» erfasst     | 409    | STATUS_KONFLIKT |

  @req-10.10
  Szenario: Ein API-Token steht mit seinem Namen im Verzeichnis, und sein Widerruf beendet die Zuordnung
    Angenommen «inhaber-urinet» ein Token «Widerrufprobe» mit Scope «import» anlegt
    Wenn das Token «Widerrufprobe» die Tokens auflistet
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 403
    Wenn «inhaber-urinet» das Token «Widerrufprobe» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Und hat das Benutzerverzeichnis von «urinet» genau diese neuen Zeilen:
      | benutzer            | name                | rolle     | anlass   | beendet | erfasst_von    |
      | Token Widerrufprobe | Probe Widerrufprobe | API_TOKEN | AKTION   | nein    |                |
      | Token Widerrufprobe | Probe Widerrufprobe | API_TOKEN | WIDERRUF | ja      | inhaber-urinet |

  @req-10.10
  Szenario: Ein Token, das nie zugegriffen hat, erhält beim Widerruf seine Zeile ab der Erstellung
    Angenommen «inhaber-urinet» ein Token «Stillprobe» mit Scope «import» anlegt
    Wenn «inhaber-urinet» das Token «Stillprobe» widerruft
    Dann antwortet das Archiv auf die Token-Anfrage mit Status 204
    Und hat das Benutzerverzeichnis von «urinet» genau diese neuen Zeilen:
      | benutzer         | name             | rolle     | anlass   | beendet | erfasst_von    |
      | Token Stillprobe | Probe Stillprobe | API_TOKEN | WIDERRUF | ja      | inhaber-urinet |
