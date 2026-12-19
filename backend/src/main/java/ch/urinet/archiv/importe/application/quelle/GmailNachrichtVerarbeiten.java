package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.integration.application.mail.MailErfassen;
import ch.urinet.archiv.integration.application.mail.PostfachPort.Nachricht;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.mandant.domain.MandantCode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Verarbeitet eine Gmail-Nachricht samt Dokumenten, Quellenzuordnung und Quelllaufzählern atomar. */
@ApplicationScoped
public class GmailNachrichtVerarbeiten {

    private final QuellLaufZuordnung quellLaeufe;
    private final MailErfassen mailErfassen;

    public GmailNachrichtVerarbeiten(QuellLaufZuordnung quellLaeufe, MailErfassen mailErfassen) {
        this.quellLaeufe = quellLaeufe;
        this.mailErfassen = mailErfassen;
    }

    @Transactional
    public int verarbeiten(MandantCode mandant, String quelle, UUID laufId, Nachricht nachricht, boolean ohneAnhang) {
        QuellLaufZuordnung.Ziel ziel = quellLaeufe.bestimmen(quelle, laufId.toString()).orElseThrow();
        MailErfassen.GmailErgebnis ergebnis = mailErfassen.erfassenGmail(mandant, nachricht, ohneAnhang);
        ArrayList<QuellLaufZuordnung.Eintrag> zaehlbar = new ArrayList<>();
        ergebnis.dokumente().forEach(id -> zaehlbar.add(new QuellLaufZuordnung.Eintrag(
                QuellLaufZuordnung.Ergebnis.NEU, Optional.of(id))));
        for (int i = 0; i < ergebnis.dublettePruefsumme(); i++) {
            zaehlbar.add(new QuellLaufZuordnung.Eintrag(QuellLaufZuordnung.Ergebnis.DUBLETTE,
                    Optional.empty()));
        }
        for (int i = 0; i < ergebnis.fehler(); i++) {
            zaehlbar.add(new QuellLaufZuordnung.Eintrag(QuellLaufZuordnung.Ergebnis.ABGELEHNT,
                    Optional.empty()));
        }
        String messageId = MailErfassen.gmailMessageId(nachricht);
        quellLaeufe.gmailAblehnungenEintragen(ziel, messageId, ergebnis.ablehnungen());
        quellLaeufe.verbuchen(ziel, zaehlbar);
        return ergebnis.uebersprungen();
    }

    @Transactional
    public int zuGross(MandantCode mandant, String quelle, UUID laufId, String messageId) {
        return abgelehnt(mandant, quelle, laufId, messageId, Fehlercode.DATEI_ZU_GROSS);
    }

    @Transactional
    public int zerlegungAbgelehnt(MandantCode mandant, String quelle, UUID laufId, String messageId) {
        return abgelehnt(mandant, quelle, laufId, messageId, Fehlercode.DATEI_UNGUELTIG);
    }

    private int abgelehnt(MandantCode mandant, String quelle, UUID laufId, String messageId, Fehlercode grund) {
        QuellLaufZuordnung.Ziel ziel = quellLaeufe.bestimmen(quelle, laufId.toString()).orElseThrow();
        if (!mailErfassen.gmailAblehnungEintragen(mandant, messageId)) {
            return 1;
        }
        quellLaeufe.gmailAblehnungenEintragen(ziel, messageId,
                List.of(new MailErfassen.GmailAblehnung(0, grund)));
        quellLaeufe.verbuchen(ziel, List.of(new QuellLaufZuordnung.Eintrag(
                QuellLaufZuordnung.Ergebnis.ABGELEHNT, Optional.empty())));
        return 0;
    }

    @Transactional
    public MailErfassen.GmailTrockenErgebnis trockenPruefen(MandantCode mandant, Nachricht nachricht,
                                                            boolean ohneAnhang, Set<String> messageIds,
                                                            Set<String> pruefsummen) {
        return mailErfassen.gmailTrockenPruefen(mandant, nachricht, ohneAnhang, messageIds, pruefsummen);
    }

    @Transactional
    public boolean bekannt(MandantCode mandant, String messageId) {
        return mailErfassen.gmailBekannt(mandant, messageId);
    }
}
