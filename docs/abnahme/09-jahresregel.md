# Nachweis Jahresregel – Spec 09, 30.2a

Stand 19.12.2026. Alle Testdaten sind synthetisch; für die Jahresgrenze wird ein Eingang im Jahr 2027 angenommen.

| Fall | Test | Ergebnis |
| --- | --- | --- |
| Upload, Mail, Scan: Belegdatum 31.12.2026 und 01.01.2027 | `DokumentBestaetigenGeschaeftsjahrTest.bestaetigtBelegjahrUnabhaengigVomEingangsweg` | Bestanden: Geschäftsjahre 2026 und 2027 |
| Generator: Belegdatum 31.12.2026 und 01.01.2027 | `jahreszuordnung.feature`: «Der Generator ordnet Belege am Jahreswechsel zu» | Bestanden: Geschäftsjahre 2026 und 2027 |
| Vorjahr trotz Eingang im Folgejahr | `jahreszuordnung.feature`: «Ein Beleg mit Datum 2026 wird auch bei Eingang 2027 dem Geschäftsjahr 2026 zugeordnet» | Bestanden |
| Fehlendes Datum und Jahreswechsel in Zürich | `jahreszuordnung.feature`: «Ohne Belegdatum zählt der Jahreswechsel in Zürich»; `eingangskorb-karte.spec.ts`: «nimmt ohne Belegdatum das Jahr des Eingangszeitpunkts in Zürich» | Bestanden: Eingangsjahr als Vorbelegung |
| Spätere Datumsänderung | `jahreszuordnung.feature`: «Eine Datumsänderung verschiebt das Geschäftsjahr, nicht die bestätigte Steuermarkierung»; `DokumentAendernTest` | Bestanden |
| Steuerjahr aus Belegdatum vorbelegt | `eingangskorb-karte.spec.ts`: «speichert einen Beleg von 2026 mit Eingang 2027 im vorbelegten Steuerjahr 2026» | Bestanden |
| Steuerjahr begründet korrigieren | `SteuerMarkierungenTest.mehrfachkorrekturVerlangtNeueBegruendungUndAblehnenBrauchtKeineAktiveKategorie`; `eingangskorb-karte.spec.ts`: «belegt das Steuerjahr mit dem Belegdatum vor und lässt die manuelle Änderung zu» | Bestanden; unbegründete Korrektur abgelehnt |
| Beide Mandanten | `jahreszuordnung.feature`: «Ein Beleg mit Datum 2026 wird auch bei Eingang 2027 dem Geschäftsjahr 2026 zugeordnet» und «Ein anderer Mandant behält sein manuell gewähltes Geschäftsjahr» | Bestanden: `urinet` folgt dem Belegdatum; `vhf-gsk` behält ein ausdrücklich gewähltes Geschäftsjahr |
| Vollständigkeitsbericht | `vollstaendigkeit.feature`: «Belege 2026 bleiben trotz Eingang 2027 im Vollständigkeitsbericht 2026» | Bestanden |
| Jahresexport | `jahreszuordnung.feature`: «Ein Beleg von 2026 mit Eingang 2027 bleibt im Jahresexport 2026»; `JdbcExportBelegeTest.belegdatum2026BleibtBeiEingang2027ImExport2026` | Bestanden |

Die drei Eingangswege Upload, Mail und Scan sind bei der gemeinsamen Bestätigung mit ihrer jeweiligen Quelle geprüft;
der Test bildet nicht den vollständigen Eingang über den jeweiligen Kanal ab. Der Generator ist über seine Schnittstelle
geprüft. `vhf-gsk` ist nicht für die erzwungene Jahreszuordnung konfiguriert; sein abweichendes Verhalten ist ausdrücklich
mitgeprüft. Die manuelle Prüfung des Steuerjahresabschlusses und die Prüfung dieses Nachweises bleiben bei Fabian.
