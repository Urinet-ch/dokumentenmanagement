# Nächster Deploy: Änderungen und Prüfpunkte

## Vergleichsstand

Am 01.01.2027 waren die Deploys auf `082f07b19` (Lauf
[53109824068](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/53109824068))
und anschliessend auf `315d75d4c` (Lauf
[53124031468](https://github.com/Urinet-ch/dokumentenmanagement/actions/runs/53124031468)
um 11:41) erfolgreich. Der letzte Deploy-Stand ist `315d75d4c`.

Dieses Dokument vergleicht `315d75d4c` mit `origin/main` auf
`b936aa6045785a4e1f93166392e2fc4f96a9c37a`. Änderungen, die nach diesem
`origin/main`-Stand dazukommen, sind hier nicht berücksichtigt.

## Änderungen seit dem letzten Deploy

- **Datenbank:** Das Mandanten-Changeset `265-chat-wiederholung` ergänzt die
  Chat-Nachrichten um eine Wiederholungskennung und sichert deren Eindeutigkeit.
  Es wird je Mandantenschema angewendet.
- **Verhalten:** Wiederholte Anfragen in Chat-, Import-/Kontakt-, Steuer- und
  Wissensabläufen verwenden den gespeicherten Stand, statt denselben Vorgang
  nochmals auszuführen. Die Chat-Antwort lässt sich so einer wiederholten Anfrage
  zuordnen. Beim Kontakt- und CSV-Abgleich bleiben PLZ mit Buchstaben unterscheidbar;
  sie werden nicht mehr pauschal auf Ziffern reduziert. Beim Ändern einer
  Benutzer-E-Mail wird äusserer Leerraum für den Vergleich entfernt.
- **Konfiguration:** Im Vergleich gibt es keine Änderungen an produktiven
  Konfigurationsdateien, Compose-Dateien oder Secret-Referenzen. Für dieses Delta
  ist keine zusätzliche produktive Konfiguration dokumentiert.

## Prüfpunkte

1. Den erfolgreichen Abschluss der Mandantenmigration und den Start der API
   prüfen. Der Deploy-Nachweis bezieht sich auf den gewählten Release-Commit.
2. Chat-Anfragen bei einer Wiederholung prüfen; zudem die betroffenen Import-,
   Kontakt-, Steuer- und Wissensabläufe auf wiederholtes Absenden prüfen. Bei
   Benutzeränderungen die Erkennung einer unveränderten E-Mail-Adresse prüfen.
3. Die produktiven Funktionen und die Readiness gemäss
   [Deploy und Rollback](./deploy-rollback.md) prüfen.

## Nach dem Deploy noch manuell offen

- Den Prüflauf `volltext-nfc` je Mandant zuerst ohne Schreiboption ausführen,
  das Ergebnis Fabian vorlegen und erst nach Freigabe den Schreiblauf ausführen.
  Siehe [Volltexte nach NFC normalisieren](./volltext-nfc-nachberechnen.md).
- K11 ist mit Entscheid vom 31.12.2026, Aufgabe 29.8a und den Seed-Regeln
  entschieden. Für bestehende Archive beschreibt
  [Spec 09](../../.kiro/specs/09-produktivimport/design.md) die manuelle
  Aktivierung über `GET /api/v1/konfiguration` und `PUT /api/v1/konfiguration`.
  Ein Repo-Nachweis, ob sie nach den Deploys erfolgt ist, liegt nicht vor; die
  Aktivierung bzw. ihr Status ist noch zu prüfen. Es fehlen weder eine
  K11-Entscheidung noch Startwerte.
- Das Mac-Werkzeug auf denselben Quellstand wie das Archiv bringen und lokal
  prüfen. Siehe [Mac-Anleitung](./lokale-vorschlaege-mac.md).
- Die Mailfilter auf die geänderten Alarm-Betreffe prüfen und nötigenfalls
  anpassen.
- Beim ersten Manifestlauf nach Changeset `262-manifest-append-only` prüfen,
  dass der einmalige Altbestand enthalten ist.
