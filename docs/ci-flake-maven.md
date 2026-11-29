# CI-Stabilität: Maven Central

## Beobachtung

Im Vier-Tage-Fenster gab es drei betroffene Läufe. Logs zeigten Maven Central HTTP 429 sowie
einen nicht auflösbaren Cucumber-Versionsbereich aus Maven-Metadaten.

## Vorschlag

Vor den Backend-Gruppentests die Abhängigkeiten einmal auflösen und nur bei nachgewiesenem
HTTP-429 mit begrenztem Backoff erneut versuchen. Der Testlauf selbst wird nicht wiederholt;
andere Fehler bleiben sofort rot.

**Offen für Fabian:** Workflow-Anpassung nur nach Freigabe. Die Datei unter
`.github/workflows/` wurde nicht geändert.

```diff
diff --git a/.github/workflows/ci.yml b/.github/workflows/ci.yml
--- a/.github/workflows/ci.yml
+++ b/.github/workflows/ci.yml
@@ -323,6 +323,18 @@
           restore-keys: |
             maven-${{ github.job }}-
             maven-
+      - name: Maven-Abhängigkeiten auflösen
+        run: |
+          for attempt in 1 2 3; do
+            if mvn -B -ntp -f backend/pom.xml dependency:go-offline >"$RUNNER_TEMP/maven-offline.log" 2>&1; then
+              cat "$RUNNER_TEMP/maven-offline.log"
+              exit 0
+            fi
+            cat "$RUNNER_TEMP/maven-offline.log"
+            if ! grep -Eiq 'status code: 429|HTTP (Status: )?429|Too Many Requests' "$RUNNER_TEMP/maven-offline.log"; then exit 1; fi
+            sleep "$((attempt * 10))"
+          done
+          exit 1
       - name: Devservices-Images vorladen (parallel zum Kompilieren)
         run: nohup setsid .github/scripts/lade-devservices-images.sh > /dev/null 2>&1 &
       - name: mvn test (nur ${{ matrix.name }}, Tags ${{ matrix.tags }})
```

Der Vorschlag ist auf den Backend-Gruppenjob begrenzt; er verändert weder den gemeinsamen
Maven-Cache noch die Testausführung.
