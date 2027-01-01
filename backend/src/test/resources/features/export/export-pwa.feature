# language: de
# Seite «Export» der PWA (Spec 02, Aufgabe 6.5) gegen eine Attrappe der Export-Schnittstelle
# (frontend/e2e/schritte/export.mjs): Im Testmodus läuft kein Worker, der Export würde nie fertig. Die Attrappe
# antwortet wie ExportResource (OFFEN, nach einer Abfrage FERTIG, Adresse nur bei GET /exporte/{id}) und hält fest,
# was die PWA sendet. Das Verhalten des Servers belegen die Java-Szenarien in jahresexport.feature. Alle Daten sind
# synthetisch.
@spec-02 @browser @attrappe @infra-export-mail-testaufraeumen
Funktionalität: Jahresexport in der PWA

  @req-7.1 @req-7.2
  Szenariogrundriss: Jahr wählen, Export starten, Status verfolgen und herunterladen (<breite> px)
    Angenommen ein Bildschirm mit <breite> Pixel Breite
    Und die Export-Schnittstelle ist eine Attrappe
    Und ich bin als «<rolle>» im Mandanten «urinet» angemeldet
    Und ich im Menü «Jahresexport» wähle
    Und ist die Seite «Jahresexport» vollständig gerendert
    Dann hat die aktuelle Seite keine kritischen oder schweren axe-Befunde
    # Hilfetext hinter dem Info-Symbol (Auftrag Fabian 29.11.2026, docs/ui-vereinfachung-2911.md)
    Und beschreibt der Info-Hinweis «Das Geschäftsjahr heisst nach dem Kalenderjahr, in dem es endet.» das Feld «Geschäftsjahr»
    Wenn ich das Info-Symbol zu «Geschäftsjahr» antippe
    Dann zeigt das Info-Symbol den Hinweis «Das Geschäftsjahr heisst nach dem Kalenderjahr, in dem es endet.»
    Und ragt nichts über den Bildschirm hinaus
    Wenn ich den Info-Hinweis mit Escape schliesse
    Und ich das Geschäftsjahr «2025» wähle und auf «Export starten» klicke
    Dann hat das Archiv die Anforderung für das Geschäftsjahr 2025 erhalten
    Und sehe ich die Meldung «Der Export ist angefordert. Ist eine Meldeadresse für den Mandanten eingerichtet, wird sie per E-Mail benachrichtigt, sobald der Export bereit ist.»
    Und sehe ich den Export 2025 mit Status «In Arbeit»
    Und sehe ich den Export 2025 mit Status «Bereit»
    Und ragt nichts über den Bildschirm hinaus
    Wenn ich auf «Export 2025 herunterladen» klicke
    Dann lädt der Browser «jahresexport-urinet-2025.zip» herunter

    Beispiele:
      | breite | rolle       |
      | 375    | inhaber     |
      | 1280   | treuhaender |

  @req-7.1 @req-7.2
  Szenario: Jahresexport mit sichtbarem Tastaturfokus anfordern
    Angenommen die Export-Schnittstelle ist eine Attrappe
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Wenn ich den Jahresexport über das Menü mit der Tastatur öffne
    Und ich den Export für das Geschäftsjahr «2025» mit der Tastatur anfordere
    Dann hat das Archiv die Anforderung für das Geschäftsjahr 2025 erhalten
    Und sehe ich den Export 2025 mit Status «In Arbeit»

  @req-7.5
  Szenario: Ohne Recht auf den Export zeigt die PWA weder Menüpunkt noch Seite
    Angenommen die Export-Schnittstelle ist eine Attrappe
    Und Keycloak kennt mich als «mitarbeiter» im Mandanten «urinet»
    Wenn ich die Seite «/export» öffne
    Und ich mich anmelde
    Dann bin ich auf der Seite «/»
    Und sehe ich im Menü genau «Übersicht, Eingangskorb, Erfassen, Suche, Chat, Trennblätter, Wissen»
    Und hat die PWA die Export-Schnittstelle nicht aufgerufen

  @req-7.1
  Szenario: Gescheiterter Export zeigt Satz und Fehler-ID, «Erneut anfordern» startet das Geschäftsjahr neu
    Angenommen ein Bildschirm mit 375 Pixel Breite
    Und die Export-Schnittstelle ist eine Attrappe
    Und ein gescheiterter Export für das Geschäftsjahr 2025 mit Fehlerart «VERWAIST» und Fehler-ID «f3a9c1d2-0000-4000-8000-000000000001»
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und ich im Menü «Jahresexport» wähle
    Dann zeigt der Export 2025 den Satz «Der Export wurde unterbrochen, zum Beispiel durch einen Neustart des Archivs. Bitte fordern Sie ihn erneut an.» und die Fehler-ID «f3a9c1d2-0000-4000-8000-000000000001»
    Wenn ich auf «Export 2025 erneut anfordern» klicke
    Dann hat das Archiv die Anforderung für das Geschäftsjahr 2025 erhalten
    Und sehe ich die Meldung «Der Export ist angefordert. Ist eine Meldeadresse für den Mandanten eingerichtet, wird sie per E-Mail benachrichtigt, sobald der Export bereit ist.»
    Und sehe ich den Export 2025 mit Status «In Arbeit»
    Und ragt nichts über den Bildschirm hinaus

  @req-7.1
  Szenario: Archiv beim Abfragen nicht erreichbar (503) ist kein Fehlerzustand des Exports
    Angenommen ein Bildschirm mit 375 Pixel Breite
    Und die Export-Schnittstelle ist eine Attrappe
    Und die Export-Schnittstelle antwortet beim Abfragen mit 503
    Und ich bin als «inhaber» im Mandanten «urinet» angemeldet
    Und ich im Menü «Jahresexport» wähle
    Dann sehe ich die Meldung «Das Archiv ist gerade nicht erreichbar, zum Beispiel wegen eines Neustarts. Bitte versuchen Sie es in einer Minute erneut.»
    Und zeigt die Seite keinen Export
