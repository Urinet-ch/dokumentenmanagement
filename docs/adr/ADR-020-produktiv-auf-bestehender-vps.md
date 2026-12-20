# ADR-020: Produktivbetrieb auf der bestehenden VPS (Variante B)

**Status:** Angenommen im Kern – entschieden von Fabian am 28.11.2026 (Variante B aus der Entscheidungshilfe
PR #731); die Schutzmassnahmen und Gates sind vorgeschlagen 28.11.2026, entschieden mit dem Merge des Spec-PR.
Löst ADR-010 teilweise ab (Punkte 5 und 6 sowie die Alternative «Dauerhaft auf der bestehenden VPS»).

**Datum:** 28.11.2026

**Nachtrag Fabian 16.12.2026:** Ein letzter Stufe-A-Deploy entfällt. Für den Wechsel genügt der
Restore-Lauf vom 15.12. für `urinet` auf Stufe A. Zweitkopie und Restore-Probe des privaten Mandanten
auf Stufe B, die Auftragsalarme sowie Prüfliste Betrieb, passiver ZAP-Lauf und Freigabe des
Abschlussberichts bleiben vor den ersten echten Belegen erforderlich. Bis zur Auftragsalarmierung
werden die Aufträge täglich von Hand geprüft. Bei fehlgeschlagenem B-Deploy bleiben die Eingänge
geschlossen; Korrektur per PR und erneutem Deploy, kein Rückbau auf A. Siehe
[Checkliste echte Belege](../betrieb/start-echtbelege.md).

**Nachtrag Fabian 12.12.2026 (soweit abweichend ersetzt durch 16.12. oben):** Das geplante Go für Stufe B am 18.12. erfolgt ohne echte Belege. Aktiver
Penetrationstest und echte Belege folgen erst nach Behebung der hohen Befunde; der Test braucht eine getrennte
Testinstanz und einen menschlichen Prüfer. Die gesonderte Freigabe echter Belege bleibt offen. Die Restore-Probe
ist am 16.12. vorgesehen; 31.6 folgt nach dem Start. Siehe
[Go/No-go-Unterlage](../betrieb/go-no-go-18-12.md). Der Nachtrag vom 11.12. ist insoweit überholt.

**Nachtrag 11.12.2026 (Entscheid Fabian):** Go und Stichtag neu 18.12.2026 statt 31.12.2026 bzw. 01.01.2027;
Leistungsmessung 31.6 darf nach dem Start erfolgen und ist kein Wechsel- oder Go-Gate. Der letzte Stufe-A-Deploy
und der Stufe-B-Deploy finden beim Wechsel am 17.12. statt; Schreibstopp ist am 16.12. Testdaten werden erst nach
Ablauf aller Sperren und mindestens 24 Stunden nach dem letzten Upload gelöscht. Reicht der tatsächliche Abstand
nicht, werden Löschung und Stufe-B-Deploy verschoben. Das damalige Plattformbudget beträgt 2400 MiB / 1.7 CPU für
beide Stufen, API 1024 MiB (#1202); Entscheid Fabian 12.12.2026: neu 3040 MiB / 1.7 CPU gleichzeitig. Die CPU-Grenze bleibt gemäss #1197 unverändert. Die übrigen Gates,
insbesondere die Restore-Probe, und der Bestandstermin 31.01.2027 bleiben. Die nachfolgenden Daten und Aussagen
zur Messung vor dem Stichtag geben den historischen Entscheid vom 28.11. wieder.

## Kontext
- ADR-010 sah zwei Plattformen vor: Stufe A auf der bestehenden VPS nur mit Testdaten und Stufe B auf einer
  eigenen VPS, bevor echte Belege ins Archiv kommen (Req 16.15, 16.17). Begründung: Die bestehende VPS teilt das Netz
  «web» mit anderen Apps und hatte keine Reserven.
- Die VPS wurde am 23.11.2026 erweitert (tech.md); Fabian hat am 24.11.2026 entschieden, sie so zu belassen. Das
  Budget war zunächst 2048 MiB / 1.5 CPU, mit `sftp` 2144 MiB / 1.6 CPU (Entscheide bis 28.11.2026). Seit
  #1202 vom 11.12.2026 galt für beide Stufen höchstens 2400 MiB / 1.7 CPU einschliesslich `sftp`; die API erhält
  1024 MiB. Entscheid Fabian 12.12.2026: 3040 MiB / 1.7 CPU gleichzeitig. Die CPU-Grenze von Stufe B bleibt gemäss #1197 unverändert.
- Spec 09 legt den Stichtag auf den 01.01.2027 und den Import des Bestands 2026 bis 31.01.2027 (E7). Die
  Entscheidungshilfe `docs/betrieb/start-echtbelege.md` (PR #731) stellte drei Varianten zur Wahl: A (Pilot mit
  Kopien), B (bestehende VPS wird produktiv), C (Stufe B auf eigener VPS nach Spec).

## Entscheid
1. **Variante B** (Fabian, 28.11.2026): Die bestehende VPS wird produktiv. Eine zweite VPS wird nicht bestellt. Der
   damalige Stichtag war der 01.01.2027; er wurde am 11.12.2026 auf den 18.12.2026 vorgezogen. Der Bestand 2026 ist
   bis 31.01.2027 importiert.
2. **Stufe B bleibt als Begriff:** Stufe B heisst Produktivbetrieb (`archiv.stufe=B`, produktive Sperren, Sicherung
   mit Aufbewahrung), jetzt auf derselben VPS wie Stufe A. Stufe A endet mit dem Wechsel (Req 16.17).
3. **Gates vor dem ersten echten Beleg** (Spec 01, Welle 31): Testdaten der Stufe A verwerfen, Stufenwerte der
   Stufe B, produktiver Bucket und Zeitstempeldienst, Sicherung mit Zweitkopie und grüne Restore-Probe, Überwachung,
   Speichermessung, Schutzmassnahmen; Go/No-go nach `docs/betrieb/start-echtbelege.md`.
4. **Schutzmassnahmen gegen die geteilte VPS:** nur `api` und `kc` am Netz «web», übrige Dienste nur intern, kein
   Zugriff anderer Apps an Traefik vorbei dank eigenem Netz nur für Traefik und das Archiv (Req 16.28); Geheimnisse nur im Archiv (Req 16.29); Limits im Budget und
   Alarm bei Speicherabbruch oder kranker anderer App (Req 16.30); Wiederaufbau auf einer neuen VPS beschrieben
   (Req 16.31).
5. **Entscheide vom 28.11.2026 zu den offenen Punkten** (Fabian): Leistungsmessung vor dem Stichtag, verfehlte
   Ziele als Entscheid an Fabian, kein automatischer Stopp; eigenes Netz für Traefik und das Archiv im Infra-Repo;
   Zugangsdaten und Schlüssel der Stufe A bleiben, nur Testdaten werden bereinigt; Restore-Probe mit angehaltener API
   im Wartungsfenster, ohne Zusatzbudget; damals Budget 2144 MiB / 1.6 CPU inklusive `sftp` (E11); seit dem Entscheid Fabian vom 11.12.2026 gilt für beide Stufen 2400 MiB / 1.7 CPU inklusive Werkzeug-Dienst und API 1024 MiB; Entscheid Fabian 12.12.2026: 3040 MiB / 1.7 CPU. Zielzeit für den
   Wiederanlauf: ein Arbeitstag (Req 16.31, entschieden 30.11.2026).
6. **Aufbau wie Stufe A:** API und Worker in einem Container, Deploy-Ziel und DNS unverändert. Ein getrennter Worker
   braucht einen Entscheid über das Budget.

## Betrachtete Alternativen
- **Variante A – Pilot mit Kopien echter Belege auf Stufe A:** Nicht gewählt. Kopien echter Belege sind echte Belege;
  Stufe A mit verkürzten Sperren und Testschlüsseln ist dafür nicht gebaut.
- **Variante C – Stufe B auf einer eigenen VPS nach ADR-010:** Nicht gewählt. Zusätzliche Bestellung, Einrichtung,
  DNS-Wechsel und Rückbau der Stufe A vor dem Stichtag; Fabian hat die VPS am 24.11.2026 bewusst unverändert gelassen.
- **Stichtag verschieben:** Im Entscheid vom 28.11.2026 nicht gewählt; am 11.12.2026 wurde Go und Stichtag auf den
  18.12.2026 vorgezogen (Spec 09, E7).

## Folgen
- **Positiv:** Keine zweite Plattform, kein DNS- und Deploy-Ziel-Wechsel; die Erfahrungen aus Stufe A gelten direkt
  für die Produktion.
- **Negativ, Risiken:**
  - Das Archiv mit echten Belegen teilt die VPS mit anderen Apps. Eine Schwachstelle in einer anderen App oder im
    Betriebssystem trifft auch das Archiv; Container am Netz «web» erreichen `api` und `kc` heute an Traefik vorbei;
    darum ein eigenes Netz nur für Traefik und das Archiv (Req 16.28, Aufgabe 31.10).
  - Eine einzige VPS ohne Ausweichmaschine: Fällt sie aus, ist das Archiv bis zum Wiederaufbau nicht erreichbar.
    Die Daten tragen Object Lock, Manifeste, Zweitkopie und Restore-Probe (ADR-007, ADR-008); der Wiederaufbau ist
    beschrieben (Req 16.31).
  - Ressourcen: Das Archiv bleibt im Budget von 3040 MiB / 1.7 CPU inklusive `sftp` und Werkzeug-Dienst (Entscheid Fabian 12.12.2026; zuvor 2400 MiB / 1.7 CPU); OCR läuft im eigenen Werkzeug-Dienst, und die
    Restore-Probe hält die API in einem Wartungsfenster an; das Archiv ist dann nicht erreichbar (Req 16.30). Ob die Leistungsziele
    (Req 16.16) damit erreicht werden, zeigt erst die Messung nach Req 16.26.
  - Der private Probe-Schlüssel liegt auf einer VPS, die auch andere Apps betreibt (nur root-lesbar, Req 16.29).
  - Zugangsdaten, Daten- und Manifest-Schlüssel der Testphase gelten produktiv weiter (entschieden von Fabian am
    28.11.2026): Wer sie in der Testphase sehen konnte, kann sie weiter nutzen, und Testdaten wurden mit demselben
    Manifest-Schlüssel signiert. Der Wechsel prüft darum, dass keine Testbenutzer, Test-Tokens und
    Test-Webseiten-Schlüssel übrig bleiben (Aufgabe 31.7).
  - Der Zeitplan bis zum Stichtag ist knapp: Der Wechsel folgt auf den synthetischen Probelauf (Spec 09, 29.10).
- **Umsetzung:** Spec 01, Welle 31 (31.1–31.10); Spec 09, 30.1 setzt sie voraus.

## Verweise
- Spec 01, Req 16.1, 16.3, 16.15, 16.17, 16.18, 16.26, 16.28–16.31; Aufgaben 1.10, 5.4, 5.5, 5.8, 5.9, 5.11, 31.1–31.10
- Spec 09, Req 16.2, E7, E11; Aufgabe 30.1
- `docs/betrieb/start-echtbelege.md`; ADR-007, ADR-008, ADR-010
