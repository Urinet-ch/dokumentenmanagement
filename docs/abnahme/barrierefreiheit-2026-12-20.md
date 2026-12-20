# Barrierefreiheit – Nachprüfung vom 20.12.2026

## Umfang

Der automatische Browser-Durchgang verwendet den gebauten Frontend-Stand und ausschliesslich
synthetische Daten. Die meisten Ansichten verwenden API-Attrappen; einzelne Szenarien nutzen
das lokale Test-Backend. Geprüft werden 375 und 1280 Pixel sowie hell und dunkel. Axe und die
Prüfung auf waagrechten Überlauf ersetzen keine manuelle Prüfung mit Hilfsmitteln.

## Ergebnisse

- Die neue Rollenmatrix prüft Eingangskorb, Suche mit Treffern, Dokumentansicht und Chat für
  alle vier Rollen in allen vier Ansichten. Die drei Rollen ohne Zugang zu den Einstellungen
  prüfen die angezeigte Ersatzseite. Sieben Szenarien mit 149 Schritten bestanden zweimal.
- Auf dem unveränderten Produktionsbuild bestanden insgesamt 334 Szenarien mit 6'395
  Schritten. Darin enthalten sind die neue Rollenmatrix und die bestehenden Prüfungen,
  unter anderem für Hilfe, Einstellungen, E-Mail-Eingang und Wissensimport.
- Der Frontend-Build und die Gestaltungsprüfung bestanden.
- Im Vorlauf scheiterten vier Offline-Szenarien vor ihrer Axe-Prüfung. Bei einer
  Wiederholung auf dem Produktionsbuild scheiterten zwei von vier Szenarien; der
  anschliessende vollständige Lauf bestand. Zwei betroffene Szenarien bestanden zudem
  je dreimal einzeln. Die Ursache der zeitweisen Ausfälle ist nicht geklärt.

Die Testhilfe wartet nach dem Wechsel zur mobilen Ansicht auf das Ende der Navigation.
Es wurden keine Änderungen an der Oberfläche vorgenommen.

## Ergänzung: weitere Seiten

- Kontakte und Kontaktdetail, Importliste und Importvorschau, Zugriffsprotokoll,
  Dokumentarten, Erfassung, Wissensindex, Wissensimportbericht und Stapeldetail wurden
  als Inhaber bei 375 und 1280 Pixeln in hell und dunkel geprüft. Die gemeinsame
  Prüfung fand weder axe-Befunde noch waagrechten Überlauf.
- Die Prüfung lief mit dem Produktionsbuild und synthetischen API-Antworten. Der Build
  wurde im Browser aus lokalen Dateien bereitgestellt; die Anmeldung und die APIs waren
  Attrappen. Das Branding verwendete den Rückfall, da keine Branding-Antwort bereitstand.
  Es wurden keine Änderungen an der Oberfläche vorgenommen.
- Die Matrix ergänzt vorhandene Browser-Szenarien; zwei zusätzliche Szenarien prüfen
  Kontakt- und Stapelansicht sowie Importliste und -vorschau. Nicht geprüft wurden
  weitere Rollen und sämtliche Lade-, Fehler-, Dialog- und Bearbeitungszustände.

## Ergänzung: Stapel, Rückkehr und Eingabezustände

- Das Stapeldetail enthält nun synthetisch ein Dokument, zwei Seiten und zwei Meldungen.
  Diese Ansicht, das Wissenslog sowie Liste und Detail der persönlichen Analysevorschläge
  bestanden die Matrix bei 375 und 1280 Pixeln in hell und dunkel ohne axe-Befund und
  ohne waagrechten Überlauf.
- Die Anmelderückkehr wurde im Fehlerzustand in denselben vier Ansichten geprüft.
  Der kurzzeitige Ladezustand ist damit nicht abgedeckt.
- Auf 375 Pixeln bestanden das geöffnete Eingangsformular, die ausgefüllte Einladung und
  die Rückfrage beim Abmelden mit wartender Aufnahme die Prüfung auf Überlauf und
  axe-Befunde nach WCAG 2.1 A/AA. Das Eingangsformular und die Einladung sind keine
  eigenständigen Dialoge.
- Zehn Szenarien mit 204 Schritten bestanden mit dem Produktionsbuild und synthetischen
  Daten. Der Build wurde ohne Server über Browserattrappen bereitgestellt. Dafür wurden
  die Weiterleitungen der Anmeldeattrappe und die Bereitstellung des Builds vorübergehend
  für diesen Lauf angepasst; die produktive Weiterleitung wurde damit nicht geprüft.
  Es wurden keine Änderungen an der Oberfläche vorgenommen.

## Fehlende Abdeckung

Für die Anmelderückkehr fehlt die Matrix des Ladezustands und der tatsächlichen
Weiterleitung.

Für weitere Seiten mit vorhandener Matrix sind nicht alle jeweils berechtigten Rollen in allen
vier Ansichten geprüft, darunter die personalisierte Startseite, Mein Konto, Trennblätter,
Stapel, Wissensseiten und Wissensentwürfe, Quellen, Vollständigkeit und Jahresexport.
Unterschiedliche Lade-, Fehler- und Dialogzustände sind nicht vollständig erfasst.

## Ergänzung: Tastatur und 320 Pixel

- Bei 320 Pixeln wurden Dateiauswahl und Entfernen einer synthetischen Datei für
  `inhaber`, `mitarbeiter` und `geschaeftsstelle` mit der Tastatur geprüft.
  Für `inhaber` erfolgte dies in hell und dunkel, für die beiden anderen Rollen
  im Standardschema.
- Für `inhaber` wurden bei 320 Pixeln in hell und dunkel die Eingabefehler der
  Benutzereinladung und der Wechsel zum Regelformular in der Dokumentartenverwaltung
  geprüft. Die Prüfung umfasst erreichbare Bedienelemente, sichtbaren Fokus und bei
  der Einladung die Zuordnung der Fehlermeldungen zu den beschrifteten Feldern.
- Acht Szenarien mit 142 Schritten bestanden mit dem Produktionsbuild und
  synthetischen API-Antworten ohne axe-Befund oder waagrechten Überlauf. Der Build
  wurde ohne Server aus lokalen Dateien bereitgestellt; die Weiterleitung der
  Anmeldeattrappe wurde für diesen Lauf vorübergehend angepasst. Die tatsächliche
  Weiterleitung und die Darstellung mit echtem Branding sind damit nicht geprüft.
  Ein früherer Lauf der Dateiauswahl endete einmal mit einer Zeitüberschreitung;
  die Ursache ist nicht geklärt.
- Eine Prüfung mit Screenreader fand nicht statt. Die oben genannten fehlenden
  Rollen sowie Lade-, Fehler-, Dialog- und Bearbeitungszustände bleiben offen,
  soweit sie durch diese Ergänzung nicht ausdrücklich abgedeckt sind.

## Ergänzung: Dialoge, Meldungen und Bearbeitung bei 320 Pixeln

- In hell und dunkel wurden die Hilfe-Leiste und die Rückfrage beim Zurücksetzen
  der Startseite geprüft: Fokus beim Öffnen, Fokus innerhalb des Dialogs, Escape
  und Fokusrückgabe. Die Hilfe-Leiste wurde zusätzlich über «Schliessen» beendet.
  Der Bearbeitungsmodus der Startseite und das geöffnete Regelformular der
  Dokumentartenverwaltung wurden auf derselben Breite geprüft.
- Beim Wissensindex wurde die Antwort künstlich verzögert und anschliessend ein
  Fehler ausgelöst. Lade- und Fehlermeldung waren als Status beziehungsweise
  Alert ausgezeichnet; «Erneut versuchen» war per Tastatur erreichbar und lud
  den Leerzustand. Ein Fehler beim Laden eines Anleitungstexts wurde mit Alert
  und anschliessendem erneutem Laden geprüft.
- Diese Zustände bestanden die Prüfung auf waagrechten Überlauf und axe-Befunde
  nach WCAG 2.1 A/AA. Der gesamte Durchgang der ergänzten Feature-Datei umfasste
  25 Szenarien und 496 Schritte. Er verwendete den Produktionsbuild und
  synthetische Antworten; der Build wurde ohne Server aus lokalen Dateien
  bereitgestellt und die Anmeldeattrappe vorübergehend angepasst. Die tatsächliche
  Anmeldeweiterleitung und echtes Branding waren nicht Gegenstand der Prüfung.
- Die vier Dateiauswahl-Szenarien wurden ohne automatische Wiederholung zehnmal
  ausgeführt und bestanden alle 40 Durchläufe. Der frühere Timeout liess sich
  dabei nicht reproduzieren; seine Ursache bleibt ungeklärt.
- Eine Prüfung mit Screenreader fand nicht statt. Andere Rollen und weitere
  Lade-, Fehler-, Dialog- und Bearbeitungszustände bleiben offen, soweit sie hier
  und in den vorangehenden Abschnitten nicht ausdrücklich genannt sind.
