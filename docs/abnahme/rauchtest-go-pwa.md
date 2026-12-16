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
