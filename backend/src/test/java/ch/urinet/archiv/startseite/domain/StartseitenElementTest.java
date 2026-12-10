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

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StartseitenElementTest {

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
