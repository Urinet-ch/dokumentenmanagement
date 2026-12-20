# language: de
@spec-01 @kbprivatablauf @infra-jahresfreigabe-privat-export
Funktionalität: Privater Mandant mit unverändertem Seed

  Szenario: Alle privaten Arten werden geprüft und archivierte Unterlagen gefunden und markiert
    Angenommen der Privatmandant mit dem unveränderten Seed ist angelegt
    Wenn die privaten Arten mit ihren Pflichtfeldern bestätigt werden:
      | art            | datum_pflicht | vertraulichkeit | aufbewahren_bis |
      | LOHNAUSWEIS    | ja            | PERSONAL        | 2036-12-31      |
      | BANKAUSZUG     | ja            | INTERN          | 2036-12-31      |
      | WERTSCHRIFTEN  | ja            | INTERN          | 2036-12-31      |
      | VERSICHERUNG   | nein          | INTERN          | 2036-12-31      |
      | STEUERN        | nein          | INTERN          | 2036-12-31      |
      | GESUNDHEIT     | nein          | PERSONAL        | 2036-12-31      |
      | SPENDE         | nein          | INTERN          | 2036-12-31      |
      | LIEGENSCHAFT   | nein          | INTERN          | 2036-12-31      |
      | VERTRAG        | nein          | PERSONAL        | unbefristet     |
      | QUITTUNG       | nein          | INTERN          | 2036-12-31      |
      | KORRESPONDENZ  | nein          | INTERN          | unbefristet     |
    Dann sind die privaten Dokumente mit den Werten des Seeds archiviert
    Und der private Bankauszug ist über die Suche auffindbar
    Und eine bestätigte private Steuermarkierung erscheint in der Übersicht
