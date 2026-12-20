package ch.urinet.archiv.integration.application.mail;

import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.List;

public interface MailAbsenderRegister {
    List<String> lesen(MandantCode mandant);

    void sperren(MandantCode mandant);

    boolean hinzufuegen(MandantCode mandant, String adresse);

    void entfernen(MandantCode mandant, String adresse);
}
