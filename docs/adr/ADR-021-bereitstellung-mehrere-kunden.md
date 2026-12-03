# ADR-021: Neue Archiv-VPS mit mehreren Kunden per Knopfdruck bereitstellen

**Status:** Vorgeschlagen – Entscheide von Fabian am 03.12.2026; Freigabe per Merge dieser Spec.

**Datum:** 03.12.2026

## Kontext

Die Einrichtung des Archivs verteilt sich heute auf das Archiv-Repository, das VPS-Infrastruktur-Repository, das
Maintenance-Repository, das Heimserver-Monitoring, den DNS-/Cloud-Anbieter und manuelle Secret- und Schlüsselwege.
Der Ablauf vom 02./03.12.2026 zeigt wiederkehrende manuelle Schritte, darunter VPS und Object-Storage-Projekt,
Secrets, Sicherungskonfiguration, Age-Schlüssel, Restic-Initialisierung, Probe-S3-Zugang und Firewallregeln.
Die Einzelheiten und die Zuordnung stehen ohne Betriebswerte in
[`docs/spikes/10-bestandsaufnahme.md`](../spikes/10-bestandsaufnahme.md).

Der Auftrag vom 03.12.2026 lautet, bei weiteren Abnehmern auf einer neuen VPS das Archiv für einen oder mehrere
Mandanten wiederholbar bereitzustellen. Das Sicherheitsniveau aus ADR-007, ADR-008, ADR-016 und ADR-020 bleibt
massgeblich. Die bestehende Urinet-VPS ist eine getrennte, unveränderte Umgebung; das Tailnet-Relais wird dort
weiter verwendet, aber nicht als Voraussetzung für neue Kunden-VPS.

## Entscheide von Fabian (03.12.2026)

1. Eine neue Archiv-VPS kann einen oder mehrere Kunden als Mandanten tragen. Die bestehende Urinet-VPS bleibt, wie
   sie ist.
2. «Per Knopfdruck» bedeutet einen freigegebenen Workflow oder ein Skript mit kurzer Checkliste. Automatisiert wird,
   was ohne weitreichende API-Tokens möglich ist. Menschliche Schritte wie VPS-/Object-Storage-Bestellung,
   Offline-Verwahrung von Schlüsseln, Setzen von Secrets und DNS bleiben manuell. Ziel sind rund zehn statt rund
   vierzig Handgriffe.
3. Forced Commands, append-only-Zweitkopie, getrennte Age-Sicherungs- und Probe-Schlüssel, Restore-Probe,
   Egress-Filter und Compose-Policy bleiben bestehen. Vereinfacht werden Einrichtung und Betrieb, nicht die
   Sicherheitskontrollen.
4. Neue VPS hängen nicht am Heimserver. Monitoring, Alarme und Scan-Eingang funktionieren ohne Tailnet-Relais;
   für den Scan-Eingang ist beispielsweise öffentliches SFTP mit Kunden-IP-Allowlist vorgesehen. Das bestehende
   Relais bleibt für Urinet.
5. Das Zweitkopie-Ziel wird pro Kunde oder pro VPS gewählt: Hostpoint (restic über SSH, append-only),
   cloudscale.ch Object Storage mit Object Lock oder ein vom Kunden bereitgestellter Speicher.
6. Dieser Auftrag ändert nur Specs und Dokumentation. Umsetzung beginnt frühestens im Januar 2027.

## Abgrenzung und noch nicht entschiedene Varianten

Dieser ADR legt keine gemeinsame Object-Storage-Projektgrenze, Keycloak-Realm-Struktur, Anbieter-API-Berechtigung,
harte Ressourcenquote, konkrete SFTP-Listener-Aufteilung oder rechtliche Löschfrist fest. Diese Punkte bleiben in
Spec 10 als `[offen: …]` stehen und sind vor der produktiven Nutzung mehrerer Kunden auf einer VPS zu entscheiden.

Insbesondere stellt ein gemeinsamer S3-Schlüssel eines Infomaniak-Projekts keine Bucket-Isolation dar:
projektweite Bypass-Rechte können GOVERNANCE-Sperren verkürzen und Bucket Policies ändern; COMPLIANCE-Manifeste
verhindern diese Änderung an den Manifesten, aber nicht am Dokumentbestand. Die Sicherheit einer gemeinsamen VPS
ist zudem durch Host-root, Containerdaemon, Kernel, gemeinsame Datenbank-/Keycloak-Komponenten und Ressourcen
begrenzt. Diese Risiken sind nicht durch die reine Mandantenfähigkeit der Anwendung aufgehoben.

Spec 08 ist ein nicht freigegebener Entwurf. Die Kündigung eines Kunden führt daher nicht zu einer automatischen
Löschung. Vor produktiver Umsetzung sind die Löschfreigabe, aktive Sperren, Sicherungsstände, Datenstandort,
GeBüV-Nachweis und vertragliche Verantwortlichkeiten zu prüfen.

## Betrachtete Alternativen

- **Einrichtung pro Kunde von Hand:** abgelehnt als Standard, weil sie sich über mehrere Repositories und
  Oberflächen verteilt und wiederholte Konfigurationsfehler begünstigt. Unvermeidbare Bestellungen und
  Freigaben bleiben menschlich.
- **Tailnet-Relais für alle neuen Kunden:** abgelehnt. Neue VPS sollen ohne Heimserver und ohne
  Heimnetzverfügbarkeit betrieben werden; das bestehende Urinet-Relais bleibt eine Ausnahme.
- **Sicherheitskontrollen für Einfachheit entfernen:** abgelehnt. Forced Commands, append-only, getrennte Schlüssel,
  Probe, Egress-Filter und Compose-Policy bleiben verbindlich.
- **Ein festes Zweitkopie-Ziel für alle Kunden:** abgelehnt. Zielart kann je Kunde oder VPS variieren; jede
  Adaptervariante muss ihre Sicherheits- und Wiederherstellungseigenschaften nachweisen.
- **Automatisierung über breit berechtigte Provider-Tokens:** abgelehnt als Standard. Wo eine Automatisierung solche
  Rechte erfordern würde, bleibt der Vorgang manuell, bis ein eng begrenzter und geprüfter Weg besteht.

## Folgen

- **Positiv:** Neue Plattformen werden aus versionierter Kundenkonfiguration wiederholbar bereitgestellt;
  Kundenzugänge und betriebliche Routinen werden nicht mehr vom Heimserver abhängig.
- **Positiv:** Sicherheitskontrollen bleiben Bestandteil des Ablaufs; Konfigurationsfehler können vor dem Deploy
  abgelehnt und Phasenergebnisse nachvollzogen werden.
- **Negativ/Risiko:** Gemeinsame VPS-Ressourcen, PostgreSQL-/Keycloak-Dienste und Admin-Ebenen können Kunden
  verbinden. Die Isolation muss durch Tests und ausdrückliche Grenzen belegt werden; offene technische und
  rechtliche Fragen sind vor produktiver Nutzung zu entscheiden.
- **Negativ/Risiko:** Anbieterbestellung, DNS, Secret-Setzen, Offline-Schlüsselverwahrung und gegebenenfalls
  Anbieter-Firewall bleiben manuelle Handlungen und begrenzen den Anspruch «per Knopfdruck».
- **Umsetzung:** Spec 10, Wellen 1 bis 5. Beginn frühestens Januar 2027. Migration der Urinet-VPS ist eine optionale
  spätere Aufgabe und braucht einen eigenen Entscheid.
- **Folge-ADRs:** Ein Entscheid zu S3-Projektgrenzen, Keycloak-Isolation, Sicherungsadapter oder Kündigung wird als
  eigener, datierter Entscheid dokumentiert und ändert Spec 10 nicht stillschweigend.

## Verweise

- Spec 10: `requirements.md`, `design.md`, `tasks.md`
- Bestandsaufnahme: `docs/spikes/10-bestandsaufnahme.md`
- ADR-007 Object Lock und GOVERNANCE-Bypass
- ADR-008 verschlüsselte Zweitkopie und Restore-Probe
- ADR-016 Scan-Eingang per SFTP
- ADR-020 Produktivbetrieb auf der bestehenden Urinet-VPS
- Spec 03, Requirement 8 (Mandantenlebenszyklus)
- Spec 08 (Löschung nach revDSG; Entwurf, nicht freigegeben)
