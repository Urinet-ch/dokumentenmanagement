package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.KiStand;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.ki.application.SteuerVorschlagAblage;
import ch.urinet.archiv.ki.domain.SteuerVorschlag;
import ch.urinet.archiv.ki.domain.Vorschlag;
import ch.urinet.archiv.kontakt.application.PartnerAbgleich;
import ch.urinet.archiv.kontakt.domain.AbgleichErgebnis;
import ch.urinet.archiv.kontakt.domain.PartnerAngaben;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class KiVorschlagSpeichernTest {

    private final List<String> schritte = new ArrayList<>();

    @Test
    void normalisiertSuchbareFelderImVorschlag() {
        Vorschlag vorschlag = new Vorschlag("QUITTUNG", "Tu\u0308r", null, "Mu\u0308ller", null, null, null,
                null, null, null, null, null, null, "INTERN", List.of("Gru\u0308n"), Map.of(), false, null);

        Map<String, Object> werte = KiVorschlagSpeichern.werte(vorschlag);

        assertThat(werte.get("titel")).isEqualTo("Tür");
        assertThat(werte.get("partnerName")).isEqualTo("Müller");
        assertThat(werte.get("tags")).isEqualTo(List.of("Grün"));
    }

    @Test
    void speichertDieHerkunftDesOnlineVorschlagsGetrenntVonFeldherkuenften() {
        Vorschlag vorschlag = new Vorschlag("QUITTUNG", null, null, null, null, null, null, null, null, null,
                null, null, null, "INTERN", List.of(), Map.of(), false, null);

        Map<String, Object> werte = KiVorschlagSpeichern.werte(vorschlag, Optional.empty(), true);

        assertThat(werte.get("vorschlagHerkunft")).isEqualTo("ONLINE");
        assertThat(werte.get("herkunft")).isEqualTo(Map.of());
    }

    @Test
    @Tag("req-18.14")
    void onlineVorschlagVerwirftOffeneKiMarkierungenVorDenNeuen() {
        assertThat(speichern().vorschlagSpeichern(auftrag(), stand(), 3, vorschlag(), Optional.empty(), true))
                .isTrue();

        assertThat(schritte).containsExactly("onlineVorschlagErsetzen", "kiVorschlaegeVerwerfen",
                "vorschlaegeSpeichern");
    }

    @Test
    @Tag("req-18.14")
    void ersterVorschlagVerwirftKeineMarkierungen() {
        assertThat(speichern().vorschlagSpeichern(auftrag(), stand(), 3, vorschlag(), Optional.empty(), false))
                .isTrue();

        assertThat(schritte).containsExactly("vorschlagSpeichern", "vorschlaegeSpeichern");
    }

    private KiVorschlagSpeichern speichern() {
        DokumentVerarbeitungPort dokumente = proxy(DokumentVerarbeitungPort.class, true);
        SteuerVorschlagAblage ablage = proxy(SteuerVorschlagAblage.class, null);
        AuftragService auftraege = new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) {
            }

            @Override
            public boolean hatHandler(AuftragTyp typ) {
                return false;
            }
        };
        PartnerAbgleich abgleich = new PartnerAbgleich(null, new BigDecimal("0.5")) {
            @Override
            public AbgleichErgebnis abgleichen(PartnerAngaben angaben) {
                return new AbgleichErgebnis.NeuerPartner();
            }
        };
        return new KiVorschlagSpeichern(dokumente, auftraege, abgleich, null, ablage, null, null, null, null);
    }

    @SuppressWarnings("unchecked")
    private <T> T proxy(Class<T> typ, Object rueckgabe) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[]{typ}, (p, methode, argumente) -> {
            schritte.add(methode.getName());
            if (methode.getName().equals("vorschlaegeSpeichern")) {
                return List.of();
            }
            if (methode.getName().equals("kiVorschlaegeVerwerfen")) {
                return 1;
            }
            return rueckgabe;
        });
    }

    private static Auftrag auftrag() {
        return new Auftrag(1, new MandantCode("urinet"), VerarbeitungSpeichern.KI_VORSCHLAG,
                new Nutzlast(Map.of()), 1);
    }

    private static KiStand stand() {
        return new KiStand(UUID.randomUUID(), DokumentStatus.EINGANGSKORB, false, 3, false, true, "Text",
                Instant.now(), Optional.empty(), "application/pdf");
    }

    private static Vorschlag vorschlag() {
        return new Vorschlag("QUITTUNG", null, null, null, null, null, null, null, null, null, null, null, null,
                "INTERN", List.of(), Map.of(), false, null, Map.of(), Map.of(), Map.of(), List.of(),
                List.of(new SteuerVorschlag("2026", "P_A", new BigDecimal("12.34"), BigDecimal.ONE, BigDecimal.ONE,
                        BigDecimal.ONE, false, "CHF")));
    }
}
