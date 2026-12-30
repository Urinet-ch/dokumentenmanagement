# SR-B5-01: Übergabe

Die Workflow-Ergänzung ist mit #1181 übernommen. Lesend geprüft am
20.12.2026 (Claude): Der Policy-Patch im Infrastruktur-Repository ist
angewendet (Rückwärtsprüfung bestanden); der Patch ist aus diesem Repository
entfernt. Die laufende Einrichtung und die Restore-Probe bleiben
separat nachzuweisen.

Das 1.7-CPU-Budget und das Werkzeug-Image sind in Workflow und Compose
berücksichtigt. Die Pflichtwerte für die Compose-Interpolation werden im
Bundle bereitgestellt.

Für bis zu 500 MB Eingabe ist die Werkzeug-Dateigrenze 1 GiB; für Eingaben, Zwischen- und Ergebnisdateien zusammen
gilt 4 GiB pro Auftrag. Der Dienst prüft das Arbeitsverzeichnis vor, während und nach dem Werkzeuglauf; die
Gesamtgrenze ist kein dauerhaft durchgesetztes Plattenkontingent. Diese Grenzen betreffen Plattenplatz, nicht das
unveränderte Speicherbudget des Dienstes.
