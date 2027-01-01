# Ladegrösse der Web-App

Messung vom 01.01.2027: Produktionsbau mit `npm ci` und `npm run build -- --stats-json`, jeweils anhand der zugehörigen Lock-Datei. Vergleich: `v1.0.0` (`1dcb04ef4`) und `origin/main` vor diesem Bericht (`b936aa604`). Der Bericht verändert keine Anwendung; vorher und nachher sind daher identisch.

Alle Zahlen sind **Bytes**: unkomprimierte Dateien und lokal mit gzip Stufe 9 einzeln komprimierte Dateien. Summen addieren die einzelnen gzip-Grössen; tatsächlich übertragene Bytes hängen von Server, Browser, Cache und Kompression ab. Es handelt sich um Bauartefakte und statische Importgraphen, nicht um eine Netzwerkmessung.

| Bauartefakt | v1.0.0 roh | v1.0.0 gzip | Vorher/nachher roh | Vorher/nachher gzip |
| --- | ---: | ---: | ---: | ---: |
| Angular-Initialbudget: JS und CSS | 982’121 | 229’174 | 688’646 | 191’140 |
| Initialbudget und statische Imports der Startroute | 982’121 | 229’174 | 1’006’520 | 239’253 |
| Service Worker: App-Vorabruf einschliesslich Initialdateien | 12’860’764 | 4’044’048 | 12’959’445 | 4’075’963 |
| Service Worker: Anleitung-Vorabruf | 135’795 | 59’571 | 148’537 | 64’518 |

Das Initialbudget umfasst weder HTML, Schrift und Icons noch separat nachgeladene Startrouten-Chunks; die zweite Zeile ergänzt deren statische JS-Abhängigkeiten. Bei v1.0.0 war die Startseite bereits im Initialbündel. Laufzeitabhängige weitere Importe, API-Antworten, Schriftdateien, Service-Worker-Laufzeit und Browser-Overhead sind nicht enthalten. Die tatsächliche erste Ansicht hängt von Anmeldung und Navigation ab. Die beiden Vorabruf-Zeilen sind **keine Zusatzmenge zur ersten Zeile**, sondern enthalten teilweise dieselben Dateien; Abrufe können aus dem Cache bedient werden.

## Einordnung

- Alle Seitenrouten einschliesslich Start und Anmeldung sind bereits dynamisch; die Hilfeseitenleiste wird beim Öffnen nachgeladen. Das frühere Initialbündel enthielt Start und Rückruf direkt.
- Im aktuellen `main` trägt der gemeinsame Textkatalog rund 168 kB und Angular Core/Router zusammen rund 219 kB zum unkomprimierten JS bei (Build-Metadaten, keine isolierten Transfergrössen). Der generierte Dokumente-Service trägt rund 25 kB bei und wird für den Zähler in der Navigation benötigt. Ein kleiner, sicherer doppelter Seitenimport mit klarem Gewinn war nicht erkennbar.
- Der Scanner-Worker enthält rund 10,79 MB OpenCV und ist der mit Abstand grösste einzelne Teil. Der Service Worker lädt `/*.js` und die Anleitung beim Installieren vor; dadurch bleiben Scanner, Seiten und Hilfe auch offline verfügbar. Ein verzögerter Vorabruf würde diesen Offline-Vertrag verändern und wurde nicht vorgenommen. Schriften und Icons gehören zur lazy-Assetgruppe und werden je nach Bedarf geladen.
- Die Budgets bleiben unverändert: `initial` warnt ab 500 kB und bricht ab 1 MB ab; Komponentenstile warnen ab 4 kB und brechen ab 8 kB ab. Der aktuelle Bau warnt bereits bei 688’646 Bytes initial sowie bei zwei Komponentenstilen. Die Warnschwellen schlagen somit regelmässig an; ein höherer Grenzwert würde die bestehende Prüfung lockern und ist hier ausgeschlossen. Der 1-MB-Abbruch bleibt ein Wachstumsschutz.

## Einzelne JS- und CSS-Teile

Alle beim Bau erzeugten JS- und globalen CSS-Dateien; gemeinsam genutzte Chunks erscheinen einmal. Die Zuordnung nennt den Einstiegspunkt oder den grössten Eingangsbeitrag und ist kein Beweis, dass der gesamte Chunk nur von dieser Seite verwendet wird. Dateien unter `ngsw*.js`, HTML, Schrift, Icons und Anleitung sind keine Angular-Chunks und stehen nicht in diesen Tabellen.

### v1.0.0 (`1dcb04ef4`)

| Datei | Einstieg / grösster Beitrag | Roh | gzip |
| --- | --- | ---: | ---: |
| `worker-HGPG2JE4.js` | `erfassen/handy/scanner/scanner.worker.ts` | 10’803’890 | 3’517’087 |
| `main-HI5RR2RD.js` | `src/main.ts` | 961’863 | 224’537 |
| `chunk-CiJdiQHr.js` | `eingangskorb/eingangskorb.ts` | 102’248 | 25’704 |
| `chunk-BFinaxj7.js` | `dokument/dokument-ansicht.ts` | 99’937 | 25’062 |
| `chunk-Cd_XSc88.js` | `verwaltung/dokumentarten/verwaltung.ts` | 89’450 | 18’832 |
| `chunk-ZvmBKrGg.js` | `kontakte/kontakt-detail.ts` | 51’207 | 10’831 |
| `chunk-Cgu7ogOx.js` | `verwaltung/einstellungen/einstellungen.ts` | 49’343 | 12’456 |
| `chunk-CINgsxzH.js` | `@angular/forms/fesm2022/forms.mjs` | 45’127 | 10’821 |
| `chunk-Bo8sYf8u.js` | `verwaltung/api-tokens/api-tokens.ts` | 40’071 | 11’765 |
| `chunk-BoyaLqk8.js` | `erfassen/handy/handy-erfassung.ts` | 39’100 | 11’114 |
| `chunk-Dw5-oxq4.js` | `wissen/wissen-entwuerfe.ts` | 35’726 | 9’054 |
| `chunk-B7nnuwr2.js` | `chat/chat.routes.ts` | 35’541 | 10’417 |
| `chunk-BXEyrOVL.js` | `verwaltung/benutzer/benutzer-detail.ts` | 34’471 | 8’415 |
| `chunk-Jc4MJey2.js` | `suche/suche.ts` | 34’337 | 9’659 |
| `chunk-BcvczLs4.js` | `@angular/material/fesm2022/checkbox.mjs` | 30’895 | 5’777 |
| `chunk-BIrbjwvj.js` | `wissen/wissen-seite.ts` | 27’440 | 7’168 |
| `chunk-CVIpc5bM.js` | `importe/import-lauf.ts` | 25’340 | 7’588 |
| `chunk-D4XpCdbO.js` | `quellen/quellen.ts` | 22’301 | 6’075 |
| `styles-C7UKLPTD.css` | `angular:styles/global:styles` | 20’258 | 4’637 |
| `chunk-TX9fssMB.js` | `stapel/stapel.ts` | 18’474 | 5’288 |
| `chunk-itQaxWHL.js` | `chat/chat-auswertung.ts` | 18’311 | 5’380 |
| `chunk-CdnwPMN0.js` | `verwaltung/benutzer/benutzer-liste.ts` | 17’866 | 5’478 |
| `chunk-CB-xsmIb.js` | `kontakte/kontakte.ts` | 16’837 | 5’462 |
| `chunk-BVyqga0G.js` | `erfassen/handy/warteschlange/warteschlange.service.ts` | 16’825 | 6’092 |
| `chunk-D_Bp-8O4.js` | `steuer/steuer-uebersicht.ts` | 16’750 | 5’265 |
| `chunk-BIovDnez.js` | `wissen/wissen-index.ts` | 15’445 | 4’634 |
| `chunk-Bny4Q0_U.js` | `verwaltung/protokoll/protokoll.ts` | 15’122 | 4’991 |
| `chunk-R9GUW7wy.js` | `trennblaetter/trennblaetter.ts` | 14’713 | 5’456 |
| `chunk-C3dhmkoj.js` | `hilfe/anleitung-text.ts` | 13’666 | 4’806 |
| `chunk-E2sUbpu3.js` | `wissen/wissen-einstellungen.ts` | 12’411 | 3’893 |
| `chunk-CbmOldTj.js` | `export/export.ts` | 12’167 | 4’311 |
| `chunk-BdBCePSQ.js` | `konto/konto-seite.ts` | 12’070 | 3’756 |
| `chunk-elKwbWqB.js` | `@angular/material/fesm2022/progress-bar.mjs` | 12’052 | 2’900 |
| `chunk-DhQjuuOr.js` | `vollstaendigkeit/vollstaendigkeit.ts` | 11’670 | 3’698 |
| `chunk-DtL0fGf_.js` | `wissen/wissen-import.ts` | 11’668 | 3’808 |
| `chunk-CksBuWt3.js` | `importe/importe.ts` | 9’708 | 3’555 |
| `chunk-DwHfkFGF.js` | `dokument/aenderung.ts` | 9’541 | 3’547 |
| `chunk-ClZ_E6wa.js` | `verwaltung/benutzer/benutzer-fortsetzung.ts` | 7’903 | 3’257 |
| `chunk-BFG8iq24.js` | `wissen/meine-analysen.ts` | 7’054 | 2’570 |
| `chunk-DVthhIAu.js` | `wissen/wissen-log.ts` | 7’002 | 2’424 |
| `chunk-BLozBk82.js` | `hilfe/hilfe-seite.ts` | 6’913 | 2’630 |
| `chunk-3Quw2y1F.js` | `hilfe/hilfe-leiste.ts` | 6’805 | 2’484 |
| `chunk-TmryPLO-.js` | `gemeinsam/info.ts` | 4’856 | 2’101 |
| `chunk-BQhu6XbM.js` | `erfassen/handy/unzugeordnet-frage.ts` | 2’950 | 1’268 |
| `chunk-CWC7nqJg.js` | `kontakte/kontakt-logik.ts` | 2’560 | 1’104 |
| `chunk-JGv30G7E.js` | `importe/import-logik.ts` | 2’532 | 1’308 |
| `chunk-BO3c5hFF.js` | `gemeinsam/anzeige-titel.ts` | 1’600 | 894 |
| `chunk-C2AqNvT3.js` | `gemeinsam/format.ts` | 565 | 379 |
| `chunk-C9Su6_xD.js` | `start/nicht-gefunden.ts` | 494 | 349 |
| `chunk-BJ9dVv2Y.js` | `dokument/dokument-ansicht.ts` | 246 | 161 |
| `chunk-p6uV4P2l.js` | `erfassen/handy/unzugeordnet-frage.ts` | 126 | 114 |
| `chunk-aMM4b88p.js` | `erfassen/handy/warteschlange/warteschlange.service.ts` | 111 | 116 |

### Vorher = nachher (`b936aa604`)

| Datei | Einstieg / grösster Beitrag | Roh | gzip |
| --- | --- | ---: | ---: |
| `worker-RHZMHRMT.js` | `erfassen/handy/scanner/scanner.worker.ts` | 10’803’890 | 3’517’089 |
| `main-M6PUT753.js` | `src/main.ts` | 668’281 | 186’515 |
| `chunk-U66NnT4L.js` | `gemeinsam/api/api/wissensbasis.service.ts` | 169’850 | 11’938 |
| `chunk-Ups9gheQ.js` | `eingangskorb/eingangskorb.ts` | 113’834 | 28’473 |
| `chunk-EG3DtUN8.js` | `dokument/dokument-ansicht.ts` | 105’342 | 26’983 |
| `chunk-BDAztbZh.js` | `verwaltung/dokumentarten/verwaltung.ts` | 90’245 | 19’055 |
| `chunk-BXmC4nlU.js` | `kontakte/kontakt-detail.ts` | 53’465 | 11’572 |
| `chunk-DAOGjmw5.js` | `verwaltung/einstellungen/einstellungen.ts` | 51’199 | 12’894 |
| `chunk-BZqL6vc1.js` | `verwaltung/api-tokens/api-tokens.ts` | 49’467 | 14’125 |
| `chunk-Jt-5hMq2.js` | `@angular/forms/fesm2022/forms.mjs` | 45’117 | 10’825 |
| `chunk-CciGpN4r.js` | `@angular/cdk/fesm2022/_overlay-module-chunk.mjs` | 42’643 | 11’314 |
| `chunk-B903O5rc.js` | `start/start.ts` | 41’306 | 10’555 |
| `chunk-Df6gx2k3.js` | `erfassen/handy/handy-erfassung.ts` | 40’888 | 11’618 |
| `chunk-Cv5wsQNJ.js` | `chat/chat.routes.ts` | 38’668 | 11’325 |
| `chunk-Bi6Sv1iQ.js` | `suche/suche.ts` | 38’079 | 10’491 |
| `chunk-BeZ8fGEp.js` | `verwaltung/benutzer/benutzer-detail.ts` | 36’440 | 8’881 |
| `chunk-CKQJUWYC.js` | `wissen/wissen-entwuerfe.ts` | 35’905 | 9’112 |
| `chunk-CnsDrsr4.js` | `@angular/material/fesm2022/checkbox.mjs` | 30’876 | 5’772 |
| `chunk-D-BeMZ_0.js` | `@angular/material/fesm2022/dialog.mjs` | 30’239 | 7’898 |
| `chunk-atGaR2L0.js` | `wissen/wissen-seite.ts` | 27’662 | 7’288 |
| `chunk-CyWbYlNP.js` | `verwaltung/benutzer/benutzer-liste.ts` | 25’819 | 7’474 |
| `chunk-CIngM4-c.js` | `importe/import-lauf.ts` | 25’632 | 7’681 |
| `chunk-DFi81rFQ.js` | `quellen/quellen.ts` | 24’706 | 6’587 |
| `styles-XB7KDQRF.css` | `angular:styles/global:styles` | 20’365 | 4’625 |
| `chunk-Cth63D3s.js` | `stapel/stapel.ts` | 18’760 | 5’374 |
| `chunk-DSsQPBPo.js` | `chat/chat-auswertung.ts` | 18’584 | 5’526 |
| `chunk-B567z6hU.js` | `erfassen/handy/warteschlange/warteschlange.service.ts` | 17’586 | 6’355 |
| `chunk-Dd3rKvzl.js` | `steuer/steuer-uebersicht.ts` | 17’380 | 5’453 |
| `chunk-BWH-MRXq.js` | `kontakte/kontakte.ts` | 16’971 | 5’539 |
| `chunk-Obu0xtI7.js` | `wissen/wissen-index.ts` | 15’602 | 4’698 |
| `chunk-DgAYLhbi.js` | `gemeinsam/api/api/kontakte.service.ts` | 15’575 | 1’954 |
| `chunk-DBvyoUF8.js` | `verwaltung/protokoll/protokoll.ts` | 15’352 | 5’083 |
| `chunk-DQOoUYKS.js` | `trennblaetter/trennblaetter.ts` | 14’875 | 5’498 |
| `chunk-CTT0s7et.js` | `hilfe/anleitung-text.ts` | 13’660 | 4’801 |
| `chunk-CqcuncMp.js` | `export/export.ts` | 13’293 | 4’620 |
| `chunk-DIjpULkl.js` | `wissen/wissen-einstellungen.ts` | 12’707 | 3’995 |
| `chunk-ByOP6joK.js` | `wissen/wissen-import.ts` | 12’467 | 4’059 |
| `chunk-dMLP3UNb.js` | `@angular/material/fesm2022/progress-bar.mjs` | 12’052 | 2’901 |
| `chunk-DrGrzcba.js` | `vollstaendigkeit/vollstaendigkeit.ts` | 12’039 | 3’841 |
| `chunk-DDuCSr75.js` | `konto/konto-seite.ts` | 11’919 | 3’640 |
| `chunk-T-aIB-7C.js` | `importe/importe.ts` | 11’109 | 3’911 |
| `chunk-CZV9IUyE.js` | `gemeinsam/api/api/chat.service.ts` | 9’870 | 1’563 |
| `chunk-BEp9sDHs.js` | `dokument/aenderung.ts` | 9’684 | 3’656 |
| `chunk-CAUZKkjl.js` | `verwaltung/zugang/zugang.ts` | 9’628 | 3’203 |
| `chunk-CDo0jwPi.js` | `verwaltung/benutzer/benutzer-fortsetzung.ts` | 7’926 | 3’259 |
| `chunk-dR7C8eGN.js` | `wissen/meine-analysen.ts` | 7’056 | 2’574 |
| `chunk-Qa0kTPca.js` | `hilfe/hilfe-seite.ts` | 7’013 | 2’657 |
| `chunk-cQlGbtK3.js` | `wissen/wissen-log.ts` | 6’996 | 2’427 |
| `chunk-BSd8F9OP.js` | `hilfe/hilfe-leiste.ts` | 6’830 | 2’501 |
| `chunk--JEL9y3E.js` | `gemeinsam/info.ts` | 5’017 | 2’157 |
| `chunk-Dc467LTO.js` | `gemeinsam/api/api/vollstndigkeit.service.ts` | 4’587 | 1’268 |
| `chunk-B41Wz4zD.js` | `hilfe/einfuehrung-vermerk.ts` | 3’804 | 1’623 |
| `chunk-C7usZDbM.js` | `kontakte/kontakt-logik.ts` | 3’776 | 1’547 |
| `chunk-BADYHDPN.js` | `erfassen/handy/unzugeordnet-frage.ts` | 2’954 | 1’272 |
| `chunk-DMlZOZKt.js` | `importe/import-logik.ts` | 2’605 | 1’349 |
| `chunk-BXXaakO5.js` | `start/rueckruf.ts` | 1’619 | 891 |
| `chunk-Danhr8ow.js` | `gemeinsam/anzeige-titel.ts` | 1’600 | 894 |
| `chunk-sWe9dJYy.js` | `impressum.ts` | 1’027 | 567 |
| `chunk-C2AqNvT3.js` | `gemeinsam/format.ts` | 565 | 379 |
| `chunk-sNXfNEbp.js` | `start/nicht-gefunden.ts` | 494 | 352 |
| `chunk-DYrMh1bN.js` | `dokument/dokument-ansicht.ts` | 386 | 203 |
| `chunk-CM-4Ehwf.js` | `gemeinsam/anmeldung/kontoverwaltung.ts` | 372 | 267 |
| `chunk-CCCiXlts.js` | `erfassen/handy/unzugeordnet-frage.ts` | 238 | 155 |
| `chunk-BNqSg4uL.js` | `erfassen/handy/warteschlange/warteschlange.service.ts` | 223 | 158 |
| `chunk-CAjTVHby.js` | `gemeinsam/schreibanfrage.ts` | 120 | 133 |
