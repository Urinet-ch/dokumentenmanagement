# Spike 27.4: SFTP mit dem Scanner

**Stand:** 30.11.2026. Lokaler Test im Heimnetz mit dem Prototyp aus 27.3, nur Testseiten.

**Ergebnis:** Der Scanner überträgt per SFTP an den Dienst `sftp`, wenn als einziges älteres Verfahren
`ssh-rsa` freigegeben wird. Schlüsseltausch, Verschlüsselung und MAC einigen sich auf Verfahren aus dem
Standardangebot. **E6 ist entschieden: SFTP** (Fabian, 30.11.2026). Der Rückfall über den E-Mail-Eingang wird
nicht umgesetzt; 28.11 entfällt.

**Aufgabe:** 27.4 (Req 0.2, 0.3, 0.4, 0.5). **Betroffen:** 28.2, 28.5, 28.6, 28.11, README des Dienstes `sftp`.

Modell, Adressen, Gerätekennung und Schlüssel des Scanners stehen bewusst nicht in diesem Bericht.

## Aufbau

- Prototyp `deploy/infomaniak/sftp` vom Stand `main` (27.3), lokal auf dem Mac im Heimnetz, Port 2222.
- Die Host-Schlüssel (Ed25519 und RSA 3072) wurden für den Spike lokal erzeugt; am Gerät ist der öffentliche
  RSA-Schlüssel als Server-Schlüssel hinterlegt.
- Das Schlüsselpaar des Geräts wurde am Gerät erzeugt (RSA 2048). Nur der öffentliche Teil liegt beim Dienst,
  als Zeile `scan-urinet ssh-rsa …`.
- Profil am Gerät: SFTP, Benutzer `scan-urinet`, Anmeldung mit öffentlichem Schlüssel, Zielordner `stapel`,
  Farbe 300 dpi, PDF mehrseitig.
- Die Firmware des Geräts bietet das Ziel «SFTP» je Scan-Profil an.
- Colima unter macOS konnte den Port nicht an die Adresse im Heimnetz binden. Der Prototyp lief deshalb für den
  Spike direkt mit Java 25 statt im Container. Auf das Ergebnis hat das keinen Einfluss.

## Verfahren

Angebot des Geräts (Log-Ereignis `verfahren` mit `"ergebnis":"keine Einigung"` beim ersten Versuch):

| Kategorie | Angebot des Geräts |
|---|---|
| Schlüsseltausch | `diffie-hellman-group-exchange-sha256`, `diffie-hellman-group14-sha1` |
| Server-Schlüssel | `ssh-rsa`, `ssh-dss` |
| Verschlüsselung | `aes128-ctr`, `aes192-ctr`, `aes256-ctr`, dazu CBC-Verfahren und `3des-cbc` |
| MAC | `hmac-sha2-256`, `hmac-sha2-256-96`, `hmac-sha1`, `hmac-sha1-96` |
| Kompression | `none`, `zlib`, `zlib@openssh.com` |

Ohne Freigabe scheitert die Einigung nur am Server-Schlüssel: Das Gerät kann RSA ausschliesslich mit SHA-1
signieren (`ssh-rsa`), der Dienst bietet standardmässig `ssh-ed25519`, `rsa-sha2-512` und `rsa-sha2-256`.

Mit `ARCHIV_SFTP_AELTERE_VERFAHREN=ssh-rsa` ausgehandelt:

| Kategorie | Ausgehandelt |
|---|---|
| Schlüsseltausch | `diffie-hellman-group-exchange-sha256` |
| Server-Schlüssel | `ssh-rsa` |
| Verschlüsselung | `aes128-ctr` |
| MAC | `hmac-sha2-256` |
| Anmeldung | öffentlicher Schlüssel, `ssh-rsa` |

Weitere ältere Verfahren (`ssh-dss`, `diffie-hellman-group14-sha1`, CBC, `hmac-sha1`) sind **nicht** nötig und
bleiben gesperrt.

**Bewertung `ssh-rsa`:** Die Signatur mit SHA-1 ist veraltet, aber für die Host- und Client-Authentisierung
ist keine praktische Fälschung bekannt, die hier ausnutzbar wäre (gezielte Kollision unter Zeitdruck während des
Schlüsseltauschs). Der Eingang ist zusätzlich auf die Adresse im Heimnetz beschränkt (E10). Die Freigabe gilt nur
für den Dienst `sftp` und wird im README des Dienstes begründet (Req 1.5).

## Ablauf beim Senden

Verbindungstest am Gerät («Test»): Anmeldung, dann nur `verzeichnis-lesen /stapel`.

Testscan (3 Seiten, Farbe 300 dpi):

| Schritt | Operation |
|---|---|
| 1 | Anmeldung mit Schlüssel |
| 2–3 | `verzeichnis-lesen /stapel` (zweimal) |
| 4 | `oeffnen-schreiben /stapel/BRW<geraete-kennung>_<laufnummer>.pdf` |
| 5 | Schliessen, Ereignis `datei` mit Grösse |

- **Dateiname:** `BRW<geraete-kennung>_<laufnummer>.pdf`. Die Gerätekennung ist fest, die Laufnummer zählt je
  Scan hoch. Der Name enthält nichts vom Inhalt (Req 0.3).
- **Schreiben unter dem Endnamen:** Das Gerät schreibt direkt unter dem endgültigen Namen. Es gibt kein
  temporäres Präfix, kein Umbenennen, kein Setzen von Attributen und kein Anlegen von Ordnern. Nötige
  SFTP-Operationen sind also nur Verzeichnis lesen, Datei öffnen und schreiben, Schliessen.
- **Datei:** PDF 1.4, Seitenbilder als JPEG (`DCTDecode`, `DeviceRGB`), 300 dpi, je Seite in mehrere schmale
  Bildstreifen aufgeteilt; 3 Seiten ergaben 571 KB.
- **Dauer:** rund 15 s vom Öffnen bis zum Schliessen der Datei, einschliesslich Scanzeit am Gerät.

## Nicht gemessen

- **50 Blatt:** Fabian misst die Dauer beim ersten Einsatz in der Produktion (28.6). Hochgerechnet aus dem
  Testscan sind es wenige Minuten.
- **Abbruch:** Ob bei einem Abbruch am Gerät eine Teildatei unter dem Endnamen liegen bleibt, ist nicht getestet.
  Weil das Gerät direkt unter dem Endnamen schreibt, muss der Eingang das annehmen (siehe 28.5).

## Folgen für die Aufgaben

- **28.2:** In der Deploy-Konfiguration nur `ARCHIV_SFTP_AELTERE_VERFAHREN=ssh-rsa`, mit Begründung im README.
  Der Host-Schlüssel des Betriebs muss einen RSA-Schlüssel enthalten (zusätzlich zu Ed25519).
- **28.5:** Eine Datei gilt erst als vollständig, wenn der Dienst das Schliessen ohne Fehler protokolliert hat.
  Bricht die Sitzung ab, bevor die Datei geschlossen ist, wird sie als unvollständig behandelt und nicht als
  Stapel übernommen. Der Worker nimmt keine Datei auf, die noch geschrieben wird.
- **28.6:** Am Gerät den RSA-Host-Schlüssel des Betriebs hinterlegen; die Dauer für 50 Blatt beim ersten Einsatz
  festhalten.
- **28.11:** entfällt (E6 = SFTP).
