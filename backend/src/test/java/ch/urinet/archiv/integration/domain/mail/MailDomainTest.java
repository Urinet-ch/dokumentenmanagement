package ch.urinet.archiv.integration.domain.mail;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Zulassungsliste, Hinweis und Postfach des Mail-Eingangs (Spec 02, Req 1.1, 1.2, 1.4). */
class MailDomainTest {

    @Test
    void betreffOrdnetDasErsteWortNachAntwortUndWeiterleitungsPraefixenZu() {
        assertThat(BetreffZuordnung.mandant("muster-mandant")).contains("muster-mandant");
        assertThat(BetreffZuordnung.mandant("  Re: AW: fWd: FW: wg: URIneT: Rechnung")).contains("urinet");
        assertThat(BetreffZuordnung.mandant("urinet Rechnung")).contains("urinet");
        assertThat(BetreffZuordnung.mandant("urinet.andere")).isEmpty();
        assertThat(BetreffZuordnung.mandant("urinet-")).isEmpty();
        assertThat(BetreffZuordnung.mandant("Re:")).isEmpty();
        assertThat(BetreffZuordnung.mandant(null)).isEmpty();
        assertThat(BetreffZuordnung.mandant("urinet\u00a0Rechnung")).isEmpty();
        assertThat(BetreffZuordnung.mandant("urinet: Beleg \u00e4")).isEmpty();
    }

    @Test
    void vielePraefixeUndUngueltigeLangeCodesWerdenOhneRekursionGeprueft() {
        assertThat(BetreffZuordnung.mandant("Re:".repeat(5000) + "urinet")).contains("urinet");
        assertThat(BetreffZuordnung.mandant("a-".repeat(5000) + "a")).isEmpty();
        assertThat(BetreffZuordnung.mandant("a".repeat(41))).isEmpty();
        assertThat(BetreffZuordnung.mandant("a".repeat(40))).contains("a".repeat(40));
    }

    @Test
    void zulassungslisteVergleichtOhneGrossKleinUndLaesstOhneAdresseNiemandenZu() {
        Zulassungsliste liste = Zulassungsliste.aus(List.of(" Inhaber@Example.invalid ", "buero@example.invalid"));
        assertThat(liste.adressen()).containsExactlyInAnyOrder("inhaber@example.invalid", "buero@example.invalid");
        assertThat(liste.zugelassen(Optional.of("INHABER@example.INVALID"))).isTrue();
        assertThat(liste.zugelassen(Optional.of("fremd@example.invalid"))).isFalse();
        assertThat(liste.zugelassen(Optional.empty())).isFalse();
        assertThat(liste.zugelassen(Optional.of("\u0130nhaber@example.invalid"))).isFalse();
        assertThat(Zulassungsliste.aus(List.of()).zugelassen(Optional.of("inhaber@example.invalid"))).isFalse();
    }

    @Test
    void ungueltigeAdresseNenntNurIhreNummer() {
        assertThatThrownBy(() -> Zulassungsliste.aus(List.of("a@example.invalid", "Name <b@example.invalid>")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Ungültige Absenderadresse Nr. 2");
        assertThatThrownBy(() -> Zulassungsliste.aus(List.of("\u0130nhaber@example.invalid")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void zulassungVerlangtVollstaendigeAdressenOhnePlatzhalter() {
        for (String adresse : List.of("example.invalid", "*@example.invalid", "?@example.invalid", "a@*.invalid",
                "a..b@example.invalid", "a@example..invalid", "a@-example.invalid", "a@example.invalid-",
                "a b@example.invalid", "ä@example.invalid", "a".repeat(65) + "@example.invalid",
                "a".repeat(64) + "@" + ("b".repeat(63) + ".").repeat(3) + "c")) {
            assertThatThrownBy(() -> Zulassungsliste.vollstaendigeAdresse(adresse))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> Zulassungsliste.vollstaendigeAdresse(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(Zulassungsliste.vollstaendigeAdresse(" A+B@Example.invalid "))
                .isEqualTo("a+b@example.invalid");
        String grenze = "a".repeat(60) + "@" + ("b".repeat(63) + ".").repeat(3) + "c";
        assertThat(Zulassungsliste.vollstaendigeAdresse(grenze)).isEqualTo(grenze);
        assertThatThrownBy(() -> Zulassungsliste.vollstaendigeAdresse("a" + grenze))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void hinweisNenntAbsenderDatumUndBetreffOhneSteuerzeichenUndHoechstens1000Zeichen() {
        Instant datum = Instant.parse("2026-11-13T09:15:00Z");
        assertThat(MailHinweis.text(Optional.of("inhaber@example.invalid"), Optional.of("Rechnung\r\n\tNovember‮"),
                Optional.of(datum)))
                .isEqualTo("E-Mail; Von: inhaber@example.invalid; Datum: 13.11.2026 10:15; Betreff: Rechnung November");
        assertThat(MailHinweis.text(Optional.empty(), Optional.empty(), Optional.empty())).isEqualTo("E-Mail");
        String lang = MailHinweis.text(Optional.of("a@example.invalid"), Optional.of("x".repeat(5000)), Optional.empty());
        assertThat(lang.codePointCount(0, lang.length())).isEqualTo(MailHinweis.MAX_ZEICHEN);
        assertThat(lang).endsWith("x…");
    }

    @Test
    void postfachPrueftHostPortUndBenutzer() {
        assertThat(new Postfach("imap.example.invalid", Postfach.STANDARD_PORT, "archiv@example.invalid").port())
                .isEqualTo(993);
        assertThatThrownBy(() -> new Postfach("imap example", 993, "a")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Postfach("imap.example.invalid", 0, "a"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Postfach("imap.example.invalid", 993, "a b"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
