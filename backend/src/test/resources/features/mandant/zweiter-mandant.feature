# language: de
@spec-03
Funktionalität: Finanzwerkzeuge des zweiten Mandanten

  @req-1.3
  Szenario: VHF/GSK erhält keine Finanzwerkzeuge
    Angenommen die Mandanten «urinet» und «vhf-gsk» sind angelegt
    Dann antwortet kennzahl und offene_posten für «inhaber-vhf-gsk» mit «{"fehler":"Werkzeug nicht verfügbar"}»
