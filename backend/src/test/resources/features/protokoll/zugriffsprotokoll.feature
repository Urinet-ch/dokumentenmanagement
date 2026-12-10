# language: de
@spec-01
Funktionalität: Zugriffsprotokoll (Grundlage aus Aufgabe 1.6)
  Probe-Endpunkte unter src/test prüfen die Grundlage (Interceptor, IP, Transaktion, Verweigerung):
  «GET /api/v1/probe/dokumente/{id}» ist mit «@Protokolliert(ANZEIGEN)» erklärt, «PATCH /api/v1/probe/dokumente/{id}»
  (legt als Wirkung eine Dokumentart an) mit «@Protokolliert(AENDERN)». Die Nachweise je fachlicher Aktion an den
  echten Endpunkten (Req 10.2) stehen bei den Endpunkten: ERFASSEN in upload.feature und generator.feature, ANZEIGEN in
  eingangskorb.feature («GET /dokumente/{id}» und Vorschau), HERUNTERLADEN in download.feature, AENDERN in
  aendern.feature, BESTAETIGEN in bestaetigen.feature, VERWERFEN in verwerfen.feature, WIEDERHOLEN in
  wiederholen.feature. EXPORTIEREN folgt mit dem Jahresexport (Spec 02).

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und der Stand des Zugriffsprotokolls von «urinet» ist gemerkt

  @req-10.2
  Szenario: Das Anzeigen eines Dokuments wird mit Benutzer-ID, Rolle, Aktion, Dokument und IP protokolliert
    Wenn «treuhaender-urinet» das Probe-Dokument «NORMAL» über die IP «203.0.113.7» liest
    Dann antwortet das Archiv mit Status 200 und liefert das Probe-Dokument «NORMAL»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer           | rolle       | aktion   | dokument | ip          | grund | fehlercode |
      | treuhaender-urinet | TREUHAENDER | ANZEIGEN | NORMAL   | 203.0.113.7 |       |            |

  @req-10.2
  Szenario: Ein konfigurierter Peer kann die protokollierte Quelladresse setzen
    Wenn «inhaber-urinet» das Probe-Dokument «NORMAL» über die IP «203.0.113.17» liest
    Dann antwortet das Archiv mit Status 200 und liefert das Probe-Dokument «NORMAL»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer       | rolle   | aktion   | dokument | ip | grund | fehlercode |
      | inhaber-urinet | INHABER | ANZEIGEN | NORMAL   | 203.0.113.17 |       |            |

  @req-10.3
  Szenario: Einträge im Zugriffsprotokoll lassen sich weder ändern noch löschen
    Wenn «inhaber-urinet» das Probe-Dokument «NORMAL» über die IP «203.0.113.7» liest
    Dann scheitert im Schema von «urinet» jeder Versuch, das Zugriffsprotokoll zu ändern, zu löschen oder zu leeren
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer       | rolle   | aktion   | dokument | ip          | grund | fehlercode |
      | inhaber-urinet | INHABER | ANZEIGEN | NORMAL   | 203.0.113.7 |       |            |

  @req-10.7
  Szenariogrundriss: Jede Verweigerung wird mit Fehlercode protokolliert, obwohl die Anfrage abbricht
    Wenn «<benutzer>» <anfrage>
    Dann antwortet das Archiv mit Status <status> und Fehlercode «<fehlercode>»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer   | rolle   | aktion     | dokument   | ip | grund   | fehlercode   |
      | <benutzer> | <rolle> | VERWEIGERT | <dokument> | 127.0.0.1 | <grund> | <fehlercode> |

    Beispiele:
      | benutzer           | anfrage                                      | status | fehlercode     | rolle       | dokument | grund | fall                      |
      | mitarbeiter-urinet | das Probe-Dokument «NORMAL» bestätigt        | 403    | NICHT_ERLAUBT  | MITARBEITER | NORMAL   | A7    | sichtbar, aber ohne Recht |
      | mitarbeiter-urinet | das Probe-Dokument «INTERN» bestätigt        | 404    | NICHT_GEFUNDEN | MITARBEITER | INTERN   | A7    | nicht sichtbar            |
      | treuhaender-urinet | ein Dokument erfasst                         | 403    | NICHT_ERLAUBT  | TREUHAENDER |          | A1    | Rolle nach @RolesAllowed  |
      | ohne-rolle-urinet  | die Dokumentart «BULLETIN» abfragt | 403    | NICHT_ERLAUBT  |             |          |       | ohne Archiv-Rolle         |

  @req-10.7
  Szenario: Die Dokument-ID eines anderen Mandanten wird im eigenen Mandanten als VERWEIGERT protokolliert
    Angenommen der Stand des Zugriffsprotokolls von «vhf-gsk» ist gemerkt
    Wenn «inhaber-vhf-gsk» das Probe-Dokument «NORMAL» liest
    Dann antwortet das Archiv mit Status 404 und Fehlercode «NICHT_GEFUNDEN»
    Und das Zugriffsprotokoll von «vhf-gsk» hat genau einen neuen Eintrag:
      | benutzer        | rolle   | aktion     | dokument | ip | grund | fehlercode     |
      | inhaber-vhf-gsk | INHABER | VERWEIGERT | NORMAL   | 127.0.0.1 | A2    | NICHT_GEFUNDEN |
    Und das Zugriffsprotokoll von «urinet» hat keinen neuen Eintrag

  @req-10.7
  Szenario: Ohne gültigen Mandanten gibt es kein Mandanten-Schema und keinen Eintrag
    Wenn «unbekannt-mandant» die Dokumentart «BULLETIN» abfragt
    Dann antwortet das Archiv mit Status 403 und Fehlercode «MANDANT_FEHLT»
    Und das Zugriffsprotokoll von «urinet» hat keinen neuen Eintrag

  @req-10.8
  Szenario: Lässt sich das Protokoll nicht schreiben, wird die Aktion zurückgerollt und das Archiv antwortet mit 500
    Angenommen im Schema von «urinet» scheitert jeder neue Eintrag ins Zugriffsprotokoll beim Festschreiben
    Wenn «inhaber-urinet» das Probe-Dokument «NORMAL» ändert und dabei die Dokumentart «PROBE_PROTOKOLL_FEHLER» anlegt
    Dann antwortet das Archiv mit Status 500 und Fehlercode «INTERNER_FEHLER»
    Und im Schema von «urinet» gibt es die Dokumentart «PROBE_PROTOKOLL_FEHLER» nicht
    Und das Zugriffsprotokoll von «urinet» hat keinen neuen Eintrag

  @req-10.8
  Szenario: Mit schreibbarem Protokoll sind die Aktion und ihr Eintrag festgeschrieben
    Wenn «inhaber-urinet» das Probe-Dokument «NORMAL» ändert und dabei die Dokumentart «PROBE_PROTOKOLL_OK» anlegt
    Dann antwortet das Archiv mit Status 204 und liefert keine Daten
    Und im Schema von «urinet» gibt es die Dokumentart «PROBE_PROTOKOLL_OK»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer       | rolle   | aktion  | dokument | ip | grund | fehlercode |
      | inhaber-urinet | INHABER | AENDERN | NORMAL   | 127.0.0.1 |       |            |

  @req-10.7
  Szenariogrundriss: Eine Verweigerung wird nie auf dem Event-Loop protokolliert
    Angenommen die Threads des Verweigerungs-Melders werden beobachtet
    Wenn «<benutzer>» <anfrage>
    Dann antwortet das Archiv mit Status 403 und Fehlercode «<fehlercode>»
    Und lief der Melder nur auf Threads, die blockieren dürfen

    Beispiele:
      | benutzer           | anfrage                               | fehlercode    | fall                     |
      | treuhaender-urinet | ein Dokument erfasst                  | NICHT_ERLAUBT | Rolle nach @RolesAllowed |
      | ohne-rolle-urinet  | ein Dokument erfasst                  | NICHT_ERLAUBT | ohne Archiv-Rolle        |
      | mitarbeiter-urinet | das Probe-Dokument «NORMAL» bestätigt | NICHT_ERLAUBT | im ZugangFilter          |

  @req-10.2
  # Vorab-Korrektur 7 aus dem Review von PR #35: geerbte Methode, @Protokolliert nur an der Klasse, ID über @RestPath.
  Szenario: Eine geerbte Methode mit @RestPath wird mit Dokument-ID protokolliert
    Wenn «inhaber-urinet» das Probe-Dokument «NORMAL» über die geerbte Probe-Methode liest
    Dann antwortet das Archiv mit Status 200 und liefert das Probe-Dokument «NORMAL»
    Und das Zugriffsprotokoll von «urinet» hat genau einen neuen Eintrag:
      | benutzer       | rolle   | aktion   | dokument | ip | grund | fehlercode |
      | inhaber-urinet | INHABER | ANZEIGEN | NORMAL   | 127.0.0.1 |       |            |
