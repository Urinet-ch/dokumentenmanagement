package ch.urinet.archiv.ablage.application;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.ablage.domain.ArchiviertesDokument;
import ch.urinet.archiv.ablage.domain.DateiSchluessel;
import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.ablage.domain.ZuArchivieren;
import ch.urinet.archiv.mandant.domain.MandantCode;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AblageServiceTest {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final UUID DOKUMENT = UUID.fromString("12345678-1234-1234-1234-123456789abc");
    private static final int JAHR = 2026;
    private static final String HASH = "a".repeat(64);
    private static final ZuArchivieren ORIGINAL = new ZuArchivieren(
            DateiSchluessel.original(JAHR, DOKUMENT, 1, "pdf"), "version-1", HASH);
    private static final ZuArchivieren PDFA = new ZuArchivieren(
            DateiSchluessel.pdfa(JAHR, DOKUMENT), "version-2", HASH);
    private static final ArchiviertesDokument ERGEBNIS = ArchiviertesDokument.aus(List.of(
            new AbgelegteDatei("archiv/test", "version-3", HASH, 5, Optional.empty())));

    @Test
    void archiviertAlleDateienUndHaeltDasErgebnisVorDemGezieltenLoeschenFest() {
        TestSpeicher speicher = new TestSpeicher();
        AblageService service = new AblageService(speicher.port());
        var dateien = List.of(ORIGINAL, PDFA);
        var vorgabe = Sperrvorgabe.unbefristet();

        var ergebnis = service.archivieren(MANDANT, dateien, vorgabe, archiviert -> {
            assertThat(archiviert).isSameAs(ERGEBNIS);
            speicher.ereignisse.add("festhalten");
        });

        assertThat(ergebnis).isSameAs(ERGEBNIS);
        assertThat(speicher.ereignisse).containsExactly("archivieren", "festhalten", "loeschen");
        assertThat(speicher.archivArgumente).containsExactly(MANDANT, dateien, vorgabe);
        assertThat(speicher.loeschArgumente).containsExactly(MANDANT, JAHR, DOKUMENT);
    }

    @Test
    void leereOderDokumentfremdeDateienWerdenVorJedemSpeicherzugriffAbgelehnt() {
        TestSpeicher speicher = new TestSpeicher();
        AblageService service = new AblageService(speicher.port());
        var anderesJahr = new ZuArchivieren(DateiSchluessel.pdfa(JAHR + 1, DOKUMENT), "version-2", HASH);
        var anderesDokument = new ZuArchivieren(DateiSchluessel.pdfa(JAHR, UUID.randomUUID()), "version-2", HASH);

        for (var dateien : List.of(List.<ZuArchivieren>of(), List.of(ORIGINAL, anderesJahr),
                List.of(ORIGINAL, anderesDokument))) {
            assertThatThrownBy(() -> service.archivieren(MANDANT, dateien, Sperrvorgabe.unbefristet(), d -> { }))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(speicher.ereignisse).isEmpty();
    }

    @Test
    void fehlerBeimFesthaltenLaesstDenEingangUnveraendert() {
        TestSpeicher speicher = new TestSpeicher();
        var fehler = new IllegalStateException("Festhalten fehlgeschlagen");

        assertThatThrownBy(() -> new AblageService(speicher.port()).archivieren(
                MANDANT, List.of(ORIGINAL), Sperrvorgabe.ohnePflicht(), d -> { throw fehler; }))
                .isSameAs(fehler);
        assertThat(speicher.ereignisse).containsExactly("archivieren");
    }

    @Test
    void fehlerBeimArchivierenVerhindertFesthaltenUndLoeschen() {
        TestSpeicher speicher = new TestSpeicher();
        var fehler = new IllegalStateException("Archivierung fehlgeschlagen");
        speicher.archivFehler = fehler;

        assertThatThrownBy(() -> new AblageService(speicher.port()).archivieren(
                MANDANT, List.of(ORIGINAL), Sperrvorgabe.ohnePflicht(), d -> speicher.ereignisse.add("festhalten")))
                .isSameAs(fehler);
        assertThat(speicher.ereignisse).containsExactly("archivieren");
    }

    @Test
    void fehlerBeimLoeschenDesEingangsBleibtNachFesthaltenSichtbar() {
        TestSpeicher speicher = new TestSpeicher();
        var fehler = new IllegalStateException("Eingang konnte nicht gelöscht werden");
        speicher.loeschFehler = fehler;

        assertThatThrownBy(() -> new AblageService(speicher.port()).archivieren(
                MANDANT, List.of(ORIGINAL), Sperrvorgabe.ohnePflicht(), d -> speicher.ereignisse.add("festhalten")))
                .isSameAs(fehler);

        assertThat(speicher.ereignisse).containsExactly("archivieren", "festhalten", "loeschen");
        assertThat(speicher.archivArgumente).containsExactly(MANDANT, List.of(ORIGINAL), Sperrvorgabe.ohnePflicht());
        assertThat(speicher.loeschArgumente).containsExactly(MANDANT, JAHR, DOKUMENT);
    }

    private static final class TestSpeicher {
        final List<String> ereignisse = new ArrayList<>();
        List<Object> archivArgumente;
        List<Object> loeschArgumente;
        RuntimeException archivFehler;
        RuntimeException loeschFehler;

        AblagePort port() {
            return (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(), new Class<?>[]{AblagePort.class},
                    (proxy, methode, argumente) -> switch (methode.getName()) {
                        case "archivieren" -> {
                            ereignisse.add("archivieren");
                            archivArgumente = List.of(argumente);
                            if (archivFehler != null) {
                                throw archivFehler;
                            }
                            yield ERGEBNIS;
                        }
                        case "loeschenEingang" -> {
                            ereignisse.add("loeschen");
                            loeschArgumente = List.of(argumente);
                            if (loeschFehler != null) {
                                throw loeschFehler;
                            }
                            yield null;
                        }
                        default -> throw new AssertionError("Unerwarteter Speicheraufruf: " + methode.getName());
                    });
        }
    }
}
