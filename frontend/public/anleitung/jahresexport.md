Unter «Jahresexport» erstellen Sie ein ZIP mit allen archivierten Belegen eines Geschäftsjahres, zum Beispiel für den Abschluss. Das Archiv erstellt den Export im Hintergrund; Sie müssen auf der Seite nicht warten.

Der Jahresexport steht auch im Privatmandanten zur Verfügung. Für Treuhänder gelten dort die Regeln unter «Treuhänder im Privatmandanten».

## Export anfordern
1. Öffnen Sie in der Seitenleiste «Jahresexport».
2. Geben Sie unter «Geschäftsjahr» das Jahr ein. Vorgeschlagen ist das Vorjahr. Das Geschäftsjahr heisst nach dem Kalenderjahr, in dem es endet. Als Treuhänder im Privatmandanten geben Sie hier stattdessen das Steuerjahr ein.
3. Wählen Sie «Export starten».
4. Die Bestätigung weist darauf hin, dass eine eingerichtete Meldeadresse des Mandanten bei Fertigstellung benachrichtigt wird. Während das Archiv den Export erstellt, zeigt die Seite einen Fortschrittsbalken, und der Export steht unter «Exporte» auf «In Arbeit».

Je Mandant läuft höchstens ein Export zugleich. Die Liste «Exporte» zeigt die neuesten Exporte Ihres Mandanten, auch solche, die eine andere Person angefordert hat. Für Treuhänder im Privatmandanten gilt die Ausnahme unten.

## Export herunterladen
1. Ist der Export fertig, steht er unter «Exporte» auf «Bereit», mit der Zahl der Belege, der Grösse und dem Zeitpunkt, bis zu dem der Download möglich ist.
2. Wählen Sie den Knopf mit dem Jahr, zum Beispiel «Export 2025 herunterladen».
3. Vergleichen Sie bei Bedarf die Prüfsumme der heruntergeladenen Datei mit «SHA-256 des ZIP». Stimmen beide überein, ist die Datei vollständig und unverändert.

Der Download-Link gilt 24 Stunden ab Fertigstellung. Danach steht der Export auf «Abgelaufen»; fordern Sie einen neuen Export an.

Ist für Meldungen des Archivs in Ihrem Mandanten eine Adresse eingerichtet, meldet das Archiv einen fertigen Export zusätzlich dorthin per E-Mail. Die E-Mail enthält nur einen Link auf diese Seite und die Nummer des Exports, keine Belege. Den Stand sehen Sie auch ohne E-Mail auf dieser Seite.

## Inhalt des ZIP
Auf der Seite klappen Sie die Übersicht unter «Inhalt des ZIP» auf. Das ZIP enthält:

- `belege/`: die PDF/A-Fassung jedes archivierten Belegs des Jahres, sonst das Original. Die Dateinamen folgen dem Muster Datum, Art, Belegnummer und Partner.
- `belegliste.csv`: eine Zeile je Beleg mit ID, Art, Datum, Partner, Belegnummer, Richtung, Betrag, Währung, SHA-256 und Dateiname, zum Öffnen in Excel.
- `vollstaendigkeit.json` und `vollstaendigkeit.pdf`: der Vollständigkeitsbericht des Geschäftsjahres mit Lücken und Begründungen.
- `pruefsummen.sha256`: die SHA-256 jeder Datei im ZIP.
- `manifeste/`: die Tages-Manifeste des Jahres mit Signatur und Zeitstempel.

Der Vollständigkeitsbericht bezieht sich immer auf das Geschäftsjahr des Mandanten. Im Privatmandanten kann das vom Steuerjahr-Export abweichen: Endet das Geschäftsjahr zum Beispiel am 30.06., umfasst der Bericht für das Geschäftsjahr 2025 den Zeitraum vom 01.07.2024 bis 30.06.2025, während der Treuhänder Belege mit bestätigter Steuermarkierung vom 01.01. bis 31.12.2025 exportiert.

Der Export enthält nur Belege, die bereits archiviert sind. Noch nicht bestätigte Dokumente und Wissensquellen gehören nicht dazu.

## Treuhänder im Privatmandanten

Im Privatmandanten wählt ein Treuhänder beim Jahresexport das Steuerjahr (01.01. bis 31.12.). Das ZIP enthält nur Dokumente, die der Treuhänder auch sonst sehen darf, die archiviert sind und eine bestätigte Steuermarkierung für dieses Jahr tragen, unabhängig vom Geschäftsjahr des Belegs. Sind mehrere Steuerjahre bestätigt, müssen alle freigegeben sein. Der Treuhänder kann nur eigene Jahresexporte mit aktiver Jahresfreigabe sehen und herunterladen. Das Archiv prüft die Freigabe beim Anfordern, bei jeder Statusabfrage und beim Download erneut. Wird sie widerrufen, ist auch ein bereits erstellter Export nicht mehr zugänglich. Für Inhaber und Firmenmandanten gilt weiterhin das Geschäftsjahr.

Die Liste enthält für Treuhänder keine Exporte anderer Personen. Eine Jahresfreigabe können nur Inhaberinnen und Inhaber erteilen oder widerrufen, in der «Verwaltung» unter «Benutzer», Karte «Freigaben für den Treuhänder». Dort stehen die aktiven Steuerjahre samt Freigabezeitpunkt; aktive Jahre lassen sich einzeln widerrufen. Mehr zum Steuerzugriff steht unter «Steuerzugriff für Treuhänder».

## Häufige Meldungen
- «Es läuft bereits ein Export. Bitte warten Sie, bis er fertig ist.»: Warten Sie, bis der laufende Export «Bereit» oder «Fehlgeschlagen» zeigt.
- «Fehlgeschlagen»: Beim Export steht, was passiert ist, und oft eine «Fehler-ID». Wählen Sie «Erneut anfordern». Scheitert er wieder, geben Sie die Fehler-ID weiter, wenn Sie Hilfe holen.
- «Das Archiv ist gerade nicht erreichbar …»: Das Archiv startet vielleicht gerade neu. Versuchen Sie es in einer Minute erneut.
- «Diesen Export gibt es nicht mehr oder Sie dürfen ihn nicht mehr sehen. Bitte laden Sie die Seite neu.»: Laden Sie die Seite neu und prüfen Sie bei Bedarf Ihre Jahresfreigabe.
- «Der Download-Link ist abgelaufen.»: Fordern Sie einen neuen Export an.
