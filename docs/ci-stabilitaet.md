# CI-Stabilität: Vier-Tage-Auswertung

Stand 29.11.2026. Zeitfenster: 25.11.2026, 07:08 UTC bis 29.11.2026, 07:02 UTC.

Die Auswertung verwendet `gh run list --workflow CI --created '<Start>..<Ende>' --limit 1000`.
Im Zeitfenster gab es 716 CI-Läufe: 46 fehlgeschlagen, 355 erfolgreich, 288 übersprungen und
27 abgebrochen. Vierzehn erste, fehlgeschlagene Versuche wurden bei einem erneuten Versuch grün;
zwei abgebrochene Erstversuche wurden grün. Vier erneut gestartete Läufe blieben rot:
`45821001729`, `45784720402`, `45625316316` und `45589578420`. Das sind GitHub-Laufversuche,
nicht die Wiederholung einzelner Browser-Szenarien. Für denselben Commit gab es keine getrennten
Läufe, von denen einer rot und ein anderer grün war.

| Job | Test oder Schritt | Häufigkeit | Ursache | Massnahme und Status |
| --- | --- | ---: | --- | --- |
| Backend-Tests | `RestEingabeGrenzenTest` | 6 fehlgeschlagene Läufe | Dem PATCH-Test fehlte `If-Match`; dadurch kam `VERSION_FEHLT` statt der erwarteten Längenvalidierung. | Bereits mit #760 korrigiert und auf `main`; kein Retry und kein neuer Fix nötig. |
| Browser-Szenarien | Einzelne Locator-, Navigations- und Passkey-Szenarien | 6 rote Erstversuche, alle danach grün; bei einem Laufversuch war der Detailabruf wegen API-Limit nicht möglich | Beobachtet wurden Locator-/Load-State-Timeouts, eine mehrdeutige Passkey-Überschrift und «Testbenutzer entfernen: HTTP 401». Das sind unterschiedliche Fehler, nicht eine gemeinsame Ursache. | Nicht durch höhere Timeouts oder Wiederholungen kaschieren. Für jedes Szenario den aktuellen Diff prüfen; ein passendes, reproduzierbares Fehlverhalten gezielt korrigieren. |
| WordPress-Plugin | Composer-Abhängigkeiten und Start von `wp-env` | 3 abschliessend fehlgeschlagene Jobs; zusätzlich 1 rote Erstversion, die nach erneutem Lauf grün wurde | Externe Downloads: GitHub API antwortete beim Composer-Paket mit HTTP/2 502; beim Docker-Build für `wp-env start` schlug der Composer-Download wiederholt fehl. | Nur die betroffenen Workflow-Schritte begrenzt auf Netzwerkfehler wiederholen. Workflow bleibt unverändert; Änderungsvorschlag gehört als Diff unter `docs/` und ist «Offen für Fabian». |
| Backend-Gruppen | Maven-Abhängigkeits- und Versionsbereichsmetadaten | 3 betroffene Läufe | Maven Central lieferte HTTP 429; in einem Lauf waren Cucumber-Versionen aus Maven-Metadaten nicht auflösbar. | Abhängigkeiten vor den Tests gezielt auflösen; nur Metadaten-/HTTP-429-Fehler wiederholen, Tests nicht erneut ausführen. Workflow-Vorschlag ist «Offen für Fabian». |
| Backend-Gruppe 3 / Docker-Images | `VerarbeitenOhneKiHandlerTest`, Werkzeug-Image | 2 fehlgeschlagene Erstversuche | Das Werkzeug-Image konnte beim Build nicht erstellt werden; im parallelen Docker-Image-Job meldete der Ubuntu-Mirror für `libtiff6` HTTP 404. | Die bestehende APT-Wiederholungslogik im Werkzeug-Image prüfen. Kein Test überspringen und keinen Docker-Cache löschen. |
| Backend-Gruppe 4 | `OidcNichtErreichbarTest.spaeterKeycloakHeiltErstMitAngemeldeterAnfrage` | 1 fehlgeschlagener Erstversuch, danach grün | `Bind Address already in use`; der genaue belegte Socket ist aus dem Fehler nicht ersichtlich. `IntegrationKommandoStartTest` bestand im selben Lauf mit 4 Tests in 71,45 s. | Keine unbelegte Änderung am Keycloak-Starttest. Bei erneutem Auftreten den gebundenen Port und die Testressource protokollieren. |
| Backend-Gruppe 1 | `dokument/generator.feature`, «Eine Ausgangsrechnung des Generators wird ohne KI archiviert» | 1 fehlgeschlagener Erstversuch, danach grün | Szenario lief 337,5 s; das zusammengefasste Surefire-Ergebnis nennt nur den Szenariofehler, nicht den fehlschlagenden Schritt. | Gegen den damaligen Branch-Diff prüfen; mangels Ursache keine Frist erhöhen. |
| Backend-Gruppe 2 | `verwaltung/benutzer-verwalten.feature`, «Ein Benutzername bleibt nach vollständigem Mandantenabbau gesperrt» | 1 fehlgeschlagener Erstversuch, danach grün | Cucumber-Szenario schlug nach 0,965 s fehl; aus dem Job-Zusammenzug ist die Assertion nicht ersichtlich. | Als fachlichen Testfehler behandeln, bis der Fehler gegen den Diff abgeglichen ist; kein pauschaler Retry. |
| Browser-Szenarien | `hilfe-qualitaet.feature` | 1 fehlgeschlagener Lauf | Der Locator für «Mit Passkey anmelden» lief in einem Klick nach 30 s aus. Die konfigurierte Schrittfrist von 240 s wurde nicht erreicht; ein 240-s-Timeout ist damit in diesem Lauf nicht belegt. | Keine Frist verlängern. Bei Wiederauftreten prüfen, ob der Abschnitt im Inhaltsverzeichnis vorhanden und erreichbar ist. |
| Browser-Szenarien | Playwright-Installation mit `--with-deps` | 1 fehlgeschlagener Lauf | `apt-get update` erhielt für `packages.microsoft.com` HTTP 403; Playwright selbst und Chromium waren nicht der Fehler. | Workflow-only: die nicht benötigte Microsoft-APT-Quelle vor der Playwright-Installation auf dem kurzlebigen Runner deaktivieren. Vorgeschlagener Diff unten; Freigabe durch Fabian erforderlich. |
| Backend-Gruppe 2 | `VerarbeitenZeitgrenzeTest` | 0 fehlgeschlagene Läufe im Zeitfenster; Test lief erfolgreich | Der bekannte Zeitgrenzenfehler ist mit #770 behoben. | Keine Änderung. |
| Backend-Gruppe 4 | `IntegrationKommandoStartTest` | 0 bestätigte Fehlschläge im Zeitfenster | In den untersuchten Logs waren alle 4 Tests erfolgreich; ein anderer OIDC-Test scheiterte an einem belegten Port. | Den gemeldeten Dev-Services-Timeout nicht ohne passenden Logbeleg als Ursache verbuchen. |

Die roten Läufe enthalten neben diesen Stabilitätskandidaten auch echte, diff-bezogene Fehler.
Ein roter Lauf, der nach einer Wiederholung grün wurde, ist allein kein Beleg dafür, dass der Test
zu wiederholen ist: Die oben genannten fachlichen Szenarien bleiben bis zum Abgleich mit ihrem
jeweiligen Branch-Diff getrennt von den nachgewiesenen Infrastrukturfehlern.

## Offen für Fabian

Die folgenden Diffs sind Vorschläge, keine Änderungen an `.github/workflows/ci.yml`. Sie benötigen Fabians
Freigabe.

### Composer und `wp-env`

Nur den Paketdownload-Schritt bei einem nachgewiesenen externen HTTP-Fehler erneut ausführen. Andere Fehler bleiben sofort rot.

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

### Maven Central

Abhängigkeiten vor dem Testschritt mit begrenzter Wiederholung auflösen. Der Testlauf selbst wird nicht wiederholt.

```diff
diff --git a/.github/workflows/ci.yml b/.github/workflows/ci.yml
--- a/.github/workflows/ci.yml
+++ b/.github/workflows/ci.yml
@@ -268,6 +268,18 @@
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
       # Quinoa baut die PWA im Job «build»; hier nur verify ohne die Klassen mit eigenem Start und ohne die
       # Szenario-Runner (Job «gruppen»). Gruppenliste synchron halten mit der Matrix des Jobs «gruppen», den Argumenten
       # der Testzahl-Prüfung, GRUPPEN in StartGruppenTest und den Tags der Szenario-Runner
```

### Playwright / Microsoft-APT-Quelle

Die Microsoft-Quelle ist für Playwrights Chromium-Abhängigkeiten nicht nötig. Sie nur im kurzlebigen Runner vor
`--with-deps` deaktivieren; die Ubuntu-Quellen bleiben unverändert.

```diff
diff --git a/.github/workflows/ci.yml b/.github/workflows/ci.yml
--- a/.github/workflows/ci.yml
+++ b/.github/workflows/ci.yml
@@ -439,6 +439,10 @@
       - working-directory: frontend
         run: |
           npm ci
+          for source in /etc/apt/sources.list /etc/apt/sources.list.d/*.list /etc/apt/sources.list.d/*.sources; do
+            test -f "$source" || continue
+            if grep -qF 'packages.microsoft.com' "$source"; then sudo mv "$source" "$source.disabled"; fi
+          done
           npx playwright install --with-deps chromium
       # Die Upload-Szenarien (Aufgabe 2.4) laufen gegen das echte Archiv im Testmodus: Dev Services (PostgreSQL,
       # Keycloak mit Test-Realm, MinIO), synthetische Dateien. Es schreibt backend/target/browser-backend.json, sobald
```

Diese Auswertung ändert keine Datei unter `.github/workflows/`, `.githooks/`, `.claude/` oder
`.gitleaks.toml`.
