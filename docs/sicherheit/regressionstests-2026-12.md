# Regressionstests zu nachgeprüften Befunden

| Kennung | Testklasse/Szenario |
| --- | --- |
| SR-B1-01 | `MandantEigentuemerTest#appRolleAendertImRegisterNurEinstellungen`, `#registerLehntAbweichendenSchemanamenAb`, `#registerSchreibtUeberDenEigentuemer`; `JdbcMandantVerzeichnisTest#abweichendeSchemasWerdenAlsNichtVerfuegbarBehandelt`; `PanacheMandantRegisterTest#abweichendesRegisterSchemaWirdVerweigert` |
| SR-B1-03 | `ArchitekturTest#architekturregelMandantHerkunft`, `#mandantNieAusDerAnfrage`, `#keinMandantCodeFeldInRest` |
| SR-B2-01 | `RealmExportKeycloakTest#zugangZuruecksetzenWiderruftPwaEinwilligungUndToken`, `#pwaAbmeldungBeendetDieErneuerung`, `#widerrufenesTokenWirdAnDerApiAbgelehnt`, `#abgelaufenesTokenWirdAnDerApiAbgelehnt` |
| SR-B3-01 | `features/protokoll/stapel-vorschau.feature` (`@spec-01 @req-10.2`, `@spec-01 @req-10.8`): «SR-B3-01: Seitenvorschau und Protokoll», «SR-B3-01: Seitenvorschau ohne Proxy-Header», «SR-B3-01: Seitenvorschau ohne Dokumentverweis», «SR-B3-01: Transaktion der Seitenvorschau»; `features/produktivimport/stapel-vorschau.feature` (`@spec-09 @req-15.1`): «Treuhänder sieht keine Seiten unbestätigter Dokumente im Firmenmandanten», «Treuhänder sieht die Seite eines bestätigten Dokuments im Firmenmandanten», «Geschäftsstelle sieht die Seite eines unbestätigten Dokuments im Firmenmandanten», «Inhaber sieht die Seite eines unbestätigten Dokuments im Firmenmandanten», «SR-B3-01: Treuhänder sieht die Vorschau mit aktiver Jahresfreigabe», «SR-B3-01: Sichtbarkeit der Seitenvorschau im Privatmandanten» |
| SR-B5-03 | `MailTeileTest#mimeTiefeAnDerGrenzeUndDarueber`, `#zeitgrenzeUndGrosserHtmlText`, `#zeitgrenzeGiltAuchBeiDerHtmlBereinigung` |
| SR-B6-01 | `features/integration/mail-eingang.feature` (`@spec-02 @req-1.2 @req-1.4`): «Ein bestätigter und zugelassener Absender wird erfasst», «Eine Mail eines nicht zugelassenen Absenders kommt in die Quarantäne, das Archiv erfasst nichts», «Eine Mail ohne bestätigte Absenderprüfung kommt in die Quarantäne», «Ein negatives Prüfergebnis des konfigurierten Servers führt zur Quarantäne» |
| SR-B6-02 | `JdbcQuellenRegisterTest#gmailGeheimnisIstAnServerangabenGebundenUndAenderungenVerwerfenEs` |
| SR-B8-01 | `MandantEigentuemerTest#laufzeitDatenquelleVerwendetAppRolle`, `#appRolleNurDml`; `ArchivMainDatenbankKommandoTest#betriebskommandosNutzenEigentuemerNurFuerMandantenanlageUndAbbau` |
| SR-B8-04 | `MandantVollexportDbTest#protokollDatenWerdenMandantengetrenntGelesenUndVerhindernVeraltetenExport`; `MandantAbbauTest#nichtManifestierteProtokollzeilenBlockierenDeaktivierung`; `features/mandant/vollexport-abbau.feature` (`@spec-03 @req-8.2`, `@spec-03 @req-8.3`): «Das ZIP enthält Dokumente, Protokolle und Manifest mit stimmenden Prüfsummen», «Nicht manifestierte Protokollzeilen verhindern die Deaktivierung» |

Die Zuordnung lässt sich lokal mit `python3 tools/pruefe_regressionstest_zuordnung.py` prüfen.
