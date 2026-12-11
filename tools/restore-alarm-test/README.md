# Isolierter Test des 35-Tage-Alarms

Dieser Test wertet die übergebene **tatsächliche** PrometheusRule-Datei des
Monitorings mit synthetischen Zeitreihen aus. Er prüft die Grenze von genau
35 Tagen, das verzögerte Auslösen bei grünem letztem Lauf, einen bereits
überfälligen Erfolg bei rotem letztem Lauf, die Rückkehr nach einem neuen
Erfolg und fehlende beziehungsweise fremde Serien. Ein fehlender Erfolgswert
wird nicht als veraltet angenommen; die dafür vorgesehenen separaten
Ausfallalarme sind nicht Teil dieses Tests.
Er verändert weder Monitoring noch Workflow und benötigt keine Zugangsdaten.

Voraussetzungen: Docker und das bereits lokal vorhandene Image
`quay.io/prometheus/prometheus:v3.13.2`. Im Repository ausführen:

```sh
bash tools/restore-alarm-test/run.sh /pfad/zur/archiv-rules.yaml
```

Die Datei muss ein PrometheusRule-Manifest mit `spec:` am Zeilenanfang sein.
Der Container läuft ohne Netzwerk; ein fehlendes Image oder eine fehlende
Regeldatei führt zum Fehler. Ein grüner Test belegt nur die Auswertung der
übergebenen Datei, nicht deren Deployment oder eine Benachrichtigung. Der
Betriebsnachweis nach Req 16.25 bleibt separat offen.
