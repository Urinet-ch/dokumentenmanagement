# language: de
@spec-09
Funktionalität: Scan-Eingang per SFTP
  Der Dienst aus deploy/infomaniak/sftp läuft in-process an einem freien Port, mit Schlüsseln, die nur für den Test
  erzeugt werden. Der Dienst erlaubt nur Listen und neue Uploads in den Profilordnern; Teiluploads werden erst nach
  erfolgreichem Schliessen sichtbar.
  1.1 ist nur für den eigenständigen Dienst und 1.10 nur für das Laden von Schlüsseldateien nachgewiesen;
  Compose-Einbindung und Bereitstellung der Secret-Dateien im Deploy folgen in 28.3/28.4.
  Die Worker-Szenarien prüfen Stabilität, Profil, SHA-256, Analyseauftrag, Fehleralarm, Dubletten und
  Mandantentrennung mit synthetischen Testdaten in Datenbank und Ablage.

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

  @teilnachweis-2.1 @teilnachweis-2.2 @teilnachweis-2.8
  Szenario: Der Worker beobachtet den Scan im zugeordneten Mandantenverzeichnis
    Wenn sich «scan-urinet» mit seinem Schlüssel anmeldet
    Und «scan-urinet» die Datei «/stapel/scan-0001.pdf» hochlädt
    Und «scan-urinet» die Datei «/stapel/unfertig.tmp» hochlädt
    Dann wird nur der unveränderte Scan nach der Ruhezeit für den Mandanten «urinet» angeboten

  @req-2.1 @req-2.2
  Szenario: Der Worker wartet die Ruhezeit ab und ignoriert temporäre Namen
    Angenommen der Scan-Worker ist bereit
    Wenn «scan-urinet» lädt den Scan «ruhig» im Profil «stapel» hoch
    Und «scan-urinet» lädt den Scan «instabil» im Profil «stapel» hoch
    Und «scan-urinet» die Datei «/stapel/unfertig.tmp» hochlädt
    Und der Worker den Scan-Eingang beobachtet
    Und sich der Scan «instabil» vor Ablauf der Ruhezeit verändert
    Dann ist der Scan «ruhig.pdf» noch im Eingang und nicht übernommen
    Und bleibt die temporäre Datei «unfertig.tmp» im Eingang
    Wenn der Worker nach 30 Sekunden erneut abruft
    Dann ist der Scan «ruhig» im Mandanten «urinet» als Profil «stapel» gespeichert
    Und ist der Scan «ruhig.pdf» aus dem Eingang entfernt
    Und ist der Scan «instabil.pdf» noch im Eingang und nicht übernommen
    Wenn der Worker weitere 30 Sekunden später abruft
    Dann ist der Scan «instabil» im Mandanten «urinet» als Profil «stapel» gespeichert

  @req-2.3
  Szenario: SHA-256 wird protokolliert, das Stapel-Original abgelegt und die Analyse eingereiht
    Angenommen der Scan-Worker ist bereit
    Wenn «scan-urinet» lädt den Scan «empfang» im Profil «einzeln» hoch
    Und der Worker den Scan-Eingang beobachtet
    Und der Worker nach 30 Sekunden erneut abruft
    Dann ist der Scan «empfang» im Mandanten «urinet» als Profil «einzeln» gespeichert
    Und ist für den Scan «empfang» der Empfang mit Prüfsumme protokolliert
    Und ist für den Scan «empfang» ein Analyseauftrag im Mandanten «urinet» eingereiht
    Und ist der Scan «empfang.pdf» aus dem Eingang entfernt

  @teilnachweis-2.4
  Szenariogrundriss: Der Unterordner wird als Scan-Profil gespeichert
    Angenommen der Scan-Worker ist bereit
    Wenn «scan-urinet» lädt den Scan «profil» im Profil «<profil>» hoch
    Und der Worker den Scan-Eingang beobachtet
    Und der Worker nach 30 Sekunden erneut abruft
    Dann ist der Scan «profil» im Mandanten «urinet» als Profil «<profil>» gespeichert

    Beispiele:
      | profil  |
      | stapel  |
      | einzeln |
      | glas    |

  @teilnachweis-2.5
  Szenario: Die Scan-Aufnahme erzeugt noch keine Einzeldokumente
    Angenommen der Scan-Worker ist bereit
    Wenn «scan-urinet» lädt den Scan «stapel-ohne-trennung» im Profil «stapel» hoch
    Und der Worker den Scan-Eingang beobachtet
    Und der Worker nach 30 Sekunden erneut abruft
    Dann ist der Scan «stapel-ohne-trennung» im Mandanten «urinet» als Profil «stapel» gespeichert
    Und ist für den Scan «stapel-ohne-trennung» ein Analyseauftrag im Mandanten «urinet» eingereiht
    Und ist für den Scan «stapel-ohne-trennung» im Mandanten «urinet» noch kein Einzeldokument angelegt

  @req-2.4 @req-2.5
  Szenariogrundriss: SFTP-Scan wird passend zum Profil analysiert und erfasst
    Angenommen der Scan-Worker ist bereit
    Wenn «scan-urinet» lädt einen mehrseitigen Scan «rundlauf» im Profil «<profil>» hoch
    Und der Worker den Scan-Eingang beobachtet
    Und der Worker nach 30 Sekunden erneut abruft
    Und die Analyse und die eingereihte Trennung für «rundlauf» ausgeführt werden
    Dann entstehen für «rundlauf» im Profil «<profil>» genau <anzahl> Dokumente mit Scan-Herkunft

    Beispiele:
      | profil  | anzahl |
      | stapel  | 3      |
      | einzeln | 1      |
      | glas    | 1      |

  @req-2.6
  Szenario: Eine ungültige PDF wird verschoben und der Fehleralarm vorgemerkt
    Angenommen der Scan-Worker ist bereit
    Wenn «scan-urinet» lädt eine ungültige PDF «defekt» im Profil «einzeln» hoch
    Und der Worker den Scan-Eingang beobachtet
    Und der Worker nach 30 Sekunden erneut abruft
    Dann liegt der ungültige Scan «defekt» im Fehlerordner und der Alarm ist vorgemerkt

  @req-2.7
  Szenario: Ein bereits erfasster Scan wird als Dublette protokolliert
    Angenommen der Scan-Worker ist bereit
    Wenn «scan-urinet» lädt den Scan «original» im Profil «stapel» hoch
    Und der Worker den Scan-Eingang beobachtet
    Und der Worker nach 30 Sekunden erneut abruft
    Und «scan-urinet» lädt denselben Scan «original» erneut als «kopie» im Profil «glas» hoch
    Und der Worker den Scan-Eingang beobachtet
    Und der Worker nach 30 Sekunden erneut abruft
    Dann ist der Scan «kopie.pdf» aus dem Eingang entfernt
    Und ist der Scan «kopie» als Dublette protokolliert

  @req-2.8
  Szenario: Die konfigurierte SFTP-Zuordnung trennt zwei Mandanten
    Angenommen der Scan-Worker ist bereit
    Wenn «scan-urinet» lädt den Scan «mandantenprobe» im Profil «stapel» hoch
    Und sich «scan-vhf-gsk» mit seinem Schlüssel anmeldet
    Und «scan-vhf-gsk» lädt denselben Scan «mandantenprobe» erneut als «mandantenprobe» im Profil «stapel» hoch
    Und der Worker den Scan-Eingang beobachtet
    Und der Worker nach 30 Sekunden erneut abruft
    Dann ist der Scan «mandantenprobe» im Mandanten «urinet» abgelegt
    Und ist der Scan «mandantenprobe» im Mandanten «vhf-gsk» abgelegt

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
