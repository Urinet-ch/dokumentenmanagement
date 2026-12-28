# language: de
@spec-09
Funktionalität: Seitenanalyse im Stapel
  Die Analyse erkennt Trennblätter und schützt QR-Inhalt vor dem Entfernen leerer Seiten.

  @req-3.1
  Szenario: Ein gedrehtes Trennblatt wird erkannt
    Angenommen ein synthetisches Trennblatt ist um 90 Grad gedreht
    Wenn die Seitenanalyse den Stapel auswertet
    Dann wird Seite 1 als TRENN mit dem Trennblattcode erkannt

  @req-3.2
  Szenario: Die Seitenanalyse ordnet Code-Seiten anhand des Seiteninhalts ein
    Angenommen ein synthetischer Seitenstapel mit Code-Seite und Inhaltsseite vorliegt
    Wenn die Seitenanalyse den Stapel auswertet
    Dann wird die Code-Seite als Inhalt protokolliert und das generierte Trennblatt bleibt erkannt

  @req-3.1 @req-4.1
  Szenario: Ein kleiner Swiss-QR-Code bleibt Inhalt unter der Leerschwelle
    Angenommen ein synthetischer Swiss-QR-Code liegt auf einer sonst weissen Seite
    Wenn die Leerseitenanalyse mit der Schwelle "0.005" ausgeführt wird
    Dann wird die Seite trotz eines Tintenanteils unter der Schwelle als Inhalt behandelt

  @req-4.2 @infra-konfigurationsgrenzen-testsetup
  Szenario: Die Leerschwelle lässt sich je Mandant einstellen
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Angenommen die Leerschwellen beider Mandanten sind gemerkt
    Wenn der Inhaber von «urinet» die Leerschwelle auf "0.125" Prozent setzt
    Dann gilt die neue Leerschwelle nur für diesen Mandanten
