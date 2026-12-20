# Anleitung: Belege lokal auswerten (Mac)

Gilt für Spec 09, Requirement 17.8 bis 17.11 (Aufgabe 29.14). Die Auswertung läuft nur auf dem eigenen Rechner im
Profil `lokal` (Spec 01, 16.20) mit einem lokalen Sprachmodell. Sie legt keine Dokumente, Aufträge oder
Verbrauchseinträge an, setzt die KI-Freigabe des Mandanten nie und ändert die Originale nicht. Das Archiv in der Cloud
wird in diesem Schritt nicht angesprochen.

## 1. Vorbereitung

1. **Eigenes Benutzerkonto.** Echte Belege werden nur unter einem eigenen macOS-Benutzerkonto verarbeitet, das
   Entwicklungs-Agenten (Claude Code, GitHub Copilot) nicht benutzen und dessen Ordner sie nicht lesen können. Die
   Agenten laufen im normalen Entwicklerkonto.
2. **Verschlüsselter Datenträger.** FileVault muss eingeschaltet sein. Ordner mit Originalen und Vorschlägen liegen
   auf dem verschlüsselten Datenträger. Auch die temporären Arbeitsdateien der lokalen Instanz liegen darauf.
3. **Lokales Modell.** Das Sprachmodell gemäss `backend/README.md`, Abschnitt «Lokales Modell (LM Studio)», einrichten.
4. **Werkzeuge.** Java, Maven, Docker und die OCR-Werkzeuge gemäss `README.md` und `backend/README.md` installieren.
   Das Repository im eigenen Benutzerkonto auschecken.
5. **Konfiguration.** Die Konfiguration des Mandanten exportieren und geschützt auf den eigenen Rechner übertragen.
   Für das lokale Einspielen einer exportierten Konfiguration ist der Teil aus #1503 erforderlich.
6. **Datenbank beibehalten.** Ein eigenes geschütztes Verzeichnis für die lokale PostgreSQL-Datenbank anlegen und
   bei jedem der folgenden Kommandos denselben Pfad einhängen:

   ```bash
   mkdir -p "$HOME/.local/share/urinet-archiv-db"
   chmod 700 "$HOME/.local/share/urinet-archiv-db"
   DB_OPTION="-Dquarkus.datasource.devservices.volumes.\"$HOME/.local/share/urinet-archiv-db\"=/var/lib/postgresql/data"
   ```

   Alle Kommandos im selben Terminal, mit demselben Benutzerkonto und derselben Docker-Umgebung ausführen. Die Datenbank
   bleibt im Verzeichnis bestehen, auch wenn der Dev Service zwischen den Kommandos endet.

## 2. Mandant vorbereiten

Im Verzeichnis `backend` den Mandanten anlegen und die exportierte Konfiguration einspielen:

```
cd backend
mvn quarkus:dev "$DB_OPTION" -Dquarkus.profile=lokal -Dquarkus.args="mandant anlegen <mandant>"
mvn quarkus:dev "$DB_OPTION" -Dquarkus.profile=lokal -Dquarkus.args="mandant konfiguration einspielen <mandant> <konfigurationsdatei> --wer lokal --grund vorbereitung"
```

Jeden Schritt auf Erfolg prüfen und danach den Dev-Modus mit Ctrl+C beenden. Falls das Einspielen eine Bestätigung
verlangt, die angezeigten Änderungen prüfen und das Kommando mit den angezeigten Bestätigungsschlüsseln wiederholen.
Die lokale KI-Freigabe bleibt unverändert.

## 3. Auswerten

Die lokale Instanz wird im Dev-Modus mit dem Profil `lokal` gestartet, das Kommando als Argument übergeben:

```
mvn quarkus:dev "$DB_OPTION" -Dquarkus.profile=lokal -Dquarkus.args="vorschlag auswerten <mandant> <ordner> --modell <modellname>"
```

- `<ordner>` enthält die Originale (PDF, JPEG, PNG, TIFF, HEIC). Unterordner werden nicht durchsucht.
- `<modellname>` bezeichnet das tatsächlich geladene Modell, nicht nur den Alias des Modelldienstes; dieser Name wird
  in die Vorschlagsdatei geschrieben. Pfade und Modellname dürfen für die obigen Aufrufe keine Leerzeichen enthalten.
- Je Original entsteht daneben `<voller Dateiname>.vorschlag.json` (Format `urinet-vorschlag-v1`, höchstens 64 KiB,
  Rechte 600).
- Die Ausgabe nennt nur laufende Nummer und Status (geschrieben, übersprungen, ohne Ergebnis, Fehler), nie Dateinamen
  oder Werte.
- «Renderfrist erreicht» zeigt an, dass QR-Code oder Seitenbild fehlen können. Zum erneuten Auswerten die betroffene
  Vorschlagsdatei nach eigener Prüfung entfernen; das Original bleibt erhalten.
- Eine vorhandene Vorschlagsdatei mit passender Prüfsumme wird übersprungen; der Lauf ist wiederholbar. Nach einem
  Abbruch genügt es, das Kommando erneut zu starten.
- Exit-Code 0: alles ausgewertet oder übersprungen. 1: mindestens ein Original ohne Ergebnis oder mit Fehler, oder
  eine Voraussetzung fehlt. 3: technischer Fehler.
- Steuervorschläge enthält die Datei nie, auch wenn der Mandant Steuerkategorien aktiv hat; nachbearbeitet wird erst
  im Archiv.

## 4. Hochladen und Aufräumen

1. Originale und Vorschlagsdateien werden in einem getrennten Schritt hochgeladen (Spec 09, 17.8, Teil Upload). Das
   Archiv prüft Format und Prüfsumme und markiert die Herkunft «lokal vorbereitet». Vor dem Start die Quelle `drive`
   im Quellenregister des Mandanten anlegen oder beim Upload mit `--quelle CODE` eine vorhandene Quelle angeben.
   Das Werkzeug legt keine Quelle automatisch an; dies gilt auch im Trockenlauf.
   Das lokale Modell kann auch bei hoher Sicherheit falsche Werte liefern. Beim Bestätigen jedes Feld prüfen.
2. **Nach dem Import** (Archiv zeigt die Dokumente im Eingangskorb, Prüfsummen stimmen) werden die lokalen Kopien
   entfernt:
   - Ordner mit Originalen und `*.vorschlag.json` löschen und den Papierkorb leeren.
   - Temporäre Dateien der lokalen Instanz und `~/.cache/urinet-archiv/arbeit` löschen.
   - Das Datenbankverzeichnis `~/.local/share/urinet-archiv-db` und die exportierte Konfiguration entfernen, sobald
     sie nicht mehr benötigt werden.
   - Die Modellumgebung beenden (LM Studio schliessen).
3. Das Original im Archiv ist die einzige Fassung; die lokale Kopie dient nur der Vorbereitung.
