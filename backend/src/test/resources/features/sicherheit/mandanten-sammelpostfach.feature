# language: de
@spec-02 @MandantenIsolationIT
Funktionalität: Sammelpostfach und Mandantentrennung
  Die Nachrichten und Absenderadressen sind synthetisch und verwenden example.invalid.

  @req-16.1 @req-16.2 @req-16.3 @req-16.4 @req-16.5 @req-16.7 @req-16.8 @infra-export-mail-testaufraeumen @infra-sammelpostfach-testaufraeumen
  Szenario: Das Sammelpostfach leitet nach bestätigtem Absender weiter und prüft den Betreff nur gegen
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und das Sammelpostfach-Log wird mitgeschnitten
    Und das Sammelpostfach ist für beide Mandanten eingerichtet
    Und die globale Absenderzuordnung bleibt eindeutig
    Und im Sammelpostfach liegen diese synthetischen Nachrichten:
      | absender                      | betreff                    | bestaetigt | ziel        | gruppe |
      | privat-sammel@example.invalid | Re: AW: Urinet: Rechnung   | true       | urinet      |        |
      | firma-sammel@example.invalid  | FwD: VHF-GSK Beleg         | true       | vhf-gsk     | doppel |
      | privat-sammel@example.invalid | Rechnung ohne Code         | true       | urinet      |        |
      | privat-sammel@example.invalid | WG: vhf-gsk: falscher Code | true       | QUARANTAENE |        |
      | unbekannt@example.invalid     | Rechnung                   | true       | QUARANTAENE |        |
      | privat-sammel@example.invalid | Rechnung                   | false      | QUARANTAENE |        |
      | privat-sammel@example.invalid | Re: Urinet: gleiche ID     | true       | QUARANTAENE | doppel |
    Wenn das Sammelpostfach abgerufen wird
    Dann werden die Sammelpostfach-Nachrichten in Absender-Mandanten verarbeitet oder neutral quarantänisiert

  @req-16.2 @req-16.8 @infra-export-mail-testaufraeumen @infra-sammelpostfach-testaufraeumen
  Szenario: Ein bestätigter Absender eines inaktiven Mandanten wird nicht geroutet
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und das Sammelpostfach-Log wird mitgeschnitten
    Und das Sammelpostfach ist für beide Mandanten eingerichtet
    Und Mandant «vhf-gsk» ist für den Sammelpostfachtest inaktiv
    Und im Sammelpostfach liegen diese synthetischen Nachrichten:
      | absender                      | betreff       | bestaetigt | ziel        |
      | firma-sammel@example.invalid | VHF-GSK Beleg | true       | QUARANTAENE |
      | privat-sammel@example.invalid | VHF-GSK Beleg | true       | urinet      |
    Wenn das Sammelpostfach abgerufen wird
    Dann werden die Sammelpostfach-Nachrichten in Absender-Mandanten verarbeitet oder neutral quarantänisiert

  @req-16.8 @infra-export-mail-testaufraeumen @infra-sammelpostfach-testaufraeumen
  Szenario: Eine Message-ID wird über beide Postfacharten nur einmal erfasst
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und das Sammelpostfach ist für beide Mandanten eingerichtet
    Wenn beide Postfächer dieselben Message-IDs in wechselnder Reihenfolge empfangen
