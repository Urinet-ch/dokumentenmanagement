package ch.urinet.archiv.steuerunterlagen.application;

import ch.urinet.archiv.benutzer.application.BenutzerLesen;
import ch.urinet.archiv.benutzer.domain.BenutzerStatus;
import ch.urinet.archiv.dokument.application.DokumentRepository;
import ch.urinet.archiv.dokument.domain.Dokument;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.dokumentart.domain.Vertraulichkeit;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.steuerunterlagen.domain.Jahresfreigabe;
import ch.urinet.archiv.steuerunterlagen.domain.SteuerAktion;
import io.cucumber.java.de.Angenommen;
import io.cucumber.java.de.Dann;
import io.cucumber.java.de.Wenn;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Kleine synchrone Cucumber-Gegenproben für Steuerrecht und Sichtfilter, ohne echte Steuerdaten. */
public class SteuerSichtfilterSchritte {

    private static final MandantCode MANDANT = new MandantCode("urinet");
    private static final String TREUHAENDER = "synthetischer-treuhaender";

    private final Map<String, Jahresfreigabe> freigaben = new HashMap<>();
    private final JahresfreigabeRepository repository = new JahresfreigabeRepository() {
        @Override
        public Optional<Jahresfreigabe> letzterStand(int jahr, String treuhaenderId) {
            return Optional.ofNullable(freigaben.get(schluessel(jahr, treuhaenderId)));
        }

        @Override
        public List<Jahresfreigabe> aktiveFreigaben(MandantCode mandant) {
            return freigaben.values().stream().filter(Jahresfreigabe::aktiv).toList();
        }

        @Override
        public void freigeben(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
            freigaben.put(schluessel(jahr, treuhaenderId),
                    new Jahresfreigabe(mandant.wert(), jahr, treuhaenderId, akteur, zeit, null, null));
        }

        @Override
        public void widerrufen(MandantCode mandant, int jahr, String treuhaenderId, String akteur, Instant zeit) {
            Jahresfreigabe stand = freigaben.get(schluessel(jahr, treuhaenderId));
            if (stand != null && stand.aktiv()) {
                freigaben.put(schluessel(jahr, treuhaenderId), new Jahresfreigabe(mandant.wert(), jahr, treuhaenderId,
                        stand.freigegebenVon(), stand.freigegebenAm(), akteur, zeit));
            }
        }
    };

    private Dokument dokument;
    private UUID dokumentId;
    // Der Sichtfilter nutzt ausschliesslich DokumentRepository.finden; andere Aufrufe sind Testfehler.
    private final DokumentRepository dokumente = (DokumentRepository) Proxy.newProxyInstance(
            DokumentRepository.class.getClassLoader(), new Class<?>[]{DokumentRepository.class},
            (proxy, methode, argumente) -> {
                if (!methode.getName().equals("finden")) {
                    throw new UnsupportedOperationException(methode.getName());
                }
                if (argumente[0] instanceof Collection<?> ids) {
                    return dokument == null ? List.of()
                            : ids.stream().filter(id -> dokument.id().equals(id)).map(id -> dokument).toList();
                }
                return dokument != null && dokument.id().equals(argumente[0])
                        ? Optional.of(dokument) : Optional.empty();
            });
    private SteuerSichtpruefung filter;
    private JahresfreigabeVerwaltung verwaltung;
    private Benutzer benutzer;
    private int status = 200;
    private boolean sichtbar;

    @Angenommen("ein Treuhänder ohne Jahresfreigabe")
    public void treuhaenderOhneFreigabe() {
        vorbereiten(Rolle.TREUHAENDER);
    }

    @Angenommen("der Treuhänder hat eine Jahresfreigabe für das Jahr {int}")
    public void freigabeErteilen(int jahr) {
        vorbereiten(Rolle.TREUHAENDER);
        verwaltung.freigeben(new Benutzer("synthetischer-inhaber", Rolle.INHABER), MANDANT, jahr, benutzer.id());
    }

    @Angenommen("ein Mitarbeiter ohne Steuerrechte")
    public void mitarbeiterOhneRechte() {
        vorbereiten(Rolle.MITARBEITER);
    }

    @Angenommen("ein Inhaber ohne bestehende Jahresfreigabe")
    public void inhaberOhneFreigabe() {
        vorbereiten(Rolle.INHABER);
    }

    @Angenommen("eine Geschäftsstelle ohne Steuerrechte")
    public void geschaeftsstelleOhneRechte() {
        vorbereiten(Rolle.GESCHAEFTSSTELLE);
    }

    @Angenommen("ein Inhaber mit einer Markierung auf ein nicht sichtbares Dokument")
    public void inhaberMitUnsichtbaremDokument() {
        vorbereiten(Rolle.INHABER);
        dokumentId = UUID.randomUUID();
        dokument = null;
    }

    @Angenommen("der Treuhänder hat eine Jahresfreigabe für das Jahr {int} und ein nicht sichtbares Quelldokument")
    public void treuhaenderMitFreigabeUndUnsichtbaremDokument(int jahr) {
        freigabeErteilen(jahr);
        dokumentId = UUID.randomUUID();
        dokument = null;
    }

    @Angenommen("ein unbestätigtes Dokument mit einer Steuerkategorie")
    public void unbestaetigtesDokumentMitKategorie() {
        dokumentVorbereiten(Vertraulichkeit.NORMAL, Vertraulichkeit.PERSONAL, false);
    }

    @Angenommen("ein bestätigtes Dokument mit Vertraulichkeit «{word}» und Mindest-Vertraulichkeit «{word}»")
    public void dokumentMitMindestvertraulichkeit(String vertraulichkeit, String mindestVertraulichkeit) {
        dokumentVorbereiten(Vertraulichkeit.valueOf(vertraulichkeit),
                Vertraulichkeit.valueOf(mindestVertraulichkeit), true);
    }

    @Wenn("der Treuhänder A32 für das Jahr {int} anfordert")
    public void treuhaenderFordertJahr(int jahr) {
        statusPruefen(benutzer, SteuerAktion.A32, jahr);
    }

    @Wenn("der Treuhänder A32 für die Jahre {int} und {int} anfordert")
    public void treuhaenderFordertJahre(int erstesJahr, int zweitesJahr) {
        int ersterStatus = statusPruefen(benutzer, SteuerAktion.A32, erstesJahr);
        int zweiterStatus = statusPruefen(benutzer, SteuerAktion.A32, zweitesJahr);
        status = ersterStatus == 200 && zweiterStatus == 403 ? 200 : 403;
    }

    @Wenn("der Treuhänder die Steuerrechte A30 bis A37 für das Jahr {int} prüft")
    public void treuhaenderPrueftSteuerrechte(int jahr) {
        status = 200;
        for (SteuerAktion aktion : SteuerAktion.values()) {
            int erwartet = aktion.jahresfreigabeErlaubt() ? 200 : 403;
            if (statusPruefen(benutzer, aktion, jahr) != erwartet) {
                status = 403;
                return;
            }
        }
        status = 200;
    }

    @Wenn("der Inhaber die Steuerrechte A30 bis A37 für das Jahr {int} prüft")
    public void inhaberPrueftSteuerrechte(int jahr) {
        status = 200;
        for (SteuerAktion aktion : SteuerAktion.values()) {
            if (statusPruefen(benutzer, aktion, jahr) != 200) {
                status = 403;
                return;
            }
        }
    }

    @Wenn("der Inhaber die Jahresfreigabe für das Jahr {int} widerruft")
    public void inhaberWiderruft(int jahr) {
        verwaltung.widerrufen(new Benutzer("synthetischer-inhaber", Rolle.INHABER), MANDANT, jahr, benutzer.id());
    }

    @Wenn("der Mitarbeiter A32 für das Jahr {int} anfordert")
    public void mitarbeiterFordert(int jahr) {
        statusPruefen(benutzer, SteuerAktion.A32, jahr);
    }

    @Wenn("die Geschäftsstelle A32 für das Jahr {int} anfordert")
    public void geschaeftsstelleFordert(int jahr) {
        statusPruefen(benutzer, SteuerAktion.A32, jahr);
    }

    @Wenn("der Mitarbeiter versucht, eine Jahresfreigabe für das Jahr {int} zu erteilen")
    public void mitarbeiterErteiltFreigabe(int jahr) {
        try {
            verwaltung.freigeben(benutzer, MANDANT, jahr, TREUHAENDER);
            status = 200;
        } catch (FachFehler fehler) {
            status = fehler.code().status();
        }
    }

    @Wenn("der Inhaber die Sichtbarkeit der Markierung prüft")
    public void inhaberPrueftSichtbarkeit() {
        sichtbar = filter.sichtbar(benutzer, SteuerAktion.A32, 2025, "SYNTHETISCH", dokumentId);
    }

    @Wenn("der Treuhänder die Sichtbarkeit der Markierung prüft")
    public void treuhaenderPrueftSichtbarkeit() {
        sichtbar = filter.sichtbar(benutzer, SteuerAktion.A32, 2025, "SYNTHETISCH", dokumentId);
    }

    @Wenn("der Inhaber die Vollständigkeit des Steuerbereichs prüft")
    public void inhaberPrueftVollstaendigkeit() {
        try {
            filter.vollstaendigSichtbar(benutzer, SteuerAktion.A32, 2025,
                    List.of(new SteuerSichtpruefung.Kandidat(2025, "SYNTHETISCH", dokumentId)));
            status = 200;
        } catch (FachFehler fehler) {
            status = fehler.code().status();
        }
    }

    @Wenn("der Inhaber die Sichtbarkeit der Steuerkategorie prüft")
    public void inhaberPrueftKategoriesichtbarkeit() {
        sichtbar = filter.sichtbar(benutzer, SteuerAktion.A32, 2025, "SYNTHETISCH", dokumentId);
    }

    @Dann("wird die Anfrage mit HTTP {int} verweigert")
    public void verweigert(int erwartet) {
        assertThat(status).isEqualTo(erwartet);
    }

    @Dann("ist die Steueranfrage mit HTTP {int} beantwortet")
    public void steueranfrageBeantwortet(int erwartet) {
        assertThat(status).isEqualTo(erwartet);
    }

    @Dann("ist nur das Jahr {int} erlaubt")
    public void nurJahrErlaubt(int jahr) {
        assertThat(jahr).isEqualTo(2025);
        assertThat(status).isEqualTo(200);
    }

    @Dann("ist die Steuerkategorie nicht sichtbar")
    public void kategorieNichtSichtbar() {
        assertThat(sichtbar).isFalse();
    }

    @Dann("sind nur die Rechte A32 bis A35 erlaubt")
    public void nurLeserechteErlaubt() {
        assertThat(status).isEqualTo(200);
    }

    @Dann("sind alle Rechte A30 bis A37 erlaubt")
    public void alleSteuerrechteErlaubt() {
        assertThat(status).isEqualTo(200);
    }

    @Dann("ist die Steuerkategorie sichtbar")
    public void kategorieSichtbar() {
        assertThat(sichtbar).isTrue();
    }

    private void vorbereiten(Rolle rolle) {
        vorbereiten(rolle, Vertraulichkeit.NORMAL);
    }

    private void dokumentVorbereiten(Vertraulichkeit vertraulichkeit, Vertraulichkeit mindestVertraulichkeit,
                                    boolean bestaetigt) {
        vorbereiten(Rolle.INHABER, mindestVertraulichkeit);
        dokumentId = UUID.randomUUID();
        Dokument dokument = new Dokument(dokumentId, "SYNTHETISCH", null, null, null, null, List.of(),
                vertraulichkeit.name(), null, "synthetischer-erfasser", DokumentStatus.ARCHIVIERT,
                bestaetigt ? Instant.EPOCH : null, null, null, null, false, null, 1, null,
                false, null, null, null, null, null, null, null, null, null, null, null, null);
        this.dokument = dokument;
    }

    private void vorbereiten(Rolle rolle, Vertraulichkeit mindestVertraulichkeit) {
        freigaben.clear();
        benutzer = new Benutzer(rolle == Rolle.TREUHAENDER ? TREUHAENDER : "synthetischer-benutzer", rolle);
        filter = new SteuerSichtpruefung(repository, dokumente,
                new TestSteuerkategorienAbfrage(code -> Optional.of(mindestVertraulichkeit)));
        verwaltung = new JahresfreigabeVerwaltung(repository, treuhaenderLesen(),
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        status = 200;
        sichtbar = false;
        dokumentId = null;
        dokument = null;
    }

    private int statusPruefen(Benutzer akteur, SteuerAktion aktion, int jahr) {
        try {
            filter.berechtigungPruefen(akteur, aktion, jahr);
            return 200;
        } catch (FachFehler fehler) {
            status = fehler.code().status();
            return status;
        }
    }

    private static String schluessel(int jahr, String treuhaender) {
        return jahr + ":" + treuhaender;
    }

    private static BenutzerLesen treuhaenderLesen() {
        return new BenutzerLesen(null, null, null, null) {
            @Override
            public BenutzerAnsicht lesen(String id) {
                return new BenutzerAnsicht(id, "", "", "", "", Set.of(Rolle.TREUHAENDER), false,
                        BenutzerStatus.AKTIV, false, false, false, 0, false, null, null, null, "", "", "");
            }
        };
    }
}
