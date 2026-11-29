# CI-Stabilität: WordPress-Plugin

## Beobachtung

Im Vier-Tage-Fenster gab es drei abschliessend fehlgeschlagene WordPress-Jobs und einen roten
Erstversuch, der später grün wurde. Die Logs zeigten externe Composer-Downloadfehler (HTTP/2 502
bei GitHub API und wiederholtes Scheitern des Composer-Downloads beim Start von `wp-env`).

## Vorschlag

Nur den betroffenen Installationsschritt bei genau diesem externen Netzwerkfehler bis zu dreimal
mit Backoff wiederholen. Andere Fehler bleiben sofort rot; PHPUnit und Cucumber werden nicht
wiederholt.

**Offen für Fabian:** Workflow-Anpassung nur nach Freigabe. Die Datei unter
`.github/workflows/` wurde nicht geändert.

```diff
diff --git a/.github/workflows/ci.yml b/.github/workflows/ci.yml
--- a/.github/workflows/ci.yml
+++ b/.github/workflows/ci.yml
@@ -38,14 +38,33 @@
       - name: Testabhängigkeiten
         run: |
           npm ci
-          composer install --no-interaction --no-progress
+          for attempt in 1 2 3; do
+            if composer install --no-interaction --no-progress >"$RUNNER_TEMP/composer.log" 2>&1; then
+              cat "$RUNNER_TEMP/composer.log"
+              exit 0
+            fi
+            cat "$RUNNER_TEMP/composer.log"
+            if ! grep -Eq 'HTTP/2 502|HTTP 502' "$RUNNER_TEMP/composer.log"; then exit 1; fi
+            sleep "$((attempt * 5))"
+          done
+          exit 1
       - name: Paket und Abhängigkeiten prüfen
         run: |
           npm run build
           npm audit --omit=dev
           composer audit --no-interaction
       - name: WordPress starten
-        run: npm run wp-env -- start
+        run: |
+          for attempt in 1 2 3; do
+            if npm run wp-env -- start >"$RUNNER_TEMP/wp-env.log" 2>&1; then
+              cat "$RUNNER_TEMP/wp-env.log"
+              exit 0
+            fi
+            cat "$RUNNER_TEMP/wp-env.log"
+            if ! grep -Fq 'https://getcomposer.org/download/' "$RUNNER_TEMP/wp-env.log"; then exit 1; fi
+            sleep "$((attempt * 5))"
+          done
+          exit 1
       - name: PHPUnit und Cucumber
         run: |
           npm test
```

Diese Änderung ist ein Vorschlag, kein Workflow-Fix; die Logs müssen bei späteren Wiederholungen
weiterhin auf konkrete externe Netzwerkfehler geprüft werden.
