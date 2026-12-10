# language: de
@spec-09
Funktionalität: Stapel-Web-App
  Stapelprotokolle und Aktionen sind mandantengebunden und folgen A25 und A26.

  @req-5.7 @req-15.2
  Szenario: Stapel und knapp leere Seite nur für berechtigte Rollen und den eigenen Mandanten
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und ein archiviertes Dokument verweist auf den urinet Stapel
    Wenn «inhaber-urinet» die Stapel des Mandanten abruft
    Dann ist nur der Stapel des eigenen Mandanten sichtbar
    Wenn «treuhaender-urinet» das Protokoll des eigenen Stapels abruft
    Dann ist die knapp leere Seite im Protokoll markiert
    Wenn «inhaber-urinet» das Dokument mit Stapelverweis abruft
    Dann enthält das Dokument den Stapelverweis
    Wenn «inhaber-urinet» die Vorschau des eigenen Stapels abruft
    Dann antwortet die Vorschau mit HTTP 200 und Inhaltstyp «image/png»
    Wenn «mitarbeiter-urinet» die Stapel des Mandanten abruft
    Dann antwortet das Archiv mit HTTP 403
    Wenn «inhaber-urinet» das Protokoll des fremden Stapels abruft
    Dann antwortet das Archiv mit HTTP 404

  @req-15.2
  Szenario: Protokoll, Vorschau und beide Aktionen protokollieren verweigerte Zugriffe
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und das Original des urinet Stapels ist für die Vorschau hinterlegt
    Und der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «mitarbeiter-urinet» die Stapel des Mandanten abruft
    Dann antwortet das Archiv mit HTTP 403
    Und ist eine Verweigerung «A25» für «mitarbeiter-urinet» im Zugriffsprotokoll vermerkt
    Angenommen der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «mitarbeiter-urinet» das Protokoll des eigenen Stapels abruft
    Dann antwortet das Archiv mit HTTP 403
    Und ist eine Verweigerung «A25» für «mitarbeiter-urinet» im Zugriffsprotokoll vermerkt
    Angenommen der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «mitarbeiter-urinet» die Vorschau des eigenen Stapels abruft
    Dann antwortet das Archiv mit HTTP 403
    Und ist eine Verweigerung «A25» für «mitarbeiter-urinet» im Zugriffsprotokoll vermerkt
    Angenommen der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «mitarbeiter-urinet» den Stapel neu analysiert
    Dann antwortet das Archiv mit HTTP 403
    Und ist eine Verweigerung «A26» für «mitarbeiter-urinet» im Zugriffsprotokoll vermerkt
    Angenommen der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «mitarbeiter-urinet» den Stapel als ein Dokument übernimmt
    Dann antwortet das Archiv mit HTTP 403
    Und ist eine Verweigerung «A26» für «mitarbeiter-urinet» im Zugriffsprotokoll vermerkt

  @req-3.9 @req-15.2
  Szenario: Nur Inhaber und Geschäftsstelle können angehaltene Stapel bearbeiten
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Wenn «inhaber-urinet» den Stapel neu analysiert
    Dann antwortet das Archiv mit HTTP 202
    Angenommen der Stand der Stapel-Zugriffsprotokolle von «urinet» ist gemerkt
    Wenn «treuhaender-urinet» den Stapel als ein Dokument übernimmt
    Dann antwortet das Archiv mit HTTP 403
    Und ist eine Verweigerung «A26» für «treuhaender-urinet» im Zugriffsprotokoll vermerkt
    Wenn «geschaeftsstelle-vhf-gsk» den Stapel als ein Dokument übernimmt
    Dann antwortet das Archiv mit HTTP 202

  @req-3.9
  Szenariogrundriss: Ein laufender Auftrag verhindert eine zweite Stapelaktion
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Und für den angehaltenen Stapel läuft bereits der Auftrag «<laufend>»
    Wenn «inhaber-urinet» fordert den Auftrag «<erneut>» für den Stapel erneut an
    Dann bleibt genau ein laufender Stapelauftrag für den angehaltenen Stapel bestehen

    Beispiele:
      | laufend          | erneut           |
      | NEU_ANALYSIEREN  | NEU_ANALYSIEREN  |
      | NEU_ANALYSIEREN  | ALS_EIN_DOKUMENT |
      | ALS_EIN_DOKUMENT | NEU_ANALYSIEREN  |
      | ALS_EIN_DOKUMENT | ALS_EIN_DOKUMENT |

  @req-15.2
  Szenario: Protokoll, Vorschau und Aktionen bleiben im angemeldeten Mandanten
    Angenommen die Testmandanten für den Stapel bestehen
    Und Web-Stapel für beide Testmandanten liegen vor
    Wenn «inhaber-urinet» das Protokoll des fremden Stapels abruft
    Dann ist der fremde Stapel nicht auffindbar
    Wenn «inhaber-urinet» die Vorschau des fremden Stapels abruft
    Dann ist der fremde Stapel nicht auffindbar
    Wenn «inhaber-urinet» den fremden Stapel neu analysiert
    Dann ist der fremde Stapel nicht auffindbar
    Wenn «inhaber-urinet» den fremden Stapel als ein Dokument übernimmt
    Dann ist der fremde Stapel nicht auffindbar
