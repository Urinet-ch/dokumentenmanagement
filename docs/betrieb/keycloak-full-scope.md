# Keycloak: Full Scope übernehmen

Der Realm-Import überspringt einen bestehenden Realm. Der Export allein ändert deshalb die beiden Clients nicht.
Die Vorlage `deploy/infomaniak/keycloak/full-scope-abschalten-vorlage.sh` setzt die Zuordnungen vor der Abschaltung.
Sie benötigt `jq` und ein bereits angemeldetes `kcadm`; die Anmeldung erfolgt über den vorgesehenen
`vorlage-ausfuehren.sh`-Weg, nicht über ein Passwort oder Token im Befehlsargument.
Die Google-IdP-Vorlage legt keinen dieser Clients an und ändert deren Full Scope nicht.

## Übernahmeprotokoll

Datum, verantwortliche Person, Realm und Ergebnis der Prüfungen im geschützten Betriebsprotokoll festhalten;
keine Tokens, Client-Secrets oder personenbezogenen Angaben ins Repository schreiben.

1. Einen neuen lokalen Snapshot-Pfad **ausserhalb des Repos** festlegen, dessen Verzeichnis für den
   ausführenden Prozess erreichbar ist. Der Snapshot enthält die Client-Darstellungen und Scope-Zuordnungen beider
   Clients und kann vertrauliche Konfiguration enthalten: Zugriff auf die betreibende Person beschränken, Datei
   geschützt aufbewahren und nach den betrieblichen Vorgaben entfernen. Die Vorlage schreibt mit Rechten 600 und
   überschreibt keinen vorhandenen Snapshot.
2. Trockenlauf: `bash <vorlagenpfad>/full-scope-abschalten-vorlage.sh --snapshot <snapshot-datei>`.
   Er zeigt den Plan ohne Keycloak-Aufrufe oder Änderungen. Anschliessend mit authentifiziertem `kcadm` ausführen:
   `bash <vorlagenpfad>/full-scope-abschalten-vorlage.sh --snapshot <snapshot-datei> --ausfuehren`.
   Die Vorlage sichert zuerst beide Clients, ergänzt dann fehlende Realm-Rollen und die drei
   `realm-management`-Rollen und fragt erst danach mit `ABSCHALTEN` nach der Bestätigung. Bei Abbruch oder Fehler:
   Snapshot aufbewahren, Zustand prüfen und mit neuem Snapshot-Pfad wiederholen; einzelne Änderungen können bereits
   erfolgt sein. Die Vorlage entfernt keine bestehenden Zuordnungen.
3. Für die folgenden Testkonten jeweils ein **neues** Access-Token beziehen und die Claims vor und nach der
   Umstellung vergleichen; bei interaktiven Konten zusätzlich das ID-Token prüfen. Für jedes Konto anmelden und
   eine der Rolle entsprechende erlaubte Funktion sowie eine nicht erlaubte Funktion prüfen:

   | Testkonto | Erwartung im Access-Token |
   | --- | --- |
   | Inhaber | `realm_access.roles` enthält `inhaber`; `mandant` entspricht dem zugewiesenen Mandanten. |
   | Mitarbeiter | `realm_access.roles` enthält `mitarbeiter`; `mandant` entspricht dem zugewiesenen Mandanten. |
   | Treuhänder | `realm_access.roles` enthält `treuhaender`; `mandant` entspricht dem zugewiesenen Mandanten. |
   | Geschäftsstelle | `realm_access.roles` enthält `geschaeftsstelle`; `mandant` entspricht dem zugewiesenen Mandanten. |
   | Dienstkonto Verwaltung | `scope` enthält `kc-admin-api`; `resource_access.realm-management.roles` enthält `query-users`, `view-users`, `manage-users`, nicht aber `realm-admin`, `manage-realm`, `manage-clients` oder `impersonation`. Benutzer lesen gelingt, Clients verwalten nicht. |

   Weitere tatsächlich zugewiesene Rollen und Claims dürfen durch die Umstellung nicht unerwartet wegfallen.
   Ausgestellte Tokens gelten bis zu ihrem Ablauf unverändert; die Änderung erscheint erst nach neuem Login oder
   Refresh beziehungsweise beim Dienstkonto im neu bezogenen Token. Tokens nicht in das Protokoll übernehmen.
4. Bei Abweichung Rückweg: `bash <vorlagenpfad>/full-scope-abschalten-vorlage.sh --snapshot <snapshot-datei> --zurueck --ausfuehren` und `ZURUECK` bestätigen; danach neue Tokens und Funktionen erneut prüfen. Der Rückweg stellt ausschliesslich die gespeicherten `fullScopeAllowed`-Werte wieder her und lässt ergänzte Zuordnungen bestehen.
