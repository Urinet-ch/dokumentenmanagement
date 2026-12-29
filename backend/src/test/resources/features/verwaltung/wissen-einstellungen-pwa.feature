# language: de
@spec-06 @browser @attrappe
Funktionalität: Wissenseinstellungen in der PWA

  @req-2.13
  Szenariogrundriss: Der Inhaber prüft eine riskante Budgetänderung
    Angenommen die Wissenseinstellungen liefern synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/wissensbasis/einstellungen» öffne
    Und ich mich anmelde
    Dann sind die Wissenseinstellungen ohne Überlauf und Sichtbefund sichtbar
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    # Hilfetext hinter dem Info-Symbol (Auftrag Fabian 29.11.2026, docs/ui-vereinfachung-2911.md)
    Und beschreibt der Info-Hinweis «Ein Wochentag und eine volle Stunde, zum Beispiel «0 0 4 ? * SUN» für Sonntag um 04:00 Uhr.» das Feld «Zeitplan für Lint»
    Wenn ich das Info-Symbol zu «Zeitplan für Lint» antippe
    Dann zeigt das Info-Symbol den Hinweis «Ein Wochentag und eine volle Stunde, zum Beispiel «0 0 4 ? * SUN» für Sonntag um 04:00 Uhr.»
    Und sind die Wissenseinstellungen ohne Überlauf und Sichtbefund sichtbar
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich den Info-Hinweis mit Escape schliesse
    Und ich ein erhöhtes Wissensbudget mit der Tastatur bestätige
    Dann wird vor dem Speichern eine erneute Anmeldung verlangt

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  Szenariogrundriss: Laden und Fehler der Wissenseinstellungen sind zugänglich
    Angenommen die Wissenseinstellungen laden verzögert und schlagen fehl
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/wissensbasis/einstellungen» öffne
    Und ich mich anmelde
    Dann sind Laden, Fehler und Wiederholen der Wissenseinstellungen zugänglich

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
