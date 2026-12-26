# Repo-Übersicht (04.12.2026)

**Stand:** `origin/main`, Commit `f36c44a386caa2827e1c9ab922e155c83714c3fa`.
**Belegbasis:** Repository-Dateien auf diesem Commit; Aufgabenstände aus den jeweiligen
`.kiro/specs/*/tasks.md`. Diese Übersicht nennt keine Betriebswerte.

## Module und Pakete

| Bereich | Inhalt |
| --- | --- |
| `backend/` | Quarkus-Anwendung; Fachpakete `ablage`, `benutzer`, `dokument`, `dokumentart`, `export`, `gemeinsam`, `importe`, `integration`, `ki`, `konfiguration`, `kontakt`, `mandant`, `protokoll`, `sicherheit`, `sicherung`, `stapel`, `steuer`, `suche`, `verarbeitung`, `vollstaendigkeit` und `wissen`. |
| `frontend/` | Angular-Anwendung mit Erfassung, Eingangskorb, Dokumenten, Suche, Importen, Chat, Verwaltung, Wissen und Hilfe; Benutzeranleitungen liegen unter `frontend/public/anleitung/`. |
| `deploy/infomaniak/sftp/` | Eigenständiges Maven-Projekt für den Scan-Eingang. |
| `tools/drive_import/`, `tools/wissen_paket/` | Eigenständige Maven-Projekte für Import und Offline-Prüfung von Wissenspaketen. |
| `spikes/golden-lauf/`, `spikes/infomaniak-ai/` | Maven-Projekte für die dokumentierten Spikes. |
| `wordpress/urinet-archiv-plugin/` | WordPress-Plugin für die Webseiten-Integration. |

Die Paketnamen und Projekte sind über die Quellpfade und `pom.xml`-Dateien belegt.

## Specs und Aufgabenstand

Abgehakte und offene Checkboxen in `tasks.md` auf dem oben genannten Stand:

| Spec / Aufgabenquelle | Erledigt | Offen |
| --- | ---: | ---: |
| 01 Archiv-Kern (`.kiro/specs/01-archiv-kern/tasks.md`) | 55 | 26 |
| 02 Abgleich und Chat (`.kiro/specs/02-abgleich-chat/tasks.md`) | 13 | 12 |
| 03 Zweiter Mandant (`.kiro/specs/03-zweiter-mandant/tasks.md`) | 16 | 8 |
| 04 Wissensbasis (`.kiro/specs/04-wissensbasis/tasks.md`) | 38 | 9 |
| 05 Mandantenkonfiguration (`.kiro/specs/05-mandanten-konfiguration/tasks.md`) | 13 | 0 |
| 06 Verwaltung und Benutzer (`.kiro/specs/06-verwaltung-einstellungen-benutzer/tasks.md`) | 35 | 2 |
| 07 Einführung und Hilfe (`.kiro/specs/07-einfuehrung-hilfe/tasks.md`) | 13 | 0 |
| 08 Löschung nach revDSG | – | – |
| 09 Produktivimport (`.kiro/specs/09-produktivimport/tasks.md`) | 27 | 10 |
| 10 Bereitstellung (`.kiro/specs/10-bereitstellung/tasks.md`) | 0 | 14 |
| 11 Steuerunterlagen (`.kiro/specs/11-steuerunterlagen/tasks.md`) | 5 | 12 |
| **Total mit Aufgabenplan** | **215** | **93** |

Spec 08 hat auf diesem Stand keine `tasks.md`; deshalb ist dafür keine Checkbox-Zählung
ausgewiesen. Die Werte sind Zählungen der Checkboxen, keine Aussage über Abnahmen oder
ausgeführte Tests.

## Betriebsdokumente

Die folgenden Dokumente liegen unter `docs/betrieb/`:

| Datei | Gegenstand |
| --- | --- |
| `benutzer-migration.md` | Synthetischer Migrationsplan |
| `branding-mandant2.md` | Branding und Anmeldung für den zweiten Mandanten |
| `ci-pr-ready.md` | CI-Prüfung vor «Ready for review» |
| `deploy-rollback.md` | Deploy, Prüfung und Rollback |
| `image-digests.md` | Bewertung der Image-Digests |
| `leistungsbasis.md` | Lokale Leistungsbasis |
| `leistungsmessung-stufe-b.md` | Leistungsmessung |
| `quarkus4-bewertung.md` | Bewertung von Quarkus 4 und Cucumber-Hauptversionen |
| `restore-probe-diagnose.md` | Fehlerdiagnose und lokaler Vorabtest der Restore-Probe; der zugehörige lokale Ablauf ist `tools/probe-lokal.sh` mit `tools/probe-lokal.override.yml` |
| `sicherung-mandant2.md` | Sicherung des zweiten Mandanten |
| `sftp-protokollierung.md` | SFTP-Ereignisprotokollierung und Aufbewahrung |
| `speichermessung-stufe-a.md` | Vorbereitung der Speichermessung |
| `start-echtbelege.md` | Go/No-go-Checkliste für den Start mit echten Belegen |
| `stufe-b-messung.md` | Messvorbereitung für die Fotoverarbeitung |
| `traefik-rauchtest.md` | Lokaler Traefik-Rauchtest |
| `ueberwachung-erreichbarkeit.md` | Überwachung der Erreichbarkeit |
| `wechsel-stufe-b.md` | Wechsel- und Rückweg-Checkliste |
| `zap-baseline-lokal.md` | ZAP-Baseline im lokalen Testmodus |
| `zap-baseline-staging.md` | ZAP-Baseline gegen eine laufende Instanz |

## Werkzeuge

| Pfad | Zweck |
| --- | --- |
| `tools/archiv_client.py` | Generator-Uploads und Quellenimporte |
| `tools/drive_import/` | Import lokaler Ordner und Mac-Eingangsordner |
| `tools/wissen_paket/` | Wissenspakete offline prüfen und erstellen |
| `tools/golden_synth/` | Synthetische Golden-Belege erzeugen |
| `tools/probelauf/` | Synthetischen Stapel-Probelauf erzeugen und Stapelprotokolle vergleichen |
| `tools/probe-lokal.sh` | Lokale Restore-Probe mit synthetischen Daten |
| `tools/last/` | Skripte und Tests für Leistungs- und Lastmessungen |
| `tools/crm/beispiel_erzeugen.py` | Synthetischen Beispiel-Export für 21.CRM erzeugen |
| `tools/pruefe_compose_konsistenz.py`, `tools/traefik_rauchtest.py`, `tools/pruefe_dokumentverweise.py` | Lokale Prüfungen für Compose, Router und Dokumentverweise |
| `tools/sicherheit/` | ZAP-Hilfsskript und Ausnahmen |
| `tools/benutzer-migration-entwurf.py`, `tools/benutzer_migrationsplan.py`, `tools/wechsel_pruefen.py`, `tools/webseiten_grenzen_auswertung.py` | Migrations-, Wechsel- und Auswertungswerkzeuge |
| `tools/ci_browser_quote.py` | Auswertung von Browser-Jobs in CI-Läufen |

Die Beschreibungen stützen sich auf `tools/README.md`, die README-Dateien der Unterprojekte,
`docs/betrieb/restore-probe-diagnose.md` und die jeweils genannten Quellpfade.
