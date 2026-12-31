package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ablage.application.AblagePort;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.ki.application.VorschlagsdateiPort;
import ch.urinet.archiv.ki.domain.ErfassungPrompt;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.mandant.application.MandantAusAnmeldung;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Sperre;
import ch.urinet.archiv.verarbeitung.domain.Klassifizierungszustand;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.AbgelaufeneSperre;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.AbholErgebnis;
import ch.urinet.archiv.verarbeitung.application.KlassifizierungPort.Grenze;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KlassifizierungVerwaltenTest {

    @Test
    void abweichendePromptOderSchemaversionWirdVorSperrenpruefungAbgelehnt() {
        Port port = new Port();
        KlassifizierungVerwalten verwalten = verwalten(port, null);

        for (String[] versionen : List.of(
                new String[] {"veraltet", Vorschlagsdatei.FORMAT},
                new String[] {ErfassungPrompt.VERSION, "veraltet"})) {
            assertThatThrownBy(() -> verwalten.vorschlagZurueckschreiben("token", UUID.randomUUID(),
                    versionen[0], versionen[1], 1, new byte[0]))
                    .isInstanceOfSatisfying(FachFehler.class,
                            fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VERSION_ABWEICHEND));
        }
        assertThat(port.sperrenAbfragen).isZero();
    }

    @Test
    void abgelaufeneOderFremdeSperreWirdNichtZurueckgeschrieben() {
        Port abgelaufen = new Port();
        abgelaufen.sperre = Optional.of(sperre(false, 4, 4, "EINGANGSKORB", false));
        assertThatThrownBy(() -> verwalten(abgelaufen, null).vorschlagZurueckschreiben("token",
                UUID.randomUUID(), ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.SPERRE_UNGUELTIG));

        Port fremdesToken = new Port();
        assertThatThrownBy(() -> verwalten(fremdesToken, null).vorschlagZurueckschreiben("fremd",
                UUID.randomUUID(), ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.SPERRE_UNGUELTIG));
    }

    @Test
    void abgelaufeneSperreWirdMitDokumentUndFehlercodeProtokolliert() {
        Port port = new Port();
        UUID dokumentId = UUID.randomUUID();
        port.sperre = Optional.of(new Sperre(UUID.randomUUID(), dokumentId, "OFFEN", false, 4, 4,
                "EINGANGSKORB", false, false, "a".repeat(64), "application/pdf", 1));
        List<ZugriffEintrag> eintraege = new ArrayList<>();

        assertThatThrownBy(() -> verwalten(port, null, protokoll(eintraege)).vorschlagZurueckschreiben("token",
                port.sperre.orElseThrow().id(), ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.SPERRE_UNGUELTIG));

        assertThat(eintraege).singleElement().satisfies(eintrag -> {
            assertThat(eintrag.aktion()).isEqualTo(ProtokollAktion.VERWEIGERT);
            assertThat(eintrag.benutzer()).contains("token:token");
            assertThat(eintrag.dokumentId()).contains(dokumentId);
            assertThat(eintrag.details().grund()).isEqualTo("LOKALE_KLASSIFIZIERUNG");
            assertThat(eintrag.details().fehlercode()).isEqualTo(Fehlercode.SPERRE_UNGUELTIG.name());
            assertThat(eintrag.ip()).isEmpty();
        });
    }

    @Test
    void abgelaufeneSperreVerwendetDenGueltigenFehlercode() {
        Port port = new Port();
        UUID dokumentId = UUID.randomUUID();
        port.abgelaufeneSperren = List.of(new AbgelaufeneSperre("token-id", dokumentId));
        List<ZugriffEintrag> eintraege = new ArrayList<>();
        KonfigurationLesen konfiguration = () -> new Konfiguration(1,
                new Konfiguration.Einstellungen("12-31", null, null, null, null, null, null,
                        new Konfiguration.ErstklassifizierungEinstellungen("lokal-zuerst")), List.of());

        verwalten(port, null, protokoll(eintraege), konfiguration).abholen("token-id", "urinet");

        assertThat(eintraege).singleElement().satisfies(eintrag -> {
            assertThat(eintrag.details().grund()).isEqualTo("LOKALE_KLASSIFIZIERUNG");
            assertThat(eintrag.details().fehlercode()).isEqualTo(Fehlercode.SPERRE_UNGUELTIG.name());
        });
    }

    @Test
    void erwarteterMandantMussMitMandantDesTokensUebereinstimmen() {
        List<ZugriffEintrag> eintraege = new ArrayList<>();

        assertThatThrownBy(() -> verwalten(new Port(), null, protokoll(eintraege))
                .abholen("token-id", "vhf-gsk"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_ERLAUBT));

        assertThat(eintraege).singleElement().satisfies(eintrag -> {
            assertThat(eintrag.aktion()).isEqualTo(ProtokollAktion.VERWEIGERT);
            assertThat(eintrag.benutzer()).contains("token:token-id");
            assertThat(eintrag.dokumentId()).isEmpty();
            assertThat(eintrag.details().fehlercode()).isEqualTo(Fehlercode.NICHT_ERLAUBT.name());
        });
    }

    @Test
    void ungueltigerErwarteterMandantWirdAlsAnfragefehlerAbgewiesen() {
        List<ZugriffEintrag> eintraege = new ArrayList<>();

        assertThatThrownBy(() -> verwalten(new Port(), null, protokoll(eintraege))
                .abholen("token-id", "ungültig!"))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG));

        assertThat(eintraege).singleElement().satisfies(eintrag -> {
            assertThat(eintrag.aktion()).isEqualTo(ProtokollAktion.VERWEIGERT);
            assertThat(eintrag.details().fehlercode()).isEqualTo(Fehlercode.ANFRAGE_UNGUELTIG.name());
        });
    }

    @Test
    void zwischenzeitlichGeaendertesDokumentWirdNichtZurueckgeschrieben() {
        Port port = new Port();
        port.sperre = Optional.of(sperre(true, 4, 5, "EINGANGSKORB", false));

        assertThatThrownBy(() -> verwalten(port, null).vorschlagZurueckschreiben("token", UUID.randomUUID(),
                ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.DOKUMENT_GEAENDERT));
    }

    @Test
    void bestaetigtesDokumentWirdNichtZurueckgeschrieben() {
        Port port = new Port();
        port.sperre = Optional.of(sperre(true, 4, 4, "EINGANGSKORB", true));

        assertThatThrownBy(() -> verwalten(port, null).vorschlagZurueckschreiben("token", UUID.randomUUID(),
                ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.DOKUMENT_GEAENDERT));
        assertThat(port.vorschlaegeGespeichert).isFalse();
    }

    @Test
    void ungueltigeVorschlagsdateiAntwortet422OhneSpeichern() {
        Port port = new Port();
        port.sperre = Optional.of(sperre(true, 4, 4, "EINGANGSKORB", false));
        VorschlagsdateiPort ungueltig = new VorschlagsdateiPort() {
            @Override
            public Vorschlagsdatei lesen(byte[] bytes) {
                throw new IllegalArgumentException("ungültig");
            }

            @Override
            public byte[] schreiben(Vorschlagsdatei datei) {
                throw new UnsupportedOperationException();
            }
        };

        assertThatThrownBy(() -> verwalten(port, ungueltig).vorschlagZurueckschreiben("token",
                UUID.randomUUID(), ErfassungPrompt.VERSION, Vorschlagsdatei.FORMAT, 1, new byte[0]))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.VORSCHLAG_UNGUELTIG));
        assertThat(port.vorschlaegeGespeichert).isFalse();
    }

    @Test
    void fremdeOffeneSperreWirdMitNurKennungenProtokolliert() {
        Port port = new Port();
        port.sperreAufgehoben = true;
        List<ZugriffEintrag> eintraege = new ArrayList<>();
        ZugriffProtokoll protokoll = protokoll(eintraege);
        UUID dokumentId = UUID.randomUUID();
        Benutzer benutzer = new Benutzer("benutzer-id", Rolle.INHABER);

        verwalten(port, null, protokoll).sperrenAufheben(dokumentId, benutzer);

        assertThat(eintraege).singleElement().satisfies(eintrag -> {
            assertThat(eintrag.benutzer()).contains("benutzer-id");
            assertThat(eintrag.rolle()).contains("INHABER");
            assertThat(eintrag.aktion()).isEqualTo(ProtokollAktion.AENDERN);
            assertThat(eintrag.dokumentId()).contains(dokumentId);
            assertThat(eintrag.ip()).isEmpty();
            assertThat(eintrag.details().grund()).isEqualTo("LOKALE_SPERRUNG_AUFGEHOBEN");
            assertThat(eintrag.details().sha256()).isNull();
            assertThat(eintrag.details().fehlercode()).isNull();
        });
    }

    @Test
    void ohneOffeneSperreEntstehtKeinZusaetzlicherProtokolleintrag() {
        List<ZugriffEintrag> eintraege = new ArrayList<>();
        Port port = new Port();

        verwalten(port, null, protokoll(eintraege)).sperrenAufheben(UUID.randomUUID(),
                new Benutzer("benutzer-id", Rolle.INHABER));

        assertThat(eintraege).isEmpty();
    }

    @Test
    void erreichteDrosselWirdMitNurKennungenProtokolliertUndGemaessen() {
        MandantCode code = new MandantCode("urinet");
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(code), c -> Optional.of(c.schema()));
        KonfigurationLesen konfiguration = () -> new Konfiguration(1,
                new Konfiguration.Einstellungen("12-31", null, null, null, null, null, null,
                        new Konfiguration.ErstklassifizierungEinstellungen("lokal-zuerst")), List.of());
        for (Grenze grenze : List.of(Grenze.DROSSEL, Grenze.SPERRGRENZE)) {
            Port port = new Port();
            port.abholErgebnis = new AbholErgebnis(List.of(), Optional.of(grenze));
            List<ZugriffEintrag> eintraege = new ArrayList<>();
            List<Grenze> zaehler = new ArrayList<>();
            KlassifizierungVerwalten verwalten = new KlassifizierungVerwalten(port, konfiguration, mandant,
                    null, null, null, protokoll(eintraege), (gebundenerMandant, erreichteGrenze) -> {
                        assertThat(gebundenerMandant).isEqualTo(code);
                        zaehler.add(erreichteGrenze);
                    }, 6, 20);

            assertThat(verwalten.abholen("test-token", "urinet")).isEmpty();

            assertThat(zaehler).containsExactly(grenze);
            assertThat(eintraege).singleElement().satisfies(eintrag -> {
                assertThat(eintrag.benutzer()).contains("token:test-token");
                assertThat(eintrag.aktion()).isEqualTo(ProtokollAktion.ANZEIGEN);
                assertThat(eintrag.dokumentId()).isEmpty();
                assertThat(eintrag.ip()).isEmpty();
                assertThat(eintrag.details().grund()).isEqualTo("KLASSIFIZIERUNG_" + grenze.name());
                assertThat(eintrag.details().sha256()).isNull();
                assertThat(eintrag.details().fehlercode()).isNull();
            });
        }
    }

    @Test
    void seitenzugriffIstAufRendergrenzeUndZusaetzlicheLetzteSeiteBegrenzt() throws Exception {
        Port port = new Port();
        UUID dokumentId = UUID.randomUUID();
        port.sperre = Optional.of(new Sperre(UUID.randomUUID(), dokumentId, "OFFEN", true, 1, 1,
                "EINGANGSKORB", false, false, "a".repeat(64), "image/jpeg", 5));
        List<Integer> geleseneSeiten = new ArrayList<>();
        AblagePort ablage = vorschauablage(geleseneSeiten);
        KlassifizierungVerwalten verwalten = verwalten(port, null, protokoll(new ArrayList<>()), ablage, 3);

        verwalten.seiteLaden("token", port.sperre.orElseThrow().id(), 1).close();
        verwalten.seiteLaden("token", port.sperre.orElseThrow().id(), 3).close();
        assertThatThrownBy(() -> verwalten.seiteLaden("token", port.sperre.orElseThrow().id(), 4))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        assertThatThrownBy(() -> verwalten.seiteLaden("token", port.sperre.orElseThrow().id(), 5))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));
        verwalten.letzteSeiteLaden("token", port.sperre.orElseThrow().id()).close();
        assertThatThrownBy(() -> verwalten.seiteLaden("token", port.sperre.orElseThrow().id(), 6))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));

        assertThat(geleseneSeiten).containsExactly(1, 3, 5);
    }

    @Test
    void letzteSeiteIstBeiDokumentenBisZurRendergrenzeKeineZusaetzlicheSeite() throws Exception {
        Port port = new Port();
        UUID dokumentId = UUID.randomUUID();
        port.sperre = Optional.of(new Sperre(UUID.randomUUID(), dokumentId, "OFFEN", true, 1, 1,
                "EINGANGSKORB", false, false, "a".repeat(64), "image/jpeg", 2));
        List<Integer> geleseneSeiten = new ArrayList<>();
        KlassifizierungVerwalten verwalten = verwalten(port, null, protokoll(new ArrayList<>()),
                vorschauablage(geleseneSeiten), 3);

        verwalten.seiteLaden("token", port.sperre.orElseThrow().id(), 2).close();
        assertThatThrownBy(() -> verwalten.letzteSeiteLaden("token", port.sperre.orElseThrow().id()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));

        port.sperre = Optional.of(new Sperre(UUID.randomUUID(), dokumentId, "OFFEN", true, 1, 1,
                "EINGANGSKORB", false, false, "a".repeat(64), "image/jpeg", 3));
        assertThatThrownBy(() -> verwalten.letzteSeiteLaden("token", port.sperre.orElseThrow().id()))
                .isInstanceOfSatisfying(FachFehler.class,
                        fehler -> assertThat(fehler.code()).isEqualTo(Fehlercode.NICHT_GEFUNDEN));

        assertThat(geleseneSeiten).containsExactly(2);
    }

    private static KlassifizierungVerwalten verwalten(Port port, VorschlagsdateiPort datei) {
        return verwalten(port, datei, protokoll(new ArrayList<>()));
    }

    private static KlassifizierungVerwalten verwalten(Port port, VorschlagsdateiPort datei,
                                                       ZugriffProtokoll protokoll) {
        return verwalten(port, datei, protokoll, null);
    }

    private static KlassifizierungVerwalten verwalten(Port port, VorschlagsdateiPort datei,
                                                       ZugriffProtokoll protokoll,
                                                       KonfigurationLesen konfiguration) {
        return verwalten(port, datei, protokoll, konfiguration, null, 20);
    }

    private static KlassifizierungVerwalten verwalten(Port port, VorschlagsdateiPort datei,
                                                       ZugriffProtokoll protokoll, AblagePort ablage,
                                                       int renderSeitenMax) {
        return verwalten(port, datei, protokoll, null, ablage, renderSeitenMax);
    }

    private static KlassifizierungVerwalten verwalten(Port port, VorschlagsdateiPort datei,
                                                       ZugriffProtokoll protokoll,
                                                       KonfigurationLesen konfiguration, AblagePort ablage,
                                                       int renderSeitenMax) {
        MandantCode code = new MandantCode("urinet");
        MandantAufloesung mandant = new MandantAufloesung(null,
                () -> new MandantAusAnmeldung.Gueltig(code), c -> Optional.of(c.schema()));
        return new KlassifizierungVerwalten(port, konfiguration, mandant, ablage, datei, null, protokoll,
                (mandantCode, grenze) -> { }, 6, renderSeitenMax);
    }

    private static AblagePort vorschauablage(List<Integer> geleseneSeiten) {
        return (AblagePort) Proxy.newProxyInstance(AblagePort.class.getClassLoader(),
                new Class<?>[] {AblagePort.class}, (proxy, methode, argumente) -> {
                    if (methode.getName().equals("lesenVorschau")) {
                        geleseneSeiten.add((Integer) argumente[2]);
                        return Optional.of(new ByteArrayInputStream(new byte[] {1}));
                    }
                    throw new UnsupportedOperationException(methode.getName());
                });
    }

    private static ZugriffProtokoll protokoll(List<ZugriffEintrag> eintraege) {
        return new ZugriffProtokoll() {
            @Override
            public void schreiben(ZugriffEintrag eintrag) {
                eintraege.add(eintrag);
            }

            @Override
            public void schreiben(MandantCode mandant, ZugriffEintrag eintrag) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void nichtProtokolliert(UUID fehlerId, Optional<String> benutzerId, Optional<UUID> dokumentId,
                                           Optional<String> aktion, RuntimeException ursache) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static Sperre sperre(boolean gueltig, int dokumentVersion, int aktuelleVersion,
                                 String status, boolean bestaetigt) {
        return new Sperre(UUID.randomUUID(), UUID.randomUUID(), "OFFEN", gueltig, dokumentVersion, aktuelleVersion,
                status, bestaetigt, false, "a".repeat(64), "application/pdf", 1);
    }

    private static final class Port implements KlassifizierungPort {
        private Optional<Sperre> sperre = Optional.empty();
        private int sperrenAbfragen;
        private boolean vorschlaegeGespeichert;
        private boolean sperreAufgehoben;
        private AbholErgebnis abholErgebnis = new AbholErgebnis(List.of(), Optional.empty());
        private List<AbgelaufeneSperre> abgelaufeneSperren = List.of();

        @Override
        public AbholErgebnis abholen(String tokenId, int anzahl, int maxAbholungenProMinute) {
            return abholErgebnis;
        }

        @Override
        public List<AbgelaufeneSperre> abgelaufeneSperrenAktualisieren() {
            return abgelaufeneSperren;
        }

        @Override
        public Map<UUID, Klassifizierungszustand> zustaende(List<UUID> dokumente) {
            return Map.of();
        }

        @Override
        public Optional<Sperre> sperreLaden(String tokenId, UUID sperreId, boolean sperren) {
            sperrenAbfragen++;
            return sperre;
        }

        @Override
        public boolean vorschlagSichern(String tokenId, UUID sperreId, int erwarteteVersion, String json, String modell) {
            vorschlaegeGespeichert = true;
            return true;
        }

        @Override
        public boolean freigeben(String tokenId, UUID sperreId, boolean ohneErgebnis) {
            return false;
        }

        @Override
        public boolean sperrenAufheben(UUID dokumentId) {
            return sperreAufgehoben;
        }

        @Override
        public boolean gescheiterteZuruecksetzen(UUID dokumentId) {
            return false;
        }
    }
}
