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

## Fehlende Abdeckung

Für die Anmelderückkehr, das Wissenslog und die persönlichen Analysevorschläge fehlt eine
vollständige Matrix für beide Bildschirmgrössen und Farbschemata.

Für weitere Seiten mit vorhandener Matrix sind nicht alle jeweils berechtigten Rollen in allen
vier Ansichten geprüft, darunter die personalisierte Startseite, Mein Konto, Trennblätter,
Stapel, Wissensseiten und Wissensentwürfe, Quellen, Vollständigkeit und Jahresexport.
Unterschiedliche Lade-, Fehler- und Dialogzustände sind nicht vollständig erfasst.
