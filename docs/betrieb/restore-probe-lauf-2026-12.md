# Restore-Probe – lokaler Stand 14.12.2026

**ERGEBNIS:** Prüfumfang und automatisierte Nachweise sind im Branch umgesetzt. Der vollständige lokale Docker-Lauf
wurde nicht ausgeführt: Das versionsgebundene Build-Image war lokal nicht verfügbar; es wurde nichts nachgeladen.
Dauer und Speicherverbrauch des vollständigen Laufs sind daher nicht gemessen. Die betriebliche Probe bleibt offen.

Dieses Dokument hält den Repository- und Teststand fest, nicht einen Systemnachweis. Es enthält keine Betriebsadressen,
Zugangsdaten, Hashwerte, Beleginhalte oder Messwerte des Produktivbetriebs. Für den freigegebenen Ablauf gilt
[Restore-Probe: Diagnose](./restore-probe-diagnose.md).

## Prüfumfang und Tests

| Prüfpunkt | Umsetzung und Nachweis |
|---|---|
| Zählvergleich | Soll-Zähler aus dem Sicherungs-Realm werden mandantengetrennt mit der wiederhergestellten Datenbank verglichen. Seiten und Versionen sind Pflicht; das V2-Format ergänzt Dokumente. `WissenszaehlvergleichTest`, `SicherungKommandoDbTest.vergleichtWissenszaehlerGetrenntJeMandant` und `RestoreProbeKommandoTest.abweichendeWissenszahlMachtDieProbeRot` prüfen Gleichheit und Abweichungen. |
| Inhaltsintegrität | Die Wiederherstellung verifiziert die Prüfsumme jedes übertragenen Bucket-Objekts gegen Export und Inventar; das ist umfassender als eine Stichprobe. `WiederherstellungTest.abweichendePruefsummeVerwirftUngesperrteVersionUndSperrtNie` prüft die Ablehnung einer Abweichung. Der synthetische Roundtrip prüft zusätzlich wiederhergestellte Original- und PDF/A-Dateien. |
| Manifest-Schlüssel und Manifeste | Die Vorbereitung prüft, dass der private Schlüssel zum konfigurierten öffentlichen Schlüssel passt. Der Prüflauf prüft die wiederhergestellten Manifeste gegen Ablage und Datenbank. `RestoreProbeKommandoTest` und `SicherungPaketRoundtripTest.wiederhergestellteAnwendungUndManifestPruefen` decken Schlüsselprüfung, gültige und absichtlich veränderte Manifeste ab. |
| Keycloak-Realm und Anmeldung | `realm-import` ist vor dem Probe-Keycloak eingeordnet; `KeycloakCliExportTest` startet Keycloak mit Realm-Import und prüft den anschliessenden Export. `DeployHaertungTest` prüft zusätzlich die Compose-Abhängigkeiten; `RestoreAnmeldungKommandoTest` prüft den geschützten Anmeldeaufruf. |
| Bereinigung | Vor dem Restore werden die Probe-Buckets bereinigt und ihre Leerheit geprüft; der Test prüft die Schrittfolge. `ProbeBucketBereinigungTest` prüft die S3-Bereinigung. Nach dem lokalen Lauf entfernt der projektgebundene Cleanup-Handler Container, Compose-Volumes und damit auch das Probe-Datenbankschema; der zugehörige Test prüft den projektgebundenen `down --volumes`-Aufruf. |

Die gezielten Backend-Tests sowie Shell- und Python-Tests liefen erfolgreich. Die vollständige lokale Probe aus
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
