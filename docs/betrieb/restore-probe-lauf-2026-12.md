# Restore-Probe – Laufstand Dezember 2026

**ERGEBNIS:** Der Systemlauf vom 15.12.2026 war im zweiten Versuch auf Stufe A erfolgreich.
Workflow-Lauf `49640762636` verwendete bereits die Zweitkopie. Der erste Restore-Probe-Lauf auf
Stufe B am 17.12.2026 scheiterte (Workflow-Lauf `50013154544`); er gilt nicht als bestanden,
auch nicht teilweise. Der Lauf vom 15.12. genügt gemäss Entscheid Fabian vom 16.12. für den
Wechsel, ersetzt aber weder die Wiederholung der Stufe-B-Probe noch die Voraussetzung vor echten
Belegen.

Die Deploy-Vorprobe mit synthetischen Daten war bestanden; sie ist in
[#1482](https://github.com/Urinet-ch/dokumentenmanagement/pull/1482) dokumentiert und ist keine
Restore-Probe. Die Restore-Probe auf Stufe B ist gescheitert und muss wiederholt werden. Die
Korrektur der Wiederherstellung ist mit #1486 gemergt, aber noch nicht deployt. Ein Deploy und eine
bestandene Restore-Probe beider Mandanten bleiben Voraussetzung für echte Belege. 31.9 folgt separat
nach dem Echtbeleg-Probelauf.

Dieses Dokument hält den begrenzten Systemnachweis und den lokalen Teststand fest. Für den freigegebenen Ablauf gilt
[Restore-Probe: Diagnose](./restore-probe-diagnose.md).

## Systemlauf 15.12.2026

| Lauf | Ergebnis |
|---|---|
| 20:00–20:27 | Gescheitert: Keycloak war mit dem zu kleinen CPU-Anteil zu langsam. #1411 setzte den Anteil gemäss Req 16.30 auf 0.6 CPU. |
| 21:33–21:52 | Erfolgreich auf dem Betriebssystem, Stufe A, Mandant `urinet`, mit der Sicherung aus der Nacht vom 15.12.2026 und sieben Artefakten; Dauer 19 Minuten. Das Archiv war danach wieder erreichbar. |

Der Vollexport beider Mandanten auf Stufe B war am 17.12.2026 um 09:27 erfolgreich; beide
Sicherungsketten beginnen damit neu. Die Zweitkopie wurde danach abgeholt (Workflow-Lauf
`50012911962`). Die Probe-Buckets beider Mandanten bestehen; Versionierung und Object Lock sind
eingeschaltet. Der Lauf vom 15.12. stammt bereits aus der Zweitkopie (Workflow-Lauf
`49640762636`).

## Erste Restore-Probe auf Stufe B, 17.12.2026

Workflow-Lauf `50013154544` scheiterte. Bestanden waren Abruf der Zweitkopie, Entschlüsselung,
Datenbank- und Realm-Wiederherstellung, API-Start und Anmeldung. Der Schritt «Geschützter Aufruf»
scheiterte, weil der zuerst gewählte Mandant noch kein archiviertes Dokument hatte. Nicht erreicht
wurden Bucket-Wiederherstellung, Sperrprüfung, Prüflauf und Zählvergleich. Die Probe gilt als
gescheitert und nirgends als bestanden oder teilweise bestanden.

Die Wiederherstellungskorrektur aus #1486 ist gemergt, aber noch nicht deployt. Vor echten Belegen
sind Deploy und eine bestandene Restore-Probe beider Mandanten erforderlich. Die private
KI-Freigabe wurde am 17.12. gesetzt; die zugehörige Ausnahme in Spec 05 ist mit #1488 gemergt.

Wiederherstellung: 266 Versionen, 0 fehlend, 0 überzählig und 0 abweichend.
Prüflauf: 31 Dateien, 31 Versionen, 267 Manifeste und 0 Abweichungen.
Die Sperrprüfung meldete 245 Versionen ohne Sperre. In Quellstufe A sind die
Versionen ungesperrt (Entscheid vom 06.12.2026); der Nachweis der Sperren mit
Quellstufe B steht aus.

Die Restore-Probe auf Stufe B scheiterte wie oben beschrieben; damit sind Quellstufe B, die
vollständige Mandantenabdeckung und der Wiederanlauf auf einem neuen System weiterhin nicht
nachgewiesen. Die offenen Gesamtkriterien und weiteren Prüfungen bleiben in den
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
