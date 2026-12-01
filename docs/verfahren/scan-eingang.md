# Anhang «Scan-Eingang»

> **Entwurf, gemäss Design; Umsetzung in Arbeit.** Dieser Anhang ergänzt die
> [Verfahrensbeschreibung «Erfassen und Archivieren»](../verfahrensbeschreibung-erfassen-archivieren.md).
> Es werden keine Betriebsadressen oder Zugangsdaten festgehalten.

## Ablauf vom Scanner bis zum Dokument

Das Profil am `<scanner>` sendet ein mehrseitiges PDF an den getrennten SFTP-Eingang. Der Dienst nimmt
Schlüsselanmeldungen an, bietet keine Shell und begrenzt den Upload auf den vorgesehenen Eingang. Das Profil
bestimmt den Zielordner und damit den Verarbeitungsweg: «Stapel» wird mit Trennblättern getrennt; «Einzeln» und
«Glas» werden je als ein Dokument verarbeitet. Der Dateiname des Geräts bestimmt weder Mandant noch Dokumentinhalt.

Der Eingang nimmt nur abgeschlossene Übertragungen an. Der Worker übernimmt eine Datei erst, wenn sie stabil ist,
protokolliert zuerst ihre SHA-256-Prüfsumme und prüft dann PDF-Format und Grössenbegrenzung. Die Zuordnung zum
Mandanten stammt aus der konfigurierten Zuordnung des Scan-Eingangs. Eine bereits bekannte Prüfsumme im selben
Mandanten wird als Stapel-Dublette protokolliert und nicht erneut verarbeitet. Ungültige Dateien werden mit einem
Grund in den Fehlereingang verschoben; der Inhaber wird ohne Dateiinhalte benachrichtigt.

Das unveränderte Stapel-Original kommt zunächst ungesperrt in den Eingang. Die Seitenanalyse erkennt QR-
Trennblätter und Deckblätter und bewertet Leerseiten. Trenn- und Deckblätter sowie Leerseiten gehen nicht in die
Dokumentauszüge ein, bleiben aber im Original. Die Seitenbilanz wird gegen die Seitenzahl des Originals geprüft.
Nur bei gültiger Bilanz und mindestens einer Inhaltsseite pro Dokument erzeugt das Archiv verlustfreie
Seitenauszüge. Ein Stapel mit ungültiger Bilanz wird angehalten, bevor Dokumente daraus entstehen.

Jeder Auszug durchläuft denselben Erfassungsweg wie ein Upload: Quelle «SCAN», SHA-256, fachliche
Dublettenprüfung, Verarbeitung mit Vorschlägen und Prüfung durch eine berechtigte Person im Eingangskorb. Der
Dateiname des Scanners wird nicht zum Dokument-Dateinamen. Die Person bestätigt, verknüpft oder verwirft das
Dokument; erst danach folgt die normale Archivierung.

Solange Dokumente des Stapels noch nicht entschieden sind, bleibt das Original im Eingang ungesperrt. Sind alle
entschieden und mindestens eines archiviert, wird das Original unverändert kopiert, seine Prüfsumme verglichen
und es bei gesetzlicher Aufbewahrungspflicht bis zur spätesten Frist gesperrt. Seiten verworfener Dokumente bleiben
nach E13 in diesem Original, solange es gesperrt aufbewahrt wird. Sind alle Dokumente verworfen, wird das Original
nach Protokollierung gelöscht. Das Tages-Manifest und der Prüflauf berücksichtigen archivierte Stapel-Originale.

## Stapelprotokoll

Das Protokoll enthält Empfangszeit, Profil und Prüfsumme, die Gesamtzahl und Zuordnung der Seiten
(Inhalts-, Trennblatt-, Deckblatt- und Leerseiten), erzeugte Dokumente mit Seitenbereichen sowie Meldungen.
Es enthält weder Dokumentinhalte noch Dateinamen. Die Bilanz muss die Gesamtseitenzahl des Originals ergeben;
eine Seite kann nicht stillschweigend entfallen. Entfernte Leerseiten bleiben im Original. Als leer eingestufte
Seiten mit messbarem Tintenanteil über null und unter der Leerschwelle werden als «knapp leer» gekennzeichnet.

Die Anzeige von Stapelstatus, Protokoll und Seitenvorschau in der Web-App ist gemäss Design in Umsetzung.
