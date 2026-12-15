# Abgleich Benutzeranleitungen und Oberfläche

Stand: 08.12.2026

| Stelle | Befund | Änderung |
| --- | --- | --- |
| `docs/anleitung-geschaeftsstelle.md` | Die Übersicht der In-App-Hilfe enthielt keine Verweise auf die seit dem letzten Abgleich hinzugekommenen Bereiche und nannte die nur für Inhaber sichtbaren Verwaltungsbereiche nicht. | Verweise auf Stapel, Quellen, Vollständigkeit, Wissen sowie Konto und Passkeys ergänzt. Den Tastatur-Einstieg «Zum Inhalt springen» und die rollenabhängige Sichtbarkeit der Benutzerverwaltung, Einstellungen, Chat-Auswertung und Steuerübersicht festgehalten. |
| `docs/anleitung-verwaltung.md` | Der Einleitungstext stellte die Benutzerverwaltung und Einstellungen noch als künftige Übernahme in die App-Hilfe dar und enthielt einen offenen Platzhalter. | Den Stand berichtigt und aktuelle Hilfeanker für Verwaltung, Konto/Passkeys, Chat-Auswertung, Steuerübersicht, Stapel und Wissen ergänzt. Den Tastatur-Einstieg «Zum Inhalt springen» vermerkt. |
| `frontend/src/app/hilfe/hilfe-katalog.ts` | Die geprüften Einträge stimmen mit den Routen, Menüpunkten, Beschriftungen aus `texte.de-CH.ts` und den Rollenrechten überein: unter anderem Chat-Auswertung (A24), Stapel (A25), Steuerübersicht (A32), Wissen (A15 ff.) sowie Benutzerverwaltung und Einstellungen. | Keine Codeänderung nötig. Die bestehenden Einträge verweisen auf die vorhandenen Anleitungen und sind nach Rollen beziehungsweise Freischaltung gefiltert. |
| `frontend/public/anleitung/verwaltung.md`; `frontend/public/anleitung/probleme.md` | Die Benutzerverwaltung ist in der App-Hilfe beschrieben. Ein eigener Support-Kontakt ist nicht ausgewiesen; bei Problemen verweist die Hilfe an die Person, die den Zugang eingerichtet hat. | Keine Produktänderung; den Befund zu den Kontaktstellen festgehalten. |
| Barrierefreiheit | Der Fokus-Einstieg «Zum Inhalt springen» ist als erster Bedienknopf vorhanden; dafür gibt es keinen eigenen Menüpunkt oder Hilfeanker. | Den vorhandenen Tastatur-Einstieg in beiden Begleitdokumenten benannt; kein zusätzlicher Hilfe-Katalogeintrag nötig. |
