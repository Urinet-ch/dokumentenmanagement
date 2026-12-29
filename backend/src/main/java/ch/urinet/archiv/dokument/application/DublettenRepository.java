package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.domain.DubletteAktion;
import ch.urinet.archiv.dokument.domain.DubletteStufe;
import ch.urinet.archiv.dokument.domain.DokumentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Speicherzugriff für die Prüfung und Entscheidungen über fachliche Dubletten. */
public interface DublettenRepository {

    record BelegnummerAlias(String art, String alias, String belegnummer, String erstelltVon, Instant zeit) {
    }

    /**
     * Werte des gültigen, massgebenden Swiss QR Codes aus {@code ki_vorschlag.qrCode} (Spec 14, Req 5); Konto und Referenz
     * erscheinen nie in {@link #toString()}.
     */
    record QrCode(String konto, String referenztyp, String referenz, BigDecimal betrag, String waehrung) {

        @Override
        public String toString() {
            return "QrCode[referenztyp=" + referenztyp + "]";
        }
    }

    record Dokument(UUID id, String art, String belegnummer, UUID partnerId, LocalDate datum, BigDecimal betrag,
                    String waehrung, String quelle, String volltext, Long textSimhash, DokumentStatus status,
                    int version, boolean hauptfassung, QrCode qr) {

        public Dokument(UUID id, String art, String belegnummer, UUID partnerId, LocalDate datum, BigDecimal betrag,
                        String waehrung, String quelle, String volltext, Long textSimhash, DokumentStatus status,
                        int version, boolean hauptfassung) {
            this(id, art, belegnummer, partnerId, datum, betrag, waehrung, quelle, volltext, textSimhash, status,
                    version, hauptfassung, null);
        }
    }

    record Dublette(UUID id, UUID dokumentId, UUID kandidatId, DubletteStufe stufe, String regel, String status,
                    String entschiedenVon, DubletteAktion aktion, String grund, Instant zeit) {
    }

    record Beziehung(UUID vonId, UUID zuId, String typ) {
    }

    Optional<Dokument> dokument(UUID id);

    Map<UUID, Dokument> dokumente(Collection<UUID> ids);

    Optional<Dokument> hauptfassung(UUID id);

    Map<UUID, UUID> hauptfassungsIds(Collection<UUID> ids);

    List<Dokument> kandidaten(UUID dokumentId);

    String belegnummerAufloesen(String art, String belegnummer);

    List<BelegnummerAlias> belegnummerAliasse(Optional<String> art);

    void belegnummerAliasSetzen(String art, String alias, String belegnummer, String benutzer);

    void belegnummerAliasEntfernen(String art, String alias);

    void textSimhashSetzen(UUID id, long hash);

    void dubletteAnlegen(UUID dokumentId, UUID kandidatId, DubletteStufe stufe, String regel);

    boolean sichereDubletteOffen(UUID dokumentId);

    boolean pruefungAusstehend(UUID dokumentId, String mandant);

    List<Dublette> offeneFuerDokument(UUID dokumentId);

    List<Beziehung> beziehungen(UUID dokumentId);

    Optional<Dublette> dublette(UUID id);

    Optional<Dublette> dubletteSperren(UUID id);

    void entscheiden(UUID id, DubletteAktion aktion, String benutzer, String grund);

    void verwerfen(UUID id, String benutzer, String grund);

    void verknuepfen(UUID id, DubletteAktion aktion, String benutzer, String grund);

    void hauptsacheWechseln(UUID id, String benutzer, String grund);
}
