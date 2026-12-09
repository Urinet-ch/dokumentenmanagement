# Prüfliste Betrieb

Diese Prüfpunkte führt Fabian im Betrieb aus. Ein Punkt gilt erst als erledigt, wenn das
erwartete Ergebnis geprüft und ein geeigneter Nachweis festgehalten ist. Betriebswerte,
Adressen, Schlüssel, Mailinhalte und personenbezogene Angaben gehören nicht in dieses
öffentliche Repository; Nachweise mit solchen Angaben bleiben ausserhalb davon.

## E-Mail-Eingang

### Zulassungsliste

- [ ] **Prüfschritt:** In der Konfiguration des E-Mail-Eingangs die Zulassungsliste prüfen und
  für jede Adresse belegen, dass ihre Domain dem eigenen Unternehmen gehört.
- **Prüfmittel:** Konfigurationsansicht sowie ein geeigneter Nachweis der Domainzugehörigkeit.
- **Erwartetes Ergebnis:** Die Liste enthält ausschliesslich Adressen eigener Domains. Der
  Nachweis belegt nur die Domainzugehörigkeit; er bestätigt weder die Identität einer Person
  noch die Echtheit einer einzelnen Nachricht.
- **Resultat / Belegreferenz:** ____________________

### DMARC-Kopf vor Aktivierung der Authserv-ID

- [ ] **Prüfschritt:** Vor dem Setzen von `archiv.mail.authserv-id` eine echte eingegangene Mail
  anhand ihrer vollständigen Kopfzeilen und der Konfiguration des eigenen Mailservers prüfen.
  Keine Mailinhalte oder vollständigen Kopfzeilen in diesem Repository festhalten.
- **Prüfmittel:** Geschützte Ansicht der Original-Mail und Konfigurationsansicht des eigenen
  Mailservers.
- **Erwartetes Ergebnis:** Der eigene Mailserver schreibt im obersten
  `Authentication-Results`-Kopf stets ein eigenes DMARC-Ergebnis mit einer festen ID. Die
  Prüfung belegt, dass die ID und das Ergebnis vom eigenen Mailserver stammen und nicht aus
  einem tiefer liegenden, von der Nachricht mitgelieferten Kopf übernommen werden. Erst nach
  diesem Nachweis wird `archiv.mail.authserv-id` gesetzt.
- **Resultat / Belegreferenz:** ____________________

### Kopfformat des Anbieters

- [ ] **Prüfschritt:** Die vom Mailanbieter tatsächlich verwendete Form des obersten
  `Authentication-Results`-Kopfs mit dem vom Archiv unterstützten Format vergleichen und
  prüfen, wie das Archiv auf ein nicht lesbares oder fehlendes Format reagiert.
- **Prüfmittel:** Geschützte Ansicht der Original-Kopfzeilen sowie die dokumentierte
  Parser-Konfiguration und ein kontrollierter Verarbeitungslauf.
- **Erwartetes Ergebnis:** Das Archiv liest das Kopfformat des Anbieters und wertet nur das
  Ergebnis des eigenen Mailservers aus. Kann es den Kopf nicht sicher lesen oder fehlt er,
  wird die Nachricht in Quarantäne verschoben und nicht als zugelassen verarbeitet.
- **Resultat / Belegreferenz:** ____________________

### Herkunftsnachweis in `mail_eingang`

- [ ] **Offene Folgeaufgabe:** Den Herkunftsnachweis der Nachricht in `mail_eingang`
  ergänzen. Bis diese Folgeaufgabe umgesetzt und geprüft ist, darf die Zulassung einer
  Absenderadresse nicht als vollständiger Herkunftsnachweis behandelt werden.
- **Prüfmittel:** Folgeaufgabe im Arbeitsvorrat erfassen und bei Umsetzung Schema, Erfassung
  und gespeicherten Nachweis gegen die Anforderung prüfen.
- **Erwartetes Ergebnis:** Die Folgeaufgabe bleibt als offen gekennzeichnet, bis der
  Herkunftsnachweis in `mail_eingang` tatsächlich gespeichert und geprüft wird.
- **Resultat / Belegreferenz:** ____________________
