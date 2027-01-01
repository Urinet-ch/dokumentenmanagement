package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.importe.adapter.in.rest.QuellenResource;
import ch.urinet.archiv.importe.adapter.out.protokoll.ZugriffQuellenAenderungsProtokoll;
import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.QuellLaufStatus;
import ch.urinet.archiv.importe.domain.quelle.QuellenStatus;
import ch.urinet.archiv.importe.domain.quelle.QuellenTyp;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.InMemoryZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.vertx.core.http.HttpServerRequest;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.net.InetAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuellenProtokollTest {
    private final UUID id = UUID.randomUUID();
    private Quelle stand = new Quelle(id, "probe", "Probe", QuellenTyp.ORDNER, "{}", QuellenStatus.OFFEN,
            Optional.empty(), false, Optional.empty(), 1, Optional.empty());
    private final List<ZugriffEintrag> eintraege = new ArrayList<>();

    @Test
    void quelleMitVersionNullWirdProtokolliert() {
        stand = null;
        Quelle angelegt = verwaltung(new InMemoryZugriffProtokoll(eintraege::add))
                .anlegen("probe", "Probe", "ORDNER", "{}", null);
        assertThat(angelegt.version()).isZero();
        assertThat(eintraege).singleElement().satisfies(e -> {
            assertThat(e.details().konfiguration().version()).isZero();
            assertThat(e.details().konfiguration().aenderungen()).anySatisfy(a ->
                    assertThat(a.pfad()).isEqualTo("quellen." + angelegt.id() + ".typ"));
        });
    }

    @Test
    void aenderungUndGeheimnisWerdenOhneInhalteProtokolliert() {
        QuellenVerwaltung verwaltung = verwaltung(new InMemoryZugriffProtokoll(eintraege::add));
        verwaltung.aendern("probe", 1, "LAUFEND", "synthetischer Text",
                "{\"beliebig\":\"synthetischer Inhalt\"}");
        verwaltung.geheimnisSetzen("probe", "synthetischer Wert");

        assertThat(eintraege).hasSize(2).allSatisfy(e -> {
            assertThat(e.benutzer()).contains("test-akteur");
            assertThat(e.aktion()).isEqualTo(ProtokollAktion.KONFIGURATION_AENDERN);
            assertThat(e.ip()).contains(IpAdresse.aus(loopback()).orElseThrow());
            assertThat(e.details().toString()).doesNotContain("synthetischer");
        });
        var aenderungen = eintraege.getFirst().details().konfiguration().aenderungen();
        assertThat(aenderungen).anySatisfy(a -> {
            assertThat(a.pfad()).isEqualTo("quellen." + id + ".status");
            assertThat(a.alt()).isEqualTo("OFFEN");
            assertThat(a.neu()).isEqualTo("LAUFEND");
        });
        assertThat(aenderungen).filteredOn(a -> a.pfad().endsWith(".konfiguration")
                || a.pfad().endsWith(".bemerkung")).hasSize(2).allSatisfy(a -> {
                    assertThat(a.ohneWerte()).isTrue();
                    assertThat(a.alt()).isNull();
                    assertThat(a.neu()).isNull();
                });
        assertThat(eintraege.getLast().details().konfiguration().aenderungen())
                .singleElement().satisfies(a -> {
                    assertThat(a.pfad()).endsWith(".geheimnis");
                    assertThat(a.ohneWerte()).isTrue();
                });
    }

    @Test
    void unveraenderterWertUndVeralteteVersionErzeugenKeinenEintrag() {
        QuellenVerwaltung verwaltung = verwaltung(new InMemoryZugriffProtokoll(eintraege::add));
        verwaltung.aendern("probe", 1, "OFFEN", null, null);
        assertThatThrownBy(() -> verwaltung.aendern("probe", 1, "LAUFEND", null, null))
                .isInstanceOf(RuntimeException.class);
        assertThat(eintraege).isEmpty();
    }

    @Test
    void protokollfehlerWirdWeitergegeben() {
        QuellenVerwaltung verwaltung = verwaltung(new InMemoryZugriffProtokoll(e -> {
            throw new IllegalStateException("Protokoll nicht verfügbar");
        }));
        assertThatThrownBy(() -> verwaltung.aendern("probe", 1, "LAUFEND", null, null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void laufabschlussMitUeberlaufendenZaehlernWirdAbgelehnt() {
        QuellenResource resource = new QuellenResource(verwaltung(new InMemoryZugriffProtokoll(eintraege::add)),
                null, null);
        var zaehler = new QuellenResource.ZaehlerDto(0, Integer.MAX_VALUE, Integer.MAX_VALUE, 0, 2, 0);
        var abschluss = new QuellenResource.AbschlussDto(zaehler, null, null, null);

        assertThatThrownBy(() -> resource.laufAbschliessen(id.toString(), abschluss))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));
    }

    private QuellenVerwaltung verwaltung(InMemoryZugriffProtokoll protokoll) {
        QuellenRegister register = (QuellenRegister) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{QuellenRegister.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "finde" -> Optional.ofNullable(stand);
                    case "lauf" -> Optional.of(new QuellLauf(id, id, "probe", LaufArt.TROCKEN,
                            QuellLaufStatus.LAEUFT, Zaehler.NULL, List.of(), Optional.empty(), Instant.EPOCH,
                            Optional.empty()));
                    case "anlegen" -> {
                        stand = new Quelle((UUID) args[0], (String) args[1], (String) args[2], (QuellenTyp) args[3],
                                (String) args[4], QuellenStatus.OFFEN, Optional.empty(), false, Optional.empty(),
                                0, Optional.empty());
                        yield true;
                    }
                    case "aendern" -> aendern((int) args[1], (QuellenStatus) args[2], (String) args[3],
                            (String) args[4]);
                    case "geheimnisSetzen" -> {
                        stand = kopie(stand.status(), stand.bemerkung(), stand.konfiguration(), true);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
        Verschluesselung verschluesselung = new Verschluesselung() {
            public boolean verfuegbar() { return true; }
            public byte[] verschluesseln(byte[] klartext, String bezug) { return new byte[]{1}; }
            public byte[] entschluesseln(byte[] chiffrat, String bezug) { throw new UnsupportedOperationException(); }
        };
        var identitaet = QuarkusSecurityIdentity.builder().setPrincipal(() -> "test-akteur")
                .addRole("inhaber").build();
        MandantAufloesung aufloesung = new MandantAufloesung(null, null, null) {
            @Override
            public String schema() { return "m_probe"; }
        };
        return new QuellenVerwaltung(register, verschluesselung, aufloesung, null, null,
                new ZugriffQuellenAenderungsProtokoll(protokoll, identitaet, anfrage()));
    }

    @SuppressWarnings("unchecked")
    private static Instance<HttpServerRequest> anfrage() {
        String ip = loopback();
        HttpServerRequest request = (HttpServerRequest) Proxy.newProxyInstance(
                HttpServerRequest.class.getClassLoader(), new Class<?>[]{HttpServerRequest.class},
                (proxy, methode, args) -> methode.getName().equals("getHeader") ? ip : null);
        return (Instance<HttpServerRequest>) Proxy.newProxyInstance(Instance.class.getClassLoader(),
                new Class<?>[]{Instance.class}, (proxy, methode, args) -> switch (methode.getName()) {
                    case "isResolvable" -> true;
                    case "get" -> request;
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    private static String loopback() {
        try {
            return InetAddress.getLoopbackAddress().getHostAddress();
        } catch (RuntimeException e) {
            throw new IllegalStateException("Loopback-Adresse nicht verfügbar", e);
        }
    }

    private Optional<Quelle> aendern(int version, QuellenStatus status, String bemerkung, String konfiguration) {
        if (version != stand.version()) {
            return Optional.empty();
        }
        stand = kopie(status == null ? stand.status() : status,
                bemerkung == null ? stand.bemerkung() : Optional.of(bemerkung),
                konfiguration == null ? stand.konfiguration() : konfiguration, stand.geheimnisGesetzt());
        return Optional.of(stand);
    }

    private Quelle kopie(QuellenStatus status, Optional<String> bemerkung, String konfiguration, boolean geheimnis) {
        return new Quelle(id, stand.code(), stand.name(), stand.typ(), konfiguration, status, bemerkung, geheimnis,
                Optional.empty(), stand.version() + 1, Optional.empty());
    }
}
