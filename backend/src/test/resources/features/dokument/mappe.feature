# language: de
@spec-01 @infra-steuermappe-testsetup
Funktionalität: Jahresfreigabe für gespeicherte Mappenquellen

  @req-2.32 @jahresfreigabe-testidentitaeten @infra-jahresfreigabe-testidentitaeten
  @infra-steuermappe-freigabe-test
  Szenario: Eine bestätigte Mappenquelle ist nach dem Widerruf nicht mehr sichtbar
    Angenommen eine fertige PDF-Mappe für das isolierte Testjahr existiert
    Und der Mandant ist für die Mappenprüfung privat konfiguriert
    Und die bestätigte Mappenquelle ist nur noch einem anderen freigegebenen Jahr zugeordnet
    Und der Treuhänder kann Status und Download der fertigen Mappe nutzen
    Wenn der Inhaber die Freigabe des anderen Jahres widerruft
    Und der Treuhänder die fertige Mappe herunterzuladen versucht
    Dann wird die Mappe für den Treuhänder ohne PDF verweigert
    Und beide Statusabfragen verweigern dem Treuhänder die Mappe ohne Kennzahlen
    Wenn der Inhaber die fertige Mappe herunterlädt
    Dann erhält der Inhaber die Mappe mit der Quelle
