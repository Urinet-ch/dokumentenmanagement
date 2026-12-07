package ch.urinet.archiv.steuerunterlagen;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.cucumber.java.Before;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Set;

/** Stellt im Stub die expliziten Test-Realm-Benutzer für Jahresfreigaben bereit. */
@ApplicationScoped
public class JahresfreigabeTestidentitaeten {

    @Inject
    IdentitaetsDienst identitaet;

    @Before("@spec-02 or @spec-11")
    public void testbenutzerBereitstellen() {
        if (!(identitaet instanceof IdentitaetsDienstStub stub)) {
            throw new IllegalStateException("Test-Identitätsdienst ist nicht verfügbar");
        }
        benutzerSetzen(stub, "urinet", "inhaber-urinet", Rolle.INHABER);
        benutzerSetzen(stub, "urinet", "treuhaender-urinet", Rolle.TREUHAENDER);
        benutzerSetzen(stub, "urinet", "mitarbeiter-urinet", Rolle.MITARBEITER);
        benutzerSetzen(stub, "urinet", "mitarbeiter-treuhaender-urinet",
                Rolle.MITARBEITER, Rolle.TREUHAENDER);
        benutzerSetzen(stub, "vhf-gsk", "inhaber-vhf-gsk", Rolle.INHABER);
        benutzerSetzen(stub, "steuer-privat", "inhaber-steuer-privat", Rolle.INHABER);
        benutzerSetzen(stub, "vhf-gsk", "geschaeftsstelle-vhf-gsk", Rolle.GESCHAEFTSSTELLE);
    }

    private static void benutzerSetzen(IdentitaetsDienstStub stub, String mandant, String benutzername,
                                       Rolle... rollen) {
        String id = Testanmeldung.sub(benutzername);
        stub.testBenutzerSetzen(mandant, new IdentitaetsDienst.Benutzer(id, benutzername,
                benutzername + "@example.invalid", benutzername, "Test", true, Set.of(rollen), Set.of(),
                false, false));
    }
}
