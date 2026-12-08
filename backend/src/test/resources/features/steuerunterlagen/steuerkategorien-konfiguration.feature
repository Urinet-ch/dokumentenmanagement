# language: de
@spec-11 @infra-steuermappe-testsetup
Funktionalität: Steuerkategorien je Mandant konfigurieren
  Steuerkategorien und der Steuerschalter werden ausschliesslich im versionierten Stand des Mandanten gepflegt.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-1.1 @req-1.2 @req-9.1
  Szenario: Steuerkategorien und Pflichtfelder bleiben auf den jeweiligen Mandanten beschränkt
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie ergänzt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 200
    Wenn «inhaber-urinet» die Steuerkonfiguration erneut exportiert
    Dann enthält der Export die Steuerkategorie «TEST_STEUER_AUFWAND» mit Pflichtfeldern
    Wenn «inhaber-vhf-gsk» die Steuerkonfiguration exportiert
    Dann enthält der Export die Steuerkategorie «TEST_STEUER_AUFWAND» nicht

  @req-1.3
  Szenario: Eine entfernte Kategorie bleibt in ihrer Konfigurationsversion nachvollziehbar
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie ergänzt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Wenn «inhaber-urinet» die Steuerkonfiguration erneut exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie entfernt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 200
    Und die frühere Konfigurationsversion enthält weiterhin die Steuerkategorie «TEST_STEUER_AUFWAND»
    Wenn «inhaber-urinet» die Steuerkonfiguration erneut exportiert
    Dann enthält der Export die Steuerkategorie «TEST_STEUER_AUFWAND» nicht

  @req-1.3
  Szenario: Eine Kategorie mit Markierungen bleibt nach dem Entfernen deaktiviert erhalten
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie ergänzt
    Und in der Steuerkonfiguration wird der Steuerschalter aktiviert
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 200
    Wenn ein archiviertes Testdokument eine Markierung für die Testkategorie erhält
    Und «inhaber-urinet» die Steuerkonfiguration erneut exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie entfernt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 200
    Wenn «inhaber-urinet» die Steuerkonfiguration erneut exportiert
    Dann bleibt die entfernte Testkategorie deaktiviert erhalten

  @req-1.3
  Szenario: Das Entfernen und ungeschützte Neuanlegen hebt den Schutz einer Kategorie nicht auf
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine gesperrte Testkategorie ergänzt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 200
    Wenn «inhaber-urinet» die Steuerkonfiguration erneut exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie entfernt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 200
    Wenn «inhaber-urinet» die Steuerkonfiguration erneut exportiert
    Und eine entfernte Testkategorie ohne Schutz erneut ergänzt wird
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 422

  @req-1.6
  Szenario: Der Steuerschalter lässt sich mit einer aktiven Kategorie unabhängig von Finanzfunktionen setzen
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie ergänzt
    Und in der Steuerkonfiguration wird der Steuerschalter aktiviert
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 200
    Und ist der Steuerschalter im Mandantenstand aktiviert

  @req-1.6
  Szenario: Der Steuerschalter lässt sich ohne aktive Kategorie nicht aktivieren
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie ergänzt
    Und in der Steuerkonfiguration werden alle Kategorien inaktiv gesetzt und der Schalter aktiviert
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 422

  @req-1.2
  Szenario: Eine private Kategorie ist im Firmenmandanten unzulässig
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie mit privatem Bereich ergänzt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 422

  @req-1.2
  Szenario: Eine Kategorie ohne Mindest-Vertraulichkeit ist unzulässig
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine Testkategorie ohne Mindest-Vertraulichkeit ergänzt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 422

  @req-1.2
  Szenario: Eine geschützte Kategorie bleibt bis zur Umsetzung des Schutzes gesperrt
    Wenn «inhaber-urinet» die Steuerkonfiguration exportiert
    Und in der Steuerkonfiguration wird eine gesperrte Testkategorie ergänzt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 200
    Wenn «inhaber-urinet» die Steuerkonfiguration erneut exportiert
    Und in der Steuerkonfiguration wird der Schutz einer besonders schützenswerten Kategorie entfernt
    Und «inhaber-urinet» spielt die geänderte Steuerkonfiguration ein
    Dann antwortet die Steuerkonfiguration mit Status 422
