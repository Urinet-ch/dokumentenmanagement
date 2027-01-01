package ch.urinet.archiv.benutzer.adapter.out.stub;

import ch.urinet.archiv.benutzer.application.AbgleichIdentitaet;
import ch.urinet.archiv.benutzer.application.IdentitaetsDienst;
import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Typed;
import io.quarkus.arc.profile.UnlessBuildProfile;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Speicherbasierter Identitätsdienst für Entwicklung und Tests, ohne tatsächlichen Mailversand. */
@ApplicationScoped
@UnlessBuildProfile("prod")
@Typed({IdentitaetsDienst.class, AbgleichIdentitaet.class})
public class IdentitaetsDienstStub implements IdentitaetsDienst, AbgleichIdentitaet {
    private final Map<String, Eintrag> benutzer = new HashMap<>();

    @Override
    public synchronized java.util.List<Benutzer> benutzerSuchen(String mandant, String suche, int seite, int groesse) {
        Objects.requireNonNull(mandant);
        int start = IdentitaetsDienst.seitenanfang(suche, seite, groesse);
        var treffer = new ArrayList<Benutzer>();
        benutzer.values().stream().filter(e -> e.mandant.equals(mandant))
                .map(e -> e.wert)
                .filter(b -> IdentitaetsDienst.passtSuche(suche, b.benutzername(), b.email(), b.vorname(), b.nachname()))
                .sorted(Comparator.comparing(Benutzer::benutzername))
                .forEach(treffer::add);
        if (start >= treffer.size()) {
            return java.util.List.of();
        }
        return java.util.List.copyOf(treffer.subList(start, (int) Math.min((long) start + groesse, treffer.size())));
    }

    @Override
    public synchronized Benutzer benutzerLesen(String mandant, String id) {
        return finden(mandant, id).wert;
    }

    @Override
    public synchronized Zielzustand zielzustandLesen(String mandant, String id) {
        Eintrag eintrag = benutzer.get(id);
        if (eintrag == null) {
            return Zielzustand.NICHT_VORHANDEN;
        }
        return eintrag.mandant.equals(mandant) ? Zielzustand.VORHANDEN : Zielzustand.ANDERER_MANDANT;
    }

    /** Setzt einen bekannten Benutzer für Testfälle mit Identitäten aus dem Test-Realm. */
    public synchronized void testBenutzerSetzen(String mandant, Benutzer benutzer) {
        Objects.requireNonNull(mandant);
        Objects.requireNonNull(benutzer);
        Eintrag vorhanden = this.benutzer.get(benutzer.id());
        if (vorhanden != null && !vorhanden.mandant.equals(mandant)) {
            throw new IllegalArgumentException("Benutzer ist bereits einem anderen Mandanten zugeordnet");
        }
        this.benutzer.put(benutzer.id(), new Eintrag(mandant, benutzer));
    }

    @Override
    public synchronized java.util.List<RealmBenutzer> seite(int seite) {
        int start = IdentitaetsDienst.seitenanfang(null, seite, MAX_SEITENGROESSE);
        var treffer = benutzer.values().stream()
                .sorted(Comparator.comparing(e -> e.wert.id()))
                .map(e -> new RealmBenutzer(UUID.fromString(e.wert.id()),
                        java.util.List.of(e.mandant), e.wert.rollen()))
                .toList();
        if (start >= treffer.size()) {
            return java.util.List.of();
        }
        return java.util.List.copyOf(treffer.subList(start, (int) Math.min((long) start + MAX_SEITENGROESSE,
                treffer.size())));
    }

    @Override
    public synchronized String anlegen(String mandant, Neuanlage neu, Rolle rolle) {
        Objects.requireNonNull(mandant);
        Objects.requireNonNull(neu);
        Objects.requireNonNull(rolle);
        return anlegenIntern(mandant, neu, Set.of(rolle));
    }

    @Override
    public synchronized String anlegenOhneRolle(String mandant, Neuanlage neu) {
        Objects.requireNonNull(mandant);
        Objects.requireNonNull(neu);
        return anlegenIntern(mandant, neu, Set.of());
    }

    private String anlegenIntern(String mandant, Neuanlage neu, Set<Rolle> rollen) {
        String email = neu.email().strip();
        boolean vorhanden = benutzer.values().stream().map(e -> e.wert)
                .anyMatch(b -> b.benutzername().equalsIgnoreCase(neu.benutzername())
                        || b.email() != null && b.email().strip().equalsIgnoreCase(email));
        if (vorhanden) {
            throw new KonfliktException();
        }
        String id = UUID.randomUUID().toString();
        Benutzer wert = new Benutzer(id, neu.benutzername(), email, neu.vorname(), neu.nachname(), true,
                rollen, Set.of(ErforderlicheAktion.VERIFY_EMAIL, ErforderlicheAktion.UPDATE_PASSWORD,
                ErforderlicheAktion.CONFIGURE_TOTP), false, false);
        benutzer.put(id, new Eintrag(mandant, wert));
        return id;
    }

    @Override
    public synchronized void aktualisieren(String mandant, String id, Aenderung aenderung) {
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        String email = aenderung.email() == null ? null : aenderung.email().strip();
        if (email != null && benutzer.values().stream()
                .filter(andere -> !andere.wert.id().equals(id))
                .map(andere -> andere.wert.email())
                .anyMatch(vorhanden -> vorhanden != null && vorhanden.strip().equalsIgnoreCase(email))) {
            throw new KonfliktException();
        }
        e.wert = new Benutzer(id, b.benutzername(), email == null ? b.email() : email,
                aenderung.vorname() == null ? b.vorname() : aenderung.vorname(),
                aenderung.nachname() == null ? b.nachname() : aenderung.nachname(), b.aktiv(), b.rollen(),
                b.aktionen(), b.totp(), b.google(), b.passkeys());
    }

    @Override
    public synchronized void rolleSetzen(String mandant, String id, Rolle rolle) {
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        e.wert = kopie(b, b.aktiv(), Set.of(Objects.requireNonNull(rolle)), b.aktionen(), b.totp(), b.google());
    }

    @Override
    public synchronized void aktivieren(String mandant, String id, boolean aktiv) {
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        e.wert = kopie(b, aktiv, b.rollen(), b.aktionen(), b.totp(), b.google());
    }

    @Override
    public synchronized void aktionenHinzufuegen(String mandant, String id, Set<ErforderlicheAktion> aktionen) {
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        var alle = new java.util.HashSet<>(b.aktionen());
        alle.addAll(Objects.requireNonNull(aktionen));
        e.wert = kopie(b, b.aktiv(), b.rollen(), alle, b.totp(), b.google());
    }

    @Override
    public synchronized void einladen(String mandant, String id, Set<ErforderlicheAktion> aktionen, Duration gueltigkeit) {
        if (gueltigkeit.isZero() || gueltigkeit.isNegative() || gueltigkeit.compareTo(Duration.ofDays(7)) > 0) {
            throw new IllegalArgumentException("Ungültige Gültigkeit");
        }
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        e.wert = kopie(b, b.aktiv(), b.rollen(), aktionen, b.totp(), b.google());
        e.einladungen++;
    }

    @Override
    public synchronized Zugangserneuerung zugangErneuern(String mandant, String id, Set<ErforderlicheAktion> aktionen,
                                                          Duration gueltigkeit) {
        try {
            aktivieren(mandant, id, false);
            sitzungenBeenden(mandant, id);
            googleLoesen(mandant, id);
            otpEntfernen(mandant, id);
            int entferntePasskeys = passkeysEntfernen(mandant, id);
            aktionenHinzufuegen(mandant, id, aktionen);
            aktivieren(mandant, id, true);
            Instant einladungSeit = Instant.now();
            einladen(mandant, id, aktionen, gueltigkeit);
            return new Zugangserneuerung(entferntePasskeys, einladungSeit);
        } catch (RuntimeException fehler) {
            try {
                aktivieren(mandant, id, false);
            } catch (RuntimeException sperrfehler) {
                fehler.addSuppressed(sperrfehler);
            }
            throw fehler;
        }
    }

    @Override
    public synchronized void sitzungenBeenden(String mandant, String id) {
        finden(mandant, id).sitzungenVersion++;
    }

    @Override
    public synchronized void otpEntfernen(String mandant, String id) {
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        e.wert = kopie(b, b.aktiv(), b.rollen(), b.aktionen(), false, b.google());
    }

    @Override
    public synchronized int passkeysEntfernen(String mandant, String id) {
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        e.wert = new Benutzer(b.id(), b.benutzername(), b.email(), b.vorname(), b.nachname(), b.aktiv(), b.rollen(),
                b.aktionen(), b.totp(), b.google(), 0);
        return b.passkeys();
    }

    /** Nur für Entwicklung und Tests: setzt die Zahl der eingerichteten Passkeys. */
    public synchronized void passkeysSetzen(String mandant, String id, int anzahl) {
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        e.wert = new Benutzer(b.id(), b.benutzername(), b.email(), b.vorname(), b.nachname(), b.aktiv(), b.rollen(),
                b.aktionen(), b.totp(), b.google(), anzahl);
    }

    @Override
    public synchronized void sperreAufheben(String mandant, String id) {
        finden(mandant, id);
    }

    @Override
    public synchronized boolean anmeldungGesperrt(String mandant, String id) {
        finden(mandant, id);
        return false;
    }

    @Override
    public synchronized void googleLoesen(String mandant, String id) {
        Eintrag e = finden(mandant, id);
        Benutzer b = e.wert;
        e.wert = kopie(b, b.aktiv(), b.rollen(), b.aktionen(), b.totp(), false);
    }

    @Override
    public synchronized void loeschen(String mandant, String id) {
        finden(mandant, id);
        benutzer.remove(id);
    }

    @Override
    public synchronized void anlageRueckgaengig(String mandant, String id) {
        loeschen(mandant, id);
    }

    @Override
    public synchronized long benutzerZaehlen(String mandant) {
        Objects.requireNonNull(mandant);
        return benutzer.values().stream().filter(e -> e.mandant.equals(mandant)).count();
    }

    @Override
    public synchronized long inhaberZaehlen(String mandant) {
        return benutzer.values().stream().filter(e -> e.mandant.equals(mandant))
                .map(e -> e.wert)
                .filter(b -> b.aktiv() && b.aktionen().isEmpty() && b.rollen().contains(Rolle.INHABER))
                .count();
    }

    @Override
    public void verbindungPruefen() {
        // Der Stub besitzt keine externe Verbindung.
    }

    private Eintrag finden(String mandant, String id) {
        Eintrag e = benutzer.get(id);
        if (e == null || !e.mandant.equals(mandant)) {
            throw new FachFehler(Fehlercode.NICHT_GEFUNDEN);
        }
        return e;
    }

    private static Benutzer kopie(Benutzer b, boolean aktiv, Set<Rolle> rollen, Set<ErforderlicheAktion> aktionen,
                                  boolean totp, boolean google) {
        return new Benutzer(b.id(), b.benutzername(), b.email(), b.vorname(), b.nachname(), aktiv, rollen, aktionen,
                totp, google, b.passkeys());
    }

    private static final class Eintrag {
        private final String mandant;
        private Benutzer wert;
        private int einladungen;
        private int sitzungenVersion;

        private Eintrag(String mandant, Benutzer wert) {
            this.mandant = mandant;
            this.wert = wert;
        }
    }
}
