# Wechselprotokoll Stufe B – Vorlage

Keine Betriebswerte, Zugangsdaten, personenbezogenen Angaben oder Dokumentinhalte eintragen. Das ausgefüllte
Protokoll wird als Betriebsnachweis verwahrt; die Vorlage ist kein Nachweis. Nur IDs, Zähler und Verweise auf
freigegebene Nachweise verwenden.

| Feld | Ergebnis |
| --- | --- |
| Datum / Wartungsfenster | [offen] |
| Verantwortlich Fabian / Infra / QA | [offen] |
| Freigegebener Deploy-Stand und CI-Nachweis | [offen] |
| Letzter Upload Stufe A | [offen] |
| Probelauf Spec 09, 29.10 vor Scan-Nutzung; kein Gate für Upload und Mail nach Go | [offen] |
| Bestätigung, dass Stufe A ausschliesslich synthetische oder anonymisierte Daten enthielt (ja/nein) | [offen] |
| Wechselrelevante Nachweise 31.2–31.5, 31.10 und 1.10; verschobene Nachweise separat vor 31.8 | [offen] |
| 31.6 Leistungsmessung: späterer Termin / Nachweis (kein Wechsel-Gate) | [offen] |
| #757: freigegebener Merge- und Deploy-Stand | [offen] |
| Probe-Gate: api angehalten, bei jedem Ende gestartet, Probe und Alarme nach Fensterende | [offen] |
| Verfehltes Leistungsziel / Entscheid Fabian, falls nötig | [offen] |

## Zeitlinie und Rollback-Entscheid

Je Zeile im geschützten Nachweis Dauer, Ergebnis, Nachweis und Fabians Entscheid zum Rückweg festhalten; kein
Schritt gilt allein wegen seines Termins als freigegeben. Die ausführliche Reihenfolge und Abbruchkriterien
stehen im [Wechseldrehbuch](../betrieb/wechsel-stufe-b.md#reihenfolge-nach-tagen).

| Termin / Schritt | Zuständig | Ist-Dauer / Ergebnis / Nachweis | Abbruch / Rollback-Entscheid |
| --- | --- | --- | --- |
| Probelauf, Sicherung und [Restore-Probe 31.4](restore-probe-nachweise.md#1612--ablauf-und-schranke) einschliesslich Wiederanlauf; Umfang nach Entscheid vom 16.12. | Fabian / Infra / QA | [offen] | [offen] |
| 16.12. Sender pausieren, Schreibstopp und letzten Upload bestätigen | Fabian / Infra | [offen] | [offen] |
| 17.12. Vorprüfung und Inventar mit durchgehendem Schutz; kein letzter A-Deploy | Fabian / Infra / QA | [offen] | [offen] |
| 17.12. Frist, abgelaufene Sperren und Freigabe zur Bereinigung | Fabian / Infra | [offen] | [offen] |
| 17.12. Test-Buckets und Eingang bereinigen, B-Volumes vorprüfen, produktiven Bucket bereitstellen | Fabian / Infra | [offen] | [offen] |
| 17.12. B-Deploy, Bestand und Identitäten prüfen, alte A-Volumes entfernen | Fabian / Infra | [offen] | [offen] |
| 17.12. B-Probe vorbereiten; Sicherung, Überwachung und Zeitstempel | Fabian / Infra | [offen] | [offen] |
| 18.12. [Rauchtest](../betrieb/rauchtest-go.md) und Go/No-go ohne echte Belege | Fabian / Infra / QA | [offen] | [offen] |
| Vor 31.8: Zweitkopie, private Restore-Probe, Auftragsalarme und Bedingungen 44.7 | Fabian / Infra / QA | [offen] | [offen] |

## Bereinigung und Prüfung

| Prüfung | Ergebnis / Nachweis |
| --- | --- |
| Inventar aller Mandanten und Stufe-A-Buckets vollständig, einschliesslich nicht zuordenbarer Einträge | [offen] |
| Frist ab letztem Upload eingehalten; gesperrte Versionen abgelaufen | [offen] |
| Stufe-A-Buckets: Versionen und Löschmarken ohne Bypass entfernt, Buckets gelöscht; Nachprüfung | [offen] |
| Archiv- und Keycloak-Datenbank leer neu, Weg aus 31.2 | [offen] |
| Testschlüsselpaar des Sicherungsfunktionstests verworfen | [offen] |
| Zugangsdaten, Daten- und Manifest-Schlüssel bestehen unverändert | [offen] |
| Je Mandant: Dokumente, Test-API-Tokens und Test-Webseiten-Schlüssel nicht mehr vorhanden | [offen] |
| Realmweit: Testbenutzer und Testrollen nicht mehr vorhanden, auch ohne gültigen Mandanten | [offen] |
| Prüfverfahren, Zeitpunkt, Zähler und Nachweis der Vollständigkeit | [offen] |
| `wechsel_pruefen.py`: Soll-Freigabe, Schreibstopp, Ergebnis und Abgleich der tatsächlichen Rollenzuweisungen | [offen] |
| Unabhängig wirksamer Schreibschutz während Deploy, Wiederanlauf, Anmeldung, Sicherung und Rauchtest; freigegebener Startweg | [offen] |

## Produktiver Aufbau und Entscheid

| Prüfung | Ergebnis / Nachweis |
| --- | --- |
| Produktiver Bucket: Versionierung, Object Lock und Deny-Policy; dokumentenfreier Bestand; vorhandene `manifest/`-Objekte getrennt von Belegen unter `eingang/` oder `archiv/` lesend bestätigt | [offen] |
| Deploy und Stufe-B-Werte, Health und produktive Sperren | [offen] |
| Realm mit TOTP, Mandant, Anmeldung und Rollen | [offen] |
| Netze, Ports und Geheimniszuordnung nach 16.28–16.29 | [offen] |
| Sicherung und Überwachung; verschobene Zweitkopie-, Restore- und Alarmnachweise vor 31.8 | [offen] |
| Zeitstempeldienste angebunden; erstes produktives Manifest nachgewiesen | [offen] |
| Abweichungen, Abbruch, Rückweg und Verantwortliche | [offen] |
| Go/No-go für Stufe B ohne echte Belege, Datum und Nachweis | [offen] |
| Gesondertes Go/No-go 31.8 vor echten Belegen, Datum und Nachweis der Checkliste | [offen] |

Bis zum gesonderten dokumentierten Go nach 31.8 keine echten Belege. Aufgabe 31.7 bleibt bis zum tatsächlichen
Wechsel offen. Bei fehlgeschlagenem B-Deploy bleiben die Eingänge geschlossen; Korrektur per PR und erneutem
Deploy, kein Rückbau auf A (Entscheid Fabian 16.12.2026).
