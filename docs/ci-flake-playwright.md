# CI-Stabilität: Playwright-Installation

## Beobachtung

Im Vier-Tage-Fenster schlug ein Browser-Job während `apt-get update` fehl, weil
`packages.microsoft.com` HTTP 403 antwortete. Playwright und Chromium waren nicht die Ursache.

## Vorschlag

Auf dem kurzlebigen Runner die dedizierte Microsoft-APT-Quelle vor `--with-deps` deaktivieren.
Ubuntu-Quellen und die Playwright-/Browser-Installation bleiben unverändert.

**Offen für Fabian:** Workflow-Anpassung nur nach Freigabe. Die Datei unter
`.github/workflows/` wurde nicht geändert.

```diff
diff --git a/.github/workflows/ci.yml b/.github/workflows/ci.yml
--- a/.github/workflows/ci.yml
+++ b/.github/workflows/ci.yml
@@ -439,6 +439,10 @@
       - working-directory: frontend
         run: |
           npm ci
+          for source in /etc/apt/sources.list.d/*microsoft*.list /etc/apt/sources.list.d/*microsoft*.sources; do
+            test -f "$source" || continue
+            if grep -qF 'packages.microsoft.com' "$source"; then sudo mv "$source" "$source.disabled"; fi
+          done
           npx playwright install --with-deps chromium
       # Die Upload-Szenarien (Aufgabe 2.4) laufen gegen das echte Archiv im Testmodus: Dev Services (PostgreSQL,
       # Keycloak mit Test-Realm, MinIO), synthetische Dateien. Es schreibt backend/target/browser-backend.json, sobald
```

Der Patch ist ein Vorschlag. Vor einer Umsetzung muss bestätigt werden, dass die Microsoft-Quelle
auf dem Runner als eigene Datei vorliegt.
