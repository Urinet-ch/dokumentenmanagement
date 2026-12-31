# language: de
@spec-09
Funktionalität: Vollständigkeitsbericht im Chat
  Alle Dokumente und Gründe in diesen Szenarien sind synthetisch.

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-12.2
  Szenario: Neue Folgen beginnen ab dem Stichtag, alte Lücken bleiben aus
    Angenommen im Mandanten «urinet» liegen diese weiteren Dokumente für die Lückenprüfung:
      | art                | vertraulichkeit | datum      | geschaeftsjahr | belegnummer | status     | bestaetigt |
      | OFFERTE            | NORMAL          | 2026-12-30 | 2026           | O-2026-001  | ARCHIVIERT | ja         |
      | OFFERTE            | NORMAL          | 2026-12-31 | 2026           | O-2026-003  | ARCHIVIERT | ja         |
      | OFFERTE            | NORMAL          | 2027-01-02 | 2027           | O-2027-001  | ARCHIVIERT | ja         |
      | OFFERTE            | NORMAL          | 2027-01-03 | 2027           | O-2027-003  | ARCHIVIERT | ja         |
      | LIEFERANTENBELEG   | NORMAL          | 2026-12-30 | 2026           | F0001       | ARCHIVIERT | ja         |
      | LIEFERANTENBELEG   | NORMAL          | 2026-12-31 | 2026           | F0003       | ARCHIVIERT | ja         |
      | LIEFERANTENBELEG   | NORMAL          | 2027-01-01 | 2027           | F0010       | ARCHIVIERT | ja         |
      | LIEFERANTENBELEG   | NORMAL          | 2027-01-02 | 2027           | F0014       | ARCHIVIERT | ja         |
      | LIEFERANTENBELEG   | NORMAL          | 2026-12-20 | 2026           | F0011       | ARCHIVIERT | ja         |
      | LIEFERANTENBELEG   | NORMAL          |            | 2027           | F0012       | ARCHIVIERT | ja         |
    Wenn «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2026» abfragt
    Dann erscheint bei der Art «OFFERTE» keine Lücke
    Und erscheint bei der Art «LIEFERANTENBELEG» keine Lücke
    Wenn «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2027» abfragt
    Dann fehlt bei der Art «OFFERTE» nur die Nummer «O-2027-002»
    Und fehlt bei der Art «LIEFERANTENBELEG» nur die Nummer «F0013»

  @req-12.2
  Szenario: Ohne Lieferantenbeleg ab dem Stichtag meldet die Folge nichts
    Angenommen im Mandanten «urinet» liegen diese weiteren Dokumente für die Lückenprüfung:
      | art                | vertraulichkeit | datum      | geschaeftsjahr | belegnummer | status     | bestaetigt |
      | LIEFERANTENBELEG   | NORMAL          | 2026-12-30 | 2026           | F0001       | ARCHIVIERT | ja         |
      | LIEFERANTENBELEG   | NORMAL          | 2026-12-31 | 2026           | F0003       | ARCHIVIERT | ja         |
      | LIEFERANTENBELEG   | NORMAL          |            | 2027           | F0005       | ARCHIVIERT | ja         |
    Wenn «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2027» abfragt
    Dann erscheint bei der Art «LIEFERANTENBELEG» keine Lücke

  @req-12.1 @req-12.7
  Szenario: Lücken und offene Bestandsprüfungen stehen im selben Bericht
    Angenommen im Mandanten «urinet» liegen bestätigte Ausgangsrechnungen mit den Belegnummern «2003-001, 2003-003»
    Und im Mandanten «urinet» liegen bestätigte Lohnabrechnungen der Person «Synthetische Person» für die Monate «2003-01, 2003-03»
    Wenn «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Und eine offene Quelle, ein Dokument im Eingangskorb und ein angehaltener Stapel hinzukommen
    Und «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Dann zeigt der Bericht die Rechnungslücke «2003-002» und alle drei offenen Bestandsprüfungen
    Und enthalten JSON und PDF keine synthetischen Dokumentinhalte oder Gruppennamen
    Wenn die Quelle läuft und Dokument und Stapel erledigt sind
    Und «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Dann sind die drei Bestandszähler wieder auf dem vorherigen Stand

  @req-16.8
  Szenario: Belege 2026 bleiben trotz Eingang 2027 im Vollständigkeitsbericht 2026
    Angenommen im Mandanten «urinet» liegen diese weiteren Dokumente für die Lückenprüfung:
      | art                | vertraulichkeit | datum      | belegnummer | status     | bestaetigt |
      | AUSGANGSRECHNUNG   | NORMAL          | 2026-01-15 | 2026-001    | ARCHIVIERT | ja         |
      | AUSGANGSRECHNUNG   | NORMAL          | 2026-01-16 | 2026-003    | ARCHIVIERT | ja         |
    Und die Belege der Vollständigkeitsprüfung gingen am "2027-01-05T00:30:00Z" ein
    Wenn «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2026» abfragt
    Dann fehlen bei den Ausgangsrechnungen die Nummern «2026-002»

  @req-12.4
  Szenariogrundriss: Der Bericht ist nur mit dem Leserecht für den Lückenbericht verfügbar
    Wenn «<benutzer>» den Vollständigkeitsbericht für das Geschäftsjahr 2003 über die API abfragt
    Dann antwortet der Vollständigkeitsbericht mit HTTP <status>

    Beispiele:
      | benutzer                     | status |
      | inhaber-urinet               | 200    |
      | treuhaender-urinet           | 200    |
      | geschaeftsstelle-vhf-gsk     | 200    |
      | mitarbeiter-urinet           | 403    |

  @req-12.3 @req-12.6
  Szenario: Chat und API zeigen dieselbe begründete und zurückgezogene Lücke
    Angenommen im Mandanten «urinet» liegen bestätigte Ausgangsrechnungen mit den Belegnummern «2003-001, 2003-003»
    Wenn «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Und der Inhaber die Rechnungslücke «2003-002» mit «Synthetischer Grund» begründet
    Und «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Dann enthält der Chat denselben Bericht wie die API und die Rechnungslücke «2003-002» ist mit «Synthetischer Grund» begründet
    Und können die übrigen Rollen die Begründung weder ändern noch zurückziehen
    Und gilt eine begründete Lücke bei erfüllten übrigen Prüfungen als vollständig
    Wenn der Inhaber die Begründung der Rechnungslücke zurückzieht
    Und «inhaber-urinet» im Chat die Vollständigkeit für das Geschäftsjahr «2003» abfragt
    Dann ist die Rechnungslücke «2003-002» im Chat wieder offen
    Und sind Begründen und Zurückziehen ohne Text protokolliert
