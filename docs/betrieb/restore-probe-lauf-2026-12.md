# Restore-Probe – Laufstand Dezember 2026

**ERGEBNIS:** Der Systemlauf vom 15.12.2026 war im zweiten Versuch auf Stufe A erfolgreich.
Workflow-Lauf `49640762636` verwendete bereits die Zweitkopie. Das Restore-Probe-Skript liest die
Sicherungsläufe und Artefakte aus diesem Sicherungsbestand. Der Lauf genügt für den Wechsel
(Entscheid Fabian 16.12.2026), belegt aber weder eine Restore-Probe auf Stufe B noch die private
Mandantenabdeckung oder die Sperrprüfung mit Quellstufe B.

Zwei Vorprobeläufe auf unterschiedlichen Rechnern waren erfolgreich; der Bericht steht in
[#1482](https://github.com/Urinet-ch/dokumentenmanagement/pull/1482). Die Restore-Probe auf Stufe B
ist noch nicht gelaufen. Voraussetzungen sind ein neuer Vollexport für `urinet` nach dem Bucketwechsel
und ein Probe-Bucket für den privaten Mandanten. Für echte Belege muss zusätzlich die Korrektur aus
Auftrag `kbrestorekette` vorliegen. 31.9 folgt separat nach dem Echtbeleg-Probelauf.

Dieses Dokument hält den begrenzten Systemnachweis und den lokalen Teststand fest. Für den freigegebenen Ablauf gilt
[Restore-Probe: Diagnose](./restore-probe-diagnose.md).

## Systemlauf 15.12.2026

| Lauf | Ergebnis |
|---|---|
| 20:00–20:27 | Gescheitert: Keycloak war mit dem zu kleinen CPU-Anteil zu langsam. #1411 setzte den Anteil gemäss Req 16.30 auf 0.6 CPU. |
| 21:33–21:52 | Erfolgreich auf dem Betriebssystem, Stufe A, Mandant `urinet`, mit der Sicherung aus der Nacht vom 15.12.2026 und sieben Artefakten; Dauer 19 Minuten. Das Archiv war danach wieder erreichbar. |

Die Sicherung für beide Mandanten in der Nacht auf den 17.12.2026 verlief ohne Fehler.
Die Zweitkopie wird täglich abgeholt; die Restore-Probe liest daraus. Der Lauf vom 15.12.
stammt bereits aus der Zweitkopie (Workflow-Lauf `49640762636`).

Wiederherstellung: 266 Versionen, 0 fehlend, 0 überzählig und 0 abweichend.
Prüflauf: 31 Dateien, 31 Versionen, 267 Manifeste und 0 Abweichungen.
Die Sperrprüfung meldete 245 Versionen ohne Sperre. In Quellstufe A sind die
Versionen ungesperrt (Entscheid vom 06.12.2026); der Nachweis der Sperren mit
Quellstufe B steht aus.

Nicht nachgewiesen sind Quellstufe B, der private Mandant und der Wiederanlauf
auf einem neuen System. Eine Restore-Probe auf Stufe B hat noch nicht
stattgefunden. Die offenen
Gesamtkriterien und weiteren Prüfungen bleiben in den
[Restore-Probe-Nachweisen](../abnahme/restore-probe-nachweise.md) erfasst.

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
