# Passive ZAP-Baseline gegen Staging

**Zuständig:** Fabian. **Anforderung:** Spec 13, 5.3 und 6.1; Spec 03, Aufgabe 12.3.
Dieser Lauf ist der manuelle Nachweis im genehmigten Wartungsfenster, kein aktiver Scan
und keine Prüfung angemeldeter Funktionen. Er wird nicht von einem Agenten ausgeführt.

## 1. Freigabe und Grenzen

Fabian klärt vorab Ziel, Wartungsfenster, erreichbare Pfade und Auswirkungen mit Infra.
Das Ziel muss eine ausdrücklich freigegebene Staging-Instanz mit synthetischen Daten sein.
Nur diese Instanz prüfen; keine fremden Dienste, keine Zugangsdaten, keine aktiven Scans.
Der passive Scanner analysiert zwar Antworten, der Baseline-Spider **sendet aber
Anfragen** und folgt gefundenen Links. Wenn Links, Weiterleitungen oder Formulare
Anfragen an Dritte oder unerwünschte Änderungen auslösen könnten und sich das nicht
vorher ausschliessen lässt: **nicht starten**, Umfang mit Infra klären. Der
OpenAPI-Import von `zap-api-scan.py -S` kann ebenfalls Anfragen an Vertragsendpunkte
auslösen; er ist nicht Bestandteil dieses Baseline-Laufs.

Die freigegebene HTTPS-Zieladresse stammt aus der geschützten Staging-Konfiguration,
nicht aus diesem Repository. `<ziel-adresse>` unten vollständig ersetzen; nie eine
Adresse, Token oder andere Betriebswerte in ein öffentliches Protokoll übernehmen.
Docker muss auf Fabians Rechner bereit sein. Den folgenden Befehl dort ausführen:

```sh
docker info --format '{{.Architecture}}'
```

**Erfolg:** Docker antwortet mit der Architektur. **Fehler:** keine Verbindung oder
Fehlermeldung: abbrechen, Docker-Verfügbarkeit mit Infra klären; keinen Dienst auf der VPS
starten und keine pauschale Docker-Bereinigung durchführen.

## 2. Geschützte Ausgabe und Image

`<ausgabe>` durch einen neuen absoluten Pfad **ausserhalb aller Repositorys** ersetzen;
das übergeordnete Verzeichnis muss existieren. Keine Symlinks in ein Repository verwenden.
Der Pfad stammt aus Fabians geschützter Ablageplanung, nicht aus einer Secret-Variable.
Berichte und Logs können Anfragen und Antworten enthalten und bleiben dort.
Die folgenden Befehle in derselben Shell auf Fabians Rechner ausführen:

```sh
umask 077
ausgabe='<ausgabe>'
mkdir -m 700 "$ausgabe"
```

**Erfolg:** `mkdir` endet ohne Fehler und das Verzeichnis war neu. **Fehler:** abbrechen;
insbesondere ein bereits existierendes Verzeichnis nicht überschreiben oder wiederverwenden.

Die Architektur-Digests entsprechen dem Image für die lokalen OpenAPI-Scans in
`tools/sicherheit/zap-baseline-lokal.sh`; der zusätzliche lokale Baseline-Lauf
verwendet dagegen das Tag `stable`. Bei einer anderen Architektur abbrechen.

```sh
case "$(docker info --format '{{.Architecture}}')" in
  aarch64|arm64) digest=sha256:0b8847b2c722b16f0964431aabcbb499560a1f17e8698d52326d82db29efac1d ;;
  x86_64|amd64) digest=sha256:c2d63bbb2d907a5c5257914fb20e26e969c92b25f265def7f89f08203f912882 ;;
  *) digest='' ;;
esac
if [ -n "$digest" ]; then
  bild="ghcr.io/zaproxy/zaproxy@$digest"
  docker pull "$bild"
else
  echo 'Nicht unterstützte Docker-Architektur.' >&2
  false
fi
```

**Erfolg:** Docker meldet ein verfügbares Image. **Fehler:** abbrechen; Image-Herkunft
und Erreichbarkeit klären, kein anderes Image erraten.

## 3. Baseline ausführen

In derselben Shell `<ziel-adresse>` durch die freigegebene vollständige HTTPS-Adresse
ersetzen. Ziel und Ausgabe vor dem Start nochmals kontrollieren. Der Aufruf verwendet
wie der lokale Baseline-Lauf `zap-baseline.py`, `-m 1`, `-T 5`, `-s` und drei Berichte.
Er startet keinen aktiven Scan; die Spider-Anfragen bleiben zu beachten.

```sh
ziel='<ziel-adresse>'
(
  set -eu
  container=''
  aufraeumen() {
    status_ende=$?
    trap - EXIT
    if [ -n "$container" ]; then
      if ! docker rm -f "$container" >/dev/null; then
        echo 'Scanner-Container nicht entfernt.' >&2
        [ "$status_ende" -ne 0 ] || status_ende=3
      fi
    fi
    exit "$status_ende"
  }
  trap aufraeumen EXIT
  trap 'exit 130' INT
  trap 'exit 143' TERM
  container=$(docker create --workdir /zap --entrypoint /bin/sh "$bild" \
    -c 'set -e; mkdir -p /zap/wrk; cd /zap/wrk; exec /zap/zap-baseline.py "$@"' sh \
    -t "$ziel" -m 1 -T 5 -s -J bericht.json -w bericht.md -r bericht.html)
  printf 'Scanner-Container: %s\n' "$container"
  status=0
  docker start -a "$container" >"$ausgabe/zap.log" 2>&1 || status=$?
  printf 'ZAP-Status: %s\n' "$status"
  if [ "$status" -gt 2 ]; then
    echo 'Lauf fehlgeschlagen; geschütztes Log prüfen.' >&2
    exit "$status"
  fi
  for bericht in bericht.json bericht.md bericht.html; do
    docker cp "$container:/zap/wrk/$bericht" "$ausgabe/$bericht"
    [ -s "$ausgabe/$bericht" ] || { echo "Bericht fehlt oder ist leer: $bericht" >&2; exit 3; }
    chmod 600 "$ausgabe/$bericht"
  done
  exit "$status"
)
```

**Erfolg der Ausführung:** Status `0`, `1` oder `2` und alle drei nicht leeren Berichte.
`0` bedeutet keine Warnung, `1` mindestens ein FAIL, `2` mindestens ein WARN ohne FAIL.
`1` und `2` sind keine automatische Freigabe: Meldungen müssen bewertet werden.
Status `3` oder höher, fehlender oder leerer Bericht, Kopierfehler oder Abbruch bedeutet
**kein Nachweis**. `zap.log` nur geschützt ansehen. Mit `Ctrl-C` abbrechen, wenn das
Ziel unerwartet ist, der Lauf ausserhalb des Fensters gerät oder unerwünschte Wirkung
sichtbar wird. Der Trap entfernt nur den angelegten Scanner-Container. Falls dies
fehlschlägt, dessen angezeigte ID in der geschützten Docker-Ansicht prüfen und nur
diesen Container entfernen:

```sh
docker rm -f '<scanner-container-id>'
```

`<scanner-container-id>` stammt ausschliesslich aus der Ausgabe dieses Laufs.
Kein `docker prune` und keine anderen Container entfernen.

## 4. Ergebnis bewerten und eintragen

1. Fabian öffnet `bericht.html` oder `bericht.md` aus der geschützten Ausgabe und
   kontrolliert, ob der Lauf vollständig ist und welche Regeln wie oft gemeldet wurden.
   Das Log und die Rohberichte nicht in Git, PRs oder öffentliche Kommentare kopieren.
2. Regelnummer, Schweregrad und Anzahl aggregieren. Meldungen fachlich prüfen und
   mit `docs/abnahme/zap-regeln.tsv` abgleichen; die Nachweisdatei ist keine
   Scanner-Konfiguration und kein vollständiger Regelkatalog. Bestehende Bewertungen
   oder angenommene Restrisiken nicht automatisch auf einen neuen Lauf übertragen.
   Bei Abweichung die Details ausschliesslich in der privaten Befundliste nach
   `docs/sicherheit/review-2026-12.md` erfassen.
3. In `docs/sicherheit/pruefliste-betrieb.md` unter «Öffentliche Pfade und passive
   Baseline» Datum, Rolle, Status und aggregierte Zähler eintragen. Im Bericht unter
   «Prüfung im Betrieb» nur Kennung, neutralen Titel, Stufe und Status eines Befunds
   festhalten. Keine Zieladresse, Container-ID, URLs, Antworten oder Zugangsdaten
   eintragen. Häkchen erst setzen, wenn Lauf und Bewertung vollständig sind.

Bei `No space left on device` zeigt `docker system df` auf Fabians Rechner die
Docker-Belegung; anschliessend Ursache kontrolliert klären. Bei einem Start-Timeout das
geschützte `zap.log` prüfen. In beiden Fällen bleibt der Nachweis offen; erst nach
Klärung und neuer Freigabe mit einem neuen Ausgabeverzeichnis wiederholen.
