# Lokale Generalprobe mit beiden Mandanten

Stand: 15.12.2026. Dieser Bericht betrifft ausschliesslich einen lokalen
Teststack mit synthetischen Daten. Er ist kein Betriebs- oder Go-Nachweis.

| Schritt | Ergebnis | Beleg |
| --- | --- | --- |
| Teststack | Lokal gestartet; Liveness meldet `UP`. | Quarkus Dev Services |
| Vorflug gegen Attrappen | Bestanden, neun Tests. | `tools/tests/vorflug-test.sh` |
| Realm-Abgleich gegen Attrappe | Bestanden. | `deploy/infomaniak/keycloak/test/realm-abgleich-vorlage-test.sh` |
| Rauchtest gegen Attrappen | Bestanden, elf Tests. | `tools/test_rauchtest_go.py` |
| Rauchtest gegen Teststack | Nicht bestanden: Der lokale Stack bietet kein HTTPS; die Probe verlangt einen HTTPS-Ursprung. | `tools/rauchtest_go.py`, Exit 1 |

Die weiteren Schritte der Generalprobe sind noch nicht nachgewiesen.
