package ch.urinet.archiv.startseite.domain;

import ch.urinet.archiv.export.application.Exportrecht;
import ch.urinet.archiv.ki.application.chat.WerkzeugAuswahl;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rechtematrix;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import ch.urinet.archiv.startseite.adapter.in.rest.StartseiteResource.StartseitenElementId;
import ch.urinet.archiv.startseite.application.StandardFavoriten;
import ch.urinet.archiv.vollstaendigkeit.application.VollstaendigkeitRecht;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StartseitenElementTest {
    private static final LocalDate BESTAND_EINGEFUEHRT = LocalDate.of(2026, 12, 6);
    private static final Set<StartseitenElement> BESTANDSELEMENTE = Set.of(
            StartseitenElement.EINGANGSKORB, StartseitenElement.ERFASSEN, StartseitenElement.SUCHE,
            StartseitenElement.CHAT, StartseitenElement.TRENNBLAETTER, StartseitenElement.STAPEL,
            StartseitenElement.KONTAKTE, StartseitenElement.WISSEN, StartseitenElement.WISSEN_ENTWUERFE,
            StartseitenElement.IMPORTE, StartseitenElement.STEUER, StartseitenElement.VOLLSTAENDIGKEIT,
            StartseitenElement.JAHRESEXPORT, StartseitenElement.VERWALTUNG_EINSTELLUNGEN,
            StartseitenElement.VERWALTUNG_BENUTZER, StartseitenElement.VERWALTUNG_DOKUMENTARTEN,
            StartseitenElement.VERWALTUNG_PROTOKOLL, StartseitenElement.CHAT_AUSWERTUNG,
            StartseitenElement.VERWALTUNG_API_TOKENS, StartseitenElement.QUELLEN);

    @Test
    void dtoUndOpenApiEntsprechenDemDomainKatalog() {
        List<String> ids = Arrays.stream(StartseitenElement.values()).map(StartseitenElement::id).toList();
        assertThat(Arrays.stream(StartseitenElementId.values()).map(StartseitenElementId::id).toList())
                .containsExactlyElementsOf(ids);
        assertThat(StartseitenElementId.class.getAnnotation(Schema.class).enumeration())
                .containsExactlyElementsOf(ids);
    }

    @Test
    void katalogIdsSindStabilEindeutigUndInMenueReihenfolge() {
        assertThat(StartseitenElement.katalog()).extracting(StartseitenElement::id).containsExactly(
                "eingangskorb", "erfassen", "suche", "chat", "trennblaetter", "stapel", "kontakte", "wissen",
                "wissen-entwuerfe", "importe", "steuer", "vollstaendigkeit", "jahresexport",
                "verwaltung-einstellungen", "verwaltung-benutzer", "verwaltung-dokumentarten",
                "verwaltung-protokoll", "chat-auswertung", "verwaltung-api-tokens", "quellen");
        assertThat(StartseitenElement.katalog()).extracting(StartseitenElement::id).doesNotHaveDuplicates();
    }

    @Test
    void bestandselementeBehaltenIhrDatumUndNeueElementeBrauchenEinSpaeteresDatum() {
        for (StartseitenElement element : StartseitenElement.values()) {
            if (BESTANDSELEMENTE.contains(element)) {
                assertThat(element.eingefuehrt()).as(element.id()).isEqualTo(BESTAND_EINGEFUEHRT);
            } else {
                assertThat(element.eingefuehrt()).as(element.id()).isAfter(BESTAND_EINGEFUEHRT);
            }
        }
    }

    @Test
    void standardFavoritenSindJeRolleZulaessig() {
        for (Rolle rolle : Rolle.values()) {
            for (StartseitenElement element : StandardFavoriten.fuer(rolle)) {
                boolean erlaubt = switch (element) {
                    case JAHRESEXPORT -> Exportrecht.erlaubt(rolle);
                    case VOLLSTAENDIGKEIT -> VollstaendigkeitRecht.erlaubt(rolle);
                    default -> element.aktion().map(Aktion::valueOf)
                            .map(aktion -> Rechtematrix.ergebnis(rolle, aktion).zugaenglich()).orElse(false);
                };
                assertThat(erlaubt).as("%s für %s", element.id(), rolle).isTrue();
            }
        }

    }

    @Test
    void unbekannteRolleHatKeineStandardFavoriten() {
        assertThat(StandardFavoriten.fuer(null)).isEmpty();
    }

    @Test
    void vollstaendigkeitRollenStimmenMitDerBerichtsregelUeberein() {
        for (Rolle rolle : Rolle.values()) {
            assertThat(VollstaendigkeitRecht.erlaubt(rolle)).as(rolle.name())
                    .isEqualTo(WerkzeugAuswahl.vollstaendigkeitErlaubt(
                            Sichtregel.fuer(new Benutzer("test", rolle))));
        }
    }

    @Test
    void startseitenanpassungValidiertDublettenUndFavoritenreihenfolge() {
        var favorit = new Startseitenanpassung.ElementStatus(StartseitenElement.SUCHE, ElementZustand.FAVORIT, 1);
        var versteckt = new Startseitenanpassung.ElementStatus(StartseitenElement.CHAT,
                ElementZustand.AUSGEBLENDET, null);

        assertThat(new Startseitenanpassung(List.of(favorit, versteckt)).elemente()).hasSize(2);
        assertThatThrownBy(() -> new Startseitenanpassung(List.of(favorit, favorit)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Startseitenanpassung(List.of(favorit,
                new Startseitenanpassung.ElementStatus(StartseitenElement.CHAT, ElementZustand.FAVORIT, 3))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Startseitenanpassung(List.of(
                new Startseitenanpassung.ElementStatus(StartseitenElement.CHAT, ElementZustand.AUSGEBLENDET, 1))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void startseitenanpassungBegrenztDieAnzahlVorDerDublettenpruefung() {
        List<Startseitenanpassung.ElementStatus> elemente = new java.util.ArrayList<>(
                StartseitenElement.katalog().stream()
                        .map(element -> new Startseitenanpassung.ElementStatus(
                                element, ElementZustand.AUSGEBLENDET, null))
                        .toList());
        assertThat(new Startseitenanpassung(elemente).elemente()).hasSize(20);

        elemente.add(new Startseitenanpassung.ElementStatus(
                StartseitenElement.EINGANGSKORB, ElementZustand.FAVORIT, 1));

        assertThat(elemente).hasSize(21);
        assertThatThrownBy(() -> new Startseitenanpassung(elemente))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Zu viele Startseitenelemente");
    }
}
