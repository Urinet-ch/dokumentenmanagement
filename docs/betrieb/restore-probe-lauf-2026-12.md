# Restore-Probe – Laufstand Dezember 2026

**ERGEBNIS:** Der Systemlauf vom 15.12.2026 war im zweiten Versuch auf Stufe A erfolgreich.
Er genügt für den Wechsel (Entscheid Fabian 16.12.2026), belegt aber weder die Wiederherstellung aus der
Zweitkopie noch die private Mandantenabdeckung oder die Sperrprüfung mit Quellstufe B. Zweitkopie und private
Abdeckung sind auf B vor den ersten echten Belegen nachzuweisen; 31.9 folgt separat nach dem Echtbeleg-Probelauf.

Dieses Dokument hält den begrenzten Systemnachweis und den lokalen Teststand fest. Für den freigegebenen Ablauf gilt
[Restore-Probe: Diagnose](./restore-probe-diagnose.md).

## Systemlauf 15.12.2026

| Lauf | Ergebnis |
|---|---|
| 20:00–20:27 | Gescheitert: Keycloak war mit dem zu kleinen CPU-Anteil zu langsam. #1411 setzte den Anteil gemäss Req 16.30 auf 0.6 CPU. |
| 21:33–21:52 | Erfolgreich auf dem Betriebssystem, Stufe A, Mandant `urinet`, mit der Sicherung aus der Nacht vom 15.12.2026 und sieben Artefakten; Dauer 19 Minuten. Das Archiv war danach wieder erreichbar. |

Wiederherstellung: 266 Versionen, 0 fehlend, 0 überzählig und 0 abweichend.
Prüflauf: 31 Dateien, 31 Versionen, 267 Manifeste und 0 Abweichungen.
Die Sperrprüfung meldete 245 Versionen ohne Sperre. In Quellstufe A sind die
Versionen ungesperrt (Entscheid vom 06.12.2026); der Nachweis der Sperren mit
Quellstufe B steht aus.

Nicht nachgewiesen sind Quellstufe B, Mandant `fabian-aschwanden`, der Abruf
der Zweitkopie und der Wiederanlauf auf einem neuen Server. Die offenen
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
