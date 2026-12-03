# ADR-021: Neue Archiv-VPS mit mehreren Kunden per Knopfdruck bereitstellen

**Status:** Entschieden 03.12.2026 (Fabian), mit Vorbehalt Spike 10.13; Freigabe per Merge dieser Spec.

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
   Offline-Verwahrung von Schlüsseln, Setzen von Secrets und DNS bleiben manuell. Ziel sind rund zehn gebündelte
   Handlungen je neue VPS statt rund vierzig Einzelschritte (Zählung in der Bestandsaufnahme).
3. Forced Commands, append-only-Zweitkopie, getrennte Age-Sicherungs- und Probe-Schlüssel, Restore-Probe,
   Egress-Filter und Compose-Policy bleiben bestehen. Vereinfacht werden Einrichtung und Betrieb, nicht die
   Sicherheitskontrollen.
4. Neue VPS hängen nicht am Heimserver. Monitoring, Alarme und Scan-Eingang funktionieren ohne Tailnet-Relais;
   für den Scan-Eingang ist beispielsweise öffentliches SFTP mit Kunden-IP-Allowlist vorgesehen. Das bestehende
   Relais bleibt für Urinet.
5. Das Zweitkopie-Ziel wird je VPS gewählt (siehe Entscheide 8 bis 10): Hostpoint (restic über SSH, append-only),
   cloudscale.ch Object Storage mit Object Lock oder ein vom Kunden bereitgestellter Speicher.
6. Dieser Auftrag ändert nur Specs und Dokumentation. Umsetzung beginnt frühestens im Januar 2027.

## Weitere Entscheide von Fabian (entschieden 03.12.2026)

7. **Object Storage:** ein gemeinsames Public-Cloud-Projekt je VPS mit eigenem OpenStack-Benutzer und eigenen
   S3-Zugangsdaten je Kunde, bedingt durch den Spike 10.13 ([Fabian][Infra], nur Wegwerf-Buckets). Er muss belegen,
   dass in beiden Richtungen (A→B und B→A) kein Zugriff auf Buckets des anderen möglich ist: Lesen, Schreiben,
   GOVERNANCE-Sperren mit dem Bypass-Header verkürzen oder löschen, Bucket-Policies ändern sowie durch Bucket-Anlage
   den zugeordneten Bucket des anderen beeinträchtigen. Ein unklarer oder nicht belegbarer Befund gilt als negativ;
   dann gilt der Rückfall «Projekt je Kunde». Hinweis, kein Beweis: Ein Probe-Benutzer erhielt am 03.12.2026 auf den
   Stufe-A-Bucket 403 (`head-bucket`).
8. **Keycloak:** gemeinsamer Realm wie Spec 03, Requirement 8.3, Trennung über Mandanten-Claims und Gruppen. Risiko: Ein
   Rollenfehler wirkt kundenübergreifend. Gegenmassnahme: Tests je Mandant und Isolationstests nach Spec 03, Aufgabe 12.3.
9. **Sicherung je VPS:** ein Export, ein age-Sicherungsschlüssel und ein restic-Repository für alle Kunden der VPS; die
   Restore-Probe prüft je VPS alle Mandanten. Nach einer durch Spec 08 erlaubten Löschung werden die Bucket-Stände
   eines Kunden einmalig mit `restic rewrite --forget` unter Ausschluss des Bucket-Präfixes beziehungsweise
   Mandantenpfads herausgelöst; alternativ werden nach einem Rewrite die Original-Snapshots ausdrücklich mit `forget`
   entfernt. Rewrite, Entfernen der Originale sowie `prune` und `check` erfolgen über den Ausdünn-Zugang mit
   Offline-Schlüssel. Die Tags der Bucket-Zuwächse bleiben an den Ersatz-Snapshots erhalten.
   Datenbank-Dumps verbleiben bis zum
   Ablauf ihrer Aufbewahrung (bis zu 10 Jahresstände). Verfahrensbeschreibung und Vertrag je Kunde legen offen, dass
   Sicherungen bis zum Fristablauf bestehen. Die Einzel-Wiederherstellung eines Kunden erfolgt aus dem gemeinsamen
   Lauf über Schema und Bucket-Präfix beziehungsweise Bucket (Spec 10, design.md).
10. **Zweitkopie-Ziele:** Hostpoint mit eigenem Konto je VPS, cloudscale.ch mit Object Lock, Kundenspeicher nur mit
    nachgewiesenem append-only oder Object Lock in der Schweiz; append-only oder Object Lock ist zwingend.
11. **Betrieb:** keine harte Ressourcenquote, sondern Obergrenze Kunden je VPS mit Zulassungskontrolle; Kündigung bis
    Spec 08 nur Export, Übergabe und Deaktivierung; Anbieter-Firewall von Hand, kein Provider-Token; SFTP-Allowlist je
    Konto im Dienst (direkter Port oder PROXY-Protokoll); Alarme per Mail plus externer Dead-man-Check je VPS; Bootstrap
    in Shell, nach dem Pilot neu bewerten; keine Migration der Urinet-VPS vorerst.

## Verhältnis zu bestehenden ADRs

Geändert wird nur für neue Archiv-VPS; die Urinet-VPS bleibt nach ADR-020 unverändert.

- **ADR-016 (Scan-Eingang):** statt SFTP über Traefik-TCP mit IP-Freigabe des Heimanschlusses gilt für neue VPS ein
  Eingang ohne Heimserver mit Allowlist je Konto im SFTP-Dienst; die Quelladresse muss dort ankommen (direkter Port
  oder PROXY-Protokoll). Der Eingang bleibt bis zum Test geschlossen.
- **ADR-008, Punkt 3 und Nachtrag 12.11.2026 (Zweitkopie):** statt des festen Ziels Hostpoint im Webhosting der Urinet gilt
  je VPS ein eigenes Hostpoint-Konto oder ein anderes zulässiges Ziel (Entscheid 10). Verschlüsselung auf dem Server,
  asymmetrisch, vor jedem Transport (Punkt 2) bleibt unverändert; ein Schlüsselpaar je VPS statt je Installation.
- **ADR-008, Nachtrag 03.12.2026 (Probe-Bucket im selben Projekt):** für neue VPS gilt der Probe-Zugang im Projekt der VPS
  mit eigenem Benutzer, nach dem Ergebnis des Spikes 10.13.
- **ADR-007 (Object Lock, GOVERNANCE-Bypass):** unverändert; die Grenze «Benutzer» ist nicht belegt und wird durch den
  Spike 10.13 geklärt.
- **ADR-020 (Produktivbetrieb Urinet-VPS):** unverändert.

## Abgrenzung und verbleibende Vorbehalte

Noch offen ist nur das Ergebnis des Spikes 10.13 (Durchführung Fabian/Infra mit Wegwerf-Buckets) und die rechtliche
Prüfung von gemeinsamer VPS, Zweitkopie fremder Kunden und Löschung bis Spec 08. Bis der Spike vorliegt, darf kein
Kunde auf Grundlage einer Benutzergrenze im Object Storage produktiv genommen werden.

Quelle der Object-Storage-Aussage ist ADR-008 (Nachträge vom 03.12.2026): Für Schlüssel desselben Benutzers ist
nachgewiesen, dass die Deny-Policy auf den Bypass das Versehen verhindert; über Benutzergrenzen ist nichts
nachgewiesen. Ein gemeinsamer S3-Schlüssel eines Projekts ist keine Bucket-Isolation: projektweite Bypass-Rechte können
GOVERNANCE-Sperren verkürzen und Bucket Policies ändern; COMPLIANCE-Manifeste verhindern das an den Manifesten, nicht am
Dokumentbestand. Die Sicherheit einer gemeinsamen VPS ist zudem durch Host-root, Containerdaemon, Kernel, gemeinsame
Datenbank-/Keycloak-Komponenten (gemeinsamer Realm, Rollenfehler wirkt kundenübergreifend) und Ressourcen begrenzt.
Diese Risiken sind nicht durch die Mandantenfähigkeit der Anwendung aufgehoben.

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
- **Ein festes Zweitkopie-Ziel für alle Kunden:** abgelehnt. Die Zielart kann je VPS variieren; jede Adaptervariante
  muss ihre Sicherheits- und Wiederherstellungseigenschaften nachweisen.
- **Sicherung je Kunde:** abgelehnt zugunsten «je VPS» (weniger Handschritte), obwohl Einzellöschung und -Wiederherstellung
  dadurch schwerer werden.
- **Realm je Kunde:** abgelehnt zugunsten des gemeinsamen Realms wie Spec 03.
- **Projekt je Kunde im Object Storage:** nur Rückfall, falls der Spike 10.13 die Benutzergrenze nicht belegt.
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
- **Negativ/Risiko:** Trotz S3-Zugang je Kunde haben API und Exportprozess auf der VPS Zugriff auf alle dortigen
  S3-Zugangsdaten. Der Export liest je Bucket mit der zugeordneten Kundenidentität, nicht mit einem projektweiten
  Admin-Schlüssel. Eine Kompromittierung von API, Exportprozess oder Host-root kann dennoch die Daten aller Kunden
  dieser VPS betreffen; die Benutzergrenze schützt nicht gegen diese gemeinsame Vertrauensdomäne.
- **Negativ/Risiko:** Anbieterbestellung, DNS, Secret-Setzen, Offline-Schlüsselverwahrung und gegebenenfalls
  Anbieter-Firewall (von Hand, kein Provider-Token) bleiben manuelle Handlungen und begrenzen den Anspruch «per Knopfdruck».
- **Umsetzung:** Spec 10, Wellen 1 bis 5. Beginn frühestens Januar 2027. Migration der Urinet-VPS ist eine optionale
  spätere Aufgabe und braucht einen eigenen Entscheid.
- **Negativ/Risiko:** Ein Export, ein Schlüssel und ein Repository je VPS: Kündigung oder Löschung erreicht die Zweitkopie
  nach Freigabe gemäss Spec 08 über einmaliges Rewrite der Bucket-Stände des Kunden und anschliessendes Prune mit
  Offline-Schlüssel. Datenbank-Dumps altern erst nach Ablauf ihrer Aufbewahrung aus (bis zu 10 Jahresstände); diese
  Restaufbewahrung wird je Kunde offengelegt.
- **Folge-ADRs:** Das Ergebnis des Spikes 10.13 und spätere Änderungen werden als eigener, datierter Nachtrag
  dokumentiert und ändern Spec 10 nicht stillschweigend.

## Verweise

- Spec 10: `requirements.md`, `design.md`, `tasks.md`
- Bestandsaufnahme: `docs/spikes/10-bestandsaufnahme.md`
- ADR-007 Object Lock und GOVERNANCE-Bypass
- ADR-008 verschlüsselte Zweitkopie und Restore-Probe (Nachträge 12.11.2026 und 03.12.2026)
- ADR-016 Scan-Eingang per SFTP
- ADR-020 Produktivbetrieb auf der bestehenden Urinet-VPS
- Spec 03, Requirement 8 (Mandantenlebenszyklus)
- Spec 08 (Löschung nach revDSG; Entwurf, nicht freigegeben)
