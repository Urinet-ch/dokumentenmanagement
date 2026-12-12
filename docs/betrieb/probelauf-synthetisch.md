# Synthetischer Probelauf: Anleitung

Diese Anleitung bereitet Aufgabe 29.10 (Spec 09, Requirements 2.9 und 16.1) vor.
Der Probelauf findet ausschliesslich in einem frischen Testmandanten auf Stufe A
mit synthetischen Testseiten statt. Er ist nie in der Produktion auszuführen.
Der lokale Werkzeuge- und Testlauf ist eine Generalprobe, kein Betriebsnachweis.

## 1. Lokale Werkzeuge prüfen

Im Repository-Hauptverzeichnis ausführen. Die Ausgabe bleibt ausserhalb des
Repositorys und der Golden-Wurzel. Einen bereits belegten Ausgabeordner nicht
überschreiben; stattdessen einen neuen Pfad wählen.

```sh
python3 -m venv "$HOME/urinet-archiv-probelauf-venv"
"$HOME/urinet-archiv-probelauf-venv/bin/pip" install -r tools/probelauf/requirements.txt
"$HOME/urinet-archiv-probelauf-venv/bin/python" -m pytest -q tools/probelauf/tests
"$HOME/urinet-archiv-probelauf-venv/bin/python" -m tools.probelauf.generator --out "$HOME/urinet-archiv-probelauf"
```

Die Ausgabe enthält `probestapel.pdf` (20 Blätter, 40 Seiten),
`speicherprobe-100-seiten.pdf` und `erwartung.json`. Die Erwartungsdatei nennt
7 Dokumente und die Soll-Seitenbereiche. Die 5 beidseitigen Trennblätter
umfassen 2 mit der aktiven Art `QUITTUNG`; dazu kommt ein beidseitiges
Ordner-Deckblatt. Nur die für den Lauf benötigten synthetischen Seiten werden
verwendet.

Für den lokalen Teststack aus der README die Szenarien gezielt ausführen:

```sh
mvn -B -ntp -f backend/pom.xml test \
  -Dtest=LokaleSzenarienIT \
  -Dquarkus.http.test-port="${QUARKUS_HTTP_TEST_PORT:?QUARKUS_HTTP_TEST_PORT muss gesetzt sein}" \
  -Dquarkus.quinoa=false \
  -Dcucumber.glue=ch.urinet.archiv \
  '-Dcucumber.features=classpath:features/produktivimport/stapel-trennung.feature,classpath:features/produktivimport/stapel-vorschau.feature' \
  -Dcucumber.filter.tags=@spec-09
```

Das startet lokale Dev Services mit synthetischen Testmandanten. Es prüft die
vorhandenen Backend-Szenarien, ersetzt aber weder den Import der generierten
20-Blatt-Datei noch einen Scan auf Stufe A. Der Testport kommt aus der lokalen
Shell-Konfiguration; keine Betriebsadresse oder Zugangsdaten in Befehle,
Ausgaben oder Bericht übernehmen.

## 2a. Scannerprofile einrichten (Aufgabe 28.6)

Am Scanner die drei Profile gemäss Aufgabe 28.6 einrichten. Adressen,
Gerätekennungen und Zugangsdaten bleiben in der Geräte- bzw. Betriebs-
konfiguration und gehören nicht in dieses Repo oder den Abnahmebericht.

| Profil | Zielordner | Einstellungen |
| --- | --- | --- |
| «Archiv Stapel» | `/stapel` | Duplex, lange Kante, Farbe, 300 dpi, mehrseitiges PDF |
| «Archiv Einzeln» | `/einzeln` | Einzeldokument, einseitig, Farbe, 300 dpi |
| «Archiv Glas» | `/glas` | Vorlagenglas, einseitig |

Beim Gerät ausserdem «Hintergrundfarbe entfernen» ausschalten und den
Dateinamen so einstellen, dass er keinen Dokumentinhalt enthält. Für alle
Profile den eingerichteten SFTP-Zielweg verwenden. Die Weboberfläche des
Scanners und ihre Zugangsdaten nicht in Befehle, Logs oder Bericht kopieren.

## 2. Stage-A-Testmandant und Trennblätter vorbereiten

1. Im freigegebenen Stage-A-Testsystem einen frischen, dedizierten Testmandanten
   verwenden. Im Testmandanten die aktive Dokumentart `QUITTUNG` prüfen. Nur
   synthetische Seiten und Testdaten verwenden.
2. Über die Trennblatt-Seite der Web-App beidseitige Originalblätter ohne Art,
   mit Art `QUITTUNG` sowie das Ordner-Deckblatt für den Teststapel erzeugen.
   Die Originale aus Aufgabe 27.5 auf farbigem Papier beidseitig drucken. Keine
   nachgebildeten QR-Blätter aus `probestapel.pdf` für den Stage-A-Scan
   verwenden.
3. `probestapel.pdf` auf A4, beidseitig und ohne Skalierung drucken. Das sind
   20 physische Blätter bzw. 40 Seiten. An den in `erwartung.json` markierten
   Seitenpositionen die nachgebildeten Trenn- und Deckblattpaare durch die
   passenden Originalblätter ersetzen.
4. Den zusammengestellten Stapel ausschliesslich im Profil «Archiv Stapel»
   scannen. Keine Zusatzseiten einlegen. Seite 8 ist absichtlich knapp leer.
   Profileinzeltests, falls nötig, nur mit einer separaten synthetischen Seite
   und nicht mit diesem Stapel durchführen.
5. Solange der Stapel in der Web-App noch `GETRENNT` ist, dessen Stapelprotokoll
   als JSON herunterladen und unter
   `$HOME/urinet-archiv-probelauf/stapelprotokoll.json` speichern. Erst danach
   im Eingangskorb entscheiden. Keine Sitzungstoken oder Anmeldedaten in
   Befehle oder Dateien kopieren.
6. Das Protokoll mit der Erwartung vergleichen:

   ```sh
   "$HOME/urinet-archiv-probelauf-venv/bin/python" -m tools.probelauf.vergleichen \
     "$HOME/urinet-archiv-probelauf/erwartung.json" \
     "$HOME/urinet-archiv-probelauf/stapelprotokoll.json"
   ```

   Exit-Code `0` bedeutet, dass das gelieferte Protokoll die geprüften
   Stapeldaten erfüllt; `1` bedeutet Abweichungen oder ein unvollständiges
   Protokoll; `2` bedeutet, dass eine Eingabe nicht gelesen oder geprüft werden
   konnte.
7. Im Eingangskorb alle 7 Dokumente einzeln prüfen. Seitenbereiche, Art-Vorschlag
   und Ordner-Hinweis müssen `erwartung.json` entsprechen. Die beiden Einträge
   der synthetischen Dublettengruppe müssen getrennte Dokumente bleiben; das
   Archiv darf sie nicht selbständig verwerfen.

## 3. Speichermessung nach Requirement 2.9

Die Messung ist Teil der späteren Abnahme, nicht Teil dieser lokalen
Generalprobe. Die 100-seitige Datei wird hier nicht analysiert und es wird kein
Speicherwert behauptet. Für die spätere Messung die synthetische
`speicherprobe-100-seiten.pdf` im Testmandanten seitenweise analysieren lassen,
den maximalen Speicherverbrauch mit dem freigegebenen Messwerkzeug aufnehmen
und gegen das für die API geltende Budget prüfen. Im Bericht nur Messwert,
Messwerkzeug und Messort generisch angeben; keine Betriebskennungen oder
Zugangsdaten festhalten.

## 4. Scanzeit (Aufgabe 28.6, separat)

Falls die Scanzeit erneut gemessen wird, ist dies ein eigener Messlauf und
kein Teil der 20-Blatt-Abnahme. Die `speicherprobe-100-seiten.pdf` auf A4
beidseitig und ohne Skalierung drucken (50 physische Blätter), ohne
Trennblätter im Profil «Archiv Stapel» scannen und die Zeit vom Start des
Scanauftrags bis zum vollständig übertragenen Stapel notieren. Keine
Hochrechnung anstelle einer Messung verwenden; ausschliesslich synthetische
Seiten verwenden.

## 5. Gate-Checkliste und Ergebnis

Das Gate «Probelauf» ist bestanden, wenn alle folgenden Punkte für den
Stage-A-Lauf erfüllt und im Abnahmebericht belegt sind:

- [ ] Genau 20 physische Blätter bzw. 40 Seiten; 5 Trennblattpaare, davon 2
      mit `QUITTUNG`, und 1 Ordner-Deckblatt erkannt.
- [ ] Alle 7 Dokumente und ihre Seitenbereiche stimmen mit `erwartung.json`
      und dem Stapelprotokoll überein.
- [ ] Die Bilanz stimmt: 40 gescannt, 14 übernommen, 26 verworfen; Kategorien
      14 Inhalt, 10 Trenn-, 2 Ordner- und 14 Leerseiten.
- [ ] Seite 8 ist als knapp leer gemeldet. Weitere knapp-leere Seiten liegen
      ausschliesslich auf erwarteten Leerseiten und sind im Bericht vermerkt.
- [ ] Sichtprüfung von Art-Vorschlägen und Ordner-Hinweisen aller 7 Dokumente
      stimmt; die Beispieldubletten bleiben getrennt.
- [ ] Abweichungen sind behoben und der Lauf wurde wiederholt oder das Gate ist
      ausdrücklich als nicht bestanden dokumentiert.

Eine bestandene Werkzeug- oder Testfixture-Prüfung allein erfüllt das Gate
nicht. Den Bericht `docs/abnahme/09-probelauf.md` erst nach dem tatsächlichen
Stage-A-Lauf ergänzen. Dort nur synthetische Ergebnisse und generische
Messangaben festhalten. Keine echten Beleginhalte, Personendaten,
Betriebsadressen, Schlüssel, Token, Hostnamen oder andere Zugangsdaten
übernehmen.

Speichermessung nach Requirement 2.9 und optionale Scanzeitmessung nach
Aufgabe 28.6 separat im Bericht dokumentieren; sie ersetzen den Probelauf
nicht.
