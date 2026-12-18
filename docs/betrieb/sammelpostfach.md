# Sammelpostfach

Das Sammelpostfach ist eine optionale gemeinsame IMAP-Eingangsstelle für aktive Mandanten. Der Betreiber richtet es mit
dem Admin-Kommando ein:

```text
archiv mail sammelpostfach einrichten <host> <port> <benutzer>
```

Das Passwort wird wie beim bestehenden Mail-Kommando vor dem Quarkus-Start von der Standardeingabe gelesen. Es gehört
nicht in Argumente, Konfigurationsdateien oder Protokolle. Mit `archiv mail sammelpostfach abschalten` wird der Abruf
deaktiviert; gespeicherte Nachrichtenkennungen bleiben dabei erhalten.

Der Abruf läuft im bestehenden Zehn-Minuten-Takt über IMAP mit TLS. Das Sammelkonto darf nicht zugleich als Postfach
eines Mandanten eingerichtet sein. Die bisherigen Zulassungslisten der Mandanten werden beim Datenbank-Update in eine
globale Zuordnung übernommen. Eine Adresse kann höchstens einem Mandanten zugeordnet sein; eine kollidierende
Übernahme wird abgebrochen.

Verarbeitet werden nur Nachrichten mit bestätigter Absenderprüfung, deren Absenderadresse genau einem aktiven
Mandanten zugeordnet ist. Der Mandant wird ausschliesslich aus dieser Adresse bestimmt. Der erste Mandantencode im
Betreff ist lediglich eine Gegenprobe: Ein abweichender aktiver Code führt zur Quarantäne; ein passender Code oder ein
Betreff ohne Mandantencode wird verarbeitet. Antworten werden nicht versendet.

Nicht bestätigte Nachrichten, nicht zugeordnete Absender und widersprüchliche Betreffcodes werden in `Quarantaene`
verschoben. Das Protokoll enthält dafür nur den neutralen Grund und eine gekürzte Nachrichtenkennung, keine
Mandantennamen. Eine Nachricht wird pro Message-ID höchstens einmal erfasst; nach einem fehlgeschlagenen Verschieben
wird die gespeicherte Zielentscheidung beim nächsten Abruf wiederverwendet.

Die Pflege der Zulassungslisten über die Mandanten-Einstellungen ist Aufgabe 38.2 und nicht Bestandteil dieses
Backend-Schritts. Bis dahin gelten die vorhandenen Zulassungslisten und die dafür verfügbaren Admin-Abläufe.
