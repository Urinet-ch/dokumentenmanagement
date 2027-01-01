# language: de
@spec-01
Funktionalität: Wiederholter vollständiger CRM-Import
  @req-13.6
  Szenario: Dieselbe CRM-Datei wird in getrennten Läufen ohne Änderungen erneut übernommen
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Wenn «inhaber-urinet» im Mandanten «urinet» diese Kontakt-CSV mit Schlüssel «00000000-0000-4000-8000-000000000221» hochlädt:
      """
      GGUID;Kontakt ist eine Organisation;Organisation;Name;Vorname;Ist gelöscht;Standard-E-Mail;Standard-Telefon 1
      CRM-WIEDERHOLUNG-001;true;Probe Wiederholung AG;;;false;;
      CRM-WIEDERHOLUNG-002;true;Zweite Wiederholungsfirma AG;;;false;;
      """
    Und «inhaber-urinet» für den Lauf die Kontakt-Zuordnung «21.CRM» bestätigt
    Und der Worker alle fälligen Aufträge bearbeitet
    Und «inhaber-urinet» den Lauf abfragt
    Dann zeigt die Vorschau 2 neu, 0 geändert, 0 unverändert, 0 mögliche Dubletten, 0 fehlerhaft und 0 übersprungen
    Wenn «inhaber-urinet» den Lauf übernimmt
    Und der Worker alle fälligen Aufträge bearbeitet
    Und «inhaber-urinet» den Lauf abfragt
    Dann ist der Lauf von «inhaber-urinet» übernommen mit 2 angelegt, 0 aktualisiert, 0 ausgelassen und 0 gekennzeichnet
    Und gibt es im Mandanten «urinet» 1 Kontakte mit dem Namen «Probe Wiederholung AG» aus dem CSV-Import
    Und gibt es im Mandanten «urinet» 1 Kontakte mit dem Namen «Zweite Wiederholungsfirma AG» aus dem CSV-Import
    Wenn «inhaber-urinet» im Mandanten «urinet» diese Kontakt-CSV mit Schlüssel «00000000-0000-4000-8000-000000000222» hochlädt:
      """
      GGUID;Kontakt ist eine Organisation;Organisation;Name;Vorname;Ist gelöscht;Standard-E-Mail;Standard-Telefon 1
      CRM-WIEDERHOLUNG-001;true;Probe Wiederholung AG;;;false;;
      CRM-WIEDERHOLUNG-002;true;Zweite Wiederholungsfirma AG;;;false;;
      """
    Dann sind die letzten beiden CRM-CSV-Uploads verschiedene Läufe
    Und der Worker alle fälligen Aufträge bearbeitet
    Und «inhaber-urinet» den Lauf abfragt
    Dann zeigt die Vorschau 0 neu, 0 geändert, 2 unverändert, 0 mögliche Dubletten, 0 fehlerhaft und 0 übersprungen
    Wenn «inhaber-urinet» den Lauf übernimmt
    Und der Worker alle fälligen Aufträge bearbeitet
    Und «inhaber-urinet» den Lauf abfragt
    Dann ist der Lauf von «inhaber-urinet» übernommen mit 0 angelegt, 0 aktualisiert, 0 ausgelassen und 0 gekennzeichnet
    Und gibt es im Mandanten «urinet» 1 Kontakte mit dem Namen «Probe Wiederholung AG» aus dem CSV-Import
    Und gibt es im Mandanten «urinet» 1 Kontakte mit dem Namen «Zweite Wiederholungsfirma AG» aus dem CSV-Import
