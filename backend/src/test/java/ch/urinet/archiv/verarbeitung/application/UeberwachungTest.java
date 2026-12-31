package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.Geschaeftsjahresende;
import ch.urinet.archiv.mandant.domain.Mandant;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.stapel.application.StapelAlarmSpeicher;
import ch.urinet.archiv.verarbeitung.domain.Befund;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ablauf der Überwachung (Req 16.5) ohne Datenbank und Mail: Wiederholung (auch nach gescheitertem Freigeben),
 * Betriebs-Mandant, fehlende Anbindung, Einstellungen.
 */
class UeberwachungTest {

    private static final MandantCode URINET = new MandantCode("urinet");
    private static final MandantCode VHF = new MandantCode("vhf-gsk");
    private static final Befund HAENGT = new Befund(Befund.Quelle.DOKUMENT, UUID.randomUUID().toString(), "FEHLER");
    private static final Befund SICHERUNG = new Befund(Befund.Quelle.SICHERUNG, "db", "ZU_ALT");

    private final Speicher speicher = new Speicher();
    private final Post.StapelSpeicher stapelSpeicher = new Post.StapelSpeicher();
    private final Post post = new Post();

    @Test
    void scheitertDieMailVersuchtEsDerNaechsteLaufWieder() {
        post.zustellen = false;
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty());

        assertThat(ueberwachung.pruefen()).isZero();
        post.zustellen = true;
        assertThat(ueberwachung.pruefen()).isEqualTo(1);
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.versuche).containsExactly(HAENGT, HAENGT);
    }

    @Test
    void dauerhaftFehlendeMailWirdBeiJedemLaufErneutVersucht() {
        post.zustellen = false;
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty());

        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.versuche).containsExactly(HAENGT, HAENGT, HAENGT);

        post.zustellen = true;
        assertThat(ueberwachung.pruefen()).isEqualTo(1);
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.versuche).containsExactly(HAENGT, HAENGT, HAENGT, HAENGT);
    }

    @Test
    void scheitertAuchDasFreigebenSendetDerNaechsteLauf() {
        post.zustellen = false;
        speicher.freigebenScheitert = 1;
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty());

        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(speicher.ansprueche).as("Anspruch bleibt nach gescheitertem Freigeben").isNotEmpty();
        post.zustellen = true;
        assertThat(ueberwachung.pruefen()).isEqualTo(1);
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.versuche).containsExactly(HAENGT, HAENGT);
    }

    @Test
    void sftpKontingentalarmWirdNachFehlversandErneutZugestellt() {
        Befund befund = new Befund(Befund.Quelle.SCAN, UUID.randomUUID().toString(),
                Befund.SFTP_SITZUNGSKONTINGENT_ERREICHT, Instant.parse("2026-12-26T07:00:00Z"));
        speicher.vormerken(URINET, befund);
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty(), m -> List.of(),
                m -> List.of(befund));
        post.zustellen = false;

        assertThat(ueberwachung.pruefen()).isZero();
        post.zustellen = true;
        assertThat(ueberwachung.pruefen()).isEqualTo(2);
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.versuche).filteredOn(befund::equals).containsExactly(befund, befund);
    }

    @Test
    void lokaleKlassifizierungMeldetEinmalJeAusfallUndNachRueckstellungErneut() {
        Befund ausfall = new Befund(Befund.Quelle.LOKALE_KLASSIFIZIERUNG, "lokale-klassifizierung",
                Befund.LOKALER_VORSCHLAG_AUSSTEHEND);
        boolean[] wartetSeit24Stunden = {true};
        DokumentUeberwachung dokumente = new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                return List.of();
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                return Map.of();
            }

            @Override
            public Optional<Befund> lokaleKlassifizierungAusfall(MandantCode mandant) {
                return wartetSeit24Stunden[0] ? Optional.of(ausfall) : Optional.empty();
            }
        };
        Ueberwachung ueberwachung = new Ueberwachung(register(List.of(URINET)), dokumente,
                m -> Optional.empty(), Optional::empty, m -> List.of(), m -> List.of(), stapelSpeicher, speicher, post,
                Duration.ofHours(1), "urinet");

        assertThat(ueberwachung.pruefen()).isEqualTo(1);
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.versuche).containsExactly(ausfall);
        assertThat(speicher.abgeglichen).contains(Befund.Quelle.LOKALE_KLASSIFIZIERUNG);

        wartetSeit24Stunden[0] = false;
        ueberwachung.pruefen();
        wartetSeit24Stunden[0] = true;
        assertThat(ueberwachung.pruefen()).isEqualTo(1);
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.versuche).containsExactly(ausfall, ausfall);
    }

    @Test
    void fehlerDerLokalenKlassifizierungVerwirftBisherigeDokumentbefundeNicht() {
        DokumentUeberwachung dokumente = new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                return List.of(HAENGT);
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                return Map.of();
            }

            @Override
            public Optional<Befund> lokaleKlassifizierungAusfall(MandantCode mandant) {
                throw new IllegalStateException("Klassifizierungsabfrage fehlgeschlagen");
            }
        };
        Ueberwachung ueberwachung = new Ueberwachung(register(List.of(URINET)), dokumente,
                m -> Optional.empty(), Optional::empty, m -> List.of(), m -> List.of(), stapelSpeicher, speicher, post,
                Duration.ofHours(1), "urinet");

        assertThat(ueberwachung.pruefen()).isEqualTo(1);
        assertThat(post.zugestellt).containsEntry(HAENGT, URINET);
        assertThat(speicher.abgeglichen).contains(Befund.Quelle.DOKUMENT)
                .doesNotContain(Befund.Quelle.LOKALE_KLASSIFIZIERUNG);
    }

    @Test
    void sicherungNurBeimBetriebsMandanten() {
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET, VHF), Optional.of(List.of(SICHERUNG)));

        ueberwachung.pruefen();

        assertThat(post.zugestellt).containsEntry(SICHERUNG, URINET);
        assertThat(post.zugestellt.keySet()).containsExactlyInAnyOrder(HAENGT, SICHERUNG);
    }

    @Test
    void nichtAngebundeneQuelleErledigtKeineAlarme() {
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty());

        ueberwachung.pruefen();

        assertThat(speicher.abgeglichen).containsOnly(Befund.Quelle.DOKUMENT,
                Befund.Quelle.LOKALE_KLASSIFIZIERUNG, Befund.Quelle.VERWALTUNG);
    }

    @Test
    void ungeklärterVerwaltungsvorgangWirdNachVersandfehlerErneutGemeldet() {
        var unklar = new Befund(Befund.Quelle.VERWALTUNG, UUID.randomUUID().toString(), "UNKLAR");
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty(),
                mandant -> List.of(unklar));
        post.zustellen = false;
        ueberwachung.pruefen();
        post.zustellen = true;
        ueberwachung.pruefen();
        ueberwachung.pruefen();
        assertThat(post.versuche).filteredOn(unklar::equals).containsExactly(unklar, unklar);
        assertThat(post.zugestellt).containsEntry(unklar, URINET);
    }

    @Test
    void abgleichalarmWirdNachVersandfehlerErneutGemeldetOhneDenAbgleichZuVerwerfen() {
        var befund = new Befund(Befund.Quelle.ABGLEICH, UUID.randomUUID().toString(), "MEHRERE_ROLLEN",
                Instant.parse("2026-11-22T22:00:00Z"));
        speicher.abgleichen(URINET, Befund.Quelle.ABGLEICH, List.of(befund));
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty(),
                mandant -> List.of(), mandant -> List.of(befund));

        post.zustellen = false;
        ueberwachung.pruefen();
        post.zustellen = true;
        ueberwachung.pruefen();
        ueberwachung.pruefen();

        assertThat(post.versuche).filteredOn(befund::equals).containsExactly(befund, befund);
        assertThat(post.zugestellt).containsEntry(befund, URINET);
        assertThat(speicher.abgeglichen.stream().filter(Befund.Quelle.ABGLEICH::equals)).hasSize(1);
    }

    @Test
    void inhabervergabeWirdNachVersandfehlerErneutUndDanachNurEinmalGemeldet() {
        var befund = new Befund(Befund.Quelle.VERWALTUNGSALARM, UUID.randomUUID().toString(), "INHABER_VERGEBEN",
                Instant.parse("2026-11-22T22:00:00Z"));
        speicher.abgleichen(URINET, Befund.Quelle.VERWALTUNGSALARM, List.of(befund));
        AbgleichAlarmQuelle quelle = mandant -> List.of(befund);
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty(), m -> List.of(), quelle);

        post.zustellen = false;
        ueberwachung.pruefen();
        post.zustellen = true;
        ueberwachung.pruefen();
        ueberwachung.pruefen();

        assertThat(post.versuche).filteredOn(befund::equals).containsExactly(befund, befund);
        assertThat(post.zugestellt).containsEntry(befund, URINET);
    }

    @Test
    void zugangsaenderungWirdNachVersandfehlerErneutGemeldet() {
        var befund = new Befund(Befund.Quelle.ZUGANG, "version-17", Befund.ZUGANG_GEAENDERT,
                Instant.parse("2026-12-25T18:00:00Z"));
        speicher.vormerken(URINET, befund);
        Ueberwachung ueberwachung = ueberwachung(List.of(URINET), Optional.empty(), m -> List.of(),
                m -> List.of(befund));

        post.zustellen = false;
        assertThat(ueberwachung.pruefen()).isZero();
        post.zustellen = true;
        assertThat(ueberwachung.pruefen()).isEqualTo(2);
        assertThat(ueberwachung.pruefen()).isZero();

        assertThat(post.versuche).filteredOn(befund::equals).containsExactly(befund, befund);
    }

    @Test
    void gestapelarmWirdNachFehlversandImNaechstenLaufErneutGesendet() {
        Befund befund = new Befund(Befund.Quelle.DOKUMENT, UUID.randomUUID().toString(),
                Befund.STAPEL_ENTSCHEID_UNGUELTIG);
        stapelSpeicher.vormerken(URINET, befund);
        DokumentUeberwachung keine = new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                return List.of();
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                return Map.of();
            }
        };
        Ueberwachung ueberwachung = new Ueberwachung(register(List.of(URINET)), keine, m -> Optional.empty(),
                Optional::empty, m -> List.of(), m -> List.of(), stapelSpeicher, speicher, post,
                Duration.ofHours(1), "urinet");
        post.zustellen = false;

        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(stapelSpeicher.offeneZustellungen(URINET)).containsExactly(befund);
        post.zustellen = true;
        assertThat(ueberwachung.pruefen()).isEqualTo(1);
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.versuche).containsExactly(befund, befund);
        assertThat(post.zugestellt).containsEntry(befund, URINET);
    }

    @Test
    void neuerPasskeyWirdGenauEinmalGemeldetUndOhneAnbindungNichtAbgeglichen() {
        var passkey = new Befund(Befund.Quelle.PASSKEY, UUID.randomUUID() + "-0123456789ab",
                Befund.PASSKEY_EINGERICHTET, Instant.parse("2026-12-23T08:00:00Z"));
        Map<MandantCode, Optional<List<Befund>>> stand = new HashMap<>(Map.of(URINET, Optional.of(List.of(passkey)),
                VHF, Optional.empty()));
        DokumentUeberwachung keine = new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                return List.of();
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                return Map.of();
            }
        };
        Ueberwachung ueberwachung = new Ueberwachung(register(List.of(URINET, VHF)), keine, m -> Optional.empty(),
                Optional::empty, m -> List.of(), m -> List.of(), stand::get, stapelSpeicher, speicher, post,
                Duration.ofHours(1), "urinet");

        assertThat(ueberwachung.pruefen()).isEqualTo(1);
        assertThat(ueberwachung.pruefen()).isZero();
        assertThat(post.zugestellt).containsOnlyKeys(passkey).containsEntry(passkey, URINET);
        assertThat(speicher.abgeglichen.stream().filter(Befund.Quelle.PASSKEY::equals))
                .as("ohne Anbindung (VHF) wird nichts abgeglichen").hasSize(2);
    }

    @Test
    void unvollstaendigePasskeyAbfrageErledigtKeinenAlarmUndSendetBeimNaechstenTaktKeineZweiteMail() {
        var passkey = new Befund(Befund.Quelle.PASSKEY, UUID.randomUUID() + "-0123456789ab",
                Befund.PASSKEY_EINGERICHTET, Instant.parse("2026-12-23T08:00:00Z"));
        AtomicInteger takt = new AtomicInteger();
        PasskeyUeberwachung quelle = mandant -> switch (takt.incrementAndGet()) {
            case 1, 3 -> Optional.of(List.of(passkey));
            default -> throw new IllegalStateException("Passkey-Seite unvollständig");
        };
        Ueberwachung ueberwachung = ueberwachungMitPasskeys(quelle);
        String schluessel = URINET.wert() + "/" + passkey.schluessel();

        ueberwachung.pruefen();
        assertThat(post.versuche).filteredOn(passkey::equals).containsExactly(passkey);
        ueberwachung.pruefen();
        assertThat(speicher.offen).contains(schluessel);
        assertThat(speicher.gemeldet).containsKey(schluessel);
        ueberwachung.pruefen();

        assertThat(post.versuche).filteredOn(passkey::equals).containsExactly(passkey);
        assertThat(speicher.gemeldet).containsKey(schluessel);
    }

    @Test
    void vollstaendigerStandErledigtEntferntenPasskeyOhneMail() {
        var passkey = new Befund(Befund.Quelle.PASSKEY, UUID.randomUUID() + "-0123456789ab",
                Befund.PASSKEY_EINGERICHTET, Instant.parse("2026-12-23T08:00:00Z"));
        AtomicInteger takt = new AtomicInteger();
        PasskeyUeberwachung quelle = mandant -> takt.incrementAndGet() == 1
                ? Optional.of(List.of(passkey)) : Optional.of(List.of());
        Ueberwachung ueberwachung = ueberwachungMitPasskeys(quelle);
        String schluessel = URINET.wert() + "/" + passkey.schluessel();

        ueberwachung.pruefen();
        ueberwachung.pruefen();

        assertThat(post.versuche).filteredOn(passkey::equals).containsExactly(passkey);
        assertThat(speicher.offen).doesNotContain(schluessel);
        assertThat(speicher.gemeldet).doesNotContainKey(schluessel);
    }

    @Test
    void einFehlerBeiEinemMandantenHaeltDieAnderenNichtAuf() {
        Ueberwachung ueberwachung = new Ueberwachung(register(List.of(VHF, URINET)), new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                if (mandant.equals(VHF)) {
                    throw new IllegalStateException("Schema fehlt");
                }
                return List.of(HAENGT);
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                return Map.of();
            }
        }, m -> Optional.empty(), Optional::empty, m -> List.of(), m -> List.of(), stapelSpeicher, speicher, post,
                Duration.ofHours(1), "urinet");

        assertThat(ueberwachung.pruefen()).isEqualTo(1);
    }

    @Test
    void grenzeMussPositivSein() {
        assertThatThrownBy(() -> new Ueberwachung(register(List.of()), null, null, null, null, null, stapelSpeicher,
                speicher, post, Duration.ZERO, "urinet")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Ueberwachung.pruefeEinstellungen(Duration.ofSeconds(-1), "urinet"))
                .hasMessageContaining("archiv.ueberwachung.grenze");
    }

    @Test
    void manifestFristMussPositivSein() {
        for (Duration frist : List.of(Duration.ZERO, Duration.ofMinutes(-1))) {
            assertThatThrownBy(() -> Ueberwachung.pruefeManifestFrist(frist))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("archiv.ueberwachung.manifest-frist");
        }
        assertThat(Ueberwachung.pruefeManifestFrist(Duration.ofHours(6))).isEqualTo(Duration.ofHours(6));
    }

    @Test
    void betriebsMandantMussGueltigSein() {
        assertThatThrownBy(() -> Ueberwachung.pruefeEinstellungen(Duration.ofHours(1), "Urinet AG"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("archiv.ueberwachung.betrieb-mandant");
        assertThat(Ueberwachung.pruefeEinstellungen(Duration.ofHours(1), "vhf-gsk")).isEqualTo(VHF);
    }

    private Ueberwachung ueberwachung(List<MandantCode> mandanten, Optional<List<Befund>> sicherung) {
        return ueberwachung(mandanten, sicherung, m -> List.of());
    }

    private Ueberwachung ueberwachung(List<MandantCode> mandanten, Optional<List<Befund>> sicherung,
                                       VorgangUeberwachung vorgaenge) {
        return ueberwachung(mandanten, sicherung, vorgaenge, m -> List.of());
    }

    private Ueberwachung ueberwachung(List<MandantCode> mandanten, Optional<List<Befund>> sicherung,
                                       VorgangUeberwachung vorgaenge, AbgleichAlarmQuelle abgleich) {
        DokumentUeberwachung dokumente = new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                return mandant.equals(URINET) ? List.of(HAENGT) : List.of();
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                return Map.of();
            }
        };
        return new Ueberwachung(register(mandanten), dokumente, m -> Optional.empty(), () -> sicherung,
                vorgaenge, abgleich, stapelSpeicher, speicher, post,
                Duration.ofHours(1), "urinet");
    }

    private Ueberwachung ueberwachungMitPasskeys(PasskeyUeberwachung quelle) {
        DokumentUeberwachung keine = new DokumentUeberwachung() {
            @Override
            public List<Befund> laengerAls(MandantCode mandant, Duration grenze) {
                return List.of();
            }

            @Override
            public Map<String, Long> anzahlJeStatus(MandantCode mandant) {
                return Map.of();
            }
        };
        return new Ueberwachung(register(List.of(URINET)), keine, m -> Optional.empty(), Optional::empty,
                m -> List.of(), m -> List.of(), quelle, stapelSpeicher, speicher, post,
                Duration.ofHours(1), "urinet");
    }

    private static MandantRegister register(List<MandantCode> mandanten) {
        return new MandantRegister() {
            @Override
            public boolean existiert(MandantCode code) {
                return mandanten.contains(code);
            }

            @Override
            public void eintragen(Mandant mandant) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Mandant> aktive() {
                return mandanten.stream().map(c -> new Mandant(c, c.wert(), c.schema(), "b-" + c.wert(),
                        Geschaeftsjahresende.STANDARD, true)).toList();
            }

            @Override
            public Optional<Instant> erstellt(MandantCode code) {
                throw new UnsupportedOperationException();
            }
        };
    }

    /** Alarme im Speicher, gleiche Regeln wie die Tabelle {@code alarm}. */
    private static final class Speicher implements AlarmSpeicher {

        private final Set<String> offen = new HashSet<>();
        private final Map<String, Instant> gemeldet = new HashMap<>();
        private final Map<String, Instant> ansprueche = new HashMap<>();
        private int freigebenScheitert;
        private long uhr;
        private final List<Befund.Quelle> abgeglichen = new ArrayList<>();

        @Override
        public void abgleichen(MandantCode mandant, Befund.Quelle quelle, Collection<Befund> befunde) {
            abgeglichen.add(quelle);
            String prefix = mandant.wert() + "/" + quelle.praefix();
            Set<String> aktuelle = befunde.stream().map(b -> mandant.wert() + "/" + b.schluessel())
                    .collect(java.util.stream.Collectors.toSet());
            offen.stream().filter(s -> s.startsWith(prefix) && !aktuelle.contains(s)).toList().forEach(s -> {
                offen.remove(s);
                gemeldet.remove(s);
                ansprueche.remove(s);
            });
            befunde.forEach(b -> offen.add(mandant.wert() + "/" + b.schluessel()));
        }

        @Override
        public void vormerken(MandantCode mandant, Befund befund) {
            offen.add(mandant.wert() + "/" + befund.schluessel());
        }

        @Override
        public Optional<Instant> beanspruchen(MandantCode mandant, Befund befund) {
            String schluessel = mandant.wert() + "/" + befund.schluessel();
            if (!offen.contains(schluessel) || gemeldet.containsKey(schluessel) || ansprueche.containsKey(schluessel)) {
                return Optional.empty();
            }
            Instant anspruch = Instant.EPOCH.plusMillis(++uhr);
            ansprueche.put(schluessel, anspruch);
            return Optional.of(anspruch);
        }

        @Override
        public void bestaetigen(MandantCode mandant, Befund befund, Instant anspruch) {
            String schluessel = mandant.wert() + "/" + befund.schluessel();
            assertThat(ansprueche.remove(schluessel)).isEqualTo(anspruch);
            gemeldet.put(schluessel, anspruch);
        }

        @Override
        public void freigeben(MandantCode mandant, Befund befund, Instant anspruch) {
            if (freigebenScheitert > 0) {
                freigebenScheitert--;
                throw new IllegalStateException("Verbindung nicht erhalten");
            }
            ansprueche.remove(mandant.wert() + "/" + befund.schluessel(), anspruch);
        }
    }

    private static final class Post implements InhaberBenachrichtigung {

        private boolean zustellen = true;
        private final List<Befund> versuche = new ArrayList<>();
        private final Map<Befund, MandantCode> zugestellt = new HashMap<>();

        @Override
        public void archivierungGescheitert(MandantCode mandant, UUID dokumentId, UUID fehlerId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void prueflaufAbweichungen(MandantCode mandant, UUID laufId, PrueflaufRegister.Zaehler zaehler,
                                          List<PrueflaufRegister.Abweichung> erste) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void prueflaufAbgebrochen(MandantCode mandant, UUID laufId, int teil,
                                         PrueflaufRegister.Fortsetzung stand, PrueflaufRegister.Zaehler bisher,
                                         List<PrueflaufRegister.Abweichung> erste, UUID fehlerId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean alarm(MandantCode mandant, Befund befund) {
            versuche.add(befund);
            if (zustellen) {
                zugestellt.put(befund, mandant);
            }
            return zustellen;
        }

        @Override
        public boolean mailAbrufGestoert(MandantCode mandant, int fehlschlaege) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean mailNachrichtenGestoert(MandantCode mandant, int fehlschlaege) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean sammelpostfachGestoert(int fehlschlaege) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean sammelpostfachNachrichtenGestoert(int fehlschlaege) {
            throw new UnsupportedOperationException();
        }

        private static final class StapelSpeicher implements StapelAlarmSpeicher {
            private final Map<MandantCode, Set<Befund>> offen = new HashMap<>();
            private final Set<String> beansprucht = new HashSet<>();

            void vormerken(MandantCode mandant, Befund befund) {
                offen.computeIfAbsent(mandant, ignoriert -> new HashSet<>()).add(befund);
            }

            @Override
            public Optional<Instant> beanspruchen(MandantCode mandant, Befund befund) {
                String schluessel = mandant.wert() + "/" + befund.schluessel();
                Set<Befund> befunde = offen.get(mandant);
                if (befunde == null || !befunde.remove(befund) || !beansprucht.add(schluessel)) {
                    return Optional.empty();
                }
                return Optional.of(Instant.EPOCH);
            }

            @Override
            public void bestaetigen(MandantCode mandant, Befund befund, Instant anspruch) {
                beansprucht.remove(mandant.wert() + "/" + befund.schluessel());
            }

            @Override
            public void freigeben(MandantCode mandant, Befund befund, Instant anspruch) {
                beansprucht.remove(mandant.wert() + "/" + befund.schluessel());
                vormerken(mandant, befund);
            }

            @Override
            public List<Befund> offeneZustellungen(MandantCode mandant) {
                return List.copyOf(offen.getOrDefault(mandant, Set.of()));
            }
        }
    }
}
