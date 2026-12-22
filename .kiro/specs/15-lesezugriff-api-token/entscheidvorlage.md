# Entscheidvorlage: Lesezugriff per API-Token (OD-1 bis OD-12)
**Entschieden von Fabian am 22.12.2026** (Aufgabe 49.1). Je Frage steht der Entscheid unter der
Empfehlung. Die Entscheide sind in requirements.md, design.md und tasks.md nachgeführt; die Folgen der
von der Empfehlung abweichenden Entscheide stehen in design.md, «Sicherheitsfolgen der Entscheide».
Die Anforderungen beziehen sich auf Spec 15, sofern keine andere Spec genannt ist.

Reihenfolge: zuerst, was Umfang und Risiko bestimmt (OD-1 bis OD-5), dann Betrieb und Schutz.

## 1. OD-1 – Erreichbarkeit
**Frage:** Von wo aus soll ein Lese-Token wirken?

**Bezug:** Req 8.1; Aufgaben 51.1 und 51.4.

- **A – Öffentlich:** Über denselben Zugangsweg wie die Web-App. Am einfachsten, unterwegs ohne VPN
  nutzbar; ein entwendetes Token wirkt aber von überall bis zum Widerruf oder Ablauf.
- **B – Nur im Tailnet:** Ein Zugangsweg, der nur im Tailnet erreichbar ist, nimmt Lese-Tokens an;
  der öffentliche lehnt sie ab. Ein entwendetes Token ist ohne Zugang zum Tailnet wertlos. Der Mac
  braucht eine aktive Tailnet-Verbindung; etwas mehr Einrichtung beim Reverse-Proxy.
- **C – Öffentlich mit Absender-Einschränkung:** Wie A, aber nur von festgelegten Quelladressen.
  Bei wechselnden Netzen (unterwegs, Mobilfunk) unpraktisch und pflegeaufwendig.

**Empfehlung:** B. Ein Lese-Token kann den ganzen sichtbaren Bestand eines Mandanten offenlegen;
die zweite Schranke neben dem Token ist das wirksamste Mittel und für Fabians Mac kaum hinderlich.

Entscheid Fabian (22.12.2026): B – Nur im Tailnet (wie empfohlen).

## 2. OD-2 – Was darf ein Lese-Token sehen?
**Frage:** Welche Vertraulichkeit sieht ein Lese-Token?

**Bezug:** Req 4.2, Spec 01, 2.3 und 2.6 (A2–A4).

- **A – Lesestufe je Token:** Bei der Ausstellung wird die höchste Vertraulichkeit gewählt
  (`NORMAL`, `INTERN` oder `PERSONAL`); Standard `INTERN`, `PERSONAL` nur ausdrücklich.
  Geringste Rechte, ähnlich der höchsten Stufe der Webseiten-Schlüssel.
- **B – Volle Inhaber-Sicht:** Das Token sieht alles, was der Inhaber sieht. Einfach, aber ein
  Verlust legt auch alle `PERSONAL`-Dokumente offen.
- **C – Sicht des Halters:** Das Token übernimmt die Rolle der Person, auf die es ausgestellt ist.
  Flexibel, aber verknüpft Token und Keycloak-Rollen; Rollenänderungen wirken versteckt.

**Empfehlung:** A, Standard `INTERN`. Mit `PERSONAL` ist bei Bedarf dieselbe Sicht wie B möglich,
aber als bewusster Entscheid bei der Ausstellung.

Entscheid Fabian (22.12.2026): B – Volle Inhaber-Sicht, einschliesslich `PERSONAL`; keine Lesestufe je Token (abweichend von der Empfehlung).

## 3. OD-3 – Umfang der Endpunkte
**Frage:** Welche lesenden Funktionen soll das Token erreichen, und über welchen Weg?

**Bezug:** Req 3.1–3.4, 3.6; Aufgabe 50.1.

- **A – Kern über bestehende Endpunkte:** Suche, Metadaten, Datei (`pdfa` und `original`) und
  Dokumentarten über die bestehenden App-Endpunkte. Kein Parallelweg; die App-API ist aber kein
  versionierter Vertrag.
- **B – Erweitert:** Wie A, zusätzlich Arbeitsfassung, Seitenvorschau und Kontakte lesen. Mehr
  Komfort, mehr Angriffsfläche und mehr Prüfaufwand in B16.
- **C – Eigener Vertrag `/lesen/v1`:** Stabiler, versionierter Vertrag wie `/public/v1`. Doppelt zu
  pflegen und zu prüfen; widerspricht «bestehende Endpunkte wiederverwenden».

**Empfehlung:** A. Erweiterungen später einzeln mit eigener Begründung.

Entscheid Fabian (22.12.2026): A – Suche, Metadaten, Datei (`pdfa`/`original`) und Dokumentarten über die bestehenden Endpunkte (wie empfohlen).

## 4. OD-4 – Suchmodus
**Frage:** Darf das Token die semantische Suche (`modus=hybrid`) verwenden?

**Bezug:** Req 3.1, 10.1; Spec 02, 2.8.

- **A – Nur Volltext:** Keine Kosten beim Embedding und Reranker, kein KI-Pfad im Token-Zugriff.
- **B – Auch hybrid:** Bessere Treffer bei ungenauen Begriffen; verursacht Kosten je Suche und
  braucht eine eigene Grenze bzw. ein Budget.

**Empfehlung:** A. Die Volltextsuche mit Filtern deckt den Zweck ab; hybrid kann später mit Budget
folgen.

Entscheid Fabian (22.12.2026): B – Auch hybrid (abweichend von der Empfehlung); Kosten und Grenzen siehe design.md «Grenzen und Kosten».

## 5. OD-5 – Datei-Auslieferung
**Frage:** Wie erhält das Token die Datei?

**Bezug:** Req 3.5, 7.2; Spec 01, 14.6.

- **A – Stream über die API:** Prüfung unmittelbar vor der Auslieferung; Widerruf wirkt sofort;
  belastet die API (in Blöcken, begrenzte Zahl gleichzeitiger Streams).
- **B – Vorsignierte Adresse (≤ 5 Minuten):** Wie für Benutzer; entlastet die API, aber die Adresse
  ist ohne Token weitergebbar und nach Widerruf noch kurz gültig.

**Empfehlung:** A, wie beim Treuhänder im Privatmandanten.

Entscheid Fabian (22.12.2026): A – Stream über die API (wie empfohlen).

## 6. OD-6 – Ablaufdauer
**Frage:** Wie lange darf ein Lese-Token höchstens gültig sein? (Ein Ablauf ist in jedem Fall
Pflicht.)

**Bezug:** Req 2.2, 2.5.

- **A – Höchstens 90 Tage:** Kurzes Fenster bei Verlust; viermal jährlich neu ausstellen.
- **B – Höchstens 1 Jahr:** Ausgewogen; einmal jährlich neu ausstellen, Verlängerung bis zur
  Höchstdauer möglich.
- **C – Höchstens 5 Jahre:** Wie Option O.7 für `generator` und `import`; kaum Pflegeaufwand,
  aber langes Fenster.

**Empfehlung:** B, zusammen mit OD-1 B.

Entscheid Fabian (22.12.2026): B – Ablauf Pflicht, höchstens 1 Jahr (wie empfohlen).

## 7. OD-7 – Protokolltiefe
**Frage:** Was wird bei Token-Abrufen protokolliert?

**Bezug:** Req 6.1, 6.2; Spec 01, 10.2.

- **A – Wie Benutzer plus Suche ohne Begriff:** Anzeigen und Herunterladen je Dokument wie bei
  Benutzern; je Suche ein Eintrag `SUCHEN` mit Trefferzahl, ohne Suchbegriff und Filterwerte.
- **B – Wie Benutzer:** Suchen bleiben unprotokolliert. Ein systematisches Abziehen über Suchtreffer
  wäre nur über Downloads sichtbar.
- **C – Mit Suchbegriff:** Wie A, zusätzlich Suchbegriff und Filter. Vollständiger, aber das
  Protokoll enthält dann Begriffe, die selbst Personendaten sein können, und wird lange aufbewahrt
  (Spec 01, 10.9).

**Empfehlung:** A.

Entscheid Fabian (22.12.2026): A – Wie Benutzer, dazu `SUCHEN` mit Trefferzahl ohne Suchbegriff (wie empfohlen).

## 8. OD-8 – Dokumentstatus
**Frage:** Sieht ein Lese-Token auch Dokumente, die noch nicht archiviert sind?

**Bezug:** Req 4.3; Spec 01, 2.21 (unbestätigt gilt als `PERSONAL`).

- **A – Nur archivierte Dokumente:** Nur geprüfte, bestätigte Metadaten; Eingangskorb bleibt der
  Web-App vorbehalten.
- **B – Auch Eingangskorb:** Sieht neue Belege früher; KI-Vorschläge wären ungeprüft sichtbar.

**Empfehlung:** A.

Entscheid Fabian (22.12.2026): B – Auch Dokumente im Eingangskorb, nicht nur archivierte (abweichend von der Empfehlung).

## 9. OD-9 – Privatmandant und besonders schützenswerte Kategorien
**Frage:** Wie verhält sich ein Lese-Token bei privaten Unterlagen und heiklen Steuerkategorien?

**Bezug:** Req 5.1–5.3; Spec 11, 8.6 und OD-1 dort.

- **A – Privatmandant zulässig, Schutz eng:** Ein Lese-Token für den Privatmandanten ist möglich;
  Steuermarkierungen werden nie geliefert und Dokumente mit besonders schützenswerter Kategorie
  sind ausgeblendet.
- **B – Privatmandant ausgeschlossen:** Lese-Tokens nur für Firmenmandanten; private Unterlagen nur
  in der Web-App.
- **C – Wie Inhaber:** Keine Sonderbehandlung; ein Verlust legt auch heikle private Daten offen.

**Empfehlung:** B für den Start; A später, wenn der Schutz nach Spec 11, 8.6 umgesetzt und B16
abgenommen ist.

Entscheid Fabian (22.12.2026): C – Privatmandant voll lesbar, ohne Ausblendung (abweichend von der Empfehlung).

## 10. OD-10 – Chat und Wissensbasis
**Frage:** Bleiben Chat (Spec 02) und Wissensbasis (Spec 04) für Lese-Tokens ausgeschlossen?

**Bezug:** Req 10.1.

- **A – Ausgeschlossen:** Keine Modellkosten, keine Prompt-Injection über den Token-Weg, kleineres
  Prüfgebiet.
- **B – Chat lesend:** Fragen per Skript; braucht Budget, eigene Grenzen und eine Prüfung der
  Chat-Werkzeuge für Token-Identitäten.

**Empfehlung:** A.

Entscheid Fabian (22.12.2026): A – Ausgeschlossen (wie empfohlen).

## 11. OD-11 – Ausstellung
**Frage:** Wo wird ein Lese-Token ausgestellt?

**Bezug:** Req 2.1, 2.5; Spec 01, A14.

- **A – Nur Betreiber-Kommando:** Ausstellung nur mit Zugang zum Server; Anzeigen, Verlängern und
  Widerrufen auch in der Verwaltung (A14).
- **B – Auch Verwaltung (A14):** Bequemer, mit Zwei-Faktor geschützt; eine übernommene
  Inhaber-Sitzung könnte aber selbst ein Dauer-Token erzeugen.

**Empfehlung:** A.

Entscheid Fabian (22.12.2026): B – Zusätzlich zum Betreiber-Kommando auch in der Verwaltung durch den Inhaber (abweichend von der Empfehlung); Geheimnis einmalig anzeigen, Bestätigung und Protokoll nach Req 2.7 und 2.8.

## 12. OD-12 – Grenzen und Treffer-Obergrenze
**Frage:** Welche Grenzen gelten je Lese-Token?

**Bezug:** Req 7.1–7.3; Spec 03, 11.11.

- **A – Eigene, strenge Grenzen:** Eigene Token-Buckets für Suche und Dateiabruf, wenige
  gleichzeitige Streams, Obergrenze fürs Blättern je Suche; Startwerte werden in Aufgabe 50.5
  gemessen und in design.md festgehalten.
- **B – Grenzen der Webseiten-Schlüssel übernehmen:** Kein eigener Abgleich; die Werte sind aber auf
  viele Besucher einer Webseite ausgelegt, nicht auf einen einzelnen Mac.

**Empfehlung:** A.

Entscheid Fabian (22.12.2026): B – Grenzen und Startwerte der Lese-Schlüssel der Webseiten-Schnittstelle übernehmen, keine eigene Messung (abweichend von der Empfehlung).
