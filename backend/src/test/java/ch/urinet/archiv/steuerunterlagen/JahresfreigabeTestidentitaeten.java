package ch.urinet.archiv.steuerunterlagen;

import ch.urinet.archiv.benutzer.adapter.out.stub.IdentitaetsDienstStub;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.gemeinsam.Testanmeldung;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import io.cucumber.java.Before;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Stellt im Stub die expliziten Test-Realm-Benutzer für Jahresfreigaben bereit. */
@ApplicationScoped
public class JahresfreigabeTestidentitaeten {

    private static final ConcurrentMap<String, String> SUBS = new ConcurrentHashMap<>();

    @Inject
    IdentitaetsDienst identitaet;

    @Before("@infra-jahresfreigabe-testidentitaeten")
    public void testbenutzerBereitstellen() {
        if (!(identitaet instanceof IdentitaetsDienstStub stub)) {
            throw new IllegalStateException("Test-Identitätsdienst ist nicht verfügbar");
        }
        benutzerSetzen(stub, "urinet", "treuhaender-urinet", Rolle.TREUHAENDER);
        benutzerSetzen(stub, "vhf-gsk", "treuhaender-vhf-gsk", Rolle.TREUHAENDER);
    }

    @Before("@infra-jahresfreigabe-zielpruefung")
    public void weitereTestbenutzerBereitstellen() {
        if (!(identitaet instanceof IdentitaetsDienstStub stub)) {
            throw new IllegalStateException("Test-Identitätsdienst ist nicht verfügbar");
        }
        benutzerSetzen(stub, "urinet", "mitarbeiter-urinet", Rolle.MITARBEITER);
        benutzerSetzen(stub, "vhf-gsk", "inhaber-vhf-gsk", Rolle.INHABER);
    }

    private static void benutzerSetzen(IdentitaetsDienstStub stub, String mandant, String benutzername,
                                       Rolle... rollen) {
        String id = SUBS.computeIfAbsent(benutzername, Testanmeldung::sub);
        stub.testBenutzerSetzen(mandant, new IdentitaetsDienst.Benutzer(id, benutzername,
                benutzername + "@example.invalid", benutzername, "Test", true, Set.of(rollen), Set.of(),
                false, false));
    }
}
