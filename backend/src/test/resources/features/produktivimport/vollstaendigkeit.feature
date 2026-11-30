# language: de
@spec-09
Funktionalität: Vollständigkeitsbericht im Chat
  Der Nachweis zu 12.1, 12.3 und 12.7 ist teilweise: Die übrigen Bestandsprüfungen, Rechte und Ausgabeformate
  werden gesondert geprüft. Alle Dokumente und Gründe in diesem Szenario sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-12.6 @teilnachweis-12.1 @teilnachweis-12.3 @teilnachweis-12.7
  Szenario: Chat und API zeigen dieselbe begründete und zurückgezogene Lücke
    Angenommen im Mandanten «urinet» liegen bestätigte Ausgangsrechnungen mit den Belegnummern «2003-001, 2003-003»
    Wenn «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Und der Inhaber die Rechnungslücke «2003-002» mit «Synthetischer Grund» begründet
    Und «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Dann enthält der Chat denselben Bericht wie die API und die Rechnungslücke «2003-002» ist mit «Synthetischer Grund» begründet
    Wenn der Inhaber die Begründung der Rechnungslücke zurückzieht
    Und «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Dann ist die Rechnungslücke «2003-002» im Chat wieder offen
