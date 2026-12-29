# Sammelpostfach

Das Sammelpostfach ist eine optionale gemeinsame IMAP-Eingangsstelle für aktive Mandanten. Der Betreiber richtet es mit
dem Admin-Kommando ein:

```text
archiv mail sammelpostfach einrichten <host> <port> <benutzer>
```

Das Passwort wird wie beim bestehenden Mail-Kommando vor dem Quarkus-Start von der Standardeingabe gelesen. Es gehört
nicht in Argumente, Konfigurationsdateien oder Protokolle. Mit `archiv mail sammelpostfach abschalten` wird der Abruf
deaktiviert; gespeicherte Nachrichtenkennungen bleiben dabei erhalten.

Der Abruf läuft über IMAP mit TLS im Takt von `archiv.mail.intervall` (Standard zehn Minuten). Das Sammelkonto darf
nicht zugleich als Postfach eines Mandanten eingerichtet sein. Die bisherigen Zulassungslisten der Mandanten werden beim Datenbank-Update in eine
globale Zuordnung übernommen. Eine Adresse kann höchstens einem Mandanten zugeordnet sein; eine kollidierende
Übernahme wird abgebrochen.

Verarbeitet werden nur Nachrichten mit bestätigter Absenderprüfung, deren Absenderadresse genau einem aktiven
Mandanten zugeordnet ist. Der Mandant wird ausschliesslich aus dieser Adresse bestimmt. Der erste Mandantencode im
Betreff ist lediglich eine Gegenprobe: Ein abweichender aktiver Code führt zur Quarantäne; ein passender Code oder ein
Betreff ohne Mandantencode wird verarbeitet. Antworten werden nicht versendet.

Nicht bestätigte Nachrichten, nicht zugeordnete Absender und widersprüchliche Betreffcodes werden in `Quarantaene`
verschoben. Das Protokoll enthält dafür nur den neutralen Grund und eine gekürzte Nachrichtenkennung, keine
Mandantennamen. Eine Nachricht wird pro Message-ID höchstens einmal erfasst; nach einem fehlgeschlagenen Verschieben
wird die gespeicherte Zielentscheidung beim nächsten Abruf für denselben Absender und Mandanten wiederverwendet.
Quarantänefälle werden bei erneutem Abruf neu geprüft. Für bestätigte und zugelassene Absender werden Nachrichten
aus Sammelpostfach und einzelnen Mandantenpostfächern gegen dasselbe globale Message-ID-Register geprüft.

Ein Rollback von Changeset 235 ist nur ohne Eintrag in `public.sammelpostfach` möglich; auch ein abgeschalteter Eintrag
blockiert ihn. Gespeicherte IDs in `public.mail_message_id` verhindern den Rollback nicht grundsätzlich: Jede muss sich
einem noch vorhandenen `mail_eingang`-Eintrag mit Status `ERFASST` desselben Mandanten zuordnen lassen. Zusätzliche IDs
ohne solchen Eintrag lassen den Rollback scheitern. Vor dem Rollback diese Bedingungen und die Folgen für eine erneute
Verarbeitung prüfen; Kennungen nicht unbedacht löschen.

Der Inhaber pflegt die Zulassungsliste in den Mandanten-Einstellungen unter «E-Mail-Eingang». Änderungen werden
protokolliert; eine bereits einem anderen Mandanten zugeordnete Adresse wird abgelehnt.
