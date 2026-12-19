package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.dokument.adapter.out.konfiguration.GeschaeftsjahrKonfiguration;
import ch.urinet.archiv.dokument.application.DokumentStatusPort.Bestaetigt;
import ch.urinet.archiv.dokument.application.DokumentStatusPort.Stand;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.dokumentart.application.DokumentartVerwaltung;
import ch.urinet.archiv.dokumentart.domain.AufbewahrungAb;
import ch.urinet.archiv.dokumentart.domain.Aufbewahrungsregel;
import ch.urinet.archiv.dokumentart.domain.Dokumentart;
import ch.urinet.archiv.dokumentart.domain.Fristbezug;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.ki.application.KiBeispielPort;
import ch.urinet.archiv.ki.application.KorrekturLernen;
import ch.urinet.archiv.konfiguration.application.KlassifikationVerwaltung;
import ch.urinet.archiv.konfiguration.application.RegelPruefung;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantEinstellungen;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.verarbeitung.application.AuftragService;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class DokumentBestaetigenGeschaeftsjahrTest {

    private static final Clock JAHRESWECHSEL = Clock.fixed(
            Instant.parse("2026-12-31T23:00:00Z"), ZoneOffset.UTC);
    private static final Dokumentart ART = new Dokumentart("PROBE", "Probe", null, List.of("frei"),
            List.of("titel"), Dokumentart.OHNE_ZUSATZ, Vertraulichkeit.NORMAL,
            new Aufbewahrungsregel(1, AufbewahrungAb.GESCHAEFTSJAHR), true, true);

    @ParameterizedTest
    @MethodSource("faelle")
    void bestaetigtGeschaeftsjahrUndAufbewahrung(String mandant, String gjEnde, LocalDate belegdatum,
                                                  Integer angegeben, int erwartet) {
        Bestaetigt gespeichert = bestaetigen(mandant, gjEnde, belegdatum, angegeben, JAHRESWECHSEL);

        assertThat(gespeichert.geschaeftsjahr()).isEqualTo(erwartet);
        LocalDate bis = new Geschaeftsjahresende(gjEnde).monatTag().atYear(erwartet + 1);
        assertThat(gespeichert.aufbewahrenBis()).isEqualTo(bis);
        assertThat(gespeichert.fristAbgelaufen()).isEqualTo(bis.isBefore(LocalDate.of(2027, 1, 1)));
    }

    @Test
    void fristpruefungVerwendetDieSteuerbareUhrInZuerich() {
        Clock spaeter = Clock.fixed(Instant.parse("2027-12-31T23:00:00Z"), ZoneOffset.UTC);
        Bestaetigt gespeichert = bestaetigen("urinet", "12-31", LocalDate.of(2026, 12, 31), null, spaeter);
        assertThat(gespeichert.geschaeftsjahr()).isEqualTo(2026);
        assertThat(gespeichert.aufbewahrenBis()).isEqualTo(LocalDate.of(2027, 12, 31));
        assertThat(gespeichert.fristAbgelaufen()).isTrue();
    }

    @ParameterizedTest
    @MethodSource("eingangswegeAmJahreswechsel")
    void bestaetigtBelegjahrUnabhaengigVomEingangsweg(String quelle, LocalDate datum, int jahr) {
        Bestaetigt gespeichert = bestaetigen("urinet", "12-31", datum, null, JAHRESWECHSEL, quelle);

        assertThat(gespeichert.geschaeftsjahr()).isEqualTo(jahr);
    }

    private static Stream<Arguments> eingangswegeAmJahreswechsel() {
        return Stream.of("UPLOAD", "EMAIL", "SCAN").flatMap(quelle -> Stream.of(
                arguments(quelle, LocalDate.of(2026, 12, 31), 2026),
                arguments(quelle, LocalDate.of(2027, 1, 1), 2027)));
    }

    private static Stream<Arguments> faelle() {
        LocalDate ende2026 = LocalDate.of(2026, 12, 31);
        return Stream.of(
                arguments("urinet", "12-31", ende2026, 2025, 2026),
                arguments("privat-test", "12-31", ende2026, 2025, 2026),
                arguments("vhf-gsk", "12-31", ende2026, 2025, 2025),
                arguments("vhf-gsk", "12-31", ende2026, null, 2026),
                arguments("urinet", "12-31", null, 2025, 2027),
                arguments("urinet", "06-30", LocalDate.of(2026, 6, 30), 2025, 2026),
                arguments("urinet", "06-30", LocalDate.of(2026, 7, 1), 2025, 2027),
                arguments("vhf-gsk", "06-30", LocalDate.of(2026, 7, 1), 2025, 2025));
    }

    private static Bestaetigt bestaetigen(String code, String gjEnde, LocalDate datum, Integer angegeben, Clock uhr) {
        return bestaetigen(code, gjEnde, datum, angegeben, uhr, "UPLOAD");
    }

    private static Bestaetigt bestaetigen(String code, String gjEnde, LocalDate datum, Integer angegeben, Clock uhr,
                                          String quelle) {
        UUID id = UUID.randomUUID();
        Instant eingang = JAHRESWECHSEL.instant();
        Dokument dokument = new Dokument(id, null, null, null, eingang, quelle, null, null, null, null,
                DokumentStatus.EINGANGSKORB, null, null, null, null, false, "{}", 1, null, false, null, null,
                null, null, null, null, null, null, null, null, null, null);
        var repository = proxy(DokumentRepository.class, (p, methode, args) -> switch (methode.getName()) {
            case "finden" -> Optional.of(dokument);
            default -> throw new AssertionError(methode.getName());
        });
        var dubletten = proxy(DublettenRepository.class, (p, methode, args) -> switch (methode.getName()) {
            case "pruefungAusstehend", "sichereDubletteOffen" -> false;
            default -> throw new AssertionError(methode.getName());
        });
        AtomicReference<Bestaetigt> gespeichert = new AtomicReference<>();
        var status = proxy(DokumentStatusPort.class, (p, methode, args) -> switch (methode.getName()) {
            case "stand" -> Optional.of(new Stand(id, DokumentStatus.EINGANGSKORB, 1, eingang, false,
                    Set.of(), List.of()));
            case "bestaetigen" -> {
                gespeichert.set((Bestaetigt) args[2]);
                yield true;
            }
            case "belegnummerFreigeben" -> null;
            default -> throw new AssertionError(methode.getName());
        });
        var arten = new DokumentartVerwaltung(null, null, null, null, null, null) {
            @Override
            public Dokumentart finden(String art) {
                return ART;
            }

            @Override
            public Fristbezug fristbezug(String zusatzJson) {
                return feld -> null;
            }
        };
        var aufloesung = new MandantAufloesung(null, null, null) {
            @Override
            public MandantCode pruefen() {
                return new MandantCode(code);
            }
        };
        MandantEinstellungen einstellungen = mandant -> new MandantEinstellungen.Werte(
                new Geschaeftsjahresende(gjEnde), Set.of());
        var auftraege = new AuftragService(null, null, null, null) {
            @Override
            public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
                assertThat(typ).isEqualTo(DokumentBestaetigen.ARCHIVIEREN);
                assertThat(nutzlast.uuid(DokumentBestaetigen.NUTZLAST_DOKUMENT)).contains(id);
                return 1;
            }
        };
        var lernen = new KorrekturLernen(null, null, null, null, null) {
            @Override
            public Optional<KiBeispielPort.Lernstand> vorher(UUID dokumentId) {
                return Optional.empty();
            }
        };
        var klassifikationen = new KlassifikationVerwaltung(null, null, null) {
            @Override
            public void dokumentKlassifikationenPruefen(String art, Map<String, List<String>> werte,
                                                        Map<String, List<String>> vorher) {
            }
        };
        var regelPruefung = new RegelPruefung(null, null, null) {
            @Override
            public Map<String, Object> zusatzWerte(String json) {
                return Map.of();
            }

            @Override
            public List<Warnung> pruefen(String art, Map<String, Object> werte, Map<String, Object> vorher,
                                         UUID dokumentId) {
                return List.of();
            }
        };
        var ereignisse = proxy(DokumentEreignisse.class, (p, methode, args) -> switch (methode.getName()) {
            case "vorAenderung", "geaendert" -> null;
            default -> throw new AssertionError(methode.getName());
        });
        var service = new DokumentBestaetigen(repository, dubletten, status, null, arten, null, aufloesung,
                einstellungen, auftraege, lernen, klassifikationen, regelPruefung, ereignisse,
                new GeschaeftsjahrKonfiguration("urinet, privat-test"), uhr);
        var bestaetigung = new Bestaetigung("PROBE", "Probe", datum, null, null, null, null, null, angegeben,
                null, null, null, null, null, null, null, null, null, null, null, false, true);

        assertThat(service.bestaetigen(new Benutzer("test", Rolle.INHABER), id, 1, bestaetigung)).isEqualTo(2);
        assertThat(gespeichert.get()).isNotNull();
        return gespeichert.get();
    }

    private static <T> T proxy(Class<T> typ, InvocationHandler handler) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, handler));
    }
}
