package ch.urinet.archiv.integration.adapter.out.json;

import ch.urinet.archiv.integration.application.mail.GmailLabelKonfiguration;
import ch.urinet.archiv.integration.application.mail.GmailLabelKonfigurationLeser;
import ch.urinet.archiv.integration.domain.mail.Postfach;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Liest die JSON-Konfiguration einer Gmail-Quelle für den Anwendungsfall. */
@ApplicationScoped
public class JsonGmailLabelKonfigurationLeser implements GmailLabelKonfigurationLeser {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> FELDER = Set.of("host", "port", "benutzer", "label", "seit", "ohneAnhang",
            "maxJeLauf");
    private final Set<Mailserver> zulaessigeServer;

    @Inject
    public JsonGmailLabelKonfigurationLeser(
            @ConfigProperty(name = "archiv.mail.gmail.zulaessige-server") List<String> zulaessigeServer) {
        this.zulaessigeServer = zulaessigeServer.stream()
                .map(JsonGmailLabelKonfigurationLeser::mailserverAusKonfiguration)
                .collect(Collectors.toUnmodifiableSet());
        if (this.zulaessigeServer.isEmpty()) {
            throw new IllegalStateException("archiv.mail.gmail.zulaessige-server darf nicht leer sein");
        }
    }

    @Override
    public GmailLabelKonfiguration lesen(String json) {
        try {
            JsonNode objekt = JSON.readTree(json);
            if (objekt == null || !objekt.isObject()) {
                throw new IllegalArgumentException("Gmail-Konfiguration ist kein Objekt");
            }
            var namen = objekt.fieldNames();
            while (namen.hasNext()) {
                if (!FELDER.contains(namen.next())) {
                    throw new IllegalArgumentException("Unbekanntes Gmail-Konfigurationsfeld");
                }
            }
            String host = text(objekt, "host", "imap.gmail.com");
            int port = ganzzahl(objekt, "port", Postfach.STANDARD_PORT);
            String benutzer = text(objekt, "benutzer", null);
            String label = text(objekt, "label", null);
            String seit = text(objekt, "seit", null);
            boolean ohneAnhang = boolesch(objekt, "ohneAnhang", false);
            int maxJeLauf = ganzzahl(objekt, "maxJeLauf", 500);
            try {
                Postfach postfach = new Postfach(host, port, benutzer);
                if (!zulaessigeServer.contains(Mailserver.von(postfach))) {
                    throw new IllegalArgumentException("Gmail-Server nicht zugelassen");
                }
                return new GmailLabelKonfiguration(postfach, label,
                        LocalDate.parse(seit), ohneAnhang, maxJeLauf);
            } catch (DateTimeParseException | NullPointerException e) {
                throw new IllegalArgumentException("Ungültiges Startdatum der Gmail-Quelle");
            }
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Gmail-Konfiguration ist kein gültiges JSON");
        }
    }

    private static Mailserver mailserverAusKonfiguration(String wert) {
        if (wert == null) {
            throw new IllegalStateException("archiv.mail.gmail.zulaessige-server enthält einen ungültigen Eintrag");
        }
        String eintrag = wert.strip();
        int trenner = eintrag.lastIndexOf(':');
        if (trenner < 1 || trenner == eintrag.length() - 1) {
            throw new IllegalStateException("archiv.mail.gmail.zulaessige-server enthält einen ungültigen Eintrag");
        }
        try {
            Postfach postfach = new Postfach(eintrag.substring(0, trenner),
                    Integer.parseInt(eintrag.substring(trenner + 1)), "config@example.invalid");
            return Mailserver.von(postfach);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("archiv.mail.gmail.zulaessige-server enthält einen ungültigen Eintrag", e);
        }
    }

    private record Mailserver(String host, int port) {
        static Mailserver von(Postfach postfach) {
            return new Mailserver(postfach.host().toLowerCase(Locale.ROOT), postfach.port());
        }
    }

    private static String text(JsonNode objekt, String feld, String standard) {
        JsonNode wert = objekt.get(feld);
        if (wert == null) {
            return standard;
        }
        if (!wert.isTextual()) {
            throw new IllegalArgumentException("Ungültiges Gmail-Konfigurationsfeld");
        }
        return wert.textValue();
    }

    private static int ganzzahl(JsonNode objekt, String feld, int standard) {
        JsonNode wert = objekt.get(feld);
        if (wert == null) {
            return standard;
        }
        if (!wert.canConvertToInt()) {
            throw new IllegalArgumentException("Ungültiges Gmail-Konfigurationsfeld");
        }
        return wert.intValue();
    }

    private static boolean boolesch(JsonNode objekt, String feld, boolean standard) {
        JsonNode wert = objekt.get(feld);
        if (wert == null) {
            return standard;
        }
        if (!wert.isBoolean()) {
            throw new IllegalArgumentException("Ungültiges Gmail-Konfigurationsfeld");
        }
        return wert.booleanValue();
    }
}
