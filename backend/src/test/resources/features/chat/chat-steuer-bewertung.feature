# language: de
@spec-02 @infra-export-mail-testaufraeumen
@req-15.3 @req-15.4 @req-15.6 @req-15.11
Funktionalität: Steuerantwort ohne Chat-Inhalt bewerten
  Steuerantworten bleiben nicht persistiert; ihre Bewertung enthält keine Inhalte der Interaktion.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-5.4
  Szenario: Die Benutzerzuordnung einer Steuerbewertung läuft nach dem Rate-Limit-Fenster ab
    Angenommen der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter                         | wert                   |
      | werkzeug | steuer_uebersicht |           |        |                                   |                        |
      | ergebnis | steuer_uebersicht |           | 0      | steuerjahr=2026; kategorie=SYNTH |                        |
      | text     |                   |           |        |                                   | SYNTH-STEUERANTWORT    |
      | ende     |                   |           |        |                                   | 5/2                    |
    Wenn «inhaber-urinet» die Frage «SYNTH-STEUERFRAGE» stellt
    Dann endet der Stream mit «fertig»
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":2}»
    Dann ist die Steuerbewertungsanfrage mit Status 204 beantwortet
    Und ist nur die Steuerbewertung ohne Chat-Inhalte gespeichert
    Wenn «inhaber-urinet» exportiert die Chat-Auswertung für die letzten 30 Tage
    Dann ist der Chat-Auswertungs-Export mit Status 200 beantwortet
    Und enthält der Chat-Auswertungs-Export die Steuerantwort-Bewertung nur als Zähler
    Angenommen der ursprüngliche Bewertungszeitpunkt wird festgehalten
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":4}»
    Dann ist die Steuerbewertungsanfrage mit Status 204 beantwortet
    Und ist genau eine Steuerbewertung mit 4 Sternen ohne Freitext gespeichert
    Und ist der ursprüngliche Bewertungszeitpunkt erhalten
    Wenn «mitarbeiter-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":1}»
    Dann ist die Steuerbewertungsanfrage mit Status 404 beantwortet
    Wenn «inhaber-vhf-gsk» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":1}»
    Dann ist die Steuerbewertungsanfrage mit Status 404 beantwortet
    Angenommen weitere alte und frische Limitzeilen sowie eine alte präzise Steuerbewertung existieren
    Wenn die Steuerlaufkennung älter als eine Stunde wird
    Dann ist die Steuerlaufkennung entfernt, die Bewertung bleibt gespeichert
    Und bleiben nur die zulässigen Limitzeilen und die Steuerbewertungen sind zeitlich entkoppelt
    Und ist die Steuerantwort-Bewertung im anderen Mandanten nicht erreichbar
    Wenn die Steuerbewertung älter als 12 Monate wird
    Dann ist die Steuerbewertung nicht mehr gespeichert

  Szenario: Eine persistierte normale Antwort ist keine Steuerantwort
    Angenommen der Testagent liefert diese Folge:
      | art  | name | dokumente | belege | parameter | wert                  |
      | text |      |           |        |           | SYNTH-NORMALE-ANTWORT |
      | ende |      |           |        |           | 5/2                   |
    Wenn «inhaber-urinet» die Frage «SYNTH-NORMALE-FRAGE» stellt
    Dann endet der Stream mit «fertig»
    Und hat die persistierte normale Antwort keine Laufkennung
    Angenommen eine nicht-steuerliche Laufkennung für eine persistierte Antwort existiert
    Wenn «inhaber-urinet» die Laufkennung der nicht-steuerlichen Antwort bewertet
    Dann ist die Steuerbewertungsanfrage mit Status 404 beantwortet

  Szenario: Eine erneute Bewertung behält den ursprünglichen Bewertungstag
    Angenommen der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter | wert          |
      | werkzeug | steuer_uebersicht |           |        |           |               |
      | ergebnis | steuer_uebersicht |           | 0      |           |               |
      | text     |                   |           |        |           | SYNTH-ANTWORT |
      | ende     |                   |           |        |           | 5/2           |
    Wenn «inhaber-urinet» die Frage «SYNTH-FRAGE» stellt
    Dann endet der Stream mit «fertig»
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":2}»
    Dann ist die Steuerbewertungsanfrage mit Status 204 beantwortet
    Angenommen die bestehende Bewertung stammt vom vorigen Tag
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":4}»
    Dann ist die Steuerbewertungsanfrage mit Status 204 beantwortet
    Und ist genau eine Steuerbewertung mit 4 Sternen ohne Freitext gespeichert
    Und ist der ursprüngliche Bewertungszeitpunkt erhalten

  Szenario: Steuerbewertung ohne Freitext
    Angenommen der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter | wert          |
      | werkzeug | steuer_uebersicht |           |        |           |               |
      | ergebnis | steuer_uebersicht |           | 0      |           |               |
      | text     |                   |           |        |           | SYNTH-ANTWORT |
      | ende     |                   |           |        |           | 5/2           |
    Wenn «inhaber-urinet» die Frage «SYNTH-FRAGE» stellt
    Dann endet der Stream mit «fertig»
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":2,"freitext":"SYNTH-TEXT"}»
    Dann ist die Steuerbewertungsanfrage mit Status 400 beantwortet
    Und ist keine Steuerbewertung gespeichert
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":2,"grund":"FALSCH","freitext":null}»
    Dann ist die Steuerbewertungsanfrage mit Status 204 beantwortet
    Und ist nur die Steuerbewertung ohne Chat-Inhalte gespeichert
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":4,"freitext":""}»
    Dann ist die Steuerbewertungsanfrage mit Status 400 beantwortet
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":4,"unbekannt":true}»
    Dann ist die Steuerbewertungsanfrage mit Status 400 beantwortet
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":"5"}»
    Dann ist die Steuerbewertungsanfrage mit Status 400 beantwortet
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":4.7}»
    Dann ist die Steuerbewertungsanfrage mit Status 400 beantwortet
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":4,"grund":123}»
    Dann ist die Steuerbewertungsanfrage mit Status 400 beantwortet
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit einem Körper von 8 KiB plus 1 Byte
    Dann ist die Steuerbewertungsanfrage mit Status 413 beantwortet
    Und enthält die Steuerbewertungsanfrage den Fehlercode «DATEI_ZU_GROSS»
    Und ist genau eine Steuerbewertung mit 2 Sternen ohne Freitext gespeichert

  Szenario: Steuerbewertungen sind nach 200 Versuchen pro Stunde begrenzt
    Angenommen «inhaber-urinet» hat bereits 200 Bewertungsversuche innerhalb der letzten Stunde
    Und der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter | wert |
      | werkzeug | steuer_uebersicht |           |        |           |     |
      | ergebnis | steuer_uebersicht |           | 0      |           |     |
      | text     |                   |           |        |           | SYNTH-ANTWORT |
      | ende     |                   |           |        |           | 5/2 |
    Wenn «inhaber-urinet» die Frage «SYNTH-FRAGE» stellt
    Dann endet der Stream mit «fertig»
    Wenn der kurzlebige Chat-Aufräumer läuft
    Wenn «inhaber-urinet» bewertet die nicht persistierte Steuerantwort mit dem Körper «{"sterne":3}»
    Dann ist die Steuerbewertungsanfrage mit Status 429 beantwortet
    Und enthält die Steuerbewertungsanfrage den Fehlercode «ZU_VIELE_ANFRAGEN»

  Szenario: Eine Steuerfrage zählt bis zum Ablauf ihres Stundenfensters
    Angenommen der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter | wert          |
      | werkzeug | steuer_uebersicht |           |        |           |               |
      | ergebnis | steuer_uebersicht |           | 0      |           |               |
      | text     |                   |           |        |           | SYNTH-ANTWORT |
      | ende     |                   |           |        |           | 5/2           |
    Wenn «inhaber-urinet» die Frage «SYNTH-FRAGE» stellt
    Dann endet der Stream mit «fertig»
    Und zählt der frische Steuerlauf bis zum Ende des Stundenfensters für das Fragenlimit

  Szenario: Taggenaue Steuerbewertungen werden nicht vor Ablauf der Aufbewahrungsfrist gelöscht
    Dann bleibt die taggenaue Steuerbewertung bis zum Ablauf der Aufbewahrung erhalten
