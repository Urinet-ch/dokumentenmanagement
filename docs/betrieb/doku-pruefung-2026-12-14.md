# Prüfung der Betriebsdokumentation vom 14.12.2026

Ein Verweis auf einen Abschnitt der Verwaltungsanleitung wurde berichtigt.
Die automatisierte Prüfung meldet keine weiteren Fehler.

## Hinweise zum Namensabgleich

Die folgenden Namen stehen nicht im Deploy-Workflow oder in der Compose-Datei.
Das allein belegt keinen Fehler: Der Abgleich erfasst nicht alle anderen
Werkzeuge, Testabläufe und Betriebskonfigurationen. Ihre Verwendung ausserhalb
der beiden Vergleichsdateien ist mit dieser Prüfung nicht abschliessend beurteilt:

- ARCHIV_GOLDEN_DIR
- ARCHIV_WISSEN_PRUEFLISTE_TOKEN_DATEI und ARCHIV_WISSEN_PRUEFLISTE_URL
- ARCHIV_MANDANTEN und ARCHIV_TOKEN_DATEI
- ARCHIV_RESTORE_PROBE_API_IMAGE und ARCHIV_RESTORE_PROBE_KEYCLOAK_IMAGE
- ARCHIV_AGE_EMPFAENGER_PROBE und ARCHIV_AGE_EMPFAENGER_SICHERUNG
- ARCHIV_RESTORE_QUELLSTUFE

Die Fundstellen gibt `python3 tools/pruefe_betriebsdoku.py` mit Zeilennummern aus.
