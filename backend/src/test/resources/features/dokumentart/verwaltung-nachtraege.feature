# language: de
@spec-01
Funktionalität: Bereinigung und Verweise auf Dokumentarten

  @req-9.4
  Szenario: Aufräumen reaktiviert eine Seed-Art auch im aktuellen Konfigurationsabbild
    Wenn «inhaber-urinet» die Dokumentart «OFFERTE» ändert:
      """
      {"aktiv": false}
      """
    Dann antwortet die Dokumentart-Verwaltung mit Status 200
    Und ist die Art «OFFERTE» in der aktuellen Konfiguration von «urinet» inaktiv
    Wenn die Dokumentart-Testdaten aufgeräumt werden
    Dann ist die Art «OFFERTE» in der aktuellen Konfiguration von «urinet» aktiv

  @req-9.4
  Szenariogrundriss: Eine referenzierte Dokumentart kann nicht gelöscht werden
    Angenommen «inhaber-urinet» eine Dokumentart anlegt:
      """
      {"code": "PROBE_DA_VERWEIS", "name": "Probe", "vertraulichkeit": "NORMAL", "gesetzlichePflicht": false}
      """
    Und für die Dokumentart «PROBE_DA_VERWEIS» besteht ein synthetischer <verweis>
    Wenn «inhaber-urinet» die Dokumentart «PROBE_DA_VERWEIS» löscht
    Dann antwortet die Dokumentart-Verwaltung mit Status 409 und Fehlercode «DOKUMENTART_IN_GEBRAUCH»

    Beispiele:
      | verweis          |
      | Alias            |
      | Dateinamenregel  |

  @req-9.4
  Szenario: Ein Alias im anderen Mandanten verhindert das Löschen nicht
    Angenommen «inhaber-urinet» eine Dokumentart anlegt:
      """
      {"code": "PROBE_DA_GETRENNT", "name": "Probe", "vertraulichkeit": "NORMAL", "gesetzlichePflicht": false}
      """
    Und «inhaber-vhf-gsk» eine Dokumentart anlegt:
      """
      {"code": "PROBE_DA_GETRENNT", "name": "Probe", "vertraulichkeit": "NORMAL", "gesetzlichePflicht": false}
      """
    Und für die Dokumentart «PROBE_DA_GETRENNT» besteht ein synthetischer Alias
    Wenn «inhaber-vhf-gsk» die Dokumentart «PROBE_DA_GETRENNT» löscht
    Dann antwortet die Dokumentart-Verwaltung mit Status 204
