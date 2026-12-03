# Implementation Plan — 10 Bereitstellung per Knopfdruck

Diese Aufgaben beschreiben die spätere Umsetzung. Beginn frühestens Januar 2027, nach Freigabe dieser Spec und
Spike 10.13; die Entscheide vom 03.12.2026 stehen in ADR-021. Keine Aufgabe erlaubt eine Änderung an der bestehenden
Urinet-VPS ohne separaten Auftrag. Betriebswerte, Kundendaten und Secrets bleiben ausserhalb dieses öffentlichen
Repositories beziehungsweise als Platzhalter `<…>`.

Rollen: **[Fabian]** (Entscheide, Anbieterbestellung, Secrets, DNS, Freigaben), **[Infra]** (Bootstrap,
Netz, Workflow, Betrieb), **[Backend]** (Mandanten-/Identitätsintegration, Provisionierung, Sicherung), **[QA]**
(Isolation, Restore und Deploy-Nachweise). Nachweisart bei Infra-Kriterien ist ein Infra-Test (Shell/Python) im
`<archiv-infrastruktur>`-Repository, nicht JUnit. Jede Aufgabe erhält einen eigenen Branch und PR gemäss `CLAUDE.md`.

## Welle 1 — Bestandsaufnahme und Entscheide

- [ ] 10.1 Bestandsaufnahme und Handgriffe konsolidieren [Fabian] [Infra]
  - `docs/spikes/10-bestandsaufnahme.md` anhand des Einrichtungsablaufs vom 02./03.12.2026 prüfen und die
    Handgriffe einzeln zählen; Zuordnung automatisieren / bleibt manuell / entfällt bei neuen VPS bestätigen.
  - Ist-/Soll-Checkliste getrennt zählen: rund zehn gebündelte Handlungen je neue VPS und die Einzelschritte je
    weiterem Kunden (Stand Bestandsaufnahme: 41 heute, 22 je neue VPS und 3 je weiterem Kunden bleiben von Hand); die
    Quellen Nachtbericht und LLM-Wiki gegenprüfen; Status jeder externen Abhängigkeit und des Forced-Command-Wegs
    nachweisen.
  - _Anforderungen: 2.2, 10.1_

- [ ] 10.2 Rechts- und Freigabeprüfung [Fabian]
  - Die Sicherheitsentscheide sind am 03.12.2026 gefallen (ADR-021); hier bleibt die Rechts-/GeBüV-Prüfung für
    gemeinsame VPS, Zweitkopie fremder Kunden und Kündigung festzuhalten. Spec 08 muss freigegeben sein, bevor eine
    automatische Löschaufgabe begonnen wird.
  - Das Ergebnis des Spikes 10.13 vor der Umsetzung übernehmen (Benutzer je Kunde oder Rückfall «Projekt je Kunde»).
  - _Anforderungen: 3.3, 4.1–4.6, 5.4, 6.1, 8.1_
  - _Abhängig von: 10.1, 10.13_

- [ ] 10.13 Spike Benutzergrenze im Object Storage [Fabian] [Infra]
  - Vor Aufgabe 10.3 mit Wegwerf-Buckets und zwei OpenStack-Benutzern im selben Projekt beide Richtungen (A→B und
    B→A) prüfen: Lesen, Schreiben, GOVERNANCE-Sperre mit Bypass-Header verkürzen und löschen, Bucket-Policy ändern
    sowie Bucket anlegen und prüfen, ob dabei der zugeordnete Bucket des anderen beeinflusst werden kann.
  - Ein unklarer oder nicht belegbarer Befund gilt als negativ und führt zum Rückfall «Projekt je Kunde»; die
    Aufgaben 10.3 bis 10.7 passen ihre Zuordnung an. Den 403-Befund vom 03.12.2026 (`head-bucket` des
    Probe-Benutzers) einordnen. Keine echten Daten, keine Betriebswerte im Bericht.
  - _Anforderungen: 4.5_

## Welle 2 — Infrastruktur-Repository und Kundenkonfiguration

- [ ] 10.3 Archiv-Infrastruktur zentralisieren [Infra] [Fabian]
  - Privates, dediziertes Infrastruktur-Repository oder ein gleichwertig isoliertes Verzeichnis einrichten.
  - Vorlagen, Policy-Prüfungen, Runbooks und freigegebene Workflow-Versionen aus den vorhandenen Mustern
    zusammenführen; Urinet-VPS-Konfiguration nicht verschieben oder ändern.
  - Berechtigungs- und Branch-Schutzmodell dokumentieren; keine Secrets oder echten Betriebswerte in Vorlagen
    einchecken.
  - _Anforderungen: 1.1–1.4, 2.1, 10.1, 10.3_
  - _Abhängig von: 10.1, 10.2, 10.13_

- [ ] 10.4 Kundenkonfiguration und Validierung [Infra] [Backend] [QA]
  - Schema und geheimnisfreie Beispielkonfiguration erstellen; Validierung von Zuordnungen, Secret-Referenzen,
    Anbietern, Ressourcen, IP-Allowlists und Secret-Werten ergänzen.
  - Tests für ungültige Konfigurationen, Doppeldeklarationen und unveränderte Wiederholung erstellen.
  - _Anforderungen: 1.1–1.4, 3.5, 4.3, 8.1, 9.4_
  - _Abhängig von: 10.2, 10.3_

## Welle 3 — VPS- und Mandantenbereitstellung

- [ ] 10.5 Bootstrap und Bereitstellungs-Workflow [Infra] [QA]
  - Shell-Bootstrap umsetzen (entschieden 03.12.2026; nach dem Pilot neu bewerten); frischen Host, Wiederholung, Abbruch/Wiederaufnahme,
    Firewall, Egress, Compose-Policy und Härtung automatisiert prüfen.
  - Einen freigegebenen Einstieg mit Phasen, No-op bei unverändertem Zustand, eindeutigen Ergebnissen und begrenztem
    SSH-Forced-Command-Zugang bereitstellen.
  - _Anforderungen: 2.1–2.5, 4.3, 8.3, 9.3–9.4_
  - _Abhängig von: 10.3, 10.4_

- [ ] 10.6 Kunden- und Mandantenlebenszyklus [Backend] [Infra] [QA]
  - Kundenkonfiguration auf bestehende VPS anwenden; Schemas, Bucket- und S3-Benutzer-Zuordnung, Mandanten-/Gruppen-Einträge im
    gemeinsamen Realm, Secret-Mounts und Identitäten konfigurieren; Isolationstests nach Spec 03, Aufgabe 12.3.
  - Hinzufügen und Entfernen mit mindestens zwei synthetischen Kunden prüfen; bestehende Kundenressourcen müssen
    unverändert bleiben.
  - Export, bestätigte Übergabe, Deaktivierung und nachweisbare Löschung nach freigegebener Spec 08 integrieren;
    bis dahin Löschen fail-closed halten.
  - Bis Spec 08 nur Export, Übergabe und Deaktivierung.
  - _Anforderungen: 3.1–3.5, 4.1–4.6_
  - _Abhängig von: 10.2, 10.4, 10.5, 10.13, Spec 08 Freigabe (nur für Löschung)_

## Welle 4 — Sicherung, Restore und Überwachung

- [ ] 10.7 Sicherungsziel-Adapter und Schlüsselwege [Backend] [Infra] [Fabian] [QA]
  - Hostpoint/SSH-append-only, cloudscale.ch Object Storage mit Object Lock und Kundenspeicher als geprüfte Adapter
    bewerten und nur freigegebene Zieltypen implementieren.
  - Ein Export, ein Age-Sicherungsschlüssel (offline) und ein restic-Repository je VPS; Hostpoint mit eigenem Konto je
    VPS; append-only oder Object Lock zwingend. Probe-Schlüssel root-only je VPS und tägliche/ausdünnende
    Forced Commands getrennt halten.
  - Für jedes Ziel Sicherung, Integrität, Sperr-/Append-only-Verhalten, Vollexport und Restore testen.
  - Einzel-Wiederherstellung eines Kunden aus dem gemeinsamen Lauf (Runbook, Test mit zwei Kunden).
  - _Anforderungen: 5.1–5.6, 6.2–6.3_
  - _Abhängig von: 10.2, 10.4, 10.5_

- [ ] 10.8 Restore-Probe je VPS und Kapazitätsmessung [Backend] [Infra] [QA]
  - Probe-Eingang, Hash-Gate, root-geschützten Probe-Schlüssel, Egress-Filter und wiederherstellbare Testumgebung je
    VPS einrichten; Ergebnis je Mandant ausweisen.
  - Kapazität messen und die Obergrenze Kunden je VPS mit Zulassungskontrolle ableiten (Req 4.3).
  - Fehlende/überzählige Artefakte, falsche Hashes, falsche Schlüssel, Cross-tenant-Artefakte, fehlerhafte Sperren,
    Anmeldung und Prüflauf prüfen.
  - _Anforderungen: 4.3, 6.1–6.5, 7.1, 10.2_
  - _Abhängig von: 10.6, 10.7_

- [ ] 10.9 Monitoring und Scan-Eingang ohne Heimserver [Infra] [Backend] [QA]
  - Externe Health-Prüfung, Mail-Alarme plus externen Dead-man-Check je VPS, Zustellprüfung und Statusdashboard ohne Tailnet umsetzen.
  - SFTP-Zugänge, Allowlist je Konto im Dienst (direkter Port oder PROXY-Protokoll), Firewall, Quelladressbehandlung
    und Rate Limits je Kunde mit zwei Kunden und überlappenden Netzen nachweisen; bis zum Test bleibt der Zugang
    geschlossen.
  - Urinet-Relais und bestehende Monitoring-Pipeline unverändert lassen.
  - _Anforderungen: 7.1–7.4, 8.1–8.4_
  - _Abhängig von: 10.2, 10.4, 10.5, 10.6_

## Welle 5 — Fleet-Update, Dokumentation und Abnahme

- [ ] 10.10 Fleet-Updates und Rollback [Infra] [Backend] [QA]
  - Versionierte Release-/Konfigurationspaare über alle neue Archiv-VPS mit individuellen Health- und Rollback-
    Ergebnissen ausrollen.
  - Updates, partielle Fehler, Rollback, Schema-Rückwärtskompatibilität und erneute No-op-Ausführung testen.
  - Keine automatische Änderung an der Urinet-VPS oder Rücknahme von Datenbanken/Object-Lock-Sperren.
  - _Anforderungen: 9.1–9.4_
  - _Abhängig von: 10.5, 10.6_

- [ ] 10.11 Kundenunterlagen und Notfalltest [Fabian] [Infra] [QA]
  - Verfahrensbeschreibung, Abbau-/Exportfolge, Notfallunterlagen und Wiederherstellungsnachweis je Kunde mit
    Platzhaltern erstellen; Offline-Schlüsselverwahrung und Zuständigkeit durch Fabian prüfen.
  - Mit synthetischen Daten den Ablauf vom Bereitstellen über Alarm und Restore bis zu Export, Übergabe und
    Deaktivierung durchspielen; Löschung und Bereinigung der Zweitkopie erfolgen erst gemäss Aufgabe 10.14.
  - _Anforderungen: 3.2–3.4, 6.1–6.4, 7.1–7.3, 10.1–10.3_
  - _Abhängig von: 10.6–10.10_

- [ ] 10.12 Migration der bestehenden Urinet-VPS (vorerst nicht, [Fabian])
  - Vorerst nicht vorgesehen (entschieden 03.12.2026). Nur nach einem separaten, ausdrücklichen Entscheid einen Migrationsplan, Datenexport, Restore und Cutover
    ausarbeiten. Bestehende VPS, Heimserver-Relais und andere Apps bleiben bis dahin unverändert.
  - _Abhängig von: separatem Entscheid von Fabian_

- [ ] 10.14 Gekündigte Kundendaten aus der Zweitkopie entfernen [Fabian] [Infra]
  - Nach Freigabe der Löschung gemäss Spec 08 die Bucket-Stände des Kunden einmalig mit `restic rewrite --forget`
    unter Ausschluss des konfigurierten Bucket-Präfixes beziehungsweise Mandantenpfads herauslösen. Falls Rewrite
    ohne `--forget` ausgeführt wird, die Original-Snapshots danach ausdrücklich mit `forget` entfernen; sonst
    bleiben sie im Repository stehen. Rewrite und Entfernen der Originale über den Ausdünn-Zugang mit dem
    Offline-Schlüssel ausführen; Rewrite, ein nötiges `forget`, `prune` und `check` laufen alle über diesen Zugang.
    Die Tags der Bucket-Zuwächse müssen an den
    Ersatz-Snapshots erhalten bleiben. In Verfahrensbeschreibung und Vertrag je Kunde offenlegen, dass
    Datenbank-Dumps bis zum Ablauf der Aufbewahrung (bis zu 10 Jahresstände) verbleiben.
  - Danach Restore-Probe ausführen und Snapshot-/Inhaltsliste prüfen: kein Stand enthält mehr das
    Bucket-Präfix des Kunden; Daten anderer Kunden bleiben erhalten.
  - _Anforderungen: 3.3–3.4, 5.6, 6.1–6.5, 10.1_
  - _Abhängig von: Spec 08 Freigabe, 10.6–10.8_
