# Löschfolgen nach Restore

**Entwurf, nicht freigegeben und kein Betriebsnachweis.** Dieser Ablauf ergänzt die
[Wiederherstellung](../wiederherstellung.md) und den [Mandantenabbau](mandantenabbau.md).
Er beschreibt eine notwendige Prüfung vor erneutem Nutzerzugriff, aber noch kein ausführbares Verfahren.
Das Go für Stufe B ohne echte Belege wurde am 18.12.2026 erteilt; echte Eingänge bleiben bis zur gesonderten
Freigabe geschlossen. Die offenen Fragen unten sind vor einem Wiederanlauf nach einem Restore zu entscheiden,
nicht vor dem bereits erteilten Go für Stufe B.

## Ausgangslage und Sicherungsstand

Eine Sicherung bildet den Stand zum jeweiligen Exportzeitpunkt ab. Danach abgeschlossene Löschungen,
Benutzerlöschungen oder Mandantenabbauten können im wiederhergestellten Stand fehlen. Auch ein damals noch aktiver
Mandant oder ein gelöschtes Benutzerkonto kann wieder erscheinen. Ein erfolgreicher Restore allein belegt daher
nicht, dass spätere Löschfolgen berücksichtigt sind.

Die Sicherung umfasst Exporte der Archiv- und Keycloak-Datenbank, den Realm-Export sowie je Mandant ein
Bucket-Inventar und die Kette aus Vollexport und Zuwächsen. Das Inventar enthält Versionen, Löschmarken und
Sperrinformationen; Vorschauen und Importe sind davon ausgenommen. Sicherungsartefakte sind verschlüsselt;
ihre Herkunft ist anhand der Manifeste und Prüfsummen zu prüfen. Einzelheiten und Grenzen stehen in
[Sicherung und Wiederherstellung](../../.kiro/specs/01-archiv-kern/design.md#sicherung-und-wiederherstellung-req-162-163-168-p4).

Ein Datenbank-Dump enthält Register- und Protokollstände nur bis zu seinem Export, nicht spätere Vorgänge. Der
Abbaustatus steht im Mandantenregister; Benutzerlöschungen haben Verwaltungsprotokolle im jeweiligen Mandanten.
Diese Stände sind kein belegtes, unabhängiges und vollständiges Löschregister für die Zeit nach der Sicherung.
Eine solche Quelle, ihre Vollständigkeit und ihr geschützter Aufbewahrungsort sind **offen**. Die Anwendung hat
keinen hier belegten allgemeinen Wiedereinspielmechanismus für Löschfolgen.

Die Bucket-Zuwächse sind vom regulären Ausdünnen ausgenommen. Gelöschte Dateien und Dateien abgebauter Mandanten
können deshalb weiterhin in der Zweitkopie liegen. Der Umgang mit bestehenden Sicherungsketten ist noch offen;
ein bereinigter Vollexport mit anschliessender Prüfung und Ausdünnung ist eine diskutierte Variante, kein
freigegebenes Verfahren. Siehe [Spec 08: Sicherungen](../../.kiro/specs/08-loeschung-revdsg/design.md#6-sicherungen-und-zweitkopie).

## Vorgesehene Reihenfolge

1. **Zugang und Änderungen sperren.** Nutzerzugriff, Eingänge und Änderungen während Wiederherstellung und Abgleich
   nach einem freigegebenen Verfahren geschlossen halten. Inhaber und Infra verständigen. Ist der Schutz nicht
   nachgewiesen, abbrechen; keine Freigabe aus einem Dienststatus ableiten.
2. **Stand auswählen und isoliert wiederherstellen.** Manifestbestätigte Sicherungsartefakte und vollständige
   Exportkette gemäss [Wiederherstellung](../wiederherstellung.md#reihenfolge) prüfen und zunächst in getrennter
   Umgebung wiederherstellen. Bei fehlendem Nachweis, unvollständiger Kette oder Fehler abbrechen. Für einen
   Teilstand die dortige Abbruchregel beachten; Sperren nie umgehen oder verkürzen.
3. **Folgen vollständig ermitteln.** Den Stand jedes relevanten Exports und den geschützten Nachweis aller
   nachfolgenden Lösch- und Abbauvorgänge bis zum nachgewiesenen Schreibstopp abgleichen. Auch laufende,
   unvollständige und gescheiterte Vorgänge sowie betroffene Datenorte und abgeleitete Daten berücksichtigen.
   Quelle, zeitliche Abdeckung und Vollständigkeit müssen unabhängig vom wiederhergestellten Stand belegt sein.
   Ist das nicht möglich, einschliesslich der Aussage, dass keine Vorgänge vorlagen: abbrechen und Zugang
   geschlossen halten.
4. **Massnahmen klären und anwenden.** Für jeden belegten Vorgang Umfang, Zustand, Berechtigung und Reihenfolge
   anhand des geschützten Nachweises prüfen. Nur nach einem dafür freigegebenen Verfahren erneut anwenden; ein
   Aufruf des regulären Mandantenabbaus ist kein nachgewiesener Restore-Replay. Dieser verlangt unter anderem einen
   bestätigten Export und sieht nach Deaktivierung eine Wartefrist von 30 Tagen vor; bei gesperrten Objekten kann
   der Abbau unvollständig bleiben. Auch ein Benutzerlöschvorgang hat eigene Voraussetzungen. Wie diese nach
   Restore erfüllt oder behandelt werden, ist offen. Keine direkte Änderung von Register, Protokollen oder
   Datenbeständen als Ersatz erfinden.
5. **Ergebnis und Freigabe prüfen.** Für alle betroffenen Datenorte die Durchführung und den verbleibenden Zustand
   gegen die geschützten Nachweise abgleichen. Fehlende Nachweise, Abweichungen, verbleibende Sperren oder
   unvollständige Vorgänge sind kein Erfolg: abbrechen und geschlossen halten. Erst nach Klärung, erfolgreicher
   Integritäts- und Funktionsprüfung und ausdrücklicher Freigabe durch den Inhaber (nicht erreichbar: durch den
   Notfallkontakt) ist der Wiederanlauf zulässig.
   Die Prüfkommandos der Restore-Probe gelten nur für die isolierte Probe und ersetzen keinen produktiven Nachweis.

## Nachweis

Im öffentlichen Nachweis ausschliesslich Zähler festhalten: geprüfte, abgeschlossene, unvollständige und
abweichende Vorgänge sowie offene Datenorte und fehlende Nachweise. Keine Kennungen, Einzelfälle, Inhalte oder
Rohprotokolle veröffentlichen. Geschützte Einzelnachweise und Entscheid zur Freigabe ausserhalb des Repos
aufbewahren; Ort und Zuständigkeit sind offen.

## Offen für Fabian – vor einem Wiederanlauf nach einem Restore

- Welche unabhängige, geschützte Quelle belegt Löschungen und Mandantenabbauten nach jedem Sicherungsstand
  vollständig, einschliesslich laufender Vorgänge und des Nachweises «keine»?
- Wer führt Abgleich und Wiederanwendung aus und prüft sie unabhängig; wie wird der Zugriff bis zur Freigabe
  zuverlässig gesperrt?
- Welches geprüfte Verfahren gilt für die Wiederanwendung je Vorgangsart und Datenort, insbesondere bei bereits
  abgebauten Mandanten, Benutzerkonten, Wartefristen und gesperrten Objekten?
- Wie werden betroffene Sicherungsketten und Probe- oder andere Wiederherstellungsstände behandelt und wie wird
  deren Bereinigung nachgewiesen, ohne Aufbewahrungspflichten oder Sperren zu verletzen?
- Wo liegen geschützte Einzelnachweise und Freigabeentscheid, und welche Prüfungen und Übung belegen den Ablauf?
