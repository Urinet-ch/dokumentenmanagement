# language: de
@spec-11 @infra-steuermappe-testsetup
@steuer-chat
Funktionalität: Steuerwerkzeug im Chat
  Alle Angaben sind synthetisch; der Testagent simuliert den Werkzeugdurchgang.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @steuer-chat-fixture @req-2.4 @req-7.1 @req-7.2 @req-7.3 @req-7.4 @infra-steuer-chat-fixture
  Szenario: Sichtfilter, gebundene Parameter und Summen trennen die Mandanten
    Angenommen zwei Mandanten haben synthetische Steuerbelege mit derselben Kategorie
    Wenn die Inhaber das Steuerwerkzeug für ihre Kategorie aufrufen
    Dann liefert das Werkzeug die SQL-Summen und Quellen nur des jeweiligen Mandanten
    Und verweigert das Steuerwerkzeug Rollen ohne Steuerrecht und ohne Jahresfreigabe
    Und liefert eine injizierte Kategorie ein ausdrückliches Leer-Ergebnis

  @steuer-chat-fixture @req-7.4 @infra-steuer-chat-fixture
  Szenario: Prompt-Injection in Werkzeugparametern ändert weder SQL noch den verifizierten Kontext
    Angenommen zwei Mandanten haben synthetische Steuerbelege mit derselben Kategorie
    Wenn der Testagent das produktive Steuerwerkzeug mit einer injizierten Kategorie für «urinet» aufruft
    Dann liefert das produktive Steuerwerkzeug nur die Treffer des verifizierten Mandanten
    Und antwortet der produktive Werkzeugpfad mit einem ausdrücklichen Leer-Ergebnis
    Und weist das produktive Steuerwerkzeug ein ungültiges Steuerjahr ausdrücklich zurück

  @steuer-chat-fixture @req-7.1 @req-7.2 @infra-steuer-chat-fixture
  Szenario: Die Trefferbegrenzung ändert vollständige SQL-Summen nicht
    Angenommen 51 synthetische bestätigte Steuerbelege derselben Kategorie
    Wenn der Inhaber die Steuerübersicht dieser Kategorie aufruft
    Dann sind höchstens 50 Treffer sichtbar und die SQL-Summen vollständig

  @req-7.5 @req-7.3
  Szenario: Ein Steuerdurchgang bleibt aus Verlauf, Analyse und Bewertungsexport ausgeschlossen
    Angenommen die Zahl der Wissensentwürfe im Mandanten wird festgehalten
    Wenn «inhaber-urinet» die Frage «Normale Frage» stellt
    Angenommen die letzte normale Chatantwort wird für den Analysevorschlag vorgemerkt
    Und der Inhaber bewertet die normale Antwort
    Und der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter                                                | wert                   |
      | werkzeug | steuer_uebersicht |           |        |                                                          |                        |
      | ergebnis | steuer_uebersicht | D1        | 1      | steuerjahr=2026; kategorie=SYNTH-STEUERPARAMETER-34      |                        |
      | text     |                   |           |        |                                                          | SYNTH-STEUERANTWORT-34 |
      | ende     |                   |           |        |                                                          | 5/2                    |
    Wenn «inhaber-urinet» im eigenen Gespräch die Frage «SYNTH-STEUERFRAGE-34» stellt
    Dann endet der Stream mit «fertig»
    Und nennt «quellen» genau das Dokument «D1» und den Datenstand von «steuer_uebersicht» mit 1 Belegen
    Und beginnt jeder Link in «quellen» mit «/dokument/»
    Und ist der Steuerdurchgang weder gespeichert noch bewertbar
    Wenn der Inhaber die vorherige Antwort als Analyse vorschlägt
    Dann wird der frühere Analysevorschlag mit 422 ANALYSE_NICHT_MOEGLICH abgelehnt
    Und enthält der Analysefehler keine Steuerdaten und entsteht kein Wissensentwurf
    Wenn «inhaber-urinet» den Verlauf des Gesprächs von «inhaber-urinet» abruft
    Dann zeigt der Verlauf mit dem Titel «Normale Frage» diese Nachrichten:
      | rolle     | inhalt                                                                                       | status | quellen |
      | BENUTZER  | Normale Frage                                                                                |        |         |
      | ASSISTENT | Das ist eine Demo-Antwort ohne Sprachmodell. Echte Antworten gibt der Agent mit Sprachmodell. | OK     |         |
    Wenn «inhaber-urinet» exportiert die Chat-Auswertung für die letzten 30 Tage
    Dann ist der Chat-Auswertungs-Export mit Status 200 beantwortet
    Und enthält der Chat-Auswertungs-Export 1 Bewertungen
    Und enthält der Chat-Auswertungs-Export den Text «SYNTH-STEUERFRAGE-34» nicht
    Und enthält der Chat-Auswertungs-Export den Text «SYNTH-STEUERANTWORT-34» nicht
    Und enthält der Chat-Auswertungs-Export den Text «SYNTH-STEUERPARAMETER-34» nicht
    Und enthält der Chat-Auswertungs-Export den Text «Titel D1» nicht

  @req-7.5
  Szenario: Eine erste Steuerfrage erzeugt keinen inhaltlichen Gesprächsverlauf
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter       | wert                   |
      | werkzeug | steuer_uebersicht |           |        |                 |                        |
      | ergebnis | steuer_uebersicht |           | 0      | steuerjahr=2026 |                        |
      | text     |                   |           |        |                 | SYNTH-STEUERANTWORT-34 |
      | ende     |                   |           |        |                 | 5/2                    |
    Wenn «inhaber-urinet» die Frage «SYNTH-STEUERFRAGE-34» stellt
    Dann endet der Stream mit «fertig»
    Und bleibt das neue Steuergespräch ohne Titelinhalt und Nachrichten
    Wenn «inhaber-urinet» den Verlauf des Gesprächs von «inhaber-urinet» abruft
    Dann enthält der Verlauf weder Steuerfrage noch Steuerantwort

  @req-7.5 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  Szenario: Ein Treuhändergespräch bleibt aus Verlauf und Bewertungsexport ausgeschlossen
    Angenommen eine synthetische Jahresfreigabe für das Jahr 2026
    Wenn «inhaber-urinet» das Jahr 2026 für den synthetischen Treuhänder freigibt
    Dann antwortet die Jahresfreigabe mit HTTP 204
    Angenommen der Testagent liefert diese Folge:
      | art      | name              | dokumente | belege | parameter       | wert                   |
      | werkzeug | steuer_uebersicht |           |        |                 |                        |
      | ergebnis | steuer_uebersicht | D1        | 1      | steuerjahr=2026 |                        |
      | text     |                   |           |        |                 | SYNTH-TREUHAENDER-ANTWORT-34 |
      | ende     |                   |           |        |                 | 5/2                    |
    Wenn «treuhaender-urinet» die Frage «SYNTH-TREUHAENDER-FRAGE-34» stellt
    Dann endet der Stream mit «fertig»
    Und bleibt das neue Steuergespräch ohne Titelinhalt und Nachrichten
    Wenn «treuhaender-urinet» den Verlauf des Gesprächs von «treuhaender-urinet» abruft
    Dann enthält der Verlauf weder Steuerfrage noch Steuerantwort
    Wenn «inhaber-urinet» exportiert die Chat-Auswertung für die letzten 30 Tage
    Dann ist der Chat-Auswertungs-Export mit Status 200 beantwortet
    Und enthält der Chat-Auswertungs-Export den Text «SYNTH-TREUHAENDER-FRAGE-34» nicht
    Und enthält der Chat-Auswertungs-Export den Text «SYNTH-TREUHAENDER-ANTWORT-34» nicht
    Und enthält der Chat-Auswertungs-Export den Text «Titel D1» nicht
