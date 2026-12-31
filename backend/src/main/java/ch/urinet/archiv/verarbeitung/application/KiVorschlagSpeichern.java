package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.KiStand;
import ch.urinet.archiv.dokument.application.DublettenPruefung;
import ch.urinet.archiv.gemeinsam.domain.Nfc;
import ch.urinet.archiv.ki.domain.Feld;
import ch.urinet.archiv.ki.domain.Vorschlag;
import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.ki.application.LokalerVorschlagPort;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.kontakt.application.KontaktRegister;
import ch.urinet.archiv.kontakt.application.PartnerAbgleich;
import ch.urinet.archiv.kontakt.domain.AbgleichErgebnis;
import ch.urinet.archiv.kontakt.domain.Kontakt;
import ch.urinet.archiv.kontakt.domain.PartnerAngaben;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.ki.application.KiVorschlagKennzahlPort;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Kurze Transaktionen des {@link KiVorschlagHandler} (design.md «Pflichten der Handler», (2)): Jede schreibende Methode
 * sichert zuerst den Anspruch auf den Auftrag; ohne Anspruch schreibt sie nichts. Der Aufruf des Sprachmodells liegt
 * ausserhalb jeder Transaktion.
 */
@ApplicationScoped
public class KiVorschlagSpeichern {

    private final DokumentVerarbeitungPort dokumente;
    private final AuftragService auftraege;
    private final PartnerAbgleich abgleich;
    private final KontaktRegister kontakte;
    private final SteuerVorschlagAblage steuerVorschlagAblage;
    private final LokalerVorschlagPort lokaleVorschlaege;
    private final ZugriffProtokoll protokoll;
    private final KiVorschlagKennzahlPort kennzahl;
    private final ch.urinet.archiv.dokument.application.DokumentEreignisse ereignisse;

    @Inject
    public KiVorschlagSpeichern(DokumentVerarbeitungPort dokumente, AuftragService auftraege,
                                PartnerAbgleich abgleich, KontaktRegister kontakte,
                                SteuerVorschlagAblage steuerVorschlagAblage,
                                LokalerVorschlagPort lokaleVorschlaege, ZugriffProtokoll protokoll,
                                KiVorschlagKennzahlPort kennzahl,
                                ch.urinet.archiv.dokument.application.DokumentEreignisse ereignisse) {
        this.dokumente = dokumente;
        this.auftraege = auftraege;
        this.abgleich = abgleich;
        this.kontakte = kontakte;
        this.steuerVorschlagAblage = steuerVorschlagAblage;
        this.lokaleVorschlaege = lokaleVorschlaege;
        this.protokoll = protokoll;
        this.kennzahl = kennzahl;
        this.ereignisse = ereignisse;
    }

    public KiVorschlagSpeichern(DokumentVerarbeitungPort dokumente, AuftragService auftraege,
                                PartnerAbgleich abgleich, KontaktRegister kontakte) {
        this(dokumente, auftraege, abgleich, kontakte, null, null, null, null, null);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<Vorschlagsdatei> lokalenVorschlagLaden(UUID id) {
        return lokaleVorschlaege.lesen(id);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Optional<KiStand> laden(UUID id) {
        return dokumente.kiStandLaden(id);
    }

    /**
     * Speichert den Vorschlag und setzt {@code EINGANGSKORB} (Req 7.1); verknüpft den Partner nur bei einem eindeutigen
     * Treffer des Abgleichs (Req 7.4), und nur, wenn noch kein Partner verknüpft ist. Steht das Dokument nicht mehr in
     * {@code erwarteteVersion} (Änderung, Bestätigung), bleibt es unverändert; steht es dann noch in
     * {@code VERARBEITUNG}, geht es ohne Vorschlag weiter.
     *
     * @param erwarteteVersion die {@code version} aus der Nutzlast bzw. beim Laden
     * @return {@code true}, wenn der Vorschlag gespeichert wurde
     */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean vorschlagSpeichern(Auftrag auftrag, KiStand stand, int erwarteteVersion, Vorschlag vorschlag) {
        return vorschlagSpeichern(auftrag, stand, erwarteteVersion, vorschlag, Optional.empty(), false);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean vorschlagSpeichern(Auftrag auftrag, KiStand stand, int erwarteteVersion, Vorschlag vorschlag,
                                      Optional<UUID> probeLauf) {
        return vorschlagSpeichern(auftrag, stand, erwarteteVersion, vorschlag, probeLauf, false);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean vorschlagSpeichern(Auftrag auftrag, KiStand stand, int erwarteteVersion, Vorschlag vorschlag,
                                      Optional<UUID> probeLauf, boolean onlineErsetzen) {
        auftraege.anspruchSichern(auftrag);
        UUID partnerId = null;
        String partnerName = null;
        if (probeLauf.isEmpty()) {
            AbgleichErgebnis ergebnis = abgleich.abgleichen(new PartnerAngaben(vorschlag.partnerName(),
                    vorschlag.partnerEmail(), vorschlag.partnerUid(), vorschlag.partnerIban()));
            if (ergebnis instanceof AbgleichErgebnis.Verknuepft v) {
                Optional<Kontakt> kontakt = kontakte.finden(v.kontaktId());
                if (kontakt.isPresent()) {
                    partnerId = kontakt.get().id();
                    partnerName = kontakt.get().name();
                }
            }
        }
        Map<String, Object> werte = werte(vorschlag, probeLauf, onlineErsetzen);
        boolean gespeichert = onlineErsetzen
                ? dokumente.onlineVorschlagErsetzen(stand.id(), erwarteteVersion, werte, sicherheit(vorschlag),
                        partnerId, partnerName)
                : dokumente.vorschlagSpeichern(stand.id(), erwarteteVersion, werte, sicherheit(vorschlag),
                        partnerId, partnerName);
        if (gespeichert) {
            if (onlineErsetzen && probeLauf.isEmpty() && steuerVorschlagAblage != null) {
                // Req 18.14: der Online-Vorschlag ersetzt den lokalen ganz, auch dessen offene KI-Markierungen.
                steuerVorschlagAblage.kiVorschlaegeVerwerfen(stand.id());
            }
            if (probeLauf.isEmpty() && !vorschlag.steuerVorschlaege().isEmpty()) {
                steuerVorschlagAblage.vorschlaegeSpeichern(stand.id(), vorschlag.steuerVorschlaege());
            }
            if (auftraege.hatHandler(DublettenPruefung.TYP)) {
                auftraege.einreihen(DublettenPruefung.TYP,
                        new ch.urinet.archiv.verarbeitung.domain.Nutzlast(
                                Map.of(VerarbeitenHandler.DOKUMENT_ID, stand.id())));
            }
            return true;
        }
        dokumente.ohneVorschlagWeiter(stand.id());
        return false;
    }

    /** Req 7.3: ohne Vorschlag weiter in den Eingangskorb, nur aus {@code VERARBEITUNG}. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean ohneVorschlagWeiter(Auftrag auftrag, UUID id) {
        auftraege.anspruchSichern(auftrag);
        return dokumente.ohneVorschlagWeiter(id);
    }

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean ausgabeUnvollstaendig(Auftrag auftrag, KiStand stand, int erwarteteVersion) {
        auftraege.anspruchSichern(auftrag);
        if (!dokumente.kiVorschlagUnvollstaendig(stand.id(), erwarteteVersion)) {
            return false;
        }
        ereignisse.geaendert(stand.id(), Set.of("status"));
        protokoll.schreiben(new ZugriffEintrag(Optional.empty(), Optional.empty(), ProtokollAktion.AENDERN,
                Optional.of(stand.id()), Optional.empty(),
                ProtokollDetails.fehlercode("KI_VORSCHLAG_UNVOLLSTAENDIG")));
        kennzahl.unvollstaendig();
        return true;
    }

    /** Für den Hook nach dem letzten Fehlversuch: der Auftrag ist schon {@code FEHLER}, darum ohne Anspruch. */
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public boolean nachFehlversuchWeiter(UUID id) {
        return dokumente.ohneVorschlagWeiter(id);
    }

    /** Inhalt von {@code ki_vorschlag}: die Felder mit Wert, Namen wie im Antwortschema (liest der Eingangskorb). */
    static Map<String, Object> werte(Vorschlag v) {
        return werte(v, Optional.empty(), false);
    }

    static Map<String, Object> werte(Vorschlag v, Optional<UUID> probeLauf) {
        return werte(v, probeLauf, false);
    }

    static Map<String, Object> werte(Vorschlag v, Optional<UUID> probeLauf, boolean online) {
        Map<String, Object> werte = new LinkedHashMap<>();
        setzen(werte, Feld.ART.schluessel(), v.art());
        setzen(werte, Feld.TITEL.schluessel(), Nfc.text(v.titel()));
        setzen(werte, Feld.DATUM.schluessel(), v.datum() == null ? null : v.datum().toString());
        setzen(werte, Feld.PARTNER.schluessel(), Nfc.text(v.partnerName()));
        setzen(werte, "partnerUid", v.partnerUid());
        setzen(werte, "partnerIban", v.partnerIban());
        setzen(werte, "partnerEmail", v.partnerEmail());
        setzen(werte, Feld.BELEGNUMMER.schluessel(), v.belegnummer());
        setzen(werte, Feld.RICHTUNG.schluessel(), v.richtung());
        setzen(werte, Feld.BETRAG.schluessel(), v.betrag());
        setzen(werte, Feld.WAEHRUNG.schluessel(), v.waehrung());
        setzen(werte, Feld.FAELLIGKEIT.schluessel(), v.faelligkeit() == null ? null : v.faelligkeit().toString());
        setzen(werte, Feld.QR_REFERENZ.schluessel(), v.qrReferenz());
        setzen(werte, Feld.VERTRAULICHKEIT.schluessel(), v.vertraulichkeit());
        if (!v.tags().isEmpty()) {
            werte.put("tags", v.tags().stream().map(Nfc::text).toList());
        }
        werte.putAll(v.dynamischeWerte());
        if (!v.herkunft().isEmpty() || online) {
            Map<String, String> herkunft = new LinkedHashMap<>(v.herkunft());
            werte.put("herkunft", herkunft);
        }
        if (online) {
            werte.put("vorschlagHerkunft", "ONLINE");
        }
        if (!v.steuerVorschlaege().isEmpty()) {
            werte.put("steuerVorschlaege", v.steuerVorschlaege().stream().map(position -> {
                Map<String, Object> eintrag = new LinkedHashMap<>();
                eintrag.put("steuerjahr", position.steuerjahr());
                eintrag.put("kategorieCode", position.kategorieCode());
                eintrag.put("betrag", position.betrag());
                eintrag.put("sicherheitSteuerjahr", position.sicherheitSteuerjahr());
                eintrag.put("sicherheitKategorie", position.sicherheitKategorie());
                eintrag.put("sicherheitBetrag", position.sicherheitBetrag());
                eintrag.put("bittePruefen", position.bittePruefen());
                if (position.waehrung() != null) {
                    eintrag.put("waehrung", position.waehrung());
                }
                return eintrag;
            }).toList());
        }
        if (!v.bittePruefen().isEmpty()) {
            werte.put("bittePruefen", v.bittePruefen());
        }
        if (v.qr() != null) {
            Map<String, Object> qr = new LinkedHashMap<>();
            qr.put("gueltig", v.qr().gueltig());
            qr.put("grund", v.qr().grund().name());
            qr.put("anzahl", v.qr().anzahl());
            werte.put("qr", qr);
        }
        if (v.qrCode() != null) {
            Map<String, Object> code = new LinkedHashMap<>();
            code.put("konto", v.qrCode().konto());
            code.put("referenztyp", v.qrCode().referenztyp());
            if (v.qrCode().referenz() != null) {
                code.put("referenz", v.qrCode().referenz());
            }
            if (v.qrCode().betrag() != null) {
                code.put("betrag", v.qrCode().betrag().toPlainString());
            }
            code.put("waehrung", v.qrCode().waehrung());
            werte.put("qrCode", code);
        }
        probeLauf.ifPresent(lauf -> {
            werte.put("probe", true);
            werte.put("probeLauf", lauf.toString());
        });
        return werte;
    }

    /** Inhalt von {@code ki_sicherheit}: die Sicherheit je vorgeschlagenem Feld (Req 7.6). */
    static Map<String, BigDecimal> sicherheit(Vorschlag v) {
        Map<String, Object> werte = werte(v);
        Map<String, BigDecimal> sicherheit = new LinkedHashMap<>();
        for (Feld feld : Feld.values()) {
            if (feld.mitSicherheit() && werte.containsKey(feld.schluessel())) {
                sicherheit.put(feld.schluessel(), v.sicherheit(feld));
            }
        }
        if (werte.containsKey("partnerUid") && "QR_S1".equals(v.herkunft().get("partnerUid"))) {
            sicherheit.put("partnerUid", BigDecimal.ONE);
        }
        v.dynamischeWerte().keySet().forEach(feld -> sicherheit.put(feld,
                v.dynamischeSicherheit().getOrDefault(feld, BigDecimal.ZERO)));
        if (!v.steuerVorschlaege().isEmpty()) {
            sicherheit.put("steuerVorschlaege", v.steuerVorschlaege().stream()
                    .flatMap(p -> java.util.stream.Stream.of(p.sicherheitSteuerjahr(), p.sicherheitKategorie(),
                            p.sicherheitBetrag()))
                    .min(BigDecimal::compareTo).orElse(BigDecimal.ZERO));
        }
        return sicherheit;
    }

    private static void setzen(Map<String, Object> werte, String schluessel, Object wert) {
        if (wert != null && !(wert instanceof String s && s.isBlank())) {
            werte.put(schluessel, wert);
        }
    }
}
