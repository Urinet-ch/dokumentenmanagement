# language: de
# Browser-Teilnachweis für die Verwaltung; die Fachregeln und Rechte prüft das Backend separat.
@spec-05 @browser @attrappe
Funktionalität: Verwaltungsseiten für Dokumentarten

  Hintergrund:
    Angenommen die Verwaltungsseite liefert synthetische Konfigurationsdaten
    Und die Verwaltungsseite wird auf 375 px geprüft
    Und ich die Seite «/verwaltung/dokumentarten» öffne
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet

  @req-7.3
  Szenario: Eine Regel wird mit der aktuellen Konfigurationsversion gespeichert
    Wenn ich die neue Regel «test_regel» mit der Meldung «Titel muss eindeutig sein.» anlege
    Dann wurde die Regel mit dem aktuellen ETag gespeichert
    Und zeigt die Verwaltungsseite zwei betroffene Dokumente
    Und scrollt die Verwaltungsseite nicht horizontal

  @req-7.4
  Szenario: Der Feld-Editor erzeugt ein Zusatz-Schema mit Werteliste und Pflichtfeld
    Wenn ich die Dokumentart «TEST_ART» mit dem Auswahlfeld «prioritaet» anlege
    Dann wurde die Dokumentart mit dem aktuellen ETag gespeichert
    Und enthält das gesendete Zusatz-Schema die Werte und Beschriftungen des Feld-Editors
    Und führt die gesendete Dokumentart das Zusatzfeld «prioritaet» als Pflichtfeld
    Und scrollt die Verwaltungsseite nicht horizontal

  # Ein Bereich sichtbar statt fünf untereinander; Formathinweise hinter dem Info-Symbol (Auftrag Fabian 29.11.2026,
  # docs/ui-vereinfachung-2911.md). Die Vorschau der Auswirkungen (7.3) bleibt im Bereich «Konfigurationsdatei» erreichbar.
  @req-7.3
  Szenario: Die Verwaltung zeigt einen Bereich, das Segment wechselt ihn
    Dann zeigt die Verwaltung nur den Bereich «Dokumentarten»
    Und ist die Seite bei 375 und 1280 px in beiden Farbschemata ohne Überlauf und axe-Befund
    Wenn ich in der Verwaltung den Bereich «Versionen» wähle
    Dann zeigt die Verwaltung nur den Bereich «Versionen»
    Wenn ich in der Verwaltung den Bereich «Konfigurationsdatei» wähle
    Dann zeigt die Verwaltung nur den Bereich «Konfigurationsdatei»
    Und scrollt die Verwaltungsseite nicht horizontal
    Wenn ich in der Verwaltung den Bereich «Regeln» wähle
    Und ich den Knopf «Neue Regel» wähle
    Dann ist der Info-Hinweis «JSON-Objekt mit den Parametern des gewählten Regeltyps.» verborgen
    Wenn ich das Info-Symbol zu «Parameter (JSON)» antippe
    Dann zeigt das Info-Symbol den Hinweis «JSON-Objekt mit den Parametern des gewählten Regeltyps.»
    Und scrollt die Verwaltungsseite nicht horizontal

  # Entscheid Fabian 29.11.2026: seltene Angaben der Dokumentart unter «Weitere»; ein gesetzter Wert bleibt sichtbar
  @req-7.3
  Szenario: Seltene Angaben der Dokumentart stehen unter «Weitere», ein gesetzter Wert hält den Bereich offen
    Wenn ich die Dokumentart «Rechnung» zum Bearbeiten wähle
    Dann sind die weiteren Angaben der Dokumentart eingeklappt
    Wenn ich unter «Weitere» das Belegnummer-Muster «^R-[0-9]+$» eingebe
    Dann lassen sich die weiteren Angaben der Dokumentart nicht einklappen
    Wenn ich das Belegnummer-Muster leere
    Dann bleiben die weiteren Angaben und der Fokus auf dem Belegnummer-Muster
    Und scrollt die Verwaltungsseite nicht horizontal
