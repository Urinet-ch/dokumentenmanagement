# Browser-Rauchtest der PWA

Das Szenario
[`rauchtest-go-pwa.feature`](../../backend/src/test/resources/features/gemeinsam/rauchtest-go-pwa.feature)
ergänzt den [lesenden Betriebsrauchtest](../betrieb/rauchtest-go.md) um die Bedienung der PWA gegen das echte
Backend in Dev Services. Das Szenario zum leeren Eingangskorb prüft mit einer isolierten synthetischen API den
leeren PWA-Zustand; der Transaktionsablauf prüft Anmeldung, sichtbaren Eingangskorb, synthetischen Upload und
Bestätigung, die Suche, den Download des Originals mit Byte-für-Byte-Vergleich zum Upload sowie die Abmeldung.
Dieser Ablauf ist für die manuelle Prüfung am 18.12.2026 vorgesehen.

Der Transaktionsablauf führt denselben PWA-Weg zuerst mit `urinet`, dann mit `fabian-aschwanden` aus. Der private
Mandant wird aus `backend/src/main/resources/seed/fabian-aschwanden/konfiguration.json` provisioniert; die
Testvorlage `steuer-privat` ist dafür nicht im Einsatz. Nach beiden Uploads prüft die Suche für jedes Konto den
eigenen Beleg und das Fehlen des fremden Belegs.

Die Testdateien und Dokumenttitel sind synthetisch; der private Produktiv-Seed enthält keine Belegdaten. Der
Browser-Rauchtest verwendet isolierte Dev Services und verändert keine Betriebsumgebung. Er ersetzt weder den
lesenden Betriebsrauchtest noch die Betriebsfreigaben. Die Suche prüft den Dokumenttitel, obwohl der Testlauf
keinen Archivierungs-Worker ausführt und das Dokument im Status «ARCHIVIERUNG» bleibt. Beim Testbeleg wird die
PDF/A-Fassung bewusst nicht erzeugt, damit die PWA das hochgeladene Original anbietet. Falls der Browser es nicht
direkt öffnet, im Hinweis den Link «Datei jetzt öffnen» wählen.

## Anmeldung mit echtem Test-Realm

`frontend/test/trennungspruefung-echt.mjs` ergänzt den obigen Ablauf: Beide Inhaber melden sich im
selben Browser mit Passwort und TOTP am Keycloak aus `deploy/keycloak/realm-test.json` an. Das
Szenario prüft synthetische Belege, Suche und Download, Listen, Dokumentadressen, Exporte,
Chat-Werkzeuge und den gespeicherten Uploadfortschritt beim Kontowechsel in beide Richtungen.
Das Sprachmodell wird simuliert; die Werkzeugaufrufe und ihre Ergebnisse kommen aus dem Archiv.

Die Probe läuft nur lokal mit isoliertem `BrowserBackendTest`, nicht gegen einen Betriebsbestand.
Dieser stellt den Eingangskorb und die Auftragsausführung mit Testhilfen her; er ist kein
Produktions-Backend. Der PWA-Build verwendet die Produktionsoptimierung und den Service Worker,
aber die Anmeldeadresse der Entwicklungsumgebung. Damit ist er kein unveränderter
Produktionsbuild und der Lauf kein Betriebsnachweis.

Für die Wiederholung im Repository-Checkout:

1. Im Frontend die Abhängigkeiten installieren und den Produktionsbuild mit lokaler
   Entwicklungsanmeldung erstellen: `npm run build -- --configuration production,browser-test`.
2. Im Repository-Hauptverzeichnis den Teststack starten, wobei `TEST_PORT` den zugewiesenen
   Testwert und `KEYCLOAK_PORT` den Wert aus `frontend/src/umgebung/umgebung.development.ts`
   enthält:
   `mvn -B -ntp -f backend/pom.xml test -Dtest=BrowserBackendTest -Darchiv.browser-backend=true -Dquarkus.quinoa=false -Dquarkus.http.test-port="$TEST_PORT" -Dquarkus.keycloak.devservices.port="$KEYCLOAK_PORT"`.
   Auf `backend/target/browser-backend.json` als Bereitschaftszeichen warten.
3. Im Frontend `node test/trennungspruefung-echt.mjs` ausführen. Der Test startet und beendet
   seinen eigenen lokalen PWA-Server; alle Testdaten sind synthetisch.
4. Den Teststack über `backend/target/browser-backend.stop` beenden. Ein fehlgeschlagener Schritt
   ist kein bestandener Trennungsnachweis.
