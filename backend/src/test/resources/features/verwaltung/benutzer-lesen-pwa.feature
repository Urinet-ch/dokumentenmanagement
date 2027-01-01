# language: de
# Die REST-Rechte und Mandantentrennung prüft das Backend; die PWA-Szenarien verwenden synthetische Antworten.
@spec-06 @browser @attrappe
Funktionalität: Benutzer und Rechte in der PWA lesen

  @req-8.1 @req-8.2 @req-8.3 @req-8.7 @infra-mandant-bericht-planung-testaufraeumen @responsive
  Szenariogrundriss: Der Inhaber liest Benutzer, Anträge und Rechte barrierefrei
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    # Hilfetext hinter dem Info-Symbol (Auftrag Fabian 29.11.2026, docs/ui-vereinfachung-2911.md)
    Und ich das Info-Symbol zu «Benutzer suchen» antippe
    Dann zeigt das Info-Symbol den Hinweis «Name, Benutzername oder E-Mail; höchstens 40 Zeichen.»
    Und beschreibt der Info-Hinweis «Name, Benutzername oder E-Mail; höchstens 40 Zeichen.» das Feld «Benutzer suchen»
    Und zeigt die Benutzerverwaltung Liste, Anträge und Rollen ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich den synthetischen Benutzer öffne
    Dann zeigt das Benutzerdetail Status, Rechte und Token-Hinweis ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-8.1
  Szenario: Laden und Fehler der Benutzerliste sind bei 320 Pixeln zugänglich
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und das Browserfenster ist 320 Pixel breit
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und die Benutzerliste lädt verzögert und schlägt fehl
    Wenn ich die Benutzerliste bei laufender Anfrage öffne
    Dann sind Laden, Fehler und Wiederholen der Benutzerliste zugänglich

  @req-8.7
  Szenariogrundriss: Die Rechte-Übersicht zeigt je Gruppe eine barrierefreie Tabelle
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Und ich den synthetischen Benutzer öffne
    Dann zeigt die Rechte-Übersicht Gruppentabellen mit Spalten, Ergebnissen und Fussnoten ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-8.1 @infra-mandant-bericht-planung-testaufraeumen
  Szenariogrundriss: Ohne A21 sind Liste und Detail nicht sichtbar
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und Keycloak kennt mich als «<rolle>» im Mandanten «urinet»
    Wenn ich die Seite «<pfad>» öffne
    Und ich mich anmelde
    Dann bin ich auf der Seite «/nicht-gefunden»
    Und fehlt der Menüpunkt Benutzer und es wurde kein Benutzer abgefragt

    Beispiele:
      | rolle            | pfad                        |
      | mitarbeiter      | /verwaltung/benutzer        |
      | mitarbeiter      | /verwaltung/benutzer/probe  |
      | treuhaender      | /verwaltung/benutzer        |
      | geschaeftsstelle | /verwaltung/benutzer/probe  |

  @req-7.4 @req-8.6
  Szenariogrundriss: Liste und Detail zeigen bei Altbestand einen unbekannten Ablauf
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und der synthetische Benutzer hat eine offene Einladung
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Dann zeigt die Liste die offene Einladung mit unbekanntem Ablauf ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich den synthetischen Benutzer öffne
    Dann zeigt die Detailseite die offene Einladung mit unbekanntem Ablauf ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-7.4 @req-8.6
  Szenariogrundriss: Liste und Detail zeigen den gespeicherten Ablaufstatus
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und der synthetische Benutzer hat eine gespeicherte Ablaufgrenze «<ablauf>»
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Dann zeigt die Liste die offene Einladung mit Ablauf «<ablauf>» ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich den synthetischen Benutzer öffne
    Dann zeigt die Detailseite die offene Einladung mit Ablauf «<ablauf>» ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | ablauf          | breite | schema |
      | abgelaufen      | 375    | hell   |
      | abgelaufen      | 375    | dunkel |
      | abgelaufen      | 1280   | hell   |
      | abgelaufen      | 1280   | dunkel |
      | nicht-abgelaufen | 375    | hell   |
      | nicht-abgelaufen | 375    | dunkel |
      | nicht-abgelaufen | 1280   | hell   |
      | nicht-abgelaufen | 1280   | dunkel |

  @req-8.4
  Szenariogrundriss: Eine Benutzeraktion wird erst nach sichtbarer Bestätigung gesendet
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Und ich den synthetischen Benutzer öffne
    Und ich öffne den Dialog zum Sperren
    Dann zeigt der Sperrdialog die Auswirkung und wartet auf die Bestätigung
    Wenn ich die Sperrung bestätige
    Dann wird die Sperrung erst nach der Bestätigung einmal gesendet

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-8.4
  Szenariogrundriss: Escape gibt den Fokus zum Statusdialog-Auslöser zurück
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Und ich den synthetischen Benutzer öffne
    Und ich den Dialog zum Sperren mit der Tastatur öffne
    Und ich den Statusdialog mit Escape schliesse
    Dann kehrt der Fokus zum Statusdialog-Auslöser zurück und es wurde nichts gesendet

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-8.4 @req-8.6
  Szenariogrundriss: Die Einladung nennt die E-Mail, aber zeigt kein Passwort oder Link
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Dann ist die aktuelle Ansicht ohne Überlauf und axe-Befund
    Und ich sende eine synthetische Benutzereinladung
    Dann wird die Einladung bestätigt, ohne Passwort oder Link anzuzeigen

    Beispiele:
      | breite | schema |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-8.4 @req-8.6
  Szenariogrundriss: Profil, Rollenwechsel und Löschen sind barrierefrei bedienbar
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und die synthetischen Rollen enthalten zusätzlich «inhaber»
    Und der synthetische Benutzer ist deaktiviert
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Und ich den synthetischen Benutzer öffne
    Und ich das Profil, den Rollendialog und den Löschdialog prüfe
    Dann sind Profil, Rollendialog und Löschdialog ohne Überlauf und Sichtbefund bedienbar
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-8.5
  Szenariogrundriss: Das Sperren wird nach frischer Anmeldung genau einmal ausgeführt
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und die Benutzerverwaltung verlangt vor «sperren» ein Step-up
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/benutzer/probe» öffne
    Und ich mich anmelde
    Und ich öffne den Dialog zum Sperren
    Und ich die Sperrung bestätige
    Dann wird die Aktion «sperren» nach Step-up genau einmal ausgeführt
    Und liegt nichts Persönliches im Browser-Speicher

    Beispiele:
      | breite | schema |
      | 375 | hell |
      | 1280 | dunkel |

  @req-8.5
  Szenariogrundriss: Die Rollenänderung wird nach frischer Anmeldung genau einmal mit demselben ETag gesendet
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und die synthetischen Rollen enthalten zusätzlich «inhaber»
    Und die Benutzerverwaltung verlangt vor «rolle» ein Step-up
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/benutzer/probe» öffne
    Und ich mich anmelde
    Und ich die Rolle auf «inhaber» ändere
    Dann wird die Aktion «rolle» nach Step-up genau einmal ausgeführt
    Und liegt nichts Persönliches im Browser-Speicher

    Beispiele:
      | breite | schema |
      | 375 | hell |
      | 1280 | dunkel |

  @req-8.5
  Szenariogrundriss: Das Löschen fragt nach frischer Anmeldung Namen und Grund neu ab
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und der synthetische Benutzer ist deaktiviert
    Und die Benutzerverwaltung verlangt vor «loeschen» ein Step-up
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/benutzer/probe» öffne
    Und ich mich anmelde
    Und ich den Löschdialog öffne
    Und ich im Löschdialog den Benutzer «a.beispiel» mit dem Grund «Sicherheit» bestätige
    Dann öffnet sich der Löschdialog nach dem Step-up erneut ohne gespeicherte Eingaben
    Wenn ich im Löschdialog den Benutzer «a.beispiel» mit dem Grund «Sicherheit» bestätige
    Dann wurde der Benutzer nach dem Step-up genau einmal gelöscht
    Und liegt nichts Persönliches im Browser-Speicher

    Beispiele:
      | breite | schema |
      | 375 | dunkel |
      | 1280 | hell |

  @req-8.5
  Szenariogrundriss: Die Profiländerung wird nach frischer Anmeldung neu erfasst, nicht aus dem Speicher gesendet
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und die Benutzerverwaltung verlangt vor «profil» ein Step-up
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/benutzer/probe» öffne
    Und ich mich anmelde
    Und ich den Vornamen auf «Neuername» ändere und speichere
    Dann zeigt das Profil nach dem Step-up den Hinweis zur erneuten Eingabe
    Wenn ich den Vornamen auf «Neuername» ändere und speichere
    Dann wurde die Profiländerung nach dem Step-up genau einmal ausgeführt
    Und liegt nichts Persönliches im Browser-Speicher

    Beispiele:
      | breite | schema |
      | 375 | hell |
      | 1280 | dunkel |

  @req-8.5
  Szenariogrundriss: Eine verlangte Bestätigung wird gemeldet und nicht erneut gesendet
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und die Benutzerverwaltung verlangt vor «sperren» eine Bestätigung
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Und ich den synthetischen Benutzer öffne
    Und ich öffne den Dialog zum Sperren
    Und ich die Sperrung bestätige
    Dann zeigt die Benutzerverwaltung die Bestätigungsnotwendigkeit und sendet nichts erneut

    Beispiele:
      | breite | schema |
      | 375 | hell |
      | 1280 | dunkel |

  @req-10.6
  Szenariogrundriss: Liste und Detail zeigen Passkey eingerichtet mit Anzahl, ohne Gerätedaten, und filtern danach
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und der synthetische Benutzer hat 2 Passkeys
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Dann zeigt die Benutzerliste «Passkey eingerichtet: Ja, 2 Passkeys» ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich die Benutzerliste nach «Mit Passkey» filtere
    Dann wurde die Benutzerliste mit dem Filter «ja» abgefragt
    Wenn ich den synthetischen Benutzer öffne
    Dann zeigt das Benutzerdetail «Passkey eingerichtet» «Ja, 2 Passkeys» ohne Gerätedaten, Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-10.5
  Szenariogrundriss: Beim Zugang zurücksetzen werden alle Anmeldemittel entfernt
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und der synthetische Benutzer hat 2 Passkeys
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Und ich den synthetischen Benutzer öffne
    Und ich öffne den Dialog zum Zugang zurücksetzen
    Dann erklärt der Dialog das Entfernen aller bisherigen Anmeldemittel ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    Wenn ich bestätige das vollständige Zurücksetzen
    Dann wird der Zugang genau einmal vollständig zurückgesetzt

    Beispiele:
      | breite | schema |
      | 320    | hell   |
      | 320    | dunkel |
      | 375    | hell   |
      | 375    | dunkel |
      | 1280   | hell   |
      | 1280   | dunkel |

  @req-10.5
  Szenariogrundriss: Das vollständige Zurücksetzen wird nach frischer Anmeldung genau einmal ausgeführt
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und der synthetische Benutzer hat 2 Passkeys
    Und die Benutzerverwaltung verlangt vor «zugang» ein Step-up
    Und das Browserfenster ist <breite> Pixel breit
    Und das Farbschema ist «<schema>»
    Und Keycloak kennt mich als «inhaber» im Mandanten «urinet»
    Wenn ich die Seite «/verwaltung/benutzer/probe» öffne
    Und ich mich anmelde
    Und ich öffne den Dialog zum Zugang zurücksetzen
    Und ich bestätige das vollständige Zurücksetzen
    Dann wird der Zugang nach Step-up genau einmal vollständig zurückgesetzt
    Und liegt nichts Persönliches im Browser-Speicher

    Beispiele:
      | breite | schema |
      | 375 | hell |
      | 1280 | dunkel |

  @req-10.5
  Szenario: Ein Fehler des Identitätsdienstes beim Zurücksetzen wird angezeigt und die Aktion bleibt wiederholbar
    Angenommen die Benutzerverwaltung liefert synthetische Daten
    Und der synthetische Benutzer hat 2 Passkeys
    Und die Benutzerverwaltung antwortet beim Zurücksetzen des Zugangs mit dem Fehler «IDENTITAETSDIENST_NICHT_ERREICHBAR»
    Und das Browserfenster ist 375 Pixel breit
    Und das Farbschema ist «dunkel»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich im Menü «Benutzer» wähle
    Und ich den synthetischen Benutzer öffne
    Und ich öffne den Dialog zum Zugang zurücksetzen
    Und ich bestätige das vollständige Zurücksetzen
    Dann zeigt das Benutzerdetail die Fehlermeldung des Identitätsdienstes ohne Überlauf und Sichtbefund
    Und hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
