# language: de
@spec-02 @mail-absender-einstellungen
Funktionalität: Zugelassene Absender verwalten

  Hintergrund:
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt

  @req-16.6 @req-16.8
  Szenario: Eine Adresse gehört nur einem Mandanten
    Angenommen eine synthetische Absenderadresse ist im ersten Mandanten zugelassen
    Wenn der zweite Mandant dieselbe Absenderadresse zulassen will
    Dann wird die Adresse neutral abgelehnt und die Listen bleiben getrennt
    Und der erste Mandant kann die Adresse entfernen und die Änderung ist protokolliert

  @req-16.6 @req-16.8
  Szenario: Nur Inhaber verwalten vollständige Adressen und höchstens zwanzig
    Wenn andere Rollen und Schlüssel die Absenderliste lesen oder ändern wollen
    Dann werden alle diese Absenderanfragen abgelehnt
    Und ungültige Adressen und eine einundzwanzigste Adresse werden abgelehnt
