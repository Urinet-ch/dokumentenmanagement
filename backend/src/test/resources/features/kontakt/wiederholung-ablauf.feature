# language: de
@spec-01
Funktionalität: Ablauf und Bereinigung von Wiederholungsschlüsseln
  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-17.18
  Szenario: Ein abgelaufener Schlüssel wird vor dem Aufräumlauf übernommen
    Wenn «inhaber-urinet» im Mandanten «urinet» den Kontakt «Ablauf Vorher Probe» mit Idempotency-Key «00000000-0000-4000-8000-000000000101» anlegt
    Dann die Kontaktanlage antwortet mit Status 201
    Wenn der Idempotency-Key «00000000-0000-4000-8000-000000000101» im Mandanten «urinet» für «inhaber-urinet» als vor 25 Stunden erstellt markiert wird
    Und «inhaber-urinet» im Mandanten «urinet» den Kontakt «Ablauf Nachher Probe» mit Idempotency-Key «00000000-0000-4000-8000-000000000101» anlegt
    Dann die Kontaktanlage antwortet mit Status 201
    Und die letzte Kontaktantwort hat eine andere Kontakt-ID als die erste
    Und sind im Mandanten «urinet» genau 1 Kontakte mit dem Namen «Ablauf Vorher Probe» gespeichert
    Und sind im Mandanten «urinet» genau 1 Kontakte mit dem Namen «Ablauf Nachher Probe» gespeichert

  @req-17.18 @infra-export-mail-testaufraeumen
  Szenario: Der tägliche Aufräumlauf entfernt nur abgelaufene Schlüssel
    Wenn «inhaber-urinet» im Mandanten «urinet» den Kontakt «Ablauf Alt Probe» mit Idempotency-Key «00000000-0000-4000-8000-000000000102» anlegt
    Dann die Kontaktanlage antwortet mit Status 201
    Wenn «inhaber-urinet» im Mandanten «urinet» den Kontakt «Ablauf Gültig Probe» mit Idempotency-Key «00000000-0000-4000-8000-000000000103» anlegt
    Dann die Kontaktanlage antwortet mit Status 201
    Wenn der Idempotency-Key «00000000-0000-4000-8000-000000000102» im Mandanten «urinet» für «inhaber-urinet» als vor 25 Stunden erstellt markiert wird
    Und der Chat-Aufräumer läuft
    Dann ist für den Schlüssel «00000000-0000-4000-8000-000000000102» im Mandanten «urinet» für «inhaber-urinet» kein Wiederholungseintrag gespeichert
    Und ist für den Schlüssel «00000000-0000-4000-8000-000000000103» im Mandanten «urinet» für «inhaber-urinet» ein Wiederholungseintrag gespeichert
