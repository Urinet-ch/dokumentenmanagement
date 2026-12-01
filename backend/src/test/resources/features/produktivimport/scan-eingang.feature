# language: de
@spec-09
Funktionalität: Scan-Eingang per SFTP
  Der Dienst aus deploy/infomaniak/sftp läuft in-process an einem freien Port, mit Schlüsseln, die nur für den Test
  erzeugt werden. Der Dienst erlaubt nur Listen und neue Uploads in den Profilordnern; Teiluploads werden erst nach
  erfolgreichem Schliessen sichtbar.
  1.1 ist nur für den eigenständigen Dienst und 1.10 nur für das Laden von Schlüsseldateien nachgewiesen;
  Compose-Einbindung und Bereitstellung der Secret-Dateien im Deploy folgen in 28.3/28.4.

  Hintergrund:
    Angenommen der Scan-Eingang läuft mit den Benutzern «scan-urinet» und «scan-vhf-gsk»

  @req-1.2 @teilnachweis-1.1 @teilnachweis-1.10
  Szenario: Anmeldung nur mit dem eigenen öffentlichen Schlüssel
    Wenn sich «scan-urinet» mit seinem Schlüssel anmeldet
    Dann ist die Anmeldung angenommen
    Wenn sich «scan-urinet» mit dem Schlüssel von «scan-vhf-gsk» anmeldet
    Dann ist die Anmeldung abgelehnt
    Wenn sich «scan-urinet» mit einem Passwort anmeldet
    Dann ist die Anmeldung abgelehnt
    Wenn sich «scan-urinet» mit Keyboard-Interactive anmeldet
    Dann ist die Anmeldung abgelehnt
    Und das Log des Scan-Eingangs nennt für «scan-urinet» eine angenommene und eine abgelehnte Anmeldung

  @req-1.3
  Szenario: Nur das Subsystem SFTP, keine Shell, kein Befehl, keine Weiterleitung
    Wenn sich «scan-urinet» mit seinem Schlüssel anmeldet
    Dann lehnt der Scan-Eingang eine Shell ab
    Und lehnt der Scan-Eingang den Befehl «ls /» ab
    Und lehnt der Scan-Eingang eine Weiterleitung von Ports ab

  @req-1.3 @req-1.7
  Szenario: Upload nur in die eigene Wurzel mit den Unterordnern des Scanners
    Wenn sich «scan-urinet» mit seinem Schlüssel anmeldet
    Dann zeigt die Wurzel von «scan-urinet» nur die Ordner «einzeln, glas, stapel»
    Wenn «scan-urinet» die Datei «/stapel/scan-0001.pdf» hochlädt
    Dann liegt die Datei «scan-0001.pdf» im Ordner «stapel» von «scan-urinet»
    Und das Log des Scan-Eingangs nennt die Datei «scan-0001.pdf» im Unterordner «stapel» mit ihrer Grösse
    Wenn «scan-urinet» die Datei «/../scan-vhf-gsk/stapel/fremd.pdf» hochzuladen versucht
    Dann liegt im Eingang von «scan-vhf-gsk» keine Datei

  @req-1.4
  Szenario: Keine vorhandenen Dateien lesen oder verändern
    Wenn sich «scan-urinet» mit seinem Schlüssel anmeldet
    Und «scan-urinet» die Datei «/stapel/eigen.pdf» hochlädt
    Dann kann «scan-urinet» keine Dateien lesen, löschen, umbenennen oder ergänzen

  @req-1.5
  Szenario: RSA-Signatur aus der Spike-Liste verwenden
    Wenn sich «scan-urinet» mit seinem Schlüssel anmeldet
    Dann ist die Anmeldung angenommen
    Und das Log des Scan-Eingangs nennt eine RSA-Signatur
