# language: de
@spec-16 @infra-zugang-testdaten
Funktionalität: Zugangseinstellung «nur Tailnet»
  Die globale Zugangseinstellung gilt für alle Mandanten und wird über die Verwaltung gesteuert.

  @req-6.1
  Szenario: Eine Rolle ohne Inhaberrecht ändert die Einstellung nicht
    Wenn «mitarbeiter-urinet» die Zugangseinstellung ändert
    Dann ist die Zugangsantwort HTTP 403 mit Fehlercode «NICHT_ERLAUBT»
    Wenn «inhaber-urinet» die Zugangseinstellung abfragt
    Dann ist der Zugangszustand «nurTailnet» «false» und «ausnahmeWebseiten» «true»

  @req-6.1
  Szenario: Ein Inhaber eines anderen Mandanten ändert die Einstellung nicht
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Und der Stand des Zugriffsprotokolls von «vhf-gsk» ist gemerkt
    Wenn «inhaber-vhf-gsk» die Zugangseinstellung ändert
    Dann ist die Zugangsantwort HTTP 403 mit Fehlercode «NICHT_ERLAUBT»
    Und das Zugriffsprotokoll von «vhf-gsk» hat genau einen neuen Eintrag:
      | benutzer        | rolle   | aktion     | dokument | ip        | grund | fehlercode   |
      | inhaber-vhf-gsk | INHABER | VERWEIGERT |          | 127.0.0.1 | A14   | NICHT_ERLAUBT |

  @req-6.2
  Szenario: Eine Änderung ohne frische Passkey-Anmeldung bleibt aus
    Wenn «inhaber-urinet» den Zugang ohne Passkey einschaltet
    Dann ist die Zugangsantwort HTTP 403 mit Fehlercode «ZWEITER_FAKTOR_NOETIG»
    Wenn «inhaber-urinet» die Zugangseinstellung abfragt
    Dann ist der Zugangszustand «nurTailnet» «false» und «ausnahmeWebseiten» «true»

  @req-6.2
  Szenario: Ausschalten verlangt ebenfalls eine frische Passkey-Anmeldung
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Wenn «inhaber-urinet» schaltet den Zugang ohne Passkey aus
    Dann ist die Zugangsantwort HTTP 403 mit Fehlercode «ZWEITER_FAKTOR_NOETIG»
    Wenn «inhaber-urinet» die Zugangseinstellung abfragt
    Dann ist der Zugangszustand «nurTailnet» «true» und «ausnahmeWebseiten» «true»

  @req-6.2
  Szenario: Auch die Webseiten-Ausnahme kann nicht ohne frische Passkey-Anmeldung geändert werden
    Wenn «inhaber-urinet» ändert die Webseiten-Ausnahme ohne Passkey
    Dann ist die Zugangsantwort HTTP 403 mit Fehlercode «ZWEITER_FAKTOR_NOETIG»
    Wenn «inhaber-urinet» die Zugangseinstellung abfragt
    Dann ist der Zugangszustand «nurTailnet» «false» und «ausnahmeWebseiten» «true»

  @req-6.6
  Szenario: Einschalten ohne ausdrückliche Bestätigung ändert die Einstellung nicht
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet ohne Bestätigung einschaltet
    Dann ist die Zugangsantwort HTTP 400 mit Fehlercode «ANFRAGE_UNGUELTIG»
    Wenn «inhaber-urinet» die Zugangseinstellung abfragt
    Dann ist der Zugangszustand «nurTailnet» «false» und «ausnahmeWebseiten» «true»

  @req-4.1 @req-4.3 @req-5.1 @req-5.3 @req-6.3 @req-8.1 @req-8.2 @req-8.3
  Szenario: Das Tailnet-Merkmal steuert den Zugang unabhängig vom Standort
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Dann ist der Zugangszustand «nurTailnet» «true» und «ausnahmeWebseiten» «true»
    Wenn «inhaber-urinet» die API ohne Tailnet-Merkmal und mit Quelladressenkopf aufruft
    Dann ist die neutrale Sperrantwort HTTP 403
    Wenn «inhaber-urinet» die API über das Tailnet-Merkmal aufruft
    Dann ist die API-Antwort HTTP 200

  @req-6.3
  Szenario: Das Ausschalten aus dem eingeschalteten Zustand öffnet den Zugang wieder
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Wenn «inhaber-urinet» die API ohne Tailnet-Merkmal und mit Quelladressenkopf aufruft
    Dann ist die neutrale Sperrantwort HTTP 403
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet ausschaltet
    Wenn «inhaber-urinet» die Zugangseinstellung abfragt
    Dann ist der Zugangszustand «nurTailnet» «false» und «ausnahmeWebseiten» «true»
    Wenn «inhaber-urinet» die API ohne Tailnet-Merkmal und mit Quelladressenkopf aufruft
    Dann ist die API-Antwort HTTP 200

  @req-6.4 @req-6.5
  Szenario: Die Webseiten-Ausnahme kann beim Einschalten beibehalten oder aufgehoben werden
    Wenn «inhaber-urinet» den Zugang mit Passkey ohne Tailnet einschaltet
    Dann ist die Zugangsantwort HTTP 409 mit Fehlercode «ZUGANG_NICHT_TAILNET»
    Wenn «inhaber-urinet» die Zugangseinstellung abfragt
    Dann ist der Zugangszustand «nurTailnet» «false» und «ausnahmeWebseiten» «true»
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Wenn «inhaber-urinet» die Webseiten-Schnittstelle ohne Tailnet aufruft
    Dann ist die Webseitenantwort nicht die neutrale Sperrantwort
    Wenn «inhaber-urinet» die Webseiten-Ausnahme über Tailnet aufhebt
    Wenn «inhaber-urinet» die Webseiten-Schnittstelle ohne Tailnet aufruft
    Dann ist die neutrale Sperrantwort HTTP 403

  @req-6.8
  Szenario: Der Liveness-Endpunkt bleibt erreichbar
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Wenn der Liveness-Endpunkt ohne Tailnet aufgerufen wird
    Dann ist die Liveness-Antwort HTTP 200

  @req-7.1
  Szenario: Eine erfolgreiche Anmeldung ausserhalb des Tailnets gewährt keinen App- oder API-Zugang
    Wenn «inhaber-urinet» den Zugang mit Passkey über Tailnet einschaltet
    Wenn «inhaber-urinet» die Web-App-Hülle ohne Tailnet-Merkmal aufruft
    Dann ist die neutrale Sperrantwort HTTP 403
    Wenn «inhaber-urinet» die API ohne Tailnet-Merkmal und mit Quelladressenkopf aufruft
    Dann ist die neutrale Sperrantwort HTTP 403
