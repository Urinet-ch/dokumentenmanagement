---
inclusion: always
---

# Struktur und Namen

## Repository `Urinet-ch/dokumentenmanagement`
```
dokumentenmanagement/
├── CLAUDE.md                Einstieg für Agenten (bindet die Steering-Dateien ein, Parallelbetrieb)
├── AGENTS.md                Verweis für GitHub Copilot auf CLAUDE.md (keine eigenen Regeln)
├── .kiro/
│   ├── steering/            product.md, tech.md, structure.md
│   └── specs/
│       ├── 01-archiv-kern/  requirements.md, design.md, tasks.md
│       ├── 02-abgleich-chat/
│       ├── 03-zweiter-mandant/
│       ├── 04-wissensbasis/
│       ├── 05-mandanten-konfiguration/
│       ├── 06-verwaltung-einstellungen-benutzer/
│       ├── 07-einfuehrung-hilfe/   Einführung für neue Benutzer, Benutzeranleitung «Hilfe»
│       └── 09-produktivimport/     Scan-Eingang, Stapel, Quellen, Dubletten, Vollständigkeit (Spec 09)
├── backend/                 Quarkus (API + Worker), liefert die PWA über Quinoa aus
│   ├── compose-devservices.yml   MinIO und Mailpit als Compose Dev Services (dev und Tests)
│   └── src/main/java/ch/urinet/archiv/
│       ├── mandant/         Mandant, TenantResolver, Provisionierung
│       ├── sicherheit/      Rollen, API-Tokens, Verschlüsselung
│       ├── dokument/        Dokument, Metadaten, Status, Versionen
│       ├── dokumentart/     Dokumentarten, Zusatzfelder, Aufbewahrung
│       ├── ablage/          S3-Zugriff, Object Lock, Prüfsummen
│       ├── verarbeitung/    Auftragsschlange, Normalisieren, OCR, Indexieren
│       ├── ki/              Metadaten-Extraktor, Beispiele, Embeddings, Chat (Spec 02)
│       ├── kontakt/         Kontakte, Verkaufschancen, Partner-Abgleich
│       ├── importe/         CSV-Import CRM, Drive-Import, Quellenregister und Quellläufe (Spec 09)
│       ├── stapel/          Scan-Eingang, Stapelverarbeitung, Trennblätter (Spec 09)
│       ├── vollstaendigkeit/   Vollständigkeitsbericht und Begründungen von Lücken (Spec 09)
│       ├── suche/           Volltext, Filter, später Hybridsuche
│       ├── protokoll/       Zugriffsprotokoll, Tages-Manifest
│       ├── export/          Jahresexport (Spec 02)
│       ├── integration/     abaninja/, mail/, webseite/ (Spec 02/03; Webseiten-Schnittstelle /public/, bisher wordpress/)
│       ├── wissen/          Wissensbasis: Seiten, Ingest, Freigabe, Lint, OKF-Export (Spec 04)
│       ├── konfiguration/   Konfiguration je Mandant: Versionen, Klassifikationen, Regeln, KI-Texte, Konfigurationsdatei (Spec 05)
│       └── gemeinsam/       Fehler (Problem Details), Zeit, Geld
│   └── src/main/resources/
│       ├── db/public/       Liquibase: Mandantenregister, Aufträge, API-Clients
│       ├── db/mandant/      Liquibase: Schema je Mandant
│       ├── seed/<code>/konfiguration.json   Konfiguration je Mandant, einschliesslich Dokumentarten (Spec 05)
│       └── seed/_alle/dokumentarten-wissen.json   Art WISSENSQUELLE für jeden Mandanten (Spec 04)
│   └── src/test/resources/features/<fachbereich>/   Cucumber-Features (@req-<x.y>, je Datei genau ein @spec-NN); Spec 04 unter features/wissen/, Spec 05 unter features/konfiguration/, Spec 06 unter features/verwaltung/, Spec 07 unter features/hilfe/, Spec 09 unter features/produktivimport/
├── frontend/                Angular PWA (Build über Quinoa)
│   ├── public/anleitung/    Benutzeranleitung als Markdown, eine Datei je Abschnitt (Spec 07)
│   └── src/app/
│       ├── erfassen/  eingangskorb/  suche/  dokument/  importe/  chat/  verwaltung/  wissen/ (Spec 04)  hilfe/ (Spec 07)
│       └── gemeinsam/       Auth, API-Client (aus OpenAPI generiert), Offline-Warteschlange
├── tools/
│   ├── archiv_client.py     Client für rechnung_gen.py und urinet_pdf.py
│   ├── drive_import/        Java-CLI (Picocli) für den Drive-Altbestand
│   └── golden_synth/        Python-Generator für synthetische Golden-Belege (Req 0.10); Ausgabe nur ausserhalb des Repos
├── wordpress/urinet-archiv-plugin/   (Spec 03)
├── deploy/
│   ├── infomaniak/compose.yml   Produktion: Dienste mit Traefik-Labels, Secrets als Dateien
│   ├── infomaniak/sftp/     Dienst sftp (Scan-Eingang, Apache MINA SSHD), eigenes Maven-Projekt (Spec 09, ADR-016)
│   ├── keycloak/realm-export.json
│   ├── keycloak/realm-test.json   nur dev und Tests: Export plus Testbenutzer und Client archiv-test
│   ├── backup/              Verschlüsselung und Export für die zentrale Sicherung
│   └── probe/compose.yml    Restore-Probe: Projekt archiv-probe auf der Stufe-B-VPS, archiv.stufe=P (nur hier zulässig), Netz internal, ohne Traefik-Labels (Spec 01, Req 16.23, 16.24)
├── .github/workflows/       CI, Deploy (SSH-Bundle, Health-Prüfung)
└── docs/
    ├── umsetzungsplan.md
    ├── verfahrensbeschreibung.md   «Erfassen und Archivieren» (GeBüV)
    ├── wiederherstellung.md        Anleitung zur Wiederherstellung (Req 16.3)
    ├── sicherheit/          Security Review (Spec 13): Bedrohungsmodell, Endpunkt-Inventar (erzeugt), Prüfliste Betrieb, Bericht
    ├── spikes/              Spike-Berichte aus Welle 0
    ├── vertrag/             Verweise auf AVV (Infomaniak, KI)
    └── adr/                 Architekturentscheide (ADR-001 …)
```

## Paketstruktur je Fachbereich (hexagonal)
Jeder Fachbereich unter `ch/urinet/archiv/<fachbereich>/` gliedert sich gleich:
```
<fachbereich>/
├── domain/          Records, Invarianten, Domain-Services – ohne Quarkus, JPA oder Jackson
├── application/     Anwendungsfälle und Ports (in: Use Cases, out: z. B. AblagePort, KiPort, OcrPort)
└── adapter/
    ├── in/rest/     DokumentResource, DTOs
    ├── in/job/      Auftrags-Handler des Workers
    └── out/         persistence/, s3/, ki/, ocr/, … – Implementierungen der Ports, je mit Dev-Stub
```
ArchUnit prüft: `domain` hängt von nichts ab, `application` nur von `domain`, `adapter` von `application` und `domain`; Fachbereiche greifen nur über `application` aufeinander zu.

## Namen
- **Fachbegriffe auf Deutsch** in Klassen, Tabellen und REST-Pfaden: `Dokument`, `Dokumentart`, `Kontakt`, `Mandant`, `Eingangskorb`, `Auftrag`, `ImportLauf`, `ZugriffProtokoll`, `Manifest`.
- Technische Begriffe englisch: `Repository`, `Resource`, `Service`, `Port`, `Adapter`, `Config`, `Dto`.
- Klassen: `DokumentResource`, `DokumentService`, `DokumentRepository`, `DokumentDto`, `AblagePort`.
- Tabellen und Spalten `snake_case`, Singular: `dokument`, `dokument_datei`, `dokument_finanz`, `import_lauf`.
- Enums als Text speichern: `status IN ('NEU','VERARBEITUNG','EINGANGSKORB','ARCHIVIERUNG','ARCHIVIERUNG_FEHLER','ARCHIVIERT','FEHLER','VERWORFEN')`; `vertraulichkeit IN ('NORMAL','INTERN','PERSONAL')`.
- REST: Plural, Kleinschreibung: `/api/v1/dokumente`, `/api/v1/dokumente/{id}/wiederholen`, `/api/v1/importe/crm`.
- API-Token-Scopes: `generator`, `import` (Spec 01; Spec 09 ergänzt: `import` erreicht zusätzlich die Prüfsummen-Abfrage und Start, Meldung und Abschluss von Quellläufen, Spec 09, 10.9), `webseite-lesen` und `webseite-erfassung` (Webseiten-Schlüssel, Spec 03, Requirement 12; bisher `wordpress` als Site-Key, geändert 13.11.2026).
- Webseiten-Schnittstelle: Pfade unter `/public/v<n>` (Lesen) und `/public/v<n>/erfassung`; Vertrag `docs/schnittstelle/public-v<n>.yaml` (Spec 03, Requirement 11, ADR-014).
- Branches `feature/<spec>-<aufgabe>-<stichwort>` (z. B. `feature/01-2.6-ocr`), Commits nach Conventional Commits, Text deutsch, Verweis auf das Kriterium als `req-<x.y>`: `feat(verarbeitung): OCR mit OCRmyPDF (req-5.1)`. `A1`–`A19` bezeichnen nur die Zeilen der Rechtematrix (Spec 01, Requirement 2.6; A15–A19 aus Spec 04, Requirement 12.1); Spec 09 ergänzt A25–A29 (Requirement 15.1).

## Belegnummern (Erkennung und Validierung)
| Art | Muster | Beispiel |
| --- | --- | --- |
| Ausgangsrechnung | `^\d{4}-\d{3}$` | `2026-003` |
| Altbestand AbaNinja | `^R\d{4}$` | `R0001` |
| Offerte | `^O-\d{4}-\d{3}$` | `O-2026-005` |
| Lieferantenbeleg (AbaNinja) | `^F\d{4}$` | `F0003` |

Die Muster ändern die Art nur, wenn Urinet der Aussteller ist (eine Lieferantenrechnung `2026-123` bleibt Lieferantenrechnung).
Spec 05 ergänzt (Spec 05, Req 2.3): Die Tabelle nennt die Werte des Mandanten `urinet`; gepflegt werden sie in seiner
Konfiguration als `belegnummer_muster` der Arten, «Aussteller» heisst dort `selbst_ausgestellt` mit `kennungen`. Die
Ausgangsrechnung steht dort als `^(?<jahr>\d{4})-(?<nr>\d{3})$`, die Offerte als `^O-(?<jahr>\d{4})-(?<nr>\d{3})$` und
der Lieferantenbeleg als `^F(?<nr>\d{4})$` (gleiche Treffer, mit benannten Gruppen für die Regel `FOLGE`).
