# Abgleich Benutzeranleitungen und Oberfläche

Stand: 08.12.2026

| Stelle | Befund | Änderung |
| --- | --- | --- |
| `docs/anleitung-geschaeftsstelle.md` | Die Übersicht der In-App-Hilfe enthielt keine Verweise auf die seit dem letzten Abgleich hinzugekommenen Bereiche und nannte die nur für Inhaber sichtbaren Verwaltungsbereiche nicht. | Verweise auf Stapel, Quellen, Vollständigkeit, Wissen sowie Konto und Passkeys ergänzt. Die rollenabhängige Sichtbarkeit der Benutzerverwaltung, Einstellungen, Chat-Auswertung und Steuerübersicht festgehalten. |
| `docs/anleitung-verwaltung.md` | Der Einleitungstext stellte die Benutzerverwaltung und Einstellungen noch als künftige Übernahme in die App-Hilfe dar und enthielt einen offenen Platzhalter. | Den Stand berichtigt und aktuelle Hilfeanker für Verwaltung, Konto/Passkeys, Chat-Auswertung, Steuerübersicht, Stapel und Wissen ergänzt. |
| `frontend/src/app/hilfe/hilfe-katalog.ts` | Die geprüften Einträge stimmen mit den Routen, Menüpunkten, Beschriftungen aus `texte.de-CH.ts` und den Rollenrechten überein: unter anderem Chat-Auswertung (A24), Stapel (A25), Steuerübersicht (A32), Wissen (A15 ff.) sowie Benutzerverwaltung und Einstellungen. | Keine Codeänderung nötig. Die bestehenden Einträge verweisen auf die vorhandenen Anleitungen und sind nach Rollen beziehungsweise Freischaltung gefiltert. |
| Barrierefreiheit | Die geprüfte Oberfläche hat keinen eigenen Menüpunkt oder separaten Bedienbereich «Barrierefreiheit», der einen zusätzlichen Hilfeabschnitt benötigt. | Keine neue Funktion oder Anleitung erfunden; die vorhandenen Bedienhinweise bleiben massgeblich. |
