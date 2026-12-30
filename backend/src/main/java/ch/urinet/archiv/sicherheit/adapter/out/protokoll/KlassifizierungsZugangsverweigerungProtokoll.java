package ch.urinet.archiv.sicherheit.adapter.out.protokoll;

import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.ProtokollFehlerMelder;
import ch.urinet.archiv.protokoll.domain.IpAdresse;
import ch.urinet.archiv.protokoll.domain.ProtokollAktion;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.protokoll.domain.ZugriffEintrag;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsprotokollGrenze;
import ch.urinet.archiv.sicherheit.application.KlassifizierungsZugangsverweigerung;
import ch.urinet.archiv.sicherheit.domain.ApiToken;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Schreibt begrenzte Verweigerungen verifizierter Klassifizierungstokens in das Mandantenprotokoll. */
@ApplicationScoped
public class KlassifizierungsZugangsverweigerungProtokoll implements KlassifizierungsZugangsverweigerung {

    private static final Pattern PRINCIPAL = Pattern.compile("^token:([a-z0-9]{12})$");
    static final String METRIK_UNTERDRUECKT = "archiv.klassifizierung.zugangsprotokoll.unterdrueckt";

    private final ZugriffProtokoll protokoll;
    private final ProtokollFehlerMelder protokollFehler;
    private final KlassifizierungsZugangsprotokollGrenze grenze;
    private final Counter unterdrueckt;

    public KlassifizierungsZugangsverweigerungProtokoll(ZugriffProtokoll protokoll,
                                                        ProtokollFehlerMelder protokollFehler,
                                                        KlassifizierungsZugangsprotokollGrenze grenze,
                                                        MeterRegistry registry) {
        this.protokoll = protokoll;
        this.protokollFehler = protokollFehler;
        this.grenze = grenze;
        unterdrueckt = Counter.builder(METRIK_UNTERDRUECKT).register(registry);
    }

    @Override
    public void verweigert(Optional<String> tokenPrincipal, Optional<String> mandant, Pfadklasse pfadklasse,
                           Grund grund, Optional<String> quellAdresse) {
        if (tokenPrincipal.isEmpty() || mandant.isEmpty()) {
            return;
        }
        Matcher treffer = PRINCIPAL.matcher(tokenPrincipal.get());
        if (!treffer.matches()) {
            return;
        }
        String tokenId = treffer.group(1);
        if (!grenze.darfProtokollieren(tokenId)) {
            unterdrueckt.increment();
            return;
        }
        ProtokollDetails details = new ProtokollDetails("LOKALE_KLASSIFIZIERUNG", null, grund.name())
                .mitKanal("KLASSIFIZIERUNG_" + pfadklasse.name());
        ZugriffEintrag eintrag = new ZugriffEintrag(Optional.of(ApiToken.principal(tokenId)), Optional.empty(),
                ProtokollAktion.VERWEIGERT, Optional.empty(),
                quellAdresse.flatMap(IpAdresse::aus).map(IpAdresse::gekuerzt), details);
        UUID fehlerId = UUID.randomUUID();
        try {
            protokoll.schreibenVerweigerung(new MandantCode(mandant.orElseThrow()), eintrag);
        } catch (RuntimeException e) {
            protokollFehler.nichtProtokolliert(fehlerId, eintrag.benutzer(), Optional.empty(),
                    Optional.of(ProtokollAktion.VERWEIGERT.name()), e);
        }
    }
}
