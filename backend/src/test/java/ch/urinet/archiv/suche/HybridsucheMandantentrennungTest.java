package ch.urinet.archiv.suche;

import ch.urinet.archiv.dokument.Testdokumente;
import ch.urinet.archiv.ki.application.EmbeddingPort;
import ch.urinet.archiv.ki.application.KiPort;
import ch.urinet.archiv.ki.application.KiVerbrauchPort;
import ch.urinet.archiv.ki.application.RerankerPort;
import ch.urinet.archiv.ki.domain.Vektortext;
import ch.urinet.archiv.konfiguration.application.KlassifikationRepository;
import ch.urinet.archiv.konfiguration.domain.Klassifikation;
import ch.urinet.archiv.konfiguration.domain.KlassifikationWert;
import ch.urinet.archiv.mandant.application.MandantKontext;
import ch.urinet.archiv.mandant.application.MandantProvisionierung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.application.HybridSuche;
import ch.urinet.archiv.suche.application.SuchePort;
import ch.urinet.archiv.suche.application.SucheTransaktion;
import ch.urinet.archiv.suche.application.VektorSuchePort;
import ch.urinet.archiv.suche.domain.Abschnitttreffer;
import ch.urinet.archiv.suche.domain.Hybridergebnis;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchtreffer;
import io.agroal.api.AgroalDataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Gleiche Suchdaten bleiben bei Volltext-, Vektor- und Hybridsuche im Schema des jeweiligen Mandanten. */
@QuarkusTest
class HybridsucheMandantentrennungTest {

    private static final List<String> MANDANTEN = List.of("urinet", "vhf-gsk");
    private static final List<String> KLASSENWERTE = List.of("treffer", "ausserhalb");
    private static final String SUCHTEXT = "Mandantenbeleg Suchprobe";
    private static final float[] VEKTOR = vektor();
    private static final Sichtregel INHABER = Sichtregel.fuer(new Benutzer("fabian", Rolle.INHABER));

    @Inject
    SuchePort volltext;

    @Inject
    VektorSuchePort vektorSuche;

    @Inject
    SucheTransaktion transaktion;

    @Inject
    MandantKontext kontext;

    @Inject
    MandantProvisionierung provisionierung;

    @Inject
    KlassifikationRepository klassifikationen;

    @Inject
    AgroalDataSource datenbank;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final String lauf = "s13-b1z6-" + UUID.randomUUID();
    private final String klassifikationCode = "s13b1z6" + UUID.randomUUID().toString().replace("-", "");
    private final Map<String, List<UUID>> dokumente = new HashMap<>();
    private final Map<String, List<UUID>> klassifizierteDokumente = new HashMap<>();

    @BeforeEach
    void vorbereiten() throws Exception {
        for (String mandant : MANDANTEN) {
            if (!imRegister(mandant)) {
                provisionierung.anlegen(mandant, null, null);
            }
            in(mandant, () -> {
                klassifikationen.anlegen(new Klassifikation(klassifikationCode, "Testklassifikation", null,
                        KLASSENWERTE.stream().map(wert -> new KlassifikationWert(wert, wert, null, 0, true)).toList(),
                        false, false, true, false, true));
                return null;
            });
            List<UUID> alle = new ArrayList<>();
            List<UUID> passend = new ArrayList<>();
            dokumente.put(mandant, alle);
            klassifizierteDokumente.put(mandant, passend);
            for (String wert : KLASSENWERTE) {
                UUID id = dokumentAnlegen(mandant, wert);
                alle.add(id);
                if ("treffer".equals(wert)) {
                    passend.add(id);
                }
            }
        }
    }

    @AfterEach
    void aufraeumen() throws Exception {
        try {
            for (String mandant : MANDANTEN) {
                Testdokumente.loeschen(datenbank, mandant, dokumente.getOrDefault(mandant, List.of()));
                in(mandant, () -> {
                    if (klassifikationen.finden(klassifikationCode).isPresent()) {
                        klassifikationen.loeschen(klassifikationCode);
                    }
                    return null;
                });
            }
        } finally {
            worker.shutdownNow();
        }
    }

    @Test
    void volltextVektorUndHybridsucheBleibenAuchMitLeeremBegriffFilterUndPagingImMandantenschema()
            throws Exception {
        HybridSuche hybrid = new HybridSuche(volltext, vektorSuche, new TestEmbedding(), new TestReranker(),
                (zweck, verbrauch) -> { }, transaktion);

        for (String mandant : MANDANTEN) {
            List<UUID> alle = dokumente.get(mandant);
            List<UUID> klassifizierte = klassifizierteDokumente.get(mandant);
            Suchanfrage passend = anfrage(SUCHTEXT, 0, 20, Map.of());
            Suchanfrage gefiltert = anfrage(SUCHTEXT, 0, 20, Map.of(klassifikationCode, List.of("treffer")));

            assertThat(ids(volltext(mandant, passend))).containsExactlyInAnyOrderElementsOf(alle);
            assertThat(ids(vektor(mandant, passend))).containsExactlyInAnyOrderElementsOf(alle);
            assertThat(ids(hybrid(mandant, hybrid, passend))).containsExactlyInAnyOrderElementsOf(alle);

            assertThat(ids(volltext(mandant, gefiltert))).containsExactlyInAnyOrderElementsOf(klassifizierte);
            assertThat(ids(vektor(mandant, gefiltert))).containsExactlyInAnyOrderElementsOf(klassifizierte);
            assertThat(ids(hybrid(mandant, hybrid, gefiltert))).containsExactlyInAnyOrderElementsOf(klassifizierte);

            Suchanfrage leer = anfrage(" ", 0, 2, Map.of());
            var ersteSeite = volltext(mandant, leer);
            var zweiteSeite = volltext(mandant, anfrage("", 1, 2, Map.of()));
            assertThat(ersteSeite.gesamt()).isEqualTo(alle.size());
            assertThat(zweiteSeite.gesamt()).isEqualTo(alle.size());
            assertThat(ids(ersteSeite)).doesNotContainAnyElementsOf(dokumente.get(andererMandant(mandant)));
            assertThat(ids(zweiteSeite)).doesNotContainAnyElementsOf(dokumente.get(andererMandant(mandant)));
            assertThat(java.util.stream.Stream.concat(ids(ersteSeite).stream(), ids(zweiteSeite).stream()).toList())
                    .containsExactlyInAnyOrderElementsOf(alle);

            assertThat(ids(vektor(mandant, leer))).containsExactlyInAnyOrderElementsOf(alle);
            assertThat(imMandant(mandant, () -> {
                try {
                    hybrid.suchen(leer, INHABER, true, HybridSuche.PWA);
                    return false;
                } catch (ch.urinet.archiv.gemeinsam.domain.FachFehler e) {
                    return true;
                }
            })).isTrue();
        }
    }

    private Suchanfrage anfrage(String begriff, int seite, int groesse, Map<String, List<String>> filter) {
        return new Suchanfrage(begriff, null, null, null, null, null, null, null, List.of(lauf), null, null, null,
                null, seite, groesse, null, null, filter);
    }

    private List<UUID> ids(ch.urinet.archiv.suche.domain.Suchergebnis ergebnis) {
        return ergebnis.treffer().stream().map(Suchtreffer::id).toList();
    }

    private List<UUID> ids(List<Abschnitttreffer> treffer) {
        return treffer.stream().map(Abschnitttreffer::dokumentId).toList();
    }

    private List<UUID> ids(Hybridergebnis ergebnis) {
        return ergebnis.treffer().stream().map(treffer -> treffer.treffer().id()).toList();
    }

    private ch.urinet.archiv.suche.domain.Suchergebnis volltext(String mandant, Suchanfrage anfrage) throws Exception {
        return in(mandant, () -> volltext.suchen(anfrage, INHABER, true));
    }

    private List<Abschnitttreffer> vektor(String mandant, Suchanfrage anfrage) throws Exception {
        return in(mandant, () -> vektorSuche.naechste(VEKTOR, anfrage, INHABER, 50));
    }

    private Hybridergebnis hybrid(String mandant, HybridSuche suche, Suchanfrage anfrage) throws Exception {
        return imMandant(mandant, () -> suche.suchen(anfrage, INHABER, true, HybridSuche.PWA));
    }

    private <T> T in(String mandant, Callable<T> arbeit) throws Exception {
        return imMandant(mandant, () -> QuarkusTransaction.requiringNew().call(arbeit));
    }

    private <T> T imMandant(String mandant, java.util.function.Supplier<T> arbeit) throws Exception {
        return worker.submit(() -> kontext.mit(new MandantCode(mandant), arbeit))
                .get(30, TimeUnit.SECONDS);
    }

    private boolean imRegister(String mandant) throws SQLException {
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(
                     "select 1 from public.mandant where code = ?")) {
            abfrage.setString(1, mandant);
            try (ResultSet zeile = abfrage.executeQuery()) {
                return zeile.next();
            }
        }
    }

    private UUID dokumentAnlegen(String mandant, String klassifikationswert) throws SQLException {
        UUID id = UUID.randomUUID();
        String schema = new MandantCode(mandant).schema();
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement dokument = verbindung.prepareStatement("insert into " + schema
                     + ".dokument (id, art, titel, quelle, tags, vertraulichkeit, erstellt_von, status, bestaetigt, "
                     + "bestaetigt_von, volltext) values (?, null, 'Gleicher Mandantenbeleg', 'UPLOAD', ?, 'NORMAL', "
                     + "'probe', 'ARCHIVIERT', now(), 'probe', ?)")) {
            dokument.setObject(1, id);
            dokument.setArray(2, verbindung.createArrayOf("text", new Object[] {lauf}));
            dokument.setString(3, SUCHTEXT);
            dokument.executeUpdate();
        }
        try (Connection verbindung = datenbank.getConnection();
             PreparedStatement klassifikation = verbindung.prepareStatement("insert into " + schema
                     + ".dokument_klassifikation (dokument_id, klassifikation, wert) values (?, ?, ?)");
             PreparedStatement chunk = verbindung.prepareStatement("insert into " + schema
                     + ".chunk (dokument_id, nr, text, seite_von, seite_bis, embedding) "
                     + "values (?, 1, ?, 1, 1, ?::public.halfvec)")) {
            klassifikation.setObject(1, id);
            klassifikation.setString(2, klassifikationCode);
            klassifikation.setString(3, klassifikationswert);
            klassifikation.executeUpdate();
            chunk.setObject(1, id);
            chunk.setString(2, "Gleicher Mandantenbeleg\n\n" + SUCHTEXT);
            chunk.setString(3, Vektortext.text(VEKTOR));
            chunk.executeUpdate();
        }
        return id;
    }

    private static String andererMandant(String mandant) {
        return MANDANTEN.getFirst().equals(mandant) ? MANDANTEN.getLast() : MANDANTEN.getFirst();
    }

    private static float[] vektor() {
        float[] vektor = new float[EmbeddingPort.DIMENSION];
        vektor[0] = 1;
        return vektor;
    }

    private static final class TestEmbedding implements EmbeddingPort {
        @Override
        public Antwort einbetten(List<String> texte) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Antwort einbettenFrage(String frage) {
            return new Vektoren(List.of(VEKTOR), new KiPort.Verbrauch("test", 0, 0));
        }
    }

    private static final class TestReranker implements RerankerPort {
        @Override
        public Antwort sortieren(String frage, List<String> texte, int topN) {
            List<Integer> indizes = IntStream.range(0, topN).boxed().toList();
            return new Sortiert(indizes, indizes.stream().map(i -> 1.0).toList(),
                    new KiPort.Verbrauch("test", 0, 0));
        }
    }
}
