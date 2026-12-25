# language: de
@spec-16 @infra-zugang-testdaten
Funktionalität: Zugang protokollieren und Verweigerungen zählen
  Der Zugangsschalter protokolliert nur Änderungen; abgewiesene Anfragen werden ohne Einzelangaben gezählt.

  @req-6.7 @req-9.2
  Szenario: Eine Änderung wird protokolliert
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Dann ist die Zugangseinstellung mit altem und neuem Zustand protokolliert

  @req-9.1
  Szenario: Eine gesperrte Anfrage wird nur als Kennzahl erfasst
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Wenn «inhaber-urinet» die API ohne Tailnet-Merkmal und mit Quelladressenkopf aufruft
    Dann ist die neutrale Sperrantwort HTTP 403
    Und ist die gesperrte Anfrage gezählt, aber nicht protokolliert

  @req-10.2 @req-10.3
  Szenario: Der Notaus öffnet den Zugang und protokolliert jeden Start
    Wenn der Deploy-Notaus beim Start eingeschaltet ist
    Dann ist der Zugang geöffnet, jeder Start protokolliert und alarmiert

  @req-10.1
  Szenario: Ausgeschaltete Länder-Sperre wird beim Start gemeldet
    Wenn die Länder-Sperre beim Start ausgeschaltet ist
    Dann ist jeder Start zur Länder-Sperre protokolliert und der Alarm gedrosselt
