# KBEINLADUNGUX — Rücksprung bei einer Einladung

**Stufe:** Benutzerverwaltung und Anmeldung  
**Status:** untersucht; Frontend-Anpassung umgesetzt

## Ablauf und Befund

`BenutzerResource.anlegen()` prüft `StepUp` bevor der Request-Body gelesen und `BenutzerAnlegen` aufgerufen wird. Fehlt
die frische Anmeldung, antwortet das Backend mit `STEP_UP_NOETIG`; die erste Anlage wurde dann nicht begonnen.
`BenutzerFortsetzen` startet die erneute Anmeldung mit OIDC `prompt=login` und bindet eine einmalige Fortsetzung an den
Rückruf. `Rueckruf` navigiert nach erfolgreicher Prüfung zurück zu `/verwaltung/benutzer`. Die Fortsetzung wird nur für
denselben Akteur und Mandanten und innerhalb ihrer bestehenden Gültigkeitsfrist angenommen.

Vor dieser Änderung speicherte der Step-up-Ablauf bei «Einladen» keine Formulardaten und wiederholte den API-Aufruf
nicht. Die Benutzerliste wurde korrekt geöffnet, aber das Formular war leer und zeigte nur den Hinweis zum erneuten
Eingeben. Das war kein Rücksprung in eine Login-Schleife. Neu bleiben die geprüften Einladungsfelder einmalig im
Tab-Speicher erhalten: Nach dem geprüften Rückruf ist das Formular ausgefüllt, wird aber nicht automatisch gesendet.
Die Person prüft die Angaben und klickt nochmals auf «Einladung senden». Step-up bleibt erforderlich und seine
Gültigkeit ändert sich nicht.

Ein Fehler bei der Erneuerung des Anmeldetokens ist davon getrennt: `AnmeldungService` verwirft nach gescheiterter
Erneuerung die Sitzung; eine spätere API-Antwort mit 401 kann zur Anmeldung führen. Ein 502 allein führt nicht zur
Abmeldung: Der Interceptor beendet die Sitzung nur bei einem anderen 401 als `STEP_UP_NOETIG`. Für
`IDENTITAETSDIENST_FEHLER` zeigt die Einladung nun an, dass der Vorgang zuerst geprüft werden muss, statt nur den
allgemeinen Serverfehler anzuzeigen.

## Wann ein Anlegevorgang `UNKLAR` wird

Ein neuer Vorgang wird zuerst als `ANGEFRAGT` protokolliert. Antwortet Keycloak beim Anlegen oder Einladen mit einem
Fehler, versucht `BenutzerAnlegen` die Anlage zu kompensieren. Ist die Entfernung bestätigt und der Fehler sicher
abgewiesen, wird der Vorgang als `FEHLGESCHLAGEN` abgeschlossen. Kann die Entfernung nicht bestätigt werden, bleibt
offen, ob der Benutzer existiert; `VerwaltungVorgang` protokolliert `UNKLAR` mit der Zielkennung, soweit sie bekannt
ist, und hält die Vorgangssperre. Auch ein Fehler beim lokalen Abschluss nach externer Wirkung kann zu `UNKLAR`
führen. Ein veralteter Vorgang ohne Abschluss kann der Abgleich ebenfalls als `UNKLAR` markieren.

## Abgleich und Vorgehen des Betreibers

Der Abgleich räumt keinen möglicherweise halb angelegten Benutzer auf. Er liest den Realm und den Verwaltungsstand,
meldet einen fortbestehenden ungeklärten Vorgang als `VORGANG_OFFEN` und löst den Alarm «Abweichung in der
Benutzerverwaltung» aus. Er löscht oder ändert den Keycloak-Benutzer nicht und hebt die Vorgangssperre nicht auf.
`archiv benutzer abgleichen <code> --pruefen` zeigt die Abweichungen, ohne Änderungen vorzunehmen; auch ein regulärer
Abgleich ist keine Bereinigung eines `UNKLAR`-Vorgangs.

Bei `VORGANG_OFFEN` prüft der Betreiber den zugehörigen Verwaltungsprotokolleintrag und, falls vorhanden, dessen
Zielkennung gegen den Zustand des Benutzers in Keycloak. Die Prüfung klärt, ob der Benutzer angelegt wurde und ob seine
Mandantenzuordnung, Rolle und Einladungsaktionen stimmen. Bis der Ausgang und allfällige ausstehende Wirkung geklärt
sind, darf die Anlage nicht blind wiederholt werden. Das Repository stellt keinen unterstützten Befehl bereit, der
einen `UNKLAR`-Vorgang abschliesst oder seine Sperre freigibt. Bleibt der Ausgang unklar, eskaliert der Betreiber zur
verantwortlichen Wartung; das append-only Verwaltungsprotokoll wird nicht manuell geändert.
