# language: de
@spec-01
Funktionalität: Verarbeitung oder Archivierung wiederholen
  «wiederholen» setzt ein Dokument mit Verarbeitungsfehler auf NEU und reiht VERARBEITEN ein, ein Dokument mit
  Archivierungsfehler auf ARCHIVIERUNG und reiht ARCHIVIEREN ein (Aufgabe 3.4). In jedem anderen Status ändert sich
  nichts. Nur synthetische Testdaten (Req 16.15).

  Hintergrund:
    Angenommen die Archivierung ist bereit

  @req-6.13 @req-10.2
  Szenario: Ein Dokument mit Verarbeitungsfehler wird neu verarbeitet
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «FEHLER», erfasst von «inhaber-urinet»
    Wenn «inhaber-urinet» für das Dokument «W» «wiederholen» wählt
    Dann meldet das Archiv Status 202
    Und steht im Zugriffsprotokoll für «W» 1 Mal «WIEDERHOLEN» von «inhaber-urinet»
    Und trägt die Antwort das ETag der neuen Version von «W»
    Und ist das Dokument «W» im Status «NEU»
    Und ist für das Dokument «W» ein Auftrag «VERARBEITEN» eingereiht
    Und hat das Dokument «W» diese Werte:
      | fehler | null |

  @req-6.13
  Szenario: Ohne If-Match oder mit veralteter Version wiederholt das Archiv nichts
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «FEHLER», erfasst von «inhaber-urinet»
    Wenn «inhaber-urinet» für das Dokument «W» ohne If-Match «wiederholen» wählt
    Dann meldet das Archiv Status 428 mit Fehlercode «VERSION_FEHLT»
    Wenn «inhaber-urinet» für das Dokument «W» mit einer veralteten Version «wiederholen» wählt
    Dann meldet das Archiv Status 412 mit Fehlercode «VERSION_KONFLIKT»
    Und ist das Dokument «W» im Status «FEHLER»
    Und ist für das Dokument «W» kein Auftrag «VERARBEITEN» eingereiht

  @req-6.13
  Szenariogrundriss: In jedem anderen Status antwortet «wiederholen» mit 409
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «<status>», erfasst von «inhaber-urinet»
    Wenn «inhaber-urinet» für das Dokument «W» «wiederholen» wählt
    Dann meldet das Archiv Status 409 mit Fehlercode «STATUS_KONFLIKT»
    Und ist das Dokument «W» im Status «<status>»
    Und ist für das Dokument «W» kein Auftrag «VERARBEITEN» eingereiht
    Und ist für das Dokument «W» kein Auftrag «ARCHIVIEREN» eingereiht

    Beispiele:
      | status       |
      | NEU          |
      | VERARBEITUNG |
      | EINGANGSKORB |
      | ARCHIVIERUNG |
      | ARCHIVIERT   |
      | VERWORFEN    |

  @req-8.15 @req-10.2
  Szenario: KI-Vorschlag neu anfordern reiht einen Auftrag ein und drosselt Doppelklicks
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «EINGANGSKORB», erfasst von «inhaber-urinet»
    Und die KI-Freigabe des Mandanten ist eingeschaltet
    Wenn «inhaber-urinet» den Eingangskorb abruft
    Dann meldet der Eingangskorb die KI-Freigabe
    Wenn «inhaber-urinet» für das Dokument «W» «KI-Vorschlag neu anfordern» wählt
    Dann meldet das Archiv Status 202
    Und steht im Zugriffsprotokoll für «W» 1 Mal «WIEDERHOLEN» von «inhaber-urinet»
    Und trägt die Antwort das ETag der aktuellen Version von «W»
    Und ist für das Dokument «W» ein Auftrag «KI_VORSCHLAG» eingereiht
    Wenn «inhaber-urinet» für das Dokument «W» «KI-Vorschlag neu anfordern» wählt
    Dann meldet das Archiv Status 409 mit Fehlercode «STATUS_KONFLIKT»
    Und ist für das Dokument «W» ein Auftrag «KI_VORSCHLAG» eingereiht

  @req-8.15
  Szenario: Eingangskorb meldet die KI-Freigabe des Mandanten
    Angenommen die KI-Freigabe des Mandanten ist ausgeschaltet
    Wenn «inhaber-urinet» den Eingangskorb abruft
    Dann meldet der Eingangskorb keine KI-Freigabe

  @req-8.15
  Szenario: Ohne KI-Freigabe und ohne If-Match wird kein Vorschlagauftrag eingereiht
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «EINGANGSKORB», erfasst von «inhaber-urinet»
    Und die KI-Freigabe des Mandanten ist ausgeschaltet
    Wenn «inhaber-urinet» für das Dokument «W» ohne If-Match «KI-Vorschlag neu anfordern» wählt
    Dann meldet das Archiv Status 428 mit Fehlercode «VERSION_FEHLT»
    Wenn «inhaber-urinet» für das Dokument «W» «KI-Vorschlag neu anfordern» wählt
    Dann meldet das Archiv Status 409 mit Fehlercode «KI_NICHT_FREIGEGEBEN»
    Und ist für das Dokument «W» kein Auftrag «KI_VORSCHLAG» eingereiht

  @req-8.15
  Szenario: KI-Vorschlag neu anfordern verlangt Recht A10 und den Eingangskorbstatus
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «EINGANGSKORB», erfasst von «inhaber-urinet»
    Und das Dokument «W» ist für alle Rollen sichtbar
    Wenn «mitarbeiter-urinet» für das Dokument «W» «KI-Vorschlag neu anfordern» wählt
    Dann meldet das Archiv Status 403 mit Fehlercode «NICHT_ERLAUBT»
    Wenn «treuhaender-urinet» für das Dokument «W» «KI-Vorschlag neu anfordern» wählt
    Dann meldet das Archiv Status 403 mit Fehlercode «NICHT_ERLAUBT»
    Und ist für das Dokument «W» kein Auftrag «KI_VORSCHLAG» eingereiht

  @req-8.15
  Szenario: Ausserhalb des Eingangskorbs kann kein KI-Vorschlag neu angefordert werden
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «FEHLER», erfasst von «inhaber-urinet»
    Und die KI-Freigabe des Mandanten ist eingeschaltet
    Wenn «inhaber-urinet» für das Dokument «W» «KI-Vorschlag neu anfordern» wählt
    Dann meldet das Archiv Status 409 mit Fehlercode «STATUS_KONFLIKT»
    Und ist für das Dokument «W» kein Auftrag «KI_VORSCHLAG» eingereiht

  @req-8.15 @req-10.2
  Szenario: KI-Vorschlag neu anfordern lehnt eine veraltete Version ab
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «EINGANGSKORB», erfasst von «inhaber-urinet»
    Und die KI-Freigabe des Mandanten ist eingeschaltet
    Wenn «inhaber-urinet» für das Dokument «W» mit einer veralteten Version «KI-Vorschlag neu anfordern» wählt
    Dann meldet das Archiv Status 412 mit Fehlercode «VERSION_KONFLIKT»
    Und ist das Dokument «W» im Status «EINGANGSKORB»
    Und ist für das Dokument «W» kein Auftrag «KI_VORSCHLAG» eingereiht

  @req-2.16
  Szenario: mitarbeiter und treuhaender dürfen nicht wiederholen
    Angenommen im Mandanten «urinet» liegt das Dokument «W» im Status «FEHLER», erfasst von «mitarbeiter-urinet»
    Und das Dokument «W» ist für alle Rollen sichtbar
    Wenn «mitarbeiter-urinet» für das Dokument «W» «wiederholen» wählt
    Dann meldet das Archiv Status 403 mit Fehlercode «NICHT_ERLAUBT»
    Wenn «treuhaender-urinet» für das Dokument «W» «wiederholen» wählt
    Dann meldet das Archiv Status 403 mit Fehlercode «NICHT_ERLAUBT»
    Und ist das Dokument «W» im Status «FEHLER»
    Und ist für das Dokument «W» kein Auftrag «VERARBEITEN» eingereiht
