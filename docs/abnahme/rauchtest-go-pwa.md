# Browser-Rauchtest der PWA

Das Szenario
[`rauchtest-go-pwa.feature`](../../backend/src/test/resources/features/gemeinsam/rauchtest-go-pwa.feature)
ergänzt den [lesenden Betriebsrauchtest](../betrieb/rauchtest-go.md) um die Bedienung der PWA gegen das echte
Backend in Dev Services. Das Szenario zum leeren Eingangskorb prüft mit einer isolierten synthetischen API den
leeren PWA-Zustand; der Transaktionsablauf prüft Anmeldung, sichtbaren Eingangskorb, synthetischen Upload und
Bestätigung, eine erfolgreiche Suche nach dem synthetischen Dokument sowie die Abmeldung.

Der Browser-Rauchtest verwendet ausschliesslich synthetische Inhalte und isolierte Testdienste. Er ersetzt weder
den lesenden Betriebsrauchtest noch die Betriebsfreigaben. Die Suche prüft den Dokumenttitel, obwohl der Testlauf
keinen Archivierungs-Worker ausführt und das Dokument im Status «ARCHIVIERUNG» bleibt.
