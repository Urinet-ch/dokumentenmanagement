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
