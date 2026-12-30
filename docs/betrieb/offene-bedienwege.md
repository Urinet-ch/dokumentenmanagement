# Offene Bedienwege für Wechsel und Echtbelegstart

Stand: 17.12.2026 (Nachtrag zum Restore-Nachweis), Nachtrag forget-Negativtest 18.12.2026. Diese Liste ordnet die offenen Wege aus den
[Restore-Probe-Nachweisen](../abnahme/restore-probe-nachweise.md) und dem
[Wechseldrehbuch](./wechsel-stufe-b.md) nach ihrem Bedarf beim Wechsel und vor dem Echtbelegstart. Die verschobenen Nachweise folgen auf Stufe B. Sie ist weder eine Freigabe noch ein Betriebsnachweis. Ein
vorhandenes Skript belegt nur einen möglichen Teilweg; Fabian und Infra
prüfen den freigegebenen Stand und die tatsächliche Einrichtung. Ohne
freigegebenen Weg oder Nachweis gilt der jeweilige Abbruch der Anleitung.

Quellen sind das App-Repository auf `main` sowie die am 20.12.2026 lokal
bekannten, nicht erneut abgerufenen `main`-Stände des Infrastruktur- und
Wartungs-Repositorys. Ein Repository-Stand beweist weder dessen Aktualität
noch einen Deploy.
Keine Secrets, Betriebswerte, Hashes oder Personendaten hier nachtragen.
Der im Wechseldrehbuch genannte Terminblocker bleibt bestehen.

Der lokale synthetische Testweg aus PR #1214 ist gemergt. Er verschiebt die
Prüfung eines fehlenden Artefakts vor den API-Stopp und liefert einen lokalen
Sicherungs-/Restore-Test, aber keinen freigegebenen Workflow-Systemtest oder
Betriebsnachweis. Der Workflow-Patch
[`restore-probe-testweg-workflow.diff`](restore-probe-testweg-workflow.diff)
bleibt als offener Vorschlag für das Wartungs-Repository erhalten. Lesend
geprüft am 20.12.2026 (Claude): Vorwärtscheck gegen dessen `main` bestanden;
dies belegt weder einen Workflow-Systemtest noch einen Betriebsnachweis.
**Nachtrag 15.12.2026:** Ein
Stufe-A-Systemlauf für `urinet` war erfolgreich; sein begrenzter Umfang und die
weiterhin offenen Nachweise stehen im [Laufprotokoll](restore-probe-lauf-2026-12.md).

| Reihenfolge / Aufgabe | Was für den Bedienweg oder Nachweis fehlt | Liefern |
| --- | --- | --- |
| 1 · 31.11 Gate | Freigegebener isolierter Systemtest für fehlende, überzählige und doppelte Artefakte, Frist, Fehler und Signal samt API-Wiederanlauf und Bereinigung. `tests/probe-gate-test.sh` testet mit Attrappen; das ersetzt keinen Systemlauf. Der gelesene Infra-Stand nennt freie-Platz-Prüfung statt fester Grössenobergrenzen: Abweichung zur Aufgabe vor Freigabe klären. | Infra |
| 2 · 31.15 Schlüssel und Spiegel | Freigegebener Systemweg zur Rechte-, Empfänger- und Mount-Prüfung ohne Ausgabe von Schlüsseln; S3-Zugang nur für `restore` belegen. | Infra |
| 3 · 31.15 Hash-Spiegel | Systemnachweis für ausschliesslichen Schreibweg, Format-/Quellfehler und Erhalt referenzierter Hashes. `tests/probe-hash-schreiber-test.sh` liefert einen isolierten Teiltest, keinen VPS-Nachweis. | Infra |
| 4 · 31.12/31.13 Sicherungslauf | Die Compose-Abweichung ist im Infrastruktur-Repository behoben und die Server-Prüfsumme bestätigt. Bei erneutem Drift abbrechen. Sicherungen und Manifeste sind gemäss [Go/No-go](./go-no-go-18-12.md) belegt; der Nachweis zum Lauf-Manifest samt Marker bleibt separat zu prüfen. | Infrastruktur-Repository; dieses Repo für Manifest |
| 5 · 31.11 Sammlung | Isolierter Forced-Command-Systemtest mit synthetischen Chiffraten: API bleibt beim Sammeln an, Restore startet erst nach vollständiger Sammlung; Status, Wiederanlauf und Bereinigung belegen. | Infrastruktur-Repository |
| 6 · 31.14 Workflow | Freigegebener isolierter Workflow-Test mit ausgelassenem Artefakt: rot, kein Start, kein API-Stopp, Sammlung verfällt und wird bereinigt. PR #1214 ergänzt den lokalen synthetischen Testweg (`deploy/backup/restore-uebung-lokal.sh` samt Test); das ersetzt keinen Workflow-Systemtest. | Wartungs-Repository; Infrastruktur-Repository für Gate-Nachweis |
| 7 · 31.14 Konfiguration | Tatsächlichen Cron, manuellen Start, `restic`-Gruppe, Abbruch und vollständige Kette einschliesslich älterer Zuwächse prüfen. `.github/workflows/archiv-restore-probe.yml` und `scripts/archiv-restore-probe.sh` zeigen den vorgesehenen Ablauf, nicht seine Einrichtung. | Wartungs-Repository |
| 8 · 31.14/31.5 Alarme | Der isolierte Regeltest für den 35-Tage-Alarm ist mit #1215 vorhanden: `tools/restore-alarm-test/` prüft eine übergebene Regeldatei, nicht deren Deployment oder Benachrichtigung. Tests für roten Lauf und verworfene Sammlung sowie der Betriebsnachweis für den 35-Tage-Alarm, Wartungsfenster und Wiederanlauf-Alarm bleiben offen. | Wartungs-Repository und Infrastruktur-Repository |
| 9 · 31.4 Zweitkopie und private Restore-Abdeckung | Die Stufe-B-Probe vom 17.12. bestand für beide Mandanten aus der Zweitkopie. Umfang und Grenzen sind im [Laufprotokoll](./restore-probe-lauf-2026-12.md) belegt; die Zweitkopie und private Restore-Abdeckung sind damit nicht mehr als ausstehend zu führen. Nicht belegt sind dort genannte zusätzliche Abdeckungen sowie Aufgabe 31.9. | Fabian / Infra / QA; offene Ergänzungen gemäss Laufprotokoll und Spec 01 |
| 10 · 31.4 Append-only | Freigegebener Negativtest für `forget` nur auf isoliertem Testbestand mit täglichem Schlüssel; Ablehnungsgrund und unveränderten Bestand nachweisen. Kein zweiter Schlüssel und kein `prune`. Der lokale Testweg aus PR #1214 ersetzt diesen Systemnachweis nicht. **Teilweise erledigt 18.12.2026:** abgelehntes `forget` mit dem täglichen Schlüssel auf einem eigenen synthetischen Snapshot belegt (Workflow «Archiv Negativtest forget» im Wartungs-Repository): Löschen verweigert, Snapshot-Zahl vorher und nachher gleich; isolierter Bestand für `check` und Restore weiter offen. | Wartungs-Repository und Infrastruktur-Repository |
| 11 · 31.4 Gesamtlauf | Die Stufe-B-Probe vom 17.12. belegt die Zweitkopie und Restore-Abdeckung beider Mandanten. Der vollständige Umfang und die Grenzen stehen im [Laufprotokoll](./restore-probe-lauf-2026-12.md); insbesondere sind dort Wiederherstellung seither gelöschter Versionen, grosse Bestände, Wiederanlauf auf einem neuen Server und 31.9 nicht belegt. Der offene Workflow-Patch ist im Wartungs-Repository vorwärts anwendbar; Systemtest und Betriebsnachweis bleiben offen. | Fabian / Infrastruktur-Repository / QA; offene Ergänzungen gemäss Laufprotokoll und Spec 01 |
| 12 · 31.3/31.4 Ressourcen | Freigegebene Messung von Übertragung, Probe, Spitzenverbrauch, Wartungsfenster und Wiederanlauf einschliesslich `werkzeuge` und anderer Dienste; daraus Sammelfrist und Workflow-Zeitgrenze nachführen. | Infrastruktur-Repository und Wartungs-Repository |
| 13 · 31.3/31.5 Schutz und Monitoring | Freigegebene Prüfung der tatsächlichen Netze, Ports, Secret-Zuordnung, Health, Speicherabbrüche und Alarme einschliesslich anderer Apps. Lokale Compose-Tests belegen keinen VPS-Zustand. | Infra; dieses Repo für App-Kennzahlen |
| 14 · 31.6 Leistung | Freigegebenes Messprojekt-Ziel im Deploy-Betriebsweg und vollständiger Messablauf einschliesslich Hybridsuche; [Leistungsmessung](./leistungsmessung-stufe-b.md) hält Repo-Vorbereitung und verbleibende Grenzen fest. | dieses Repo und Infra |
| 15 · Spec 09 29.10 / 31.7 Schreibstopp | #1209 ergänzt den Stopp- und Prüfweg für API und Scan-Eingang. Synthetischen Probelauf abschliessen, externe Sender über ihren freigegebenen Weg pausieren und letzten Upload sowie Wartefrist nachweisen. | dieses Repo und Infra |
| 16 · 31.7 Inventar | Vollständiges Inventar für Buckets, Versionen, Löschmarken, Dokumente, tatsächliche Rollen, externe Identitätsquellen, Schlüssel, Volumes und Scan-Eingang nachweisen. `tools/wechsel_pruefen.py` deckt nur den beschriebenen Datenbankteil ab; #1209 ergänzt Bedienhilfen, nicht die Vollständigkeitsprüfung. | dieses Repo und Infra |
| 17 · 31.2/31.7 Bereinigung | Der Stopp- und Bereinigungsweg mit Trockenläufen ist seit #1209 im [Wechseldrehbuch](./wechsel-stufe-b.md) beschrieben. Freigaben, Zielabgleich, Inventare und tatsächliche Bereinigung nach Ablauf aller Sperren ohne Bypass bleiben nachzuweisen. | Infra und dieses Repo |
| 18 · 31.7 Produktiv-Bucket | `bestand-zaehlen` zählt Versionen, Löschmarken und offene Uploads lesend nach Präfix und prüft Versionierung, Object Lock und Deny-Regel. Zielzuordnung, dokumentenfreier Bestand, Manifestbestand und Schutzkonfiguration am tatsächlichen Ziel bleiben separat nachzuweisen. | Infra |
| 19 · 31.7 Realm und Mandant | Freigegebener Leerstart, Einrichtung des produktiven Realms mit TOTP und Mandantenanlage über den vorgesehenen Wegwerf-Container sowie vollständiger Soll-/Rechteabgleich. | dieses Repo und Infra |
| 20 · 31.7 Sicherung und Zeitstempel | Sicherungen und Manifeste sind gemäss [Go/No-go](./go-no-go-18-12.md) belegt; tatsächliche Alarmierung und beide produktiven RFC-3161-Stempel am ersten Manifest bleiben separat nachzuweisen. Sicherungsüberwachung erst bei laufender Sicherung aktivieren. Die Restore-Abdeckung beider Mandanten aus der Zweitkopie ist am 17.12. belegt; Einzelheiten und Grenzen stehen im [Laufprotokoll](./restore-probe-lauf-2026-12.md). | Infrastruktur-Repository und Wartungs-Repository; dieses Repo für Manifest-Prüfung |
| 21 · 31.9 B-Probe nach Wechsel | Nach Merge und Deploy freigegebene Gate-Kopie auf B umstellen und tatsächliche Quellstufe, Images, Netze, Limits und Secrets prüfen; nach dem Probelauf mit echten Belegen, vor dem Bestandsimport, grüne Probe nachweisen. | Infrastruktur-Repository und Wartungs-Repository; dieses Repo für App-Compose |

Die Reihenfolge ist eine Arbeitsreihenfolge, keine Aufhebung der Abhängigkeiten:
Für den Wechsel genügt der Stufe-A-Lauf für `urinet` vom 15.12. (Entscheid Fabian 16.12.). Zweitkopie und
private Restore-Abdeckung sind durch die Stufe-B-Probe vom 17.12. belegt; deren Umfang und Grenzen stehen im
[Laufprotokoll](./restore-probe-lauf-2026-12.md). Offene Ergänzungen zu 31.4 sowie Alarme für fehlgeschlagene
Aufträge 31.5 bleiben vor echten Belegen erforderlich; bis zum Alarm täglich manuell prüfen. Leistungsmessung
31.6 darf nach dem Start folgen, ist aber vor der Öffnung des Scan-Eingangs vorgesehen.
Die übrigen geltenden Wechselvoraussetzungen bleiben bestehen. Spec 09, 29.10 ist vor der Scan-Nutzung erforderlich,
nicht vor dem Start von Upload und Mail nach dem gesonderten Go. Die abschliessende
Freigabe und Systemprüfungen liegen bei Fabian. Alle Aufgaben bleiben bis zum jeweiligen Nachweis offen.
