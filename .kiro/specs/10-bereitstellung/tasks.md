# Implementation Plan — 10 Bereitstellung per Knopfdruck

Diese Aufgaben beschreiben die spätere Umsetzung. Beginn frühestens Januar 2027, nach Freigabe dieser Spec und
Entscheid zu den sicherheitsrelevanten offenen Punkten. Keine Aufgabe erlaubt eine Änderung an der bestehenden
Urinet-VPS ohne separaten Auftrag. Betriebswerte, Kundendaten und Secrets bleiben ausserhalb dieses öffentlichen
Repositories beziehungsweise als Platzhalter `<…>`.

Rollen: **[Fabian]** (Entscheide, Anbieterbestellung, Secrets, DNS, Freigaben), **[Infra]** (Bootstrap,
Netz, Workflow, Betrieb), **[Backend]** (Mandanten-/Identitätsintegration, Provisionierung, Sicherung), **[QA]**
(Isolation, Restore und Deploy-Nachweise). Jede Aufgabe erhält einen eigenen Branch und PR gemäss `CLAUDE.md`.

## Welle 1 — Bestandsaufnahme und Entscheide

- [ ] 10.1 Bestandsaufnahme und Handgriffe konsolidieren [Fabian] [Infra]
  - `docs/spikes/10-bestandsaufnahme.md` anhand des Einrichtungsablaufs vom 02./03.12.2026 prüfen und die
    Handgriffe einzeln zählen; Zuordnung automatisieren / bleibt manuell / entfällt bei neuen VPS bestätigen.
  - Ist-/Soll-Checkliste auf höchstens rund zehn menschliche Handlungen begrenzen; Status jeder externen Abhängigkeit
    und des Forced-Command-Wegs nachweisen.
  - _Anforderungen: 2.2, 10.1_

- [ ] 10.2 Sicherheitsentscheide zu Isolation und Löschung [Fabian]
  - Object-Storage-Projektgrenze, Keycloak-Variante, kundengenauen Restore und SFTP-Allowlist entscheiden.
  - Rechts-/GeBüV-Prüfung für gemeinsame VPS und Kündigung festhalten; Spec 08 muss freigegeben sein, bevor eine
    automatische Löschaufgabe begonnen wird.
  - _Anforderungen: 3.3, 4.1–4.4, 5.4, 6.1, 8.1_
  - _Abhängig von: 10.1_

## Welle 2 — Infrastruktur-Repository und Kundenkonfiguration

- [ ] 10.3 Archiv-Infrastruktur zentralisieren [Infra] [Fabian]
  - Privates, dediziertes Infrastruktur-Repository oder ein gleichwertig isoliertes Verzeichnis einrichten.
  - Vorlagen, Policy-Prüfungen, Runbooks und freigegebene Workflow-Versionen aus den vorhandenen Mustern
    zusammenführen; Urinet-VPS-Konfiguration nicht verschieben oder ändern.
  - Berechtigungs- und Branch-Schutzmodell dokumentieren; keine Secrets oder echten Betriebswerte in Vorlagen
    einchecken.
  - _Anforderungen: 1.1–1.4, 2.1, 10.1, 10.3_
  - _Abhängig von: 10.1, 10.2_

- [ ] 10.4 Kundenkonfiguration und Validierung [Infra] [Backend] [QA]
  - Schema und geheimnisfreie Beispielkonfiguration erstellen; Validierung von Zuordnungen, Secret-Referenzen,
    Anbietern, Ressourcen, IP-Allowlists und Secret-Werten ergänzen.
  - Tests für ungültige Konfigurationen, Doppeldeklarationen und unveränderte Wiederholung erstellen.
  - _Anforderungen: 1.1–1.4, 3.5, 4.3, 8.1, 9.4_
  - _Abhängig von: 10.2, 10.3_

## Welle 3 — VPS- und Mandantenbereitstellung

- [ ] 10.5 Bootstrap und Bereitstellungs-Workflow [Infra] [QA]
  - Shell-Bootstrap oder Ansible nach dem Pilotentscheid umsetzen; frischen Host, Wiederholung, Abbruch/Wiederaufnahme,
    Firewall, Egress, Compose-Policy und Härtung automatisiert prüfen.
  - Einen freigegebenen Einstieg mit Phasen, No-op bei unverändertem Zustand, eindeutigen Ergebnissen und begrenztem
    SSH-Forced-Command-Zugang bereitstellen.
  - _Anforderungen: 2.1–2.5, 4.3, 8.3, 9.3–9.4_
  - _Abhängig von: 10.3, 10.4_

- [ ] 10.6 Kunden- und Mandantenlebenszyklus [Backend] [Infra] [QA]
  - Kundenkonfiguration auf bestehende VPS anwenden; Schemas, Bucket-/Realm-Zuordnung, Secret-Mounts, Identitäten,
    Benutzer und kundengebundene Sicherung konfigurieren.
  - Hinzufügen und Entfernen mit mindestens zwei synthetischen Kunden prüfen; bestehende Kundenressourcen müssen
    unverändert bleiben.
  - Export, bestätigte Übergabe, Deaktivierung und nachweisbare Löschung nach freigegebener Spec 08 integrieren;
    bis dahin Löschen fail-closed halten.
  - _Anforderungen: 3.1–3.5, 4.1–4.4_
  - _Abhängig von: 10.2, 10.4, 10.5, Spec 08 Freigabe_

## Welle 4 — Sicherung, Restore und Überwachung

- [ ] 10.7 Sicherungsziel-Adapter und Schlüsselwege [Backend] [Infra] [Fabian] [QA]
  - Hostpoint/SSH-append-only, cloudscale.ch Object Storage mit Object Lock und Kundenspeicher als geprüfte Adapter
    bewerten und nur freigegebene Zieltypen implementieren.
  - Age-Sicherungsschlüssel offline, Probe-Schlüssel root-only je zugeordnetem Betrieb und tägliche/ausdünnende
    Forced Commands getrennt halten.
  - Für jedes Ziel Sicherung, Integrität, Sperr-/Append-only-Verhalten, Vollexport und Restore testen.
  - _Anforderungen: 5.1–5.5, 6.2–6.3_
  - _Abhängig von: 10.2, 10.4, 10.5_

- [ ] 10.8 Restore-Probe je Kunde [Backend] [Infra] [QA]
  - Probe-Eingang, Hash-Gate, root-geschützte Probe-Schlüsselzuordnung, Egress-Filter und wiederherstellbare
    kundengebundene Testumgebung einrichten.
  - Fehlende/überzählige Artefakte, falsche Hashes, falsche Schlüssel, Cross-tenant-Artefakte, fehlerhafte Sperren,
    Anmeldung und Prüflauf prüfen.
  - Sicherstellen, dass gemeinsame DB-/Keycloak-Exporte keine anderen Kunden in der Probe offenlegen.
  - _Anforderungen: 6.1–6.4, 7.1, 10.2_
  - _Abhängig von: 10.6, 10.7_

- [ ] 10.9 Monitoring und Scan-Eingang ohne Heimserver [Infra] [Backend] [QA]
  - Externe Health-Prüfung, Mail-/Healthchecks-Alarme, Zustellprüfung und Statusdashboard ohne Tailnet umsetzen.
  - SFTP-Zugänge, Kunden-IP-Allowlists, Firewall, Quelladressbehandlung und Rate Limits per Kunde nachweisen; wenn
    der gemeinsame Listener die Trennung nicht gewährleistet, Zugang nicht aktivieren.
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
  - Mit synthetischen Daten den vollständigen Ablauf vom Bereitstellen über Alarm und Restore bis zum kontrollierten
    Kündigungs-/Löschabschluss durchspielen.
  - _Anforderungen: 3.2–3.4, 6.1–6.4, 7.1–7.3, 10.1–10.3_
  - _Abhängig von: 10.6–10.10_

- [ ] 10.12 Migration der bestehenden Urinet-VPS (optional, [Fabian])
  - Nur nach einem separaten, ausdrücklichen Entscheid einen Migrationsplan, Datenexport, Restore und Cutover
    ausarbeiten. Bestehende VPS, Heimserver-Relais und andere Apps bleiben bis dahin unverändert.
  - _Abhängig von: separatem Entscheid von Fabian_
