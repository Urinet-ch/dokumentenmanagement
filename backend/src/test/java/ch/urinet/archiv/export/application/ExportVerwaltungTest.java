package ch.urinet.archiv.export.application;

import ch.urinet.archiv.export.domain.Export;
import ch.urinet.archiv.export.domain.ExportStatus;
import ch.urinet.archiv.konfiguration.application.Funktionen;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerKonfiguration;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.sicherheit.application.Berechtigung;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuerunterlagen.application.JahresfreigabeRepository;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Reihenfolge und Begrenzung der Liste liegen im SQL von {@code JdbcExportRepository.neueste}; sie prüft
 * {@code JdbcExportRepositoryTest}. Fehlerfälle von {@code anfordern} und {@code abrufen} belegen
 * {@code jahresexport.feature} (Jahr 1899, laufender Export, fremder Mandant, nach 25 Stunden) und
 * {@code GeschaeftsjahrTest} (Jahr 2999/3000, 24-Stunden-Grenze).
 */
class ExportVerwaltungTest {

    @Test
    void exportIstAuchOhneFinanzartenImPrivatmandantenVerfuegbar() {
        var privat = new Konfiguration(1, null, List.of(), List.of(), List.of(), Konfiguration.KiTexte.LEER,
                List.of(), new SteuerKonfiguration(SteuerMandantenart.PRIVAT, false, List.of()));
        var firma = new Konfiguration(1, null, List.of(), List.of(), List.of(), Konfiguration.KiTexte.LEER,
                List.of(), new SteuerKonfiguration(SteuerMandantenart.FIRMA, true, List.of()));
        Berechtigung berechtigung = new Berechtigung(null, null) {
            @Override
            public void ohneZugang(Optional<String> benutzerId, Optional<Rolle> rolle,
                                   Optional<ch.urinet.archiv.sicherheit.domain.Aktion> aktion) {
                throw new FachFehler(ch.urinet.archiv.gemeinsam.domain.Fehlercode.NICHT_ERLAUBT);
            }
            @Override
            public void nichtGefunden(Benutzer benutzer) {
                throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
            }
        };
        var privatExport = new ExportVerwaltung(null, null, null, null, berechtigung,
                new Funktionen(() -> privat), () -> privat, keineJahresfreigaben(), Clock.systemUTC());
        var firmenExport = new ExportVerwaltung(null, null, null, null, berechtigung,
                new Funktionen(() -> firma), () -> firma, keineJahresfreigaben(), Clock.systemUTC());
        for (Rolle rolle : List.of(Rolle.INHABER, Rolle.TREUHAENDER)) {
            var benutzer = new Benutzer("synthetisch", rolle);
            assertThatCode(() -> privatExport.pruefen(benutzer)).doesNotThrowAnyException();
            assertThatThrownBy(() -> firmenExport.pruefen(benutzer))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code())
                    .isEqualTo(ch.urinet.archiv.gemeinsam.domain.Fehlercode.NICHT_GEFUNDEN);
        }
        assertThatThrownBy(() -> privatExport.pruefen(new Benutzer("synthetisch", Rolle.MITARBEITER)))
                .isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(ch.urinet.archiv.gemeinsam.domain.Fehlercode.NICHT_ERLAUBT);
    }

    @Test
    void listeReichtLISTEAlsGrenzeAnDasRepositoryDurch() {
        List<Export> neuesteZuerst = new ArrayList<>();
        for (int i = 0; i < ExportVerwaltung.LISTE; i++) {
            neuesteZuerst.add(new Export(new UUID(0, i + 1), 2025 - i, ExportStatus.FERTIG,
                    Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
                    "synthetischer-benutzer", "INHABER", Instant.parse("2025-12-31T23:59:59Z").minusSeconds(i),
                    Optional.empty(), Optional.empty(), Optional.empty()));
        }
        List<Integer> angeforderteGrenzen = new ArrayList<>();
        ExportRepository repository = new ExportRepository() {
            @Override
            public boolean anlegen(UUID id, int geschaeftsjahr, String benutzer, String rolle) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public Optional<Export> laden(UUID id) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public List<Export> neueste(int anzahl) {
                angeforderteGrenzen.add(anzahl);
                return neuesteZuerst;
            }

            @Override
            public List<Export> neuesteEigeneFreigegebene(int anzahl, String benutzer, String rolle) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public boolean fertig(UUID id, ch.urinet.archiv.ablage.domain.AbgelegteDatei zip, int anzahl) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public boolean fehler(UUID id, UUID fehlerId, ch.urinet.archiv.export.domain.ExportFehlerart art) {
                throw new AssertionError("Unerwarteter Aufruf");
            }
        };

        Konfiguration.Art art = new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz"), List.of(),
                null, "NORMAL", new Konfiguration.Aufbewahrung(null, null, null), false, true);
        Funktionen funktionen = new Funktionen(() -> new Konfiguration(1, null, List.of(art)));
        List<Export> ergebnis = new ExportVerwaltung(repository, null, null, null, null, funktionen,
                () -> new Konfiguration(1, null, List.of()), keineJahresfreigaben(), Clock.systemUTC())
                .liste(new Benutzer("synthetischer-benutzer", Rolle.INHABER));

        assertThat(angeforderteGrenzen).containsExactly(ExportVerwaltung.LISTE);
        assertThat(ergebnis).isSameAs(neuesteZuerst);
    }

    @Test
    void privaterTreuhanderBrauchtAktiveFreigabeFuerDasExportjahr() {
        Konfiguration privat = new Konfiguration(1, null, List.of(), List.of(), List.of(), Konfiguration.KiTexte.LEER, List.of(),
                new SteuerKonfiguration(SteuerMandantenart.PRIVAT, false, List.of()));
        KonfigurationLesen konfiguration = () -> privat;
        Berechtigung berechtigung = new Berechtigung(null, null) {
            @Override
            public void ohneZugang(Optional<String> benutzerId, Optional<Rolle> rolle,
                                   Optional<ch.urinet.archiv.sicherheit.domain.Aktion> aktion) {
                throw new FachFehler(ch.urinet.archiv.gemeinsam.domain.Fehlercode.NICHT_ERLAUBT);
            }
            @Override
            public void nichtGefunden(Benutzer benutzer) {
                throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
            }
        };
        Konfiguration.Art art = new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz"), List.of(),
                null, "NORMAL", new Konfiguration.Aufbewahrung(null, null, null), false, true);
        Funktionen funktionen = new Funktionen(() -> new Konfiguration(1, null, List.of(art)));
        UUID id = UUID.randomUUID();
        Export export = new Export(id, 2025, ExportStatus.FEHLER, Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty(), Optional.empty(), "synthetischer-treuhaender", "TREUHAENDER",
                Instant.parse("2025-12-31T23:59:59Z"), Optional.empty(), Optional.empty(), Optional.empty());
        ExportRepository repository = new ExportRepository() {
            @Override
            public boolean anlegen(UUID exportId, int geschaeftsjahr, String benutzer, String rolle) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public Optional<Export> laden(UUID exportId) {
                return exportId.equals(id) ? Optional.of(export) : Optional.empty();
            }

            @Override
            public List<Export> neueste(int anzahl) {
                return List.of(export);
            }

            @Override
            public List<Export> neuesteEigeneFreigegebene(int anzahl, String benutzer, String rolle) {
                return List.of(export);
            }

            @Override
            public boolean fertig(UUID exportId, ch.urinet.archiv.ablage.domain.AbgelegteDatei zip, int anzahl) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public boolean fehler(UUID exportId, UUID fehlerId,
                                  ch.urinet.archiv.export.domain.ExportFehlerart art) {
                throw new AssertionError("Unerwarteter Aufruf");
            }
        };
        Benutzer treuhaender = new Benutzer("synthetischer-treuhaender", Rolle.TREUHAENDER);
        JahresfreigabeRepository ohneFreigabe = jahresfreigaben(Optional.empty());
        ExportVerwaltung gesperrt = new ExportVerwaltung(repository, null, null, null, berechtigung, funktionen,
                konfiguration, ohneFreigabe, Clock.systemUTC());

        assertThatThrownBy(() -> gesperrt.abrufen(treuhaender, new ch.urinet.archiv.mandant.domain.MandantCode("urinet"),
                id))
                .isInstanceOf(FachFehler.class)
                .extracting(fehler -> ((FachFehler) fehler).code())
                .isEqualTo(Fehlercode.NICHT_GEFUNDEN);

        Jahresfreigabe aktiv = new Jahresfreigabe("urinet", 2025, treuhaender.id(), "synthetischer-inhaber",
                Instant.parse("2025-01-01T00:00:00Z"), null, null);
        ExportVerwaltung erlaubt = new ExportVerwaltung(repository, null, null, null, berechtigung, funktionen,
                konfiguration, jahresfreigaben(Optional.of(aktiv)), Clock.systemUTC());
        assertThat(erlaubt.abrufen(treuhaender, new ch.urinet.archiv.mandant.domain.MandantCode("urinet"), id)
                .export()).isSameAs(export);
    }

    @Test
    void privaterTreuhanderKannKeineExporteAndererBenutzerAbrufenOderHerunterladen() {
        Konfiguration privat = new Konfiguration(1, null, List.of(), List.of(), List.of(), Konfiguration.KiTexte.LEER,
                List.of(), new SteuerKonfiguration(SteuerMandantenart.PRIVAT, false, List.of()));
        KonfigurationLesen konfiguration = () -> privat;
        Benutzer treuhaender = new Benutzer("eigener-treuhaender", Rolle.TREUHAENDER);
        Jahresfreigabe aktiv = new Jahresfreigabe("urinet", 2025, treuhaender.id(), "synthetischer-inhaber",
                Instant.parse("2025-01-01T00:00:00Z"), null, null);
        Berechtigung berechtigung = new Berechtigung(null, null) {
            @Override
            public void ohneZugang(Optional<String> benutzerId, Optional<Rolle> rolle,
                                   Optional<ch.urinet.archiv.sicherheit.domain.Aktion> aktion) {
                throw new FachFehler(ch.urinet.archiv.gemeinsam.domain.Fehlercode.NICHT_ERLAUBT);
            }
            @Override
            public void nichtGefunden(Benutzer benutzer) {
                throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
            }
        };
        Konfiguration.Art art = new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz"), List.of(),
                null, "NORMAL", new Konfiguration.Aufbewahrung(null, null, null), false, true);
        Funktionen funktionen = new Funktionen(() -> new Konfiguration(1, null, List.of(art)));
        List<Export> fremdeExporte = List.of(
                export(UUID.randomUUID(), 2025, "synthetischer-inhaber", "INHABER"),
                export(UUID.randomUUID(), 2025, "anderer-treuhaender", "TREUHAENDER"));
        ExportRepository repository = new ExportRepository() {
            @Override
            public boolean anlegen(UUID id, int geschaeftsjahr, String benutzer, String rolle) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public Optional<Export> laden(UUID id) {
                return fremdeExporte.stream().filter(export -> export.id().equals(id)).findFirst();
            }

            @Override
            public List<Export> neueste(int anzahl) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public List<Export> neuesteEigeneFreigegebene(int anzahl, String benutzer, String rolle) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public boolean fertig(UUID id, ch.urinet.archiv.ablage.domain.AbgelegteDatei zip, int anzahl) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public boolean fehler(UUID id, UUID fehlerId,
                                  ch.urinet.archiv.export.domain.ExportFehlerart art) {
                throw new AssertionError("Unerwarteter Aufruf");
            }
        };
        ExportVerwaltung verwaltung = new ExportVerwaltung(repository, null, null, null, berechtigung, funktionen,
                konfiguration, jahresfreigaben(Optional.of(aktiv)), Clock.systemUTC());

        for (Export export : fremdeExporte) {
            assertThatThrownBy(() -> verwaltung.abrufen(treuhaender,
                    new ch.urinet.archiv.mandant.domain.MandantCode("urinet"), export.id()))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code())
                    .isEqualTo(Fehlercode.NICHT_GEFUNDEN);
            assertThatThrownBy(() -> verwaltung.dateiAbrufen(treuhaender,
                    new ch.urinet.archiv.mandant.domain.MandantCode("urinet"), export.id()))
                    .isInstanceOf(FachFehler.class)
                    .extracting(fehler -> ((FachFehler) fehler).code())
                    .isEqualTo(Fehlercode.NICHT_GEFUNDEN);
        }
    }

    @Test
    void privateTreuhanderListeEnthaeltNurEigeneExporteMitAktiverFreigabe() {
        Konfiguration privat = new Konfiguration(1, null, List.of(), List.of(), List.of(), Konfiguration.KiTexte.LEER,
                List.of(), new SteuerKonfiguration(SteuerMandantenart.PRIVAT, false, List.of()));
        KonfigurationLesen konfiguration = () -> privat;
        Benutzer treuhaender = new Benutzer("eigener-treuhaender", Rolle.TREUHAENDER);
        Jahresfreigabe aktiv = new Jahresfreigabe("urinet", 2025, treuhaender.id(), "synthetischer-inhaber",
                Instant.parse("2025-01-01T00:00:00Z"), null, null);
        Export sichtbarer = export(UUID.randomUUID(), 2025, treuhaender.id(), Rolle.TREUHAENDER.name());
        List<String> parameter = new ArrayList<>();
        ExportRepository repository = new ExportRepository() {
            @Override
            public boolean anlegen(UUID id, int geschaeftsjahr, String benutzer, String rolle) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public Optional<Export> laden(UUID id) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public List<Export> neueste(int anzahl) {
                throw new AssertionError("Ungefilterte Liste für privaten Treuhänder");
            }

            @Override
            public List<Export> neuesteEigeneFreigegebene(int anzahl, String benutzer, String rolle) {
                parameter.add(benutzer);
                parameter.add(rolle);
                parameter.add(Integer.toString(anzahl));
                return List.of(sichtbarer);
            }

            @Override
            public boolean fertig(UUID id, ch.urinet.archiv.ablage.domain.AbgelegteDatei zip, int anzahl) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public boolean fehler(UUID id, UUID fehlerId,
                                  ch.urinet.archiv.export.domain.ExportFehlerart art) {
                throw new AssertionError("Unerwarteter Aufruf");
            }
        };
        Berechtigung berechtigung = new Berechtigung(null, null) {
            @Override
            public void ohneZugang(Optional<String> benutzerId, Optional<Rolle> rolle,
                                   Optional<ch.urinet.archiv.sicherheit.domain.Aktion> aktion) {
                throw new AssertionError("Eine nicht freigegebene Liste darf nicht als Zugriff protokolliert werden");
            }
        };
        Konfiguration.Art art = new Konfiguration.Art("RECHNUNG", "Rechnung", null, List.of("finanz"), List.of(),
                null, "NORMAL", new Konfiguration.Aufbewahrung(null, null, null), false, true);
        Funktionen funktionen = new Funktionen(() -> new Konfiguration(1, null, List.of(art)));
        ExportVerwaltung verwaltung = new ExportVerwaltung(repository, null, null, null, berechtigung, funktionen,
                konfiguration, jahresfreigaben(Optional.of(aktiv)), Clock.systemUTC());

        assertThat(verwaltung.liste(treuhaender)).containsExactly(sichtbarer);
        assertThat(parameter).containsExactly(treuhaender.id(), Rolle.TREUHAENDER.name(),
                Integer.toString(ExportVerwaltung.LISTE));
    }

    private static Export export(UUID id, int jahr, String benutzer, String rolle) {
        return new Export(id, jahr, ExportStatus.FERTIG, Optional.of("exporte/" + id + ".zip"),
                Optional.of("synthetische-version"), Optional.of("a".repeat(64)), Optional.of(1L),
                Optional.of(1), benutzer, rolle, Instant.parse("2025-12-31T23:59:59Z"),
                Optional.of(Instant.parse("2025-12-31T23:59:59Z")), Optional.empty(), Optional.empty());
    }

    private static JahresfreigabeRepository keineJahresfreigaben() {
        return jahresfreigaben(Optional.empty());
    }

    private static JahresfreigabeRepository jahresfreigaben(Optional<Jahresfreigabe> stand) {
        return new JahresfreigabeRepository() {
            @Override
            public Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId) {
                return stand.filter(s -> s.jahr() == jahr && s.treuhaenderId().equals(treuhaenderId));
            }

            @Override
            public List<Jahresfreigabe> aktiveFreigaben(
                    ch.urinet.archiv.mandant.domain.MandantCode mandant) {
                return List.of();
            }

            @Override
            public void freigeben(ch.urinet.archiv.mandant.domain.MandantCode mandant, int jahr,
                                  String treuhaenderId, String akteur, Instant zeit) {
                throw new AssertionError("Unerwarteter Aufruf");
            }

            @Override
            public void widerrufen(ch.urinet.archiv.mandant.domain.MandantCode mandant, int jahr,
                                   String treuhaenderId, String akteur, Instant zeit) {
                throw new AssertionError("Unerwarteter Aufruf");
            }
        };
    }
}
