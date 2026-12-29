# Lokale Generalprobe mit beiden Mandanten

Stand: 15.12.2026. Dieser Bericht betrifft ausschliesslich einen lokalen
Teststack mit synthetischen Daten und Entwicklungs-Stubs. Er ist kein
Betriebs-, Sicherheits- oder Go-Nachweis.

| Schritt | Ergebnis | Beleg |
| --- | --- | --- |
| Teststack | Lokal gestartet; Liveness meldet `UP`. | Quarkus Dev Services |
| Mandantenanlage | Beide Mandanten über `mandant anlegen` im lokalen Quarkus-Testprofil mit Datenbank und MinIO angelegt. Eine nach Verbindungsfehler unterbrochene Anlage wurde mit denselben Angaben erfolgreich fortgesetzt. | Lokaler `@QuarkusMainTest`, je Kommando Exit 0 |
| Mandantenprüfung | Beide Kommandos lieferten Exit 1. Für `urinet` meldeten `Seed` und `KI-Freigabe` `FEHLT`; für `fabian-aschwanden` meldete `Alarmempfänger` `FEHLT`. Nicht lokal konfigurierte Betriebspunkte waren `NICHT_PRUEFBAR`. | `mandant pruefen` vor dem Upload, JSON-Ausgaben im Testlauf |
| Anmeldung | Je ein synthetisches Testkonto meldete sich an; die Mandanten-Claims stimmten. Das private Testkonto wurde im lokalen Testrealm zugeordnet. | Lokaler Keycloak-Testrealm |
| Upload und Verarbeitung | In beiden Mandanten wurde ein synthetisches PDF angenommen und erreichte den Eingangskorb. | API: Upload 202, Dokumentstatus `EINGANGSKORB` |
| Bestätigung und Archivierung | In beiden Mandanten bestätigt und archiviert. Bei `urinet` musste zunächst die ausstehende Dublettenprüfung abgewartet werden. | API: Bestätigung 202, anschliessend `ARCHIVIERT` |
| Geschäftsjahr | In beiden Mandanten ergab ein Belegdatum im Jahr 2025 das Geschäftsjahr 2025, obwohl bei der Bestätigung 2026 angegeben wurde. | API-Antwort nach Bestätigung |
| Jahreswechselregeln | 29 gezielte Unit-Testfälle bestanden; sie ersetzen keinen tatsächlichen Eingang im Folgejahr. | `GeschaeftsjahrKonfigurationTest`, `DokumentBestaetigenGeschaeftsjahrTest` |
| Suche und Download | Beide Dokumente waren im jeweiligen Mandanten suchbar; die heruntergeladenen Originale stimmten byteweise mit dem Upload überein. | Such- und Download-API |
| Export `urinet` | Jahresexport angefordert, fertiggestellt und als gültiges ZIP heruntergeladen. | Export-API: 202, `FERTIG`, Download 200 |
| Export `fabian-aschwanden` | Der allgemeine Jahresexport antwortete mit 404; stattdessen wurde eine Steuermarkierung angelegt und bestätigt und der Steuer-CSV mit dem synthetischen Dokument heruntergeladen. | Steuerexport-API: Markierung 201/200, CSV 200 mit Dokumentreferenz |
| Mandantentrennung | Der direkte Abruf des jeweils fremden Dokuments wurde in beiden Richtungen abgewiesen. | Dokument-API: je 404 |
| Vorflug gegen Attrappen | Bestanden, neun Tests. | `tools/tests/vorflug-test.sh` |
| Realm-Abgleich | Der Abgleich des lokalen Testrealms mit dem Betriebs-Soll meldete fünf Abweichungen und Exit 1; der Testrealm ist kein Betriebsrealm. Der Attrappentest bestand. | `deploy/infomaniak/keycloak/realm-abgleich-vorlage.sh` und `deploy/infomaniak/keycloak/test/realm-abgleich-vorlage-test.sh` |
| Rauchtest gegen Attrappen | Bestanden, elf Tests. | `tools/tests/test_rauchtest_go.py` |
| Rauchtest gegen Teststack | Nicht bestanden: Der lokale Stack bietet kein HTTPS; die Probe verlangt einen HTTPS-Ursprung. | `tools/rauchtest_go.py`, Exit 1 |

Die Anlage lief im Testprofil bei laufender lokaler API, nicht im Betriebsweg
mit angehaltener API und separatem Migrationscontainer. Die lokale Prüfung
belegt diesen Betriebsweg nicht. Die Testhülle der Mandantenprüfung scheiterte
beim Parsen der mit Startausgaben vermischten JSON-Ausgabe; die Prüfergebnisse
und Exit-Codes waren in den Testausgaben trotzdem sichtbar. Auch der Jahreswechsel mit tatsächlichem
Eingang im Folgejahr, Passkeys, produktive Ablage, Sicherung und Restore
wurden nicht geprüft. Der Steuer-CSV ist kein Jahresexport-ZIP.

## Abweichungen und offene Punkte

- **KBPROBELAUF-01 – Mandantenprüfung, Stufe offen, Status offen:** Nach der
  lokalen Anlage von `urinet` wurden für `Seed` und `KI-Freigabe` jeweils
  `OK` erwartet, das Prüfkommando meldete `FEHLT`. Ursache und Übertragbarkeit
  auf den Betriebsweg sind vor dem Go zu klären.
- **KBPROBELAUF-02 – Allgemeiner Jahresexport privat, Stufe offen, Status
  offen:** Erwartet war ein Export wie beim Firmenmandanten; die Anfrage lieferte
  404. Der Steuer-CSV funktioniert, ersetzt aber nicht das Jahresexport-ZIP.
- **KBPROBELAUF-03 – Alarmempfänger privat, Stufe offen, Status offen:** Die
  lokale Mandantenprüfung erwartete eine Konfiguration und meldete `FEHLT`.
  Die Zustellung im Betrieb ist separat nachzuweisen.
- Der Rauchtest liefert bei einer ungültigen Basisadresse Exit 1, nicht Exit 2.
  Die Anleitung `rauchtest-go.md` wurde entsprechend präzisiert.

## Nachtrag: Wiederholung auf Stufe B, 16.12.2026

Lokal mit der Produktions-Compose, Profil `prod`, synthetischen Daten, MinIO und Keycloak 26.8.3.
Stand `508019f7c` (#757 mit `main` `dacc53f43`), frische Datenbank. Kein Betriebsnachweis.

| Prüfpunkt | Ergebnis |
| --- | --- |
| Migration auf leerer Datenbank | bestanden, Exit 0 |
| Mandantenanlage nach damaliger Anleitung | Exit 3 bei beiden Mandanten, weil dem Aufruf Secret-Dateien fehlten; mit #1446 berichtigt |
| Mandantenanlage mit ergänztem Aufruf | bestanden, Exit 0 für `urinet` und `fabian-aschwanden` |
| `mandant pruefen` nach der Anlage, ohne laufendes Keycloak | beide Exit 0; KI-Freigabe nur bei `urinet` |
| Start aller Dienste | gesund, keine Speicherabbrüche oder Neustarts |
| Anmeldung mit Passwort und TOTP | bestanden, Mandant und Rolle stimmen |
| Upload bis Archivierung | bestanden, Originale bytegleich |
| Sperre | `urinet` mit gesetzlicher Frist; private Arten ohne gesetzliche Pflicht und darum ohne Sperre, gemäss Konzept |
| Suche, Jahresexport | bestanden in beiden Mandanten |
| Mandantentrennung | bestanden, je 404 in beide Richtungen |
| `taeglich.sh` mit beiden Mandanten | bestanden, Exit 0; ohne den privaten Mandanten in der Liste bricht der Lauf wie vorgesehen ab |
| Budget | 3040 MiB / 1.7 CPU |

KBPROBELAUF-01 und KBPROBELAUF-02 sind damit lokal nicht mehr aufgetreten (#1434, #1429).

**Beachten:** Läuft Keycloak mit eingerichtetem Verwaltungsclient und fehlt noch ein Inhaber, meldet
`mandant pruefen` «FEHLT: Inhaber» und endet mit Exit 1. Zuerst die Inhaber-Konten anlegen, dann prüfen.

**Nicht geprüft:** Zeitstempeldienste und vollständiges Manifest, KI-Vorschläge und Einbettungen,
Wirkung der Bucket-Regeln im produktiven Objektspeicher, Rückspielen der Sicherung, Zweitkopie,
Mailversand, Passkeys, Scan-Eingang, HTTPS, Oberfläche und Jahreswechsel.
