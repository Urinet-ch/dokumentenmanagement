package ch.urinet.archiv.ki.application.oeffentlich;

import ch.urinet.archiv.integration.domain.webseite.Lesezugriff;
import ch.urinet.archiv.integration.domain.webseite.Zugriffsstufe;
import ch.urinet.archiv.ki.application.chat.WerkzeugDaten;
import ch.urinet.archiv.ki.application.chat.WerkzeugTransaktion;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.suche.application.HybridSuche;
import ch.urinet.archiv.suche.application.SuchePort;
import ch.urinet.archiv.suche.domain.AuszugTeil;
import ch.urinet.archiv.suche.domain.Hybridergebnis;
import ch.urinet.archiv.suche.domain.Hybridtreffer;
import ch.urinet.archiv.suche.domain.Suchanfrage;
import ch.urinet.archiv.suche.domain.Suchergebnis;
import ch.urinet.archiv.suche.domain.Suchtreffer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class OeffentlicheAbfragenTest {

    @Test
    void mindestrelevanzVerwirftSchwacheUndUnbewerteteTreffer() {
        Hybridtreffer unterSchwelle = treffer(null, 0.149);
        Hybridtreffer anSchwelle = treffer(null, 0.15);
        Hybridtreffer ohneBewertung = treffer(null, null);
        Hybridtreffer exakteDokumentnummer = treffer("B-2071-01", null);

        List<Hybridtreffer> belegte = OeffentlicheAbfragen.belegteTreffer(
                new Hybridergebnis(List.of(unterSchwelle, anSchwelle, ohneBewertung, exakteDokumentnummer), false),
                "B-2071-01", 0.15);

        assertThat(belegte).containsExactly(anSchwelle, exakteDokumentnummer);
    }

    @Test
    void exakteDokumentnummerBleibtImDegradiertenHybridergebnisBeleg() {
        Hybridtreffer unbewertet = treffer(null, null);
        Hybridtreffer exakteDokumentnummer = treffer("B-2071-01", null);

        List<Hybridtreffer> belegte = OeffentlicheAbfragen.belegteTreffer(
                new Hybridergebnis(List.of(unbewertet, exakteDokumentnummer), true), "B-2071-01", 0.15);

        assertThat(belegte).containsExactly(exakteDokumentnummer);
    }

    @Test
    void volltextRueckfallNachAusnahmeDerHybridsucheBehaeltNurDieExakteDokumentnummer() {
        Suchtreffer unscharf = dokument(null);
        Suchtreffer exakt = dokument("B-2071-01");
        HybridSuche wirft = new HybridSuche(null, null, null, null, null, null) {
            @Override
            public Hybridergebnis suchen(Suchanfrage anfrage, Sichtregel regel, boolean mitDateiname, int k) {
                throw new IllegalStateException("synthetischer Ausfall");
            }
        };
        SuchePort volltext = (anfrage, regel, mitDateiname) -> new Suchergebnis(List.of(unscharf, exakt), 2);
        OeffentlicheDokumente alleSichtbar = new OeffentlicheDokumente() {
            @Override
            public List<OeffentlichesDokument> sichtbare(Collection<UUID> ids, Lesezugriff zugriff) {
                return ids.stream().map(id -> new OeffentlichesDokument(id, "Titel", "TEST", "Test", null, 2071, null))
                        .toList();
            }

            @Override
            public List<OeffentlichesDokument> treffer(Collection<UUID> ids, Lesezugriff zugriff, String begriff) {
                return sichtbare(ids, zugriff);
            }

            @Override
            public Optional<String> inhalt(UUID id, Lesezugriff zugriff, int zeichen) {
                return Optional.empty();
            }
        };
        WerkzeugDaten daten = (WerkzeugDaten) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{WerkzeugDaten.class}, (proxy, m, args) -> {
                    if ("nurLesend".equals(m.getName())) {
                        return null;
                    }
                    throw new UnsupportedOperationException(m.getName());
                });
        WerkzeugTransaktion direkt = new WerkzeugTransaktion() {
            @Override
            public <T> T neu(Supplier<T> arbeit) {
                return arbeit.get();
            }
        };
        OeffentlicheAbfragen abfragen = new OeffentlicheAbfragen(volltext, wirft, alleSichtbar, daten, direkt, 0.15);
        OeffentlicherKontext kontext = new OeffentlicherKontext(new MandantCode("urinet"), new Lesezugriff("webseite",
                Zugriffsstufe.OEFFENTLICH, Zugriffsstufe.OEFFENTLICH, Optional.empty()));

        OeffentlicheAbfragen.Antwort antwort = abfragen.suchen(kontext, "B-2071-01", null, null);

        assertThat(antwort.treffer()).extracting(OeffentlicheAbfragen.Treffer::id)
                .containsExactly(exakt.id().toString());
        assertThat(antwort.gesamt()).isEqualTo(1);
        assertThat(antwort.degradiert()).isTrue();
        assertThat(abfragen.suchen(kontext, "Seilbahn", null, null).treffer()).isEmpty();
    }

    @Test
    void suchauszugKommtAusDemOeffentlichenVolltextNichtAusDemSuchtreffer() {
        assertThat(suchenMitAuszug("Öffentlicher Volltext").treffer()).singleElement().satisfies(t ->
                assertThat(t.auszug()).isEqualTo("Öffentlicher Volltext")
                        .doesNotContain("SRB7PARTNER", "SRB7TAG", "SRB7KLASSE", "SRB7VERMERK"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void leererSuchauszugIstKeineAngabe(String leer) {
        assertThat(suchenMitAuszug(leer).treffer()).singleElement().satisfies(t ->
                assertThat(t.auszug()).isNull());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " \t\n"})
    void zeigtFehlendenOderLeerenDokumentinhaltNichtAlsInhalt(String inhalt) {
        assertThat(zeigenMitInhalt(inhalt).inhalt()).isNull();
    }

    /** Der Suchtreffer trägt private Marker im Auszug; {@code auszug} liefert die zweite Schicht aus dem Volltext. */
    private OeffentlicheAbfragen.Antwort suchenMitAuszug(String auszug) {
        UUID id = UUID.randomUUID();
        Suchtreffer suchtreffer = dokument(id, null, List.of(new AuszugTeil(
                "SRB7PARTNER SRB7TAG SRB7KLASSE SRB7VERMERK", true)));
        HybridSuche hybrid = new HybridSuche(null, null, null, null, null, null) {
            @Override
            public Hybridergebnis suchen(Suchanfrage anfrage, Sichtregel regel, boolean mitDateiname, int k) {
                return new Hybridergebnis(List.of(new Hybridtreffer(suchtreffer, null, 0.9)), false);
            }
        };
        OeffentlicheDokumente dokumente = new OeffentlicheDokumente() {
            @Override
            public List<OeffentlichesDokument> sichtbare(Collection<UUID> ids, Lesezugriff zugriff) {
                return List.of();
            }

            @Override
            public List<OeffentlichesDokument> treffer(Collection<UUID> ids, Lesezugriff zugriff, String begriff) {
                return List.of(new OeffentlichesDokument(id, "Titel", "TEST", "Test", null, 2071, null,
                        auszug));
            }

            @Override
            public Optional<String> inhalt(UUID dokumentId, Lesezugriff zugriff, int zeichen) {
                return Optional.empty();
            }
        };
        WerkzeugDaten daten = (WerkzeugDaten) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{WerkzeugDaten.class}, (proxy, m, args) -> {
                    if ("nurLesend".equals(m.getName())) {
                        return null;
                    }
                    throw new UnsupportedOperationException(m.getName());
                });
        WerkzeugTransaktion direkt = new WerkzeugTransaktion() {
            @Override
            public <T> T neu(Supplier<T> arbeit) {
                return arbeit.get();
            }
        };
        OeffentlicheAbfragen abfragen = new OeffentlicheAbfragen(null, hybrid, dokumente, daten, direkt, 0.15);
        OeffentlicherKontext kontext = new OeffentlicherKontext(new MandantCode("urinet"), new Lesezugriff("webseite",
                Zugriffsstufe.OEFFENTLICH, Zugriffsstufe.OEFFENTLICH, Optional.empty()));

        return abfragen.suchen(kontext, "SRB7PARTNER", null, null);
    }

    private OeffentlicheAbfragen.Ansicht zeigenMitInhalt(String inhalt) {
        UUID id = UUID.randomUUID();
        OeffentlichesDokument dokument = new OeffentlichesDokument(id, "Titel", "TEST", "Test", null, 2071, null);
        OeffentlicheDokumente dokumente = new OeffentlicheDokumente() {
            @Override
            public List<OeffentlichesDokument> sichtbare(Collection<UUID> ids, Lesezugriff zugriff) {
                return List.of(dokument);
            }

            @Override
            public List<OeffentlichesDokument> treffer(Collection<UUID> ids, Lesezugriff zugriff, String begriff) {
                return List.of();
            }

            @Override
            public Optional<String> inhalt(UUID dokumentId, Lesezugriff zugriff, int zeichen) {
                return Optional.ofNullable(inhalt);
            }
        };
        WerkzeugDaten daten = (WerkzeugDaten) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{WerkzeugDaten.class}, (proxy, m, args) -> {
                    if ("nurLesend".equals(m.getName())) {
                        return null;
                    }
                    throw new UnsupportedOperationException(m.getName());
                });
        WerkzeugTransaktion direkt = new WerkzeugTransaktion() {
            @Override
            public <T> T neu(Supplier<T> arbeit) {
                return arbeit.get();
            }
        };
        OeffentlicheAbfragen abfragen = new OeffentlicheAbfragen(null, null, dokumente, daten, direkt, 0.15);
        OeffentlicherKontext kontext = new OeffentlicherKontext(new MandantCode("urinet"), new Lesezugriff("webseite",
                Zugriffsstufe.OEFFENTLICH, Zugriffsstufe.OEFFENTLICH, Optional.empty()));

        return abfragen.zeigen(kontext, id);
    }

    private static Hybridtreffer treffer(String belegnummer, Double relevanz) {
        return new Hybridtreffer(dokument(belegnummer), null, relevanz);
    }

    private static Suchtreffer dokument(String belegnummer) {
        return dokument(UUID.randomUUID(), belegnummer, List.of());
    }

    private static Suchtreffer dokument(UUID id, String belegnummer, List<AuszugTeil> auszug) {
        return new Suchtreffer(id, null, null, null, Instant.EPOCH, null,
                null, List.of(), null, null, null, belegnummer, null, null, null, auszug, null);
    }
}
