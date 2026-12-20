# Deploy-Environment (SR-B12-03)

**Status:** Angewendet am 13.12.2026 (`environment: produktion` im Deploy-Job); die 21 Environment-Secrets hat Fabian am 13.12.2026 eingetragen (Namen identisch mit den Repository-Secrets). Die Repository-Secrets bleiben bis zu einem erfolgreichen Deploy mit Environment bestehen und werden danach entfernt (Schritt 3).

1. In den Repository-Einstellungen das Environment `produktion` anlegen. Die für den
   Deploy-Job verwendeten Secrets anhand des Workflows vollständig als Environment-Secrets
   hinterlegen; Werte aus der dafür vorgesehenen sicheren Quelle übernehmen, nicht in
   Dateien, Protokolle oder Kommentare schreiben. GitHub zeigt vorhandene Secret-Werte
   nicht erneut an.
2. Schutzregel nur für `main` setzen (keine Tags, Entscheid Fabian 20.12.2026) und, soweit im
   GitHub-Tarif verfügbar, erforderliche Freigaben durch berechtigte Personen aktivieren.
   Verfügbarkeit und Wirkung der Regeln vor der Anwendung prüfen; nicht verfügbare
   Regeln als offen festhalten. Die bestehenden Repository-Variablen bleiben erhalten:
   Die Job-Bedingung wird vor der Zuweisung zum Environment ausgewertet.
3. Vor dem Entfernen von Repository-Secrets prüfen, welche anderen Workflows sie ebenfalls
   benötigen, und deren Versorgung separat sicherstellen. Gleichnamige Environment-Secrets
   haben im Job Vorrang; fehlende Environment-Secrets können aber durch gleichnamige
   Repository-Secrets verdeckt werden. Erst nach vollständiger Übernahme und Prüfung
   nicht mehr benötigte Repository-Secrets entfernen.
4. Den Patch `docs/betrieb/deploy-environment-workflow.diff` auf dem aktuellen Stand mit
   `git apply --check` prüfen, danach anwenden und die Änderung über einen PR prüfen lassen.
   Vor einer späteren Freigabe eines Deploy-Laufs prüfen, dass das Environment und die
   Schutzregeln im Lauf angezeigt werden und alle benötigten Secrets vorhanden sind.
   Diese Vorbereitung löst selbst keinen Deploy aus.

## Rückweg

Der aufbewahrte Patch passt nicht mehr rückwärts auf den aktuellen Workflow.
Vor einem Rückweg muss die Änderung gegen den aktuellen Stand neu geprüft werden.

Falls die Umstellung zurückgenommen werden muss, zuerst die Versorgung aller betroffenen
Workflows mit den benötigten Repository-Secrets aus der sicheren Quelle wiederherstellen.
Anschliessend den angewendeten Patch mit `git apply --reverse --check` prüfen und über einen
PR zurücknehmen. Das Environment erst entfernen, wenn keine Jobs es mehr benötigen;
Secret-Werte bleiben dabei ausserhalb des Repositories und der Protokolle.
