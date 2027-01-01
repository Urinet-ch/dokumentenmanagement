# Restore-Probe – Laufstand Dezember 2026

**ERGEBNIS:** Die zweite Restore-Probe auf Stufe B bestand am 17.12.2026 für beide Mandanten aus
der Zweitkopie (Workflow-Lauf `50036911529`) mit insgesamt zehn Artefakten.
Die detaillierten Laufdaten und der belegte Umfang stehen in diesem Laufprotokoll; 31.9 folgt
separat nach dem Probelauf mit echten Belegen.

Die Deploy-Vorprobe mit synthetischen Daten war bestanden (#1482 gemergt; Folge-PR #1492);
sie ist keine Restore-Probe. Die Vorprobe zum dritten Deploy und die Wiederherstellungskorrektur
#1486 sind abgeschlossen. Zum Stand dieses Berichts war #1490 gemergt, aber noch nicht deployt;
der Stand wurde mit dem erfolgreichen Deploy auf `315d75d4c` am 01.01.2027 ausgerollt.

Dieses Dokument hält den begrenzten Systemnachweis und den lokalen Teststand fest. Für den freigegebenen Ablauf gilt
[Restore-Probe: Diagnose](./restore-probe-diagnose.md).

## Systemlauf 15.12.2026

| Lauf | Ergebnis |
|---|---|
| 20:00–20:27 | Gescheitert: Keycloak war mit dem zu kleinen CPU-Anteil zu langsam. #1411 setzte den Anteil gemäss Req 16.30 auf 0.6 CPU. |
| 21:33–21:52 | Erfolgreich auf dem Betriebssystem, Stufe A, Mandant `urinet`, mit der Sicherung aus der Nacht vom 15.12.2026 und sieben Artefakten; Dauer 19 Minuten. Das Archiv war danach wieder erreichbar. |

Wiederherstellung: 266 Versionen, 0 fehlend, 0 überzählig und 0 abweichend.
Prüflauf: 31 Dateien, 31 Versionen, 267 Manifeste und 0 Abweichungen.
Die Sperrprüfung meldete 245 Versionen ohne Sperre; die Versionen der Quellstufe A sind
gemäss Entscheid vom 06.12.2026 ungesperrt. Workflow-Lauf `49640762636` verwendete bereits die
Zweitkopie.

## Dritter Deploy und Sicherung, 17.12.2026

Der erste Deploy-Versuch (Workflow-Lauf `50026539776`) brach vor Änderungen am Server ab, weil der
vollständige CI-Nachweis fehlte. Die bestandene Vorprobe (#1482, Folge-PR #1492) ging dem dritten
Deploy voraus: Commit `c018d7366` wurde mit Lauf `50030471096` um 11:38 erfolgreich deployt und
enthielt #1486.

Der Vollexport beider Mandanten auf Stufe B war am 17.12.2026 um 09:27 erfolgreich; beide
Sicherungsketten beginnen damit neu. Die anschliessende Sicherung beider Mandanten erweiterte den
Vollexport vom Vormittag; die Zweitkopie wurde mit Workflow-Lauf `50036576575` abgeholt. Beide
Probe-Buckets bestehen; Versionierung und Object Lock sind eingeschaltet.

## Zweite Restore-Probe auf Stufe B, 17.12.2026

Die erste Stufe-B-Restore-Probe vom 17.12. scheiterte (Workflow-Lauf
`50013154544`) und galt nicht als bestanden.

Workflow-Lauf `50036911529` lief von 11:58 bis 12:17 und bestand für beide Mandanten aus der
Zweitkopie mit zehn Artefakten. Pro Mandant wurden zehn Versionen wiederhergestellt: 0 abweichend,
0 fehlend, 0 überzählig und `seitherGeloescht` 0; alle Punkte der Sperrprüfung ergaben 0.

Der Prüflauf umfasste 2 Dateien, 2 Versionen und 9 Manifeste mit 0 Abweichungen; das Archiv war
anschliessend wieder erreichbar. Beide Inhaber hatten sich nach dem zweiten Deploy angemeldet und
je einen Passkey eingerichtet (Bestätigung Fabian, 17.12.).

Nicht belegt sind die Wiederherstellung von im Betrieb seither gelöschten Versionen (nur durch Tests
geprüft), grosse Bestände, der Wiederanlauf auf einem neuen Server sowie 31.9 nach dem Probelauf mit
echten Belegen. Diese Einschränkungen beziehen sich auf den dokumentierten Systemlauf vom 17.12.2026.

Vor echten Belegen bleiben die Zustellung einer Auftragsalarm-Mail, die Prüfliste Betrieb, die
Bedingungen zu 44.7 und die Freigabe des Abschlussberichts offen. Die vollständigen Nachweise und
Abgrenzungen stehen in den [Restore-Probe-Nachweisen](../abnahme/restore-probe-nachweise.md).

## Prüfumfang und Tests

| Prüfpunkt | Umsetzung und Nachweis |
|---|---|
| Zählvergleich | Soll-Zähler aus dem Sicherungs-Realm werden mandantengetrennt mit der wiederhergestellten Datenbank verglichen. Seiten und Versionen sind Pflicht; das V2-Format ergänzt Dokumente. `WissenszaehlvergleichTest`, `SicherungKommandoDbTest.vergleichtWissenszaehlerGetrenntJeMandant` und `RestoreProbeKommandoTest.abweichendeWissenszahlMachtDieProbeRot` prüfen Gleichheit und Abweichungen. |
| Inhaltsintegrität | Die Wiederherstellung verifiziert die Prüfsumme jedes übertragenen Bucket-Objekts gegen Export und Inventar; das ist umfassender als eine Stichprobe. `WiederherstellungTest.abweichendePruefsummeVerwirftUngesperrteVersionUndSperrtNie` prüft die Ablehnung einer Abweichung. Der synthetische Roundtrip prüft zusätzlich wiederhergestellte Original- und PDF/A-Dateien. |
| Manifest-Schlüssel und Manifeste | Die Vorbereitung prüft, dass der private Schlüssel zum konfigurierten öffentlichen Schlüssel passt. Der Prüflauf prüft die wiederhergestellten Manifeste gegen Ablage und Datenbank. `RestoreProbeKommandoTest` und `SicherungPaketRoundtripTest.wiederhergestellteAnwendungUndManifestPruefen` decken Schlüsselprüfung, gültige und absichtlich veränderte Manifeste ab. |
| Keycloak-Realm und Anmeldung | `realm-import` ist vor dem Probe-Keycloak eingeordnet; `KeycloakCliExportTest` startet Keycloak mit Realm-Import und prüft den anschliessenden Export. `DeployHaertungTest` prüft zusätzlich die Compose-Abhängigkeiten; `RestoreAnmeldungKommandoTest` prüft den geschützten Anmeldeaufruf. |
| Bereinigung | Vor dem Restore werden die Probe-Buckets bereinigt und ihre Leerheit geprüft; der Test prüft die Schrittfolge. `ProbeBucketBereinigungTest` prüft die S3-Bereinigung. Nach dem lokalen Lauf entfernt der projektgebundene Cleanup-Handler Container, Compose-Volumes und damit auch das Probe-Datenbankschema; der zugehörige Test prüft den projektgebundenen `down --volumes`-Aufruf. |

**Lokaler Stand vom 14.12.2026:** Die gezielten Backend-Tests sowie Shell- und Python-Tests liefen erfolgreich. Die vollständige lokale Probe aus
`tools/probe-lokal.sh` mit Containerstart, Anmeldung und Wiederanlauf wurde nicht ausgeführt; dafür gibt es keine
Dauer- oder RAM-Spitzenmessung. Es wurde weder ein Speicherplatzmangel festgestellt noch ein erforderlicher
Zusatzbedarf ermittelt.

## Lokale Restore-Übung 16.12.2026

Auf `main` mit synthetischen Daten, eigenen Compose-Projekten und Wegwerf-Schlüsseln liefen zwei vollständige
Sicherungs- und Restore-Übungen: aktueller Stand in 452 Sekunden, Altstand in 442 Sekunden. Jeweils wurden
Archivdatenbank, Realm und Bucket wiederhergestellt, die Dienste gestartet, die Anmeldung und der Prüflauf
ausgeführt sowie Original und PDF/A anhand ihrer Prüfsummen geprüft.

| Synthetischer Mandant | Dokumente | Wissensseiten | Seitenversionen | Wissensquellen | Offene / fehlgeschlagene Aufträge |
|---|---:|---:|---:|---:|---:|
| `urinet` | 1 | 2 | 3 | 2 | 1 / 1 |
| Privatmandant | 1 | 2 | 3 | 2 | 1 / 1 |
| zusätzlicher Testmandant | 1 | 2 | 3 | 2 | 1 / 1 |

Die Zähler stimmen je Mandant mit der Quelle überein. Im aktuellen Stand blieb je ein zuvor gemeldetes
Alarmereignis erhalten; auch nach Ablauf des Takts wurde kein erneuter Versand ausgelöst. Die App-Rolle hatte nach
dem Restore die vorgesehenen Rechte auf beiden Alarmtabellen, die Eigentümerrolle war korrekt.

Für den Altstand wurde Changeset 230 im synthetischen Quellbestand unmittelbar vor der Sicherung zurückgenommen.
Der Dump enthielt weder das Changeset noch dessen Alarmobjekte; die wiederhergestellte Anwendung migrierte ihn auf
den aktuellen Stand. Die drei alten Fehler blieben erhalten und erzeugten keine neuen Alarmereignisse oder
Versandaufrufe. Der Mailversand wurde dabei durch einen Test-Callback beobachtet, nicht über SMTP. Ein älteres
Release wurde nicht gestartet.

Die eigenen Compose-Projekte und ihre Volumes wurden entfernt; die projektübergreifende Suche nach verwaisten
Export-Volumes wurde für diese lokale Übung isoliert. Nicht gemessen wurden Speicherspitze und Wiederanlaufzeit
einzelner Dienste. Die Übung belegt weder Zweitkopie, produktive Sperren und Alarmempfang noch den freigegebenen
Systemlauf; sie ersetzt den Betriebsnachweis durch Fabian nicht.

## Checkliste für den freigegebenen Systemlauf

- [ ] Vorbedingungen, freigegebenen Bedienweg und Wartungsfenster prüfen; ausschliesslich synthetische Daten verwenden.
- [ ] Vollständige Sicherungs- und Restore-Probe erfolgreich abschliessen; Realm-Import, Anmeldung, Zählvergleich,
  Manifestprüfung und Inhaltsintegrität je Mandant bestätigen.
- [ ] Dauer und höchste Speichernutzung der Probe sowie die Phasen des Wiederanlaufs im geschützten Betriebsnachweis
  festhalten; hier keine Betriebswerte eintragen.
- [ ] Alarmierung und Wiederanlauf der API nach erfolgreichem und fehlgeschlagenem Probe-Lauf bestätigen.
- [ ] Probe-Buckets und projektbezogene Datenbank-Volumes nach dem freigegebenen Verfahren bereinigen; bestätigen,
  dass keine Probe-Schemas oder Klartext-Artefakte zurückbleiben.
- [ ] Ergebnis und Gate-Freigabe durch die zuständige Person bestätigen.
