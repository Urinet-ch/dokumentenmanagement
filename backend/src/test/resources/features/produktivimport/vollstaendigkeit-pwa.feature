# language: de
@spec-09 @browser @attrappe @vollstaendigkeit-pwa
Funktionalität: Vollständigkeitsbericht in der PWA
  Die Browserprobe verwendet ausschliesslich synthetische Daten.

  @teilnachweis-12.5 @responsive
  Szenariogrundriss: Lücke auf verschiedenen Bildschirmen bearbeiten (<breite> px, <schema>)
    Angenommen das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und die Vollständigkeits-Schnittstelle ist eine Attrappe
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Vollständigkeit» wähle
    Dann sehe ich die synthetische Lücke und kann sie begründen und zurückziehen
    Und ist die Seite «Vollständigkeit» ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @teilnachweis-12.5
  Szenariogrundriss: Der Jahresexport nennt die Berichtsdateien (<breite> px, <schema>)
    Angenommen das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und die Export-Schnittstelle ist eine Attrappe
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Jahresexport» wähle
    Dann zeigt der Jahresexport die Berichtsdateien ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @teilnachweis-12.4
  Szenario: Treuhänder sehen den Bericht ohne Bearbeitungsaktionen
    Angenommen die Vollständigkeits-Schnittstelle ist eine Attrappe
    Und ich bin als «treuhaender» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Vollständigkeit» wähle
    Dann kann ich die synthetische Lücke nur lesen

  @teilnachweis-12.4
  Szenario: Mitarbeitende ohne Berichtssicht können die Seite nicht öffnen
    Angenommen die Vollständigkeits-Schnittstelle ist eine Attrappe
    Und ich bin als «mitarbeiter» im Mandanten «urinet» angemeldet
    Wenn ich die Seite «/vollstaendigkeit» öffne
    Dann bin ich auf der Seite «/»
    Und hat die PWA den Vollständigkeitsbericht nicht abgerufen
