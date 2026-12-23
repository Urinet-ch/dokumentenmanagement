package ch.urinet.archiv.integration.adapter.in.kommando;

import ch.urinet.archiv.integration.application.mail.MailEinrichten;
import ch.urinet.archiv.integration.application.mail.MailKonfigurationPort;
import ch.urinet.archiv.integration.application.mail.SammelpostfachEinrichten;
import ch.urinet.archiv.integration.application.mail.SammelpostfachRegister;
import ch.urinet.archiv.mandant.application.MandantRegister;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.Benutzerangaben;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class MailKommandoTransaktion {
    private final MailEinrichten einrichten;
    private final SammelpostfachEinrichten sammelpostfach;
    private final MailKonfigurationPort konfiguration;
    private final SammelpostfachRegister sammelregister;
    private final MandantRegister mandanten;
    private final ZugriffProtokoll protokoll;

    public MailKommandoTransaktion(MailEinrichten einrichten, SammelpostfachEinrichten sammelpostfach,
                                   MailKonfigurationPort konfiguration, SammelpostfachRegister sammelregister,
                                   MandantRegister mandanten, ZugriffProtokoll protokoll) {
        this.einrichten = einrichten;
        this.sammelpostfach = sammelpostfach;
        this.konfiguration = konfiguration;
        this.sammelregister = sammelregister;
        this.mandanten = mandanten;
        this.protokoll = protokoll;
    }

    @Transactional
    public void einrichten(String code, String host, int port, String benutzer, String passwort,
                           List<String> absender) {
        einrichten.einrichten(code, host, port, benutzer, passwort, absender);
        schreiben(new MandantCode(code), "mail.postfach;mail.absender;mail.geheimnis: geändert");
    }

    @Transactional
    public boolean abschalten(String code) {
        MandantCode mandant = new MandantCode(code);
        boolean vorher = konfiguration.laden(mandant).map(MailKonfigurationPort.Einstellung::aktiv).orElse(false);
        boolean vorhanden = einrichten.abschalten(code);
        if (vorher && vorhanden) {
            schreiben(mandant, "mail.aktiv: true -> false");
        }
        return vorhanden;
    }

    @Transactional
    public void sammelpostfachEinrichten(String host, int port, String benutzer, String passwort) {
        sammelpostfach.einrichten(host, port, benutzer, passwort);
        globalSchreiben("sammelpostfach.postfach;sammelpostfach.geheimnis: geändert");
    }

    @Transactional
    public boolean sammelpostfachAbschalten() {
        boolean vorher = sammelregister.laden().map(SammelpostfachRegister.Einstellung::aktiv).orElse(false);
        boolean vorhanden = sammelpostfach.abschalten();
        if (vorher && vorhanden) {
            globalSchreiben("sammelpostfach.aktiv: true -> false");
        }
        return vorhanden;
    }

    private void globalSchreiben(String grund) {
        mandanten.aktive().forEach(m -> schreiben(m.code(), grund));
    }

    private void schreiben(MandantCode mandant, String grund) {
        protokoll.schreiben(mandant, new ZugriffEintrag(Optional.of(Benutzerangaben.SYSTEM_KOMMANDO),
                Optional.empty(), ProtokollAktion.KONFIGURATION_AENDERN, Optional.empty(), Optional.empty(),
                new ProtokollDetails(grund, null, null)));
    }
}
