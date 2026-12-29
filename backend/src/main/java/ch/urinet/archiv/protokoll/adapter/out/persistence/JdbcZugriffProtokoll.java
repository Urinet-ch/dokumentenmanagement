package ch.urinet.archiv.protokoll.adapter.out.persistence;

import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantVerzeichnis;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.protokoll.application.ProtokollFehlerMelder;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.VerzeichnisEintrag;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Schreibt per JDBC in {@code m_<code>.zugriff_protokoll} des Mandanten der Anfrage (Schema immer qualifiziert,
 * design.md «Mandant»). Die Verbindung hängt an der laufenden JTA-Transaktion; ohne Transaktion bricht er ab, damit ein
 * Eintrag nie getrennt von der Aktion festgeschrieben wird (Req 10.2, 10.8). Vor dem Eintrag führt er in derselben
 * Transaktion das Benutzerverzeichnis nach, damit jede Kennung im Protokoll einer Person zugeordnet ist (Req 10.10).
 */
@ApplicationScoped
public class JdbcZugriffProtokoll implements ZugriffProtokoll {

    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private static final Pattern LESE_TOKEN_ID = Pattern.compile("[a-z0-9]{12}");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LESEABRUF_SCHWELLE_ERREICHT = "LESEABRUF_SCHWELLE_ERREICHT";

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;
    private final MandantVerzeichnis mandanten;
    private final BenutzerVerzeichnisPflege verzeichnis;
    private final NameAusAnmeldung namen;
    private final ProtokollFehlerMelder fehlerMelder;

    @ConfigProperty(name = "archiv.api-token.lesen.abrufe-warnung-schwelle", defaultValue = "100")
    int abrufeWarnungSchwelle = 100;

    @Inject
    public JdbcZugriffProtokoll(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung,
                                MandantVerzeichnis mandanten, BenutzerVerzeichnisPflege verzeichnis,
                                NameAusAnmeldung namen, ProtokollFehlerMelder fehlerMelder) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
        this.mandanten = mandanten;
        this.verzeichnis = verzeichnis;
        this.namen = namen;
        this.fehlerMelder = fehlerMelder;
    }

    @PostConstruct
    void schwellePruefen() {
        if (abrufeWarnungSchwelle < 1) {
            throw new IllegalStateException("archiv.api-token.lesen.abrufe-warnung-schwelle muss mindestens 1 sein");
        }
    }

    @Override
    public void schreiben(ZugriffEintrag eintrag) {
        schreiben(List.of(eintrag));
    }

    @Override
    public void schreibenVerweigerung(ZugriffEintrag eintrag) {
        UUID fehlerId = UUID.randomUUID();
        try {
            QuarkusTransaction.requiringNew().run(() -> schreiben(eintrag));
        } catch (RuntimeException e) {
            nichtProtokolliert(fehlerId, eintrag.benutzer(), eintrag.dokumentId(),
                    Optional.of(ProtokollAktion.VERWEIGERT.name()), e);
        }
    }

    @Override
    public void schreibenVerweigerung(MandantCode mandant, ZugriffEintrag eintrag) {
        UUID fehlerId = UUID.randomUUID();
        try {
            QuarkusTransaction.requiringNew().run(() -> schreiben(mandant, eintrag));
        } catch (RuntimeException e) {
            nichtProtokolliert(fehlerId, eintrag.benutzer(), eintrag.dokumentId(),
                    Optional.of(ProtokollAktion.VERWEIGERT.name()), e);
        }
    }

    /** Alle Einträge per Batch in der laufenden Transaktion (Req 10.8); scheitert einer, wirft er für alle. */
    @Override
    public void schreiben(List<ZugriffEintrag> eintraege) {
        schreiben(aufloesung.schema(), eintraege);
    }

    @Override
    public void schreiben(MandantCode mandant, ZugriffEintrag eintrag) {
        String schema = mandanten.aktivesSchema(mandant)
                .filter(mandant.schema()::equals)
                .orElseThrow(() -> new IllegalStateException("Zugriffsprotokoll ohne aktives Mandantenschema"));
        schreiben(schema, List.of(eintrag));
    }

    @Override
    public void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                                   Optional<String> aktion, RuntimeException ursache) {
        fehlerMelder.nichtProtokolliert(fehlerId, benutzerId, dokumentId, aktion, ursache);
    }

    private void schreiben(String schema, List<ZugriffEintrag> eintraege) {
        if (!QuarkusTransaction.isActive()) {
            throw new IllegalStateException("Zugriffsprotokoll nur in einer Transaktion");
        }
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Zugriffsprotokoll ohne Mandanten-Schema");
        }
        if (eintraege.isEmpty()) {
            return;
        }
        Set<String> nachgefuehrt = new HashSet<>();
        for (ZugriffEintrag eintrag : eintraege) {
            eintrag.benutzer().filter(benutzer -> !benutzer.equals(Benutzerangaben.SYSTEM_KOMMANDO))
                    .filter(nachgefuehrt::add).ifPresent(benutzer -> verzeichnis.nachfuehren(new Benutzerangaben(
                            benutzer, namen.name(benutzer), VerzeichnisEintrag.istToken(benutzer)
                            ? Optional.of(VerzeichnisEintrag.ROLLE_API_TOKEN) : eintrag.rolle(),
                            eintrag.aktion() == ProtokollAktion.VERWEIGERT)));
        }
        String sql = "insert into " + schema + ".zugriff_protokoll "
                + "(benutzer, rolle, aktion, dokument_id, ip, details, bearbeiter) "
                + "values (?, ?, ?, ?, cast(? as inet), cast(? as jsonb), ?)";
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            VerwaltungsHaeufungen.Stand vorher = VerwaltungsHaeufungen.vorEintrag(verbindung, schema, eintraege);
            for (ZugriffEintrag eintrag : eintraege) {
                einfuegen.setString(1, eintrag.benutzer().orElse(null));
                einfuegen.setString(2, eintrag.rolle().orElse(null));
                einfuegen.setString(3, eintrag.aktion().name());
                einfuegen.setObject(4, eintrag.dokumentId().orElse(null), Types.OTHER);
                einfuegen.setString(5, eintrag.ip().map(IpAdresse::text).orElse(null));
                einfuegen.setString(6, json(eintrag.details()));
                einfuegen.setString(7, eintrag.bearbeiter().orElse(null));
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
            VerwaltungsHaeufungen.nachEintrag(verbindung, schema, vorher);
            leseAbrufeErkennen(verbindung, schema, eintraege);
            inhabervergaben(verbindung, schema, eintraege);
        } catch (SQLException e) {
            throw new IllegalStateException("Zugriffsprotokoll nicht geschrieben", e);
        }
    }

    private void leseAbrufeErkennen(Connection verbindung, String schema, List<ZugriffEintrag> eintraege)
            throws SQLException {
        Set<String> tokenIds = new HashSet<>();
        for (ZugriffEintrag eintrag : eintraege) {
            if (eintrag.aktion() != ProtokollAktion.HERUNTERLADEN) {
                continue;
            }
            eintrag.benutzer().filter(benutzer -> benutzer.startsWith("token:"))
                    .map(benutzer -> benutzer.substring("token:".length()))
                    .filter(LESE_TOKEN_ID.asMatchPredicate()).ifPresent(tokenIds::add);
        }
        for (String tokenId : tokenIds) {
            alarmBeiSchwelle(verbindung, schema, tokenId);
        }
    }

    private void alarmBeiSchwelle(Connection verbindung, String schema, String tokenId) throws SQLException {
        LocalDate tag = LocalDate.now(ZoneOffset.UTC);
        String ereignis = "apitoken:" + tokenId + "-" + tag.format(DateTimeFormatter.BASIC_ISO_DATE)
                + ":" + LESEABRUF_SCHWELLE_ERREICHT;
        try (PreparedStatement vorhanden = verbindung.prepareStatement(
                "select exists (select 1 from " + schema + ".alarm where schluessel = ?)")) {
            vorhanden.setString(1, ereignis);
            try (ResultSet zeile = vorhanden.executeQuery()) {
                zeile.next();
                if (zeile.getBoolean(1)) {
                    return;
                }
            }
        }

        String zaehlen = "select count(distinct dokument_id) from " + schema + ".zugriff_protokoll "
                + "where benutzer = ? and aktion = 'HERUNTERLADEN' and dokument_id is not null and zeit >= ? "
                + "and exists (select 1 from public.api_client c join public.mandant m on m.code = c.mandant "
                + "where c.id = ? and c.scope = 'lesen' and m.schema_name = ?)";
        long anzahl;
        try (PreparedStatement abfrage = verbindung.prepareStatement(zaehlen)) {
            abfrage.setString(1, "token:" + tokenId);
            abfrage.setObject(2, tag.atStartOfDay(ZoneOffset.UTC).toInstant().atOffset(ZoneOffset.UTC));
            abfrage.setString(3, tokenId);
            abfrage.setString(4, schema);
            try (ResultSet zeile = abfrage.executeQuery()) {
                zeile.next();
                anzahl = zeile.getLong(1);
            }
        }
        if (anzahl < abrufeWarnungSchwelle) {
            return;
        }

        try (PreparedStatement vormerken = verbindung.prepareStatement(
                "insert into " + schema + ".alarm (schluessel) values (?) on conflict (schluessel) do nothing")) {
            vormerken.setString(1, ereignis);
            if (vormerken.executeUpdate() == 0) {
                return;
            }
        }
        String details = "insert into " + schema
                + ".api_token_alarm (schluessel, token_id, scope, ablauf, benutzer, ip) "
                + "select ?, c.id, c.scope, c.gueltig_bis, '', null from public.api_client c "
                + "join public.mandant m on m.code = c.mandant "
                + "where c.id = ? and c.scope = 'lesen' and m.schema_name = ?";
        try (PreparedStatement einfuegen = verbindung.prepareStatement(details)) {
            einfuegen.setString(1, ereignis);
            einfuegen.setString(2, tokenId);
            einfuegen.setString(3, schema);
            if (einfuegen.executeUpdate() != 1) {
                throw new IllegalStateException("Abrufhinweis ohne Lese-Token-Details");
            }
        }
    }

    private static void inhabervergaben(Connection verbindung, String schema, List<ZugriffEintrag> eintraege)
            throws SQLException {
        String sql = "insert into " + schema + ".alarm (schluessel) select ? "
                + "where ? or exists (select 1 from " + schema + ".benutzer_verzeichnis "
                + "where benutzer = ? and anlass = 'ANLAGE' and rolle = 'INHABER') "
                + "on conflict (schluessel) do nothing";
        try (PreparedStatement einfuegen = verbindung.prepareStatement(sql)) {
            for (ZugriffEintrag eintrag : eintraege) {
                ProtokollDetails.Verwaltung details = eintrag.details().verwaltung();
                if (details == null || details.phase() != ProtokollDetails.Verwaltungsphase.ABGESCHLOSSEN
                        || details.rolleNeu() != ProtokollDetails.Verwaltungsrolle.INHABER
                        || eintrag.aktion() != ProtokollAktion.ROLLE_ZUWEISEN
                        && eintrag.aktion() != ProtokollAktion.BENUTZER_ANLEGEN) {
                    continue;
                }
                UUID ziel = Objects.requireNonNull(details.ziel(), "Ziel der Inhabervergabe fehlt");
                einfuegen.setString(1, "verwaltungsalarm:" + details.vorgangId() + ":INHABER_VERGEBEN");
                einfuegen.setBoolean(2, eintrag.aktion() == ProtokollAktion.ROLLE_ZUWEISEN);
                einfuegen.setString(3, ziel.toString());
                einfuegen.addBatch();
            }
            einfuegen.executeBatch();
        }
    }

    static String json(ProtokollDetails details) {
        if (details.leer()) {
            return null;
        }
        ObjectNode knoten = JSON.createObjectNode();
        if (details.grund() != null) {
            knoten.put("grund", details.grund());
        }
        if (details.sha256() != null) {
            knoten.put("sha256", details.sha256());
        }
        if (details.fehlercode() != null) {
            knoten.put("fehlercode", details.fehlercode());
        }
        if (details.kanal() != null) {
            knoten.put("kanal", details.kanal());
        }
        if (details.tokenId() != null) {
            knoten.put("tokenId", details.tokenId());
        }
        if (details.tokenAusstellung() != null) {
            knoten.put("halter", details.tokenAusstellung().halter());
            knoten.put("gueltigBis", details.tokenAusstellung().gueltigBis().toString());
        }
        if (details.suche() != null) {
            knoten.put("modus", details.suche().modus());
            knoten.put("seite", details.suche().seite());
            knoten.put("treffer", details.suche().treffer());
        }
        if (details.protokollEinsicht() != null) {
            var einsicht = details.protokollEinsicht();
            ObjectNode filter = knoten.putObject("protokollEinsicht");
            filter.put("von", einsicht.von());
            filter.put("bis", einsicht.bis());
            filter.put("benutzer", einsicht.benutzer());
            filter.put("dokument", einsicht.dokument());
            filter.put("aktion", einsicht.aktion());
            filter.put("seite", einsicht.seite());
            filter.put("treffer", einsicht.treffer());
            filter.put("export", einsicht.export());
        }
        if (details.tailnetLogin() != null) {
            knoten.put("tailnetLogin", details.tailnetLogin());
        }
        if (details.pruefsummenAbfrage() != null) {
            knoten.put("angefragt", details.pruefsummenAbfrage().angefragt());
            knoten.put("treffer", details.pruefsummenAbfrage().treffer());
        }
        if (details.steuerMarkierungId() != null) {
            knoten.put("steuerMarkierungId", details.steuerMarkierungId().toString());
        }
        if (details.stapelId() != null) {
            knoten.put("stapelId", details.stapelId().toString());
        }
        if (details.wissensImportSeiten() != null) {
            knoten.put("seiten", details.wissensImportSeiten());
        }
        if (details.verwaltung() != null) {
            ProtokollDetails.Verwaltung verwaltung = details.verwaltung();
            uuid(knoten, "vorgangId", verwaltung.vorgangId());
            knoten.put("phase", verwaltung.phase().name());
            uuid(knoten, "ziel", verwaltung.ziel());
            if (verwaltung.vorgang() != null) {
                knoten.put("vorgang", verwaltung.vorgang().name());
            }
            if (verwaltung.rolleAlt() != null) {
                knoten.put("rolleAlt", verwaltung.rolleAlt().name().toLowerCase(java.util.Locale.ROOT));
            }
            if (verwaltung.rolleNeu() != null) {
                knoten.put("rolleNeu", verwaltung.rolleNeu().name().toLowerCase(java.util.Locale.ROOT));
            }
            if (verwaltung.grund() != null) {
                knoten.put("grund", verwaltung.grund().name());
            }
            if (verwaltung.abweichung() != null) {
                knoten.put("abweichung", verwaltung.abweichung().name());
            }
            if (verwaltung.anlass() != null) {
                knoten.put("anlass", verwaltung.anlass().name());
            }
            if (verwaltung.passkeys() != null) {
                knoten.put("passkeys", verwaltung.passkeys());
            }
            if (verwaltung.vorherGesperrt() != null) {
                knoten.put("vorherGesperrt", verwaltung.vorherGesperrt());
            }
            if (!verwaltung.felder().isEmpty()) {
                ObjectNode felder = knoten.putObject("felder");
                for (ProtokollDetails.Verwaltungsfeld feld : verwaltung.felder()) {
                    felder.put(feld.name().toLowerCase(java.util.Locale.ROOT), "geändert");
                }
            }
        }
        if (details.regelAenderung() != null) {
            knoten.put("dokumentart", details.regelAenderung().dokumentart());
            regel(knoten.putObject("alt"), details.regelAenderung().alt());
            regel(knoten.putObject("neu"), details.regelAenderung().neu());
        }
        if (details.fristKonflikt() != null) {
            // null heisst unbefristet
            ObjectNode frist = knoten.putObject("frist");
            frist.put("bisher", Objects.toString(details.fristKonflikt().bisher(), null));
            frist.put("neu", Objects.toString(details.fristKonflikt().neu(), null));
        }
        ProtokollDetails.Kontakte kontakte = details.kontakte();
        if (kontakte != null) {
            uuid(knoten, "quelle", kontakte.quelle());
            uuid(knoten, "ziel", kontakte.ziel());
            uuid(knoten, "kontakt", kontakte.kontakt());
            zahl(knoten, "dokumente", kontakte.dokumente());
            zahl(knoten, "verkaufschancen", kontakte.verkaufschancen());
            zahl(knoten, "korrekturbeispiele", kontakte.korrekturbeispiele());
        }
        ProtokollDetails.WissensEntscheid entscheid = details.wissensEntscheid();
        if (entscheid != null) {
            ObjectNode wissen = knoten.putObject("wissen");
            wissen.put("aenderungNr", entscheid.aenderungNr());
            uuid(wissen, "seiteId", entscheid.seiteId());
            zahl(wissen, "basisVersion", entscheid.basisVersion());
            zahl(wissen, "neueVersion", entscheid.neueVersion());
        }
        ProtokollDetails.Konfiguration konfiguration = details.konfiguration();
        if (konfiguration != null) {
            knoten.put("version", konfiguration.version());
            knoten.put("quelle", konfiguration.quelle());
            var aenderungen = knoten.putArray("aenderungen");
            for (ProtokollDetails.Aenderung aenderung : konfiguration.aenderungen()) {
                ObjectNode eintrag = aenderungen.addObject();
                eintrag.put("pfad", aenderung.pfad());
                if (aenderung.ohneWerte()) {
                    eintrag.put("aenderung", "geändert");
                } else {
                    eintrag.put("alt", aenderung.alt());
                    eintrag.put("neu", aenderung.neu());
                }
            }
        }
        try {
            return JSON.writeValueAsString(knoten);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Details nicht serialisierbar", e);
        }
    }

    private static void uuid(ObjectNode knoten, String name, UUID wert) {
        if (wert != null) {
            knoten.put(name, wert.toString());
        }
    }

    private static void zahl(ObjectNode knoten, String name, Integer wert) {
        if (wert != null) {
            knoten.put(name, wert);
        }
    }

    private static void regel(ObjectNode knoten, ProtokollDetails.Regel regel) {
        knoten.put("aufbewahrungJahre", regel.aufbewahrungJahre());
        knoten.put("aufbewahrungAb", regel.aufbewahrungAb());
        if (regel.aufbewahrungFeld() != null) {
            knoten.put("aufbewahrungFeld", regel.aufbewahrungFeld());
        }
        knoten.put("gesetzlichePflicht", regel.gesetzlichePflicht());
    }
}
