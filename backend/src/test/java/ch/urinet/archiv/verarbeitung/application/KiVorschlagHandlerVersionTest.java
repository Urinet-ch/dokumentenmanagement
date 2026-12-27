package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.KiStand;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.ki.application.MetadatenExtraktion;
import ch.urinet.archiv.ki.domain.Vorschlag;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import ch.urinet.archiv.ki.domain.Rohvorschlag;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Erwartete {@code version} in der Nutzlast von {@code KI_VORSCHLAG} (Folge Review PR #93, Claude S2) und
 * {@link KiVorschlagHandler#zuBearbeiten}. Ohne Quarkus, mit Attrappen; das Dokument steht ohne PDF/A im Eingangskorb
 * (Req 5.9), damit der Handler weder Ablage noch OCR braucht.
 */
class KiVorschlagHandlerVersionTest {

    private static final Instant EINGANG = Instant.parse("2026-03-15T09:00:00Z");

    private final UUID id = UUID.randomUUID();
    private final List<MetadatenExtraktion.Eingabe> eingaben = new ArrayList<>();
    private final List<Integer> gespeichertMit = new ArrayList<>();
    private int ohneVorschlag;
    private boolean lokal;
    private boolean onlineErsetzen;
    private boolean ersterLokalerVersuchFehlt;
    private final List<Rohvorschlag> lokaleEingaben = new ArrayList<>();
    private int nachFehlversuch;
    /** Version in der «Datenbank», falls gesetzt: {@code laden} liefert sie, Speichern gelingt nur mit ihr. */
    private Integer dbVersion;
    /** Setzt der Test, wenn der Benutzer während des Modellaufrufs ändert. */
    private Integer dbVersionNachAufruf;
    private boolean bestaetigtNachAufruf;
    private boolean dbBestaetigt;
    private boolean gespeichert;

    @ParameterizedTest
    @EnumSource(value = DokumentStatus.class, names = {"EINGANGSKORB", "VERARBEITUNG"})
    void abweichendeVersionRuftDasModellNichtAufUndSpeichertNichts(DokumentStatus status, @TempDir Path ordner)
            throws Exception {
        handler(ordner, stand(status, 5)).ausfuehren(auftrag(4L));

        assertThat(eingaben).isEmpty();
        assertThat(gespeichertMit).isEmpty();
        assertThat(ohneVorschlag).as("der Handler übergibt an ohneVorschlagWeiter; ob das wirkt, entscheidet die "
                + "Datenbank (Szenario in ki-vorschlag.feature)").isEqualTo(1);
    }

    @Test
    void gleicheVersionSpeichertMitDerVersionAusDerNutzlast(@TempDir Path ordner) throws Exception {
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, 4)).ausfuehren(auftrag(4L));

        assertThat(eingaben).hasSize(1);
        assertThat(gespeichertMit).containsExactly(4);
        assertThat(ohneVorschlag).isZero();
    }

    @Test
    void ohneVersionInDerNutzlastGiltDieGeladene(@TempDir Path ordner) throws Exception {
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, 7)).ausfuehren(auftrag(null));

        assertThat(eingaben).hasSize(1);
        assertThat(gespeichertMit).containsExactly(7);
    }

    @Test
    void bestaetigtesDokumentOhneVorschlagBleibtUnveraendert(@TempDir Path ordner) throws Exception {
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, true, true, false)).ausfuehren(auftrag(null));
        assertThat(eingaben).isEmpty();
        assertThat(gespeichertMit).isEmpty();
        assertThat(ohneVorschlag).isZero();
    }

    @Test
    void bestehenderVorschlagBleibtUnveraendert(@TempDir Path ordner) throws Exception {
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, true, false, true)).ausfuehren(auftrag(null));
        assertThat(eingaben).isEmpty();
        assertThat(gespeichertMit).isEmpty();
        assertThat(ohneVorschlag).isZero();
    }

    @Test
    void onlineAnforderungRuftOnlineKiStattLokalemRohvorschlagAuf(@TempDir Path ordner) throws Exception {
        lokal = true;
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, true, false, true)).ausfuehren(auftrag(1L, true));

        assertThat(eingaben).hasSize(1);
        assertThat(lokaleEingaben).isEmpty();
        assertThat(gespeichertMit).containsExactly(1);
        assertThat(onlineErsetzen).isTrue();
    }

    @Test
    void lokalerVorschlagBleibtBeimFehlversuchUndErneutenVersuchGleich(@TempDir Path ordner) throws Exception {
        lokal = true;
        ersterLokalerVersuchFehlt = true;
        KiVorschlagHandler handler = handler(ordner, stand(DokumentStatus.EINGANGSKORB, 4));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> handler.ausfuehren(auftrag(4L)))
                .isInstanceOf(IllegalStateException.class);
        handler.ausfuehren(auftrag(4L));
        assertThat(lokaleEingaben).hasSize(2);
        assertThat(lokaleEingaben.get(0)).isEqualTo(lokaleEingaben.get(1));
        assertThat(eingaben).isEmpty();
        assertThat(gespeichertMit).containsExactly(4);
    }

    @Test
    void geaendertesDokumentWendetAuchLokalenVorschlagNichtAn(@TempDir Path ordner) throws Exception {
        lokal = true;
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, 5)).ausfuehren(auftrag(4L));
        assertThat(lokaleEingaben).isEmpty();
        assertThat(gespeichertMit).isEmpty();
    }

    @Test
    void onlineAuftragNachBenutzerAenderungVorDemAufrufSpeichertMitAktuellerVersion(@TempDir Path ordner)
            throws Exception {
        dbVersion = 5;
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, 5)).ausfuehren(auftrag(4L, true));

        assertThat(eingaben).as("Entscheid Fabian 27.12.2026: Online-Aufruf trotz Änderung").hasSize(1);
        assertThat(gespeichertMit).containsExactly(5);
        assertThat(onlineErsetzen).isTrue();
        assertThat(ohneVorschlag).isZero();
    }

    @Test
    void onlineAuftragNachBenutzerAenderungWaehrendDesAufrufsSpeichertEinmalMitNeuGeladenerVersion(
            @TempDir Path ordner) throws Exception {
        dbVersion = 4;
        dbVersionNachAufruf = 5;
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, 4)).ausfuehren(auftrag(4L, true));

        assertThat(eingaben).hasSize(1);
        assertThat(gespeichertMit).as("erst mit 4 abgewiesen, dann einmal mit 5").containsExactly(4, 5);
        assertThat(onlineErsetzen).isTrue();
        assertThat(gespeichert).isTrue();
    }

    @Test
    void onlineAuftragSpeichertNichtNachBestaetigungWaehrendDesAufrufs(@TempDir Path ordner) throws Exception {
        dbVersion = 4;
        dbVersionNachAufruf = 5;
        bestaetigtNachAufruf = true;
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, 4)).ausfuehren(auftrag(4L, true));

        assertThat(gespeichertMit).containsExactly(4);
        assertThat(gespeichert).isFalse();
    }

    @Test
    void normalerAuftragMitVersionWirdNachAenderungWaehrendDesAufrufsWeiterhinVerworfen(@TempDir Path ordner)
            throws Exception {
        dbVersion = 4;
        dbVersionNachAufruf = 5;
        handler(ordner, stand(DokumentStatus.EINGANGSKORB, 4)).ausfuehren(auftrag(4L));

        assertThat(eingaben).hasSize(1);
        assertThat(gespeichertMit).as("8.15 unverändert: kein zweiter Versuch").containsExactly(4);
        assertThat(gespeichert).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = DokumentStatus.class, names = {"EINGANGSKORB", "VERARBEITUNG"})
    void nachLetztemFehlversuchWirdOhneVorschlagFortgesetzt(DokumentStatus status, @TempDir Path ordner) {
        lokal = true;
        handler(ordner, stand(status, 4)).nachLetztemFehlversuch(auftrag(4L), UUID.randomUUID());
        assertThat(nachFehlversuch).isEqualTo(1);
        assertThat(lokaleEingaben).isEmpty();
        assertThat(gespeichertMit).isEmpty();
    }

    @Test
    void zuBearbeitenNurInVerarbeitungOderOhneVorschlagImEingangskorb() {
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(DokumentStatus.VERARBEITUNG, false, false, false))).isTrue();
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(DokumentStatus.EINGANGSKORB, true, false, false))).isTrue();
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(DokumentStatus.EINGANGSKORB, false, false, false))).isTrue();
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(DokumentStatus.VERARBEITUNG, false, true, false))).isFalse();
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(DokumentStatus.EINGANGSKORB, true, true, false))).isFalse();
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(DokumentStatus.VERARBEITUNG, false, false, true))).isFalse();
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(DokumentStatus.EINGANGSKORB, true, false, true))).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = DokumentStatus.class, names = {"VERARBEITUNG", "EINGANGSKORB"},
            mode = EnumSource.Mode.EXCLUDE)
    void zuBearbeitenNieInAnderemStatus(DokumentStatus status) {
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(status, true, false, false))).isFalse();
        assertThat(KiVorschlagHandler.zuBearbeiten(stand(status, false, false, false))).isFalse();
    }

    private Auftrag auftrag(Long version) {
        return auftrag(version, false);
    }

    private Auftrag auftrag(Long version, boolean online) {
        Map<String, Object> werte = new HashMap<>();
        werte.put(VerarbeitenHandler.DOKUMENT_ID, id);
        if (version != null) {
            werte.put(VerarbeitenHandler.DOKUMENT_VERSION, version);
        }
        if (online) {
            werte.put(VerarbeitungSpeichern.ONLINE_VORSCHLAG_ANFORDERN, true);
        }
        return new Auftrag(1, new MandantCode("urinet"), VerarbeitungSpeichern.KI_VORSCHLAG, new Nutzlast(werte), 1);
    }

    private KiStand stand(DokumentStatus status, int version) {
        return new KiStand(id, status, false, version, true, false, "Volltext", EINGANG, Optional.empty(),
                "application/pdf");
    }

    private KiStand stand(DokumentStatus status, boolean pdfaFehlt, boolean bestaetigt, boolean vorschlag) {
        return new KiStand(id, status, bestaetigt, 1, pdfaFehlt, vorschlag, "Volltext", EINGANG, Optional.empty(),
                "application/pdf");
    }

    private KiVorschlagHandler handler(Path ordner, KiStand stand) {
        KiVorschlagSpeichern speichern = new KiVorschlagSpeichern(null, null, null, null) {
            @Override
            public Optional<ch.urinet.archiv.ki.domain.Vorschlagsdatei> lokalenVorschlagLaden(UUID dokument) {
                return lokal ? Optional.of(new Vorschlagsdatei("0".repeat(64), "Test",
                        Map.of("titel", new Vorschlagsdatei.Wert("Beleg", null)))) : Optional.empty();
            }

            @Override
            public Optional<KiStand> laden(UUID dokument) {
                if (dbVersion == null) {
                    return Optional.of(stand);
                }
                return Optional.of(new KiStand(stand.id(), stand.status(), stand.bestaetigt() || dbBestaetigt,
                        dbVersion, stand.pdfaFehlt(), stand.vorschlagVorhanden(), stand.volltext(),
                        stand.eingang(), stand.pdfa(), stand.mime()));
            }

            @Override
            public boolean ohneVorschlagWeiter(Auftrag auftrag, UUID dokument) {
                ohneVorschlag++;
                return stand.status() == DokumentStatus.VERARBEITUNG;
            }

            @Override
            public boolean nachFehlversuchWeiter(UUID dokument) {
                nachFehlversuch++;
                return stand.status() == DokumentStatus.VERARBEITUNG;
            }

            @Override
            public boolean vorschlagSpeichern(Auftrag auftrag, KiStand geladen, int erwarteteVersion,
                                              Vorschlag vorschlag) {
                gespeichertMit.add(erwarteteVersion);
                gespeichert = dbVersion == null || dbVersion == erwarteteVersion;
                return gespeichert;
            }

            @Override
            public boolean vorschlagSpeichern(Auftrag auftrag, KiStand geladen, int erwarteteVersion,
                                              Vorschlag vorschlag, Optional<UUID> probeLauf, boolean onlineErsetzen) {
                gespeichertMit.add(erwarteteVersion);
                KiVorschlagHandlerVersionTest.this.onlineErsetzen = onlineErsetzen;
                gespeichert = dbVersion == null || dbVersion == erwarteteVersion;
                return gespeichert;
            }
        };
        MetadatenExtraktion extraktion = new MetadatenExtraktion(null, null, null, null, null, null, null, null, null) {
            @Override
            public Optional<Vorschlag> vorschlagen(Eingabe eingabe) {
                eingaben.add(eingabe);
                if (dbVersionNachAufruf != null) {
                    dbVersion = dbVersionNachAufruf;
                    dbVersionNachAufruf = null;
                    dbBestaetigt = bestaetigtNachAufruf;
                }
                return Optional.of(new Vorschlag("QUITTUNG", null, null, null, null, null, null, null, null, null,
                        null, null, null, "INTERN", List.of(), Map.of(), false, null));
            }

            @Override
            public Optional<Vorschlag> lokalVorschlagen(Eingabe eingabe, Rohvorschlag roh) {
                lokaleEingaben.add(roh);
                if (ersterLokalerVersuchFehlt) {
                    ersterLokalerVersuchFehlt = false;
                    throw new IllegalStateException("Fehlversuch");
                }
                return Optional.of(new Vorschlag("QUITTUNG", null, null, null, null, null, null, null, null, null,
                        null, null, null, "INTERN", List.of(), Map.of(), false, null));
            }
        };
        return new KiVorschlagHandler(speichern, extraktion, null, null, ordner, 20, Duration.ofSeconds(45),
                8_750_000);
    }
}
