# Sicherheits-Lauf (Spec 13, Aufgabe 42.5)

Der Workflow `.github/workflows/sicherheit.yml` läuft täglich, bei Änderungen an Abhängigkeitsdateien oder Dockerfiles
auf `main` und in PRs, die diesen Ordner oder den Workflow ändern. Er gehört nicht zum Deploy-Nachweis.

| Datei | Zweck |
| --- | --- |
| `werkzeuge.env` | Versionen: OSV-Scanner und FindSecBugs mit Prüfsumme, Semgrep-Image mit Digest, Semgrep-Regelwerk mit Commit, CycloneDX-Maven-Plugin nur mit Version (wie SpotBugs in den `pom.xml`) |
| `osv-scanner.toml` | Scanner-Konfiguration; angenommene Meldungen werden nicht darin geführt (Entscheid Fabian 20.12.2026) |
| `auswerten.py` | Zählungen je Stufe; rot nach den Regeln in `tech.md`, «Tests und Qualität» |
| `spotbugs-sicherheit.xml` | Filter: nur Kategorie SECURITY (Maven-Profil `sicherheit` in Backend und `sftp`) |
| `semgrep/archiv.yml` | eigene Regeln aus den nicht verhandelbaren Regeln; Regeltests in `semgrep/archiv.*` |

## Öffentliches Repo

Logs, Zusammenfassung, Artefakte und das Issue aus `ci-fehler.yml` sind öffentlich. Der Workflow gibt darum nur
Zählungen aus; als Artefakt bleibt nur die SBOM ohne Befunde. `auswerten.py --details` bricht in GitHub Actions ab.
Einzelheiten entstehen nur lokal, und Befunde stehen nur im privaten Befundordner, nie im Repo, in PR-Texten oder in
Commit-Nachrichten (Entscheid Fabian 07.12.2026). Behebungs-PRs nennen nur die Kennung des Befunds.
Angenommene Meldungen der automatischen Analyse stehen ausschliesslich in der privaten Liste, je mit Datum,
Begründung und Überprüfung spätestens am 31.03.2027 (Entscheid Fabian 20.12.2026). Die Annahme filtert sie nicht
aus dem Lauf; «hoch» und «kritisch» mit verfügbarer Korrektur machen ihn weiterhin rot.

## Lokal mit Einzelheiten (für 42.6)

Werkzeuge mit denselben Versionen und Prüfsummen wie in `werkzeuge.env` laden; Ausgaben nur ausserhalb aller
Repositorys ablegen (`$AUS` unten).

```sh
source tools/sicherheit/werkzeuge.env
AUS=/absoluter/pfad/ausserhalb/aller/repositorys

# SBOM der Maven-Projekte, dann Abhängigkeiten offline prüfen
for p in backend deploy/infomaniak/sftp tools/drive_import tools/wissen_paket; do
  mvn -B -ntp -q -f "$p/pom.xml" "org.cyclonedx:cyclonedx-maven-plugin:$CYCLONEDX_MAVEN_VERSION:makeBom" \
    -DoutputFormat=json -DoutputName=bom -DincludeTestScope=false -Dquarkus.quinoa=false
  cp "$p/target/bom.json" "$AUS/$(basename "$p").cdx.json"
done
osv-scanner scan source --offline-vulnerabilities --download-offline-databases --no-resolve --all-packages \
  --config tools/sicherheit/osv-scanner.toml --format json \
  -L "$AUS/backend.cdx.json" -L "$AUS/sftp.cdx.json" -L "$AUS/drive_import.cdx.json" -L "$AUS/wissen_paket.cdx.json" \
  -L frontend/package-lock.json -L wordpress/urinet-archiv-plugin/composer.lock \
  -L wordpress/urinet-archiv-plugin/package-lock.json \
  -L requirements.txt:tools/golden_synth/requirements.txt -L requirements.txt:tools/probelauf/requirements.txt \
  > "$AUS/abhaengigkeiten.json"
python3 tools/sicherheit/auswerten.py abhaengigkeiten --quellen 9 "$AUS/abhaengigkeiten.json" --details

# SpotBugs mit FindSecBugs (JAR mit FINDSECBUGS_SHA256 prüfen)
mvn -B -ntp -q -f backend/pom.xml -Psicherheit compile com.github.spotbugs:spotbugs-maven-plugin:spotbugs \
  -Dquarkus.quinoa=false -Dsicherheit.findsecbugs=/pfad/zu/findsecbugs-plugin.jar
python3 tools/sicherheit/auswerten.py spotbugs backend/target/spotbugsXml.xml --details
```

Images wie im Workflow bauen, mit `docker save` als Archiv ablegen, mit `osv-scanner scan image --archive
--offline-vulnerabilities --download-offline-databases --all-packages --config tools/sicherheit/osv-scanner.toml --format json` prüfen
und mit `auswerten.py images … --details` auswerten. Die Ergebnisse heissen `image-NAME.json` (`api`, `api-werkzeuge`,
`sftp`, `db`, `kc`); der Name steht in der Zählung je Image. Die Details nennen je Lücke, ob es in derselben Version des
Betriebssystems eine Korrektur gibt; nur diese machen den Lauf rot (Req 4.5, geändert 07.12.2026).

Semgrep wie im Workflow, mit dem Image aus `SEMGREP_IMAGE`, dem Regelwerk auf `SEMGREP_REGELN_COMMIT`, `--network none`
und `--metrics=off`, Ausgabe nach `$AUS`, dann `auswerten.py semgrep … --details`.

## Bekannte Grenzen

- Java-Abhängigkeiten in Images erkennt OSV-Scanner nicht zuverlässig, weil Quarkus die JARs umbenennt; für das Archiv
  deckt die SBOM aus Maven sie ab, für Keycloak nur Dependabot und dieser Lauf über das Betriebssystem des Images.
- Für das Frontend gibt es keine eigene SBOM; die Lock-Datei ist die genaue Liste. Ein SBOM-Werkzeug für npm würde ein
  weiteres Paket aus dem npm-Registry ausführen.
- `tools/drive_import` und `tools/wissen_paket` fehlen in SpotBugs mit FindSecBugs (Priorität 3, Spec 13, 45.5).
