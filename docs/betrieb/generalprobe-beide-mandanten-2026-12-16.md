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
| Rauchtest gegen Attrappen | Bestanden, elf Tests. | `tools/test_rauchtest_go.py` |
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

## Nachtrag: Wiederholung KBGENERALPROBE2, 16.12.2026

| Stand | Ergebnis |
| --- | --- |
| `origin/main` zu Beginn | `baa8fc40b888259e15a4aa723b25bb23bb5a2e40` |
| Draft #757 | `559db117a87734ec91d3bd6da112fdc87c9ac2b0` |
| Lokaler Merge im eigenen Worktree | Konfliktfrei, Merge-Commit `34b40d5d230dd2644a107c5afe31ed365db66bf3`; nicht gepusht |
| Teststart | Maven-Testlauf mit Exit 1 abgebrochen, bevor Szenarien starteten |
| Wiederholungsumfang | Nicht ausgeführt: frische Mandantenanlage und Prüfung, Upload, Archivierung, Suche, Jahresexport, Mandantentrennung und Sicherung |

Die Testausgabe meldete `Could not find a valid Docker environment` sowie
`Previous attempts to find a Docker environment failed`. Der Testlauf startete
keine Container. Gemäss Auftrag wurden keine weiteren Startversuche
unternommen; Mac 1 übernimmt. Damit sind die früheren Abweichungen zur
Mandantenprüfung und zum privaten Jahresexport in dieser Wiederholung nicht
erneut verifiziert. Dies ist kein Stufe-B-Betriebsnachweis.
