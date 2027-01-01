package ch.urinet.archiv.kontakt.application;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.dokument.application.DokumentAenderungPort;
import ch.urinet.archiv.dokument.application.DokumentEreignisse;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.kontakt.domain.Kontakt;
import ch.urinet.archiv.kontakt.domain.KontaktTyp;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KontaktZusammenfuehrenTest {

    private static final UUID QUELLE = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final UUID ZIEL = UUID.fromString("00000000-0000-4000-8000-000000000002");
    private static final UUID DOKUMENT = UUID.fromString("00000000-0000-4000-8000-000000000003");
    private static final Instant ZEIT = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void identischeQuelleUndZielWerdenAbgelehntOhneSchreibaktionen() {
        Fixture fixture = new Fixture(aktiv(QUELLE, 0), null);

        ablehnen(fixture, QUELLE, 0, Fehlercode.ANFRAGE_UNGUELTIG);
    }

    @Test
    void nichtVorhandenesZielWirdAbgelehntOhneSchreibaktionen() {
        Fixture fixture = new Fixture(aktiv(QUELLE, 0), null);

        ablehnen(fixture, ZIEL, 0, Fehlercode.ANFRAGE_UNGUELTIG);
    }

    @Test
    void inaktiveQuelleWirdAbgelehntOhneSchreibaktionen() {
        Fixture fixture = new Fixture(inaktiv(QUELLE, 0), aktiv(ZIEL, 0));

        ablehnen(fixture, ZIEL, 0, Fehlercode.STATUS_KONFLIKT);
    }

    @Test
    void inaktivesZielWirdAbgelehntOhneSchreibaktionen() {
        Fixture fixture = new Fixture(aktiv(QUELLE, 0), inaktiv(ZIEL, 0));

        ablehnen(fixture, ZIEL, 0, Fehlercode.STATUS_KONFLIKT);
    }

    @Test
    void veralteteQuellversionWirdAbgelehntOhneSchreibaktionen() {
        Fixture fixture = new Fixture(aktiv(QUELLE, 4), aktiv(ZIEL, 0));

        ablehnen(fixture, ZIEL, 3, Fehlercode.VERSION_KONFLIKT);
    }

    @Test
    void aktiveKontakteMitAktuellerVersionWerdenZusammengefuehrt() {
        Fixture fixture = new Fixture(aktiv(QUELLE, 4), aktiv(ZIEL, 2));

        KontaktZusammenfuehren.Ergebnis ergebnis =
                fixture.zusammenfuehren.zusammenfuehren("probe-benutzer", QUELLE, 4, ZIEL, "Dublette");

        assertThat(ergebnis.ziel()).isEqualTo(ZIEL);
        assertThat(ergebnis.quelle()).isEqualTo(fixture.kontakte.get(QUELLE));
        assertThat(ergebnis.quelle().aktiv()).isFalse();
        assertThat(ergebnis.quelle().zusammengefuehrtIn()).isEqualTo(ZIEL);
        assertThat(ergebnis.quelle().version()).isEqualTo(5);
        assertThat(fixture.kontakte.get(ZIEL)).isEqualTo(aktiv(ZIEL, 2));
        assertThat(ergebnis.zahlen()).isEqualTo(new KontaktVerweise.Zahlen(1, 2, 1));
        assertThat(fixture.dokumentAufrufe).isEqualTo(1);
        assertThat(fixture.verweiseAufrufe).isEqualTo(1);
        assertThat(fixture.statusAufrufe).isEqualTo(1);
        assertThat(fixture.protokollAufrufe).isEqualTo(1);
        assertThat(fixture.geaendertAufrufe).isEqualTo(1);
        assertThat(fixture.protokollGrund).isEqualTo("Dublette");
        assertThat(fixture.protokollDokumente).containsExactly(DOKUMENT);
    }

    private static void ablehnen(Fixture fixture, UUID ziel, int version, Fehlercode code) {
        Map<UUID, Kontakt> vorher = Map.copyOf(fixture.kontakte);

        assertThatThrownBy(() -> fixture.zusammenfuehren.zusammenfuehren("probe-benutzer", QUELLE, version, ziel,
                "Dublette"))
                .isInstanceOfSatisfying(FachFehler.class, fehler -> assertThat(fehler.code()).isEqualTo(code));

        assertThat(fixture.kontakte).isEqualTo(vorher);
        assertThat(fixture.dokumentAufrufe).isZero();
        assertThat(fixture.verweiseAufrufe).isZero();
        assertThat(fixture.statusAufrufe).isZero();
        assertThat(fixture.protokollAufrufe).isZero();
        assertThat(fixture.geaendertAufrufe).isZero();
    }

    private static Kontakt aktiv(UUID id, int version) {
        return new Kontakt(id, null, KontaktTyp.ORGANISATION, "Probe", null, null, null, null, null, null, null, null,
                null, Kontakt.QUELLE_MANUELL, false, ZEIT, ZEIT, version);
    }

    private static Kontakt inaktiv(UUID id, int version) {
        return new Kontakt(id, null, KontaktTyp.ORGANISATION, "Probe", null, null, null, null, null, null, null, null,
                null, Kontakt.QUELLE_MANUELL, false, ZEIT, ZEIT, version, false, ZEIT, null);
    }

    private static final class Fixture {
        private final Map<UUID, Kontakt> kontakte = new HashMap<>();
        private int dokumentAufrufe;
        private int verweiseAufrufe;
        private int statusAufrufe;
        private int protokollAufrufe;
        private int geaendertAufrufe;
        private String protokollGrund;
        private List<UUID> protokollDokumente = List.of();
        private final KontaktZusammenfuehren zusammenfuehren;

        private Fixture(Kontakt quelle, Kontakt ziel) {
            kontakte.put(quelle.id(), quelle);
            if (ziel != null) {
                kontakte.put(ziel.id(), ziel);
            }

            KontaktRegister register = KontaktRegister.class.cast(Proxy.newProxyInstance(
                    KontaktRegister.class.getClassLoader(), new Class<?>[] {KontaktRegister.class},
                    (proxy, methode, argumente) -> switch (methode.getName()) {
                        case "sperren" -> ((Collection<?>) argumente[0]).stream()
                                .map(id -> kontakte.get(UUID.class.cast(id)))
                                .filter(kontakt -> kontakt != null).toList();
                        case "statusSetzen" -> {
                            UUID id = UUID.class.cast(argumente[0]);
                            boolean aktiv = Boolean.class.cast(argumente[1]);
                            UUID zusammengefuehrtIn = UUID.class.cast(argumente[2]);
                            Kontakt vorher = kontakte.get(id);
                            Kontakt danach = new Kontakt(vorher.id(), vorher.crmId(), vorher.typ(), vorher.name(),
                                    vorher.vorname(), vorher.strasse(), vorher.plz(), vorher.ort(), vorher.email(),
                                    vorher.telefon(), vorher.uid(), vorher.iban(), vorher.kategorie(), vorher.quelle(),
                                    vorher.nichtImExport(), vorher.erstellt(), ZEIT, vorher.version() + 1, aktiv,
                                    aktiv ? null : ZEIT, zusammengefuehrtIn);
                            kontakte.put(id, danach);
                            statusAufrufe++;
                            yield danach;
                        }
                        default -> throw new UnsupportedOperationException(methode.getName());
                    }));

            DokumentAenderungPort dokumente = new DokumentAenderungPort() {
                @Override
                public List<UUID> partnerUmhaengen(UUID quelle, UUID ziel, String benutzer, String grund) {
                    dokumentAufrufe++;
                    return List.of(DOKUMENT);
                }

                @Override
                public java.util.Optional<Metadaten> ladenUndSperren(UUID id) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void versionSichern(UUID id, String benutzer, String grund) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void hauptfassungSetzen(UUID id, boolean hauptfassung, String benutzer, String grund) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public int speichern(Metadaten daten) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public List<AbgelegteDatei> archivDateien(UUID id) {
                    throw new UnsupportedOperationException();
                }
            };
            KontaktVerweise verweise = new KontaktVerweise() {
                @Override
                public Zahlen zaehlen(UUID kontakt) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public Zahlen umhaengen(UUID quelle, UUID ziel) {
                    verweiseAufrufe++;
                    return new Zahlen(0, 2, 1);
                }
            };
            KontaktProtokoll protokoll = new KontaktProtokoll() {
                @Override
                public void zusammengefuehrt(UUID quelle, UUID ziel, String grund, KontaktVerweise.Zahlen zahlen,
                                             List<UUID> dokumente) {
                    protokollAufrufe++;
                    protokollGrund = grund;
                    protokollDokumente = dokumente;
                }

                @Override
                public void markiert(UUID kontakt, boolean aktiv, String grund) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void generatorKontakt(UUID kontakt) {
                    throw new UnsupportedOperationException();
                }
            };
            DokumentEreignisse ereignisse = new DokumentEreignisse() {
                @Override
                public void archiviert(UUID dokumentId, String art) {
                    throw new UnsupportedOperationException();
                }

                @Override
                public void vorAenderung() {
                }

                @Override
                public void geaendert(UUID dokumentId, Set<String> felder) {
                    geaendertAufrufe++;
                }
            };
            zusammenfuehren = new KontaktZusammenfuehren(register, verweise, dokumente, protokoll, ereignisse);
        }
    }
}
