package ch.urinet.archiv.importe.application.quelle;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.importe.domain.quelle.LaufArt;
import ch.urinet.archiv.importe.domain.quelle.QuellLauf;
import ch.urinet.archiv.importe.domain.quelle.QuellLaufStatus;
import ch.urinet.archiv.importe.domain.quelle.Quelle;
import ch.urinet.archiv.importe.domain.quelle.QuellenStatus;
import ch.urinet.archiv.importe.domain.quelle.QuellenTyp;
import ch.urinet.archiv.importe.domain.quelle.Zaehler;
import ch.urinet.archiv.integration.application.mail.GmailLabelKonfiguration;
import ch.urinet.archiv.integration.application.mail.GmailLabelKonfigurationLeser;
import ch.urinet.archiv.integration.application.mail.PostfachPort.GmailFortschritt;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.SteuerMandantenart;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import ch.urinet.archiv.protokoll.domain.ProtokollDetails;
import ch.urinet.archiv.sicherheit.application.Verschluesselung;
import ch.urinet.archiv.sicherheit.domain.Aktion;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import ch.urinet.archiv.sicherheit.domain.Rechtematrix;
import ch.urinet.archiv.sicherheit.domain.Rolle;
import ch.urinet.archiv.sicherheit.domain.Sichtregel;
import org.jboss.logging.Logger;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Quellenregister, Quellläufe und Prüfsummen-Abfrage (Spec 09, Requirement 10). Uploads zählt
 * {@link QuellLaufZuordnung}; der Trockenlauf legt nichts an, seine Zähler meldet das Werkzeug beim Abschluss (10.5).
 */
@ApplicationScoped
public class QuellenVerwaltung {

    private static final Logger LOG = Logger.getLogger(QuellenVerwaltung.class);

    /** Interne Worker-Ansicht; das Passwort wird nie an REST oder Logs ausgegeben. */
    public record GmailVerbindung(String code, GmailLabelKonfiguration konfiguration, String appPasswort,
                                  LaufArt art) {
    }

    /** Höchstens so viele Prüfsummen je Abfrage (10.6). */
    public static final int PRUEFSUMMEN_MAX = 1000;
    static final int LAEUFE_MAX = 100;
    static final int GEHEIMNIS_MAX = 1000;
    private static final Pattern SHA256 = Pattern.compile("^[0-9a-f]{64}$");

    private final QuellenRegister register;
    private final Verschluesselung verschluesselung;
    private final MandantAufloesung aufloesung;
    private final GmailLabelKonfigurationLeser gmailKonfigurationLeser;
    private final KonfigurationLesen konfiguration;
    private final QuellenAenderungsProtokoll protokoll;

    public QuellenVerwaltung(QuellenRegister register, Verschluesselung verschluesselung,
                             MandantAufloesung aufloesung, GmailLabelKonfigurationLeser gmailKonfigurationLeser,
                             KonfigurationLesen konfiguration, QuellenAenderungsProtokoll protokoll) {
        this.register = register;
        this.verschluesselung = verschluesselung;
        this.aufloesung = aufloesung;
        this.gmailKonfigurationLeser = gmailKonfigurationLeser;
        this.konfiguration = konfiguration;
        this.protokoll = protokoll;
    }

    @Transactional
    public List<Quelle> liste(Benutzer benutzer) {
        List<Quelle> quellen = register.liste();
        if (!eingeschraenkt(benutzer)) {
            return quellen;
        }
        Set<UUID> sichtbar = register.eindeutigSichtbareQuellen(Sichtregel.fuer(benutzer));
        return quellen.stream().filter(q -> sichtbar.contains(q.id())).toList();
    }

    @Transactional
    public Quelle anlegen(String code, String name, String typ, String konfiguration, String bemerkung) {
        if (!Quelle.codeGueltig(code) || !Quelle.nameGueltig(name) || !Quelle.bemerkungGueltig(bemerkung)
                || !konfigurationGueltig(konfiguration)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        QuellenTyp quellenTyp = aufzaehlung(QuellenTyp.class, typ);
        String json = konfiguration == null ? "{}" : konfiguration;
        if (quellenTyp == QuellenTyp.GMAIL_LABEL) {
            gmailKonfigurationPruefen(json);
        }
        if (!register.anlegen(UUID.randomUUID(), code, name.strip(), quellenTyp,
                json, Optional.ofNullable(bemerkung).filter(b -> !b.isBlank()))) {
            throw new FachFehler(Fehlercode.QUELLE_EXISTIERT);
        }
        Quelle angelegt = quelle(code);
        String pfad = "quellen." + angelegt.id() + ".";
        protokoll.schreiben(angelegt, List.of(
                new ProtokollDetails.Aenderung(pfad + "typ", null, angelegt.typ().name()),
                new ProtokollDetails.Aenderung(pfad + "status", null, angelegt.status().name()),
                new ProtokollDetails.Aenderung(pfad + "name", null, null, true),
                new ProtokollDetails.Aenderung(pfad + "konfiguration", null, null, true)));
        return angelegt;
    }

    @Transactional
    public Quelle aendern(String code, int version, String status, String bemerkung, String konfiguration) {
        if (!Quelle.bemerkungGueltig(bemerkung) || (konfiguration != null && !konfigurationGueltig(konfiguration))) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        QuellenStatus neuerStatus = status == null ? null : aufzaehlung(QuellenStatus.class, status);
        Quelle bestehend = register.finde(code, true).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        boolean fortschrittZuruecksetzen = false;
        boolean geheimnisZuruecksetzen = false;
        GmailLabelKonfiguration gmailVorher = null;
        GmailLabelKonfiguration gmailNachher = null;
        if (konfiguration != null && bestehend.typ() == QuellenTyp.GMAIL_LABEL) {
            GmailLabelKonfiguration nachher = gmailKonfigurationPruefen(konfiguration);
            gmailNachher = nachher;
            if (register.laufenderLauf(bestehend.id()).isPresent()) {
                throw new FachFehler(Fehlercode.QUELLE_LAEUFT);
            }
            try {
                GmailLabelKonfiguration vorher = gmailKonfigurationLeser.lesen(bestehend.konfiguration());
                gmailVorher = vorher;
                geheimnisZuruecksetzen = !nachher.postfach().equals(vorher.postfach());
                if (register.gmailFortschritt(code).isPresent()) {
                    fortschrittZuruecksetzen = nachher.seit().isBefore(vorher.seit())
                            || !nachher.postfach().equals(vorher.postfach())
                            || !nachher.label().equals(vorher.label());
                }
            } catch (IllegalArgumentException e) {
                geheimnisZuruecksetzen = true;
                fortschrittZuruecksetzen = register.gmailFortschritt(code).isPresent();
            }
        }
        Quelle aktualisiert = register.aendern(code, version, neuerStatus, bemerkung, konfiguration,
                        geheimnisZuruecksetzen)
                .orElseThrow(() -> new FachFehler(Fehlercode.VERSION_KONFLIKT));
        if (fortschrittZuruecksetzen) {
            register.gmailFortschrittLoeschen(code);
        }
        String pfad = "quellen." + bestehend.id() + ".";
        List<ProtokollDetails.Aenderung> aenderungen = new ArrayList<>();
        if (bestehend.status() != aktualisiert.status()) {
            aenderungen.add(new ProtokollDetails.Aenderung(pfad + "status", bestehend.status().name(),
                    aktualisiert.status().name()));
        }
        if (!Objects.equals(bestehend.konfiguration(), aktualisiert.konfiguration())) {
            aenderungen.add(new ProtokollDetails.Aenderung(pfad + "konfiguration", null, null, true));
        }
        if (gmailVorher != null && gmailNachher != null) {
            wert(aenderungen, pfad + "konfiguration.seit", gmailVorher.seit(), gmailNachher.seit());
            wert(aenderungen, pfad + "konfiguration.ohneAnhang", gmailVorher.ohneAnhang(),
                    gmailNachher.ohneAnhang());
            wert(aenderungen, pfad + "konfiguration.maxJeLauf", gmailVorher.maxJeLauf(), gmailNachher.maxJeLauf());
            ohneWerte(aenderungen, pfad + "konfiguration.postfach", gmailVorher.postfach(), gmailNachher.postfach());
            ohneWerte(aenderungen, pfad + "konfiguration.label", gmailVorher.label(), gmailNachher.label());
        }
        if (!bestehend.bemerkung().equals(aktualisiert.bemerkung())) {
            aenderungen.add(new ProtokollDetails.Aenderung(pfad + "bemerkung", null, null, true));
        }
        if (geheimnisZuruecksetzen && bestehend.geheimnisGesetzt()) {
            aenderungen.add(new ProtokollDetails.Aenderung(pfad + "geheimnis", null, null, true));
        }
        if (!aenderungen.isEmpty()) {
            protokoll.schreiben(aktualisiert, aenderungen);
        }
        return aktualisiert;
    }

    /** Speichert das Geheimnis (z. B. App-Passwort) nur verschlüsselt; es wird nie zurückgegeben. */
    @Transactional
    public void geheimnisSetzen(String code, String geheimnis) {
        if (geheimnis == null || geheimnis.isEmpty() || geheimnis.length() > GEHEIMNIS_MAX) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Quelle quelle = quelle(code);
        if (!verschluesselung.verfuegbar()) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        String bezug = bezug(code);
        if (quelle.typ() == QuellenTyp.GMAIL_LABEL) {
            try {
                bezug = gmailBezug(quelle, gmailKonfigurationLeser.lesen(quelle.konfiguration()));
            } catch (IllegalArgumentException e) {
                throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
            }
        }
        register.geheimnisSetzen(code, verschluesselung.verschluesseln(geheimnis.getBytes(StandardCharsets.UTF_8),
                bezug));
        Quelle aktualisiert = quelle(code);
        protokoll.schreiben(aktualisiert, List.of(new ProtokollDetails.Aenderung(
                "quellen." + quelle.id() + ".geheimnis", null, null, true)));
    }

    private static void wert(List<ProtokollDetails.Aenderung> aenderungen, String pfad, Object alt, Object neu) {
        if (!Objects.equals(alt, neu)) {
            aenderungen.add(new ProtokollDetails.Aenderung(pfad, Objects.toString(alt), Objects.toString(neu)));
        }
    }

    private static void ohneWerte(List<ProtokollDetails.Aenderung> aenderungen, String pfad, Object alt, Object neu) {
        if (!Objects.equals(alt, neu)) {
            aenderungen.add(new ProtokollDetails.Aenderung(pfad, null, null, true));
        }
    }

    /**
     * Startet einen Trocken- oder echten Lauf. Läuft schon ein Trocken- oder echter Lauf: 409 {@code QUELLE_LAEUFT};
     * ein automatischer Lauf (Uploads mit Code der Quelle) endet dabei.
     */
    @Transactional
    public QuellLauf laufStarten(String code, String art, Optional<String> benutzer) {
        LaufArt laufArt = aufzaehlung(LaufArt.class, art);
        if (laufArt == LaufArt.AUTOMATISCH) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Quelle quelle = register.finde(code, true).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        Optional<QuellLauf> laufend = register.laufenderLauf(quelle.id());
        if (laufend.isPresent()) {
            if (laufend.get().art() != LaufArt.AUTOMATISCH) {
                throw new FachFehler(Fehlercode.QUELLE_LAEUFT);
            }
            register.laufBeenden(laufend.get().id(), QuellLaufStatus.FERTIG, Optional.empty(), 0, List.of());
        }
        return register.laufAnlegen(quelle.id(), laufArt, benutzer);
    }

    @Transactional
    public QuellenTyp typ(String code) {
        return quelle(code).typ();
    }

    /**
     * Lädt Gmail-Konfiguration und Geheimnis ausschliesslich für einen laufenden echten Gmail-Quelllauf.
     * Der entschlüsselte Wert bleibt innerhalb des Workers.
     */
    @Transactional(dontRollbackOn = FachFehler.class)
    public GmailVerbindung gmailVerbindung(UUID laufId) {
        QuellLauf lauf = register.lauf(laufId, true)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (lauf.status() != QuellLaufStatus.LAEUFT || lauf.art() == LaufArt.AUTOMATISCH) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        Quelle quelle = register.finde(lauf.quelleCode(), true)
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (quelle.typ() != QuellenTyp.GMAIL_LABEL) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        GmailLabelKonfiguration konfiguration;
        try {
            konfiguration = gmailKonfigurationLeser.lesen(quelle.konfiguration());
        } catch (IllegalArgumentException e) {
            register.geheimnisLoeschen(quelle.code());
            LOG.warnf("Gmail-Import: Quelle mit ungültiger Konfiguration abgelehnt, quelle=%s", quelle.id());
            throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        }
        byte[] chiffrat = register.geheimnisLaden(quelle.code())
                .orElseThrow(() -> new FachFehler(Fehlercode.STATUS_KONFLIKT));
        if (!verschluesselung.verfuegbar()) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        String gmailBezug = gmailBezug(quelle, konfiguration);
        String passwort = gmailGeheimnisLesen(quelle, chiffrat, gmailBezug);
        return new GmailVerbindung(quelle.code(), konfiguration, passwort, lauf.art());
    }

    private String gmailGeheimnisLesen(Quelle quelle, byte[] chiffrat, String gmailBezug) {
        byte[] klartext;
        boolean altbestand = false;
        try {
            klartext = verschluesselung.entschluesseln(chiffrat, gmailBezug);
        } catch (IllegalArgumentException e) {
            try {
                klartext = verschluesselung.entschluesseln(chiffrat, bezug(quelle.code()));
                altbestand = true;
            } catch (IllegalArgumentException nichtZuordenbar) {
                register.geheimnisLoeschen(quelle.code());
                LOG.warnf("Gmail-Import: gespeicherter Zugang nicht zuordenbar und verworfen, quelle=%s",
                        quelle.id());
                throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
            } catch (IllegalStateException nichtVerfuegbar) {
                throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
            }
        } catch (IllegalStateException e) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        try {
            if (altbestand) {
                byte[] neuChiffrat;
                try {
                    neuChiffrat = verschluesselung.verschluesseln(klartext, gmailBezug);
                } catch (IllegalStateException e) {
                    throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
                }
                register.geheimnisSetzen(quelle.code(), neuChiffrat);
                LOG.infof("Gmail-Import: gespeicherter Zugang gebunden, quelle=%s", quelle.id());
            }
            return new String(klartext, StandardCharsets.UTF_8);
        } finally {
            Arrays.fill(klartext, (byte) 0);
        }
    }

    @Transactional
    public Optional<GmailFortschritt> gmailFortschritt(String code) {
        gmailQuelle(code);
        return register.gmailFortschritt(code);
    }

    @Transactional
    public void gmailFortschrittSetzen(String code, UUID laufId, GmailFortschritt fortschritt) {
        Quelle quelle = register.finde(code, true).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        QuellLauf lauf = register.lauf(laufId, true).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (quelle.typ() != QuellenTyp.GMAIL_LABEL || !lauf.quelleId().equals(quelle.id())
                || lauf.status() != QuellLaufStatus.LAEUFT || lauf.art() != LaufArt.ECHT) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        register.gmailFortschrittSetzen(code, fortschritt);
    }

    @Transactional
    public void gmailFehlerVerbuchen(UUID laufId, int fehler) {
        if (fehler < 0 || !register.verbuchen(laufId, 0, 0, fehler)) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
    }

    /**
     * Schliesst einen laufenden Lauf ab. Beim Trockenlauf meldet das Werkzeug alle Zähler (sie müssen aufgehen, ohne
     * fachliche Dubletten); bei echten Läufen zählt der Server, das Werkzeug ergänzt nur übersprungene Dateien.
     */
    @Transactional
    public QuellLauf laufAbschliessen(UUID laufId, Optional<Zaehler> zaehler, int uebersprungen,
                                      List<String> meldungen, boolean abgebrochen) {
        if (uebersprungen < 0 || !QuellLauf.meldungenGueltig(meldungen)) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        QuellLauf lauf = register.lauf(laufId, true).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (lauf.status() != QuellLaufStatus.LAEUFT) {
            throw new FachFehler(Fehlercode.STATUS_KONFLIKT);
        }
        if (lauf.art() == LaufArt.TROCKEN) {
            if (zaehler.isEmpty() || !zaehler.get().gueltigFuer(LaufArt.TROCKEN) || uebersprungen != 0) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
        } else if (zaehler.isPresent()) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        return register.laufBeenden(laufId, abgebrochen ? QuellLaufStatus.ABGEBROCHEN : QuellLaufStatus.FERTIG,
                zaehler, uebersprungen, meldungen);
    }

    @Transactional
    public List<QuellLauf> laeufe(String code, Benutzer benutzer) {
        if (eingeschraenkt(benutzer)) {
            return register.sichtbareLaeufe(code, Sichtregel.fuer(benutzer), LAEUFE_MAX)
                    .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        }
        Quelle quelle = quelle(code);
        return register.laeufe(quelle.id(), LAEUFE_MAX);
    }

    private boolean eingeschraenkt(Benutzer benutzer) {
        return benutzer.rolle() == Rolle.TREUHAENDER
                && konfiguration.aktuell().steuer().mandantenart() == SteuerMandantenart.PRIVAT;
    }

    /**
     * Welche Prüfsummen schon zu einem nicht verworfenen Dokument oder Stapel gehören; ohne IDs (10.6). Dokumente
     * folgen der Sichtregel aus Spec 01, 2.3 und 2.21, Stapel dem Recht A25, da jedes Original alle Vertraulichkeiten
     * enthalten kann. Das Import-Token fragt ohne Sichtfilter.
     */
    @Transactional
    public Set<String> pruefsummen(List<String> sha256, Optional<Benutzer> benutzer) {
        if (sha256 == null || sha256.size() > PRUEFSUMMEN_MAX) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        Set<String> gesucht = new LinkedHashSet<>();
        for (String wert : sha256) {
            String klein = wert == null ? "" : wert.strip().toLowerCase(Locale.ROOT);
            if (!SHA256.matcher(klein).matches()) {
                throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
            }
            gesucht.add(klein);
        }
        boolean stapelEinsehbar = benutzer.map(b -> Rechtematrix.ergebnis(b.rolle(), Aktion.A25).zugaenglich())
                .orElse(true);
        return gesucht.isEmpty() ? Set.of() : register.vorhandenePruefsummen(gesucht,
                benutzer.map(Sichtregel::fuer), stapelEinsehbar);
    }

    private Quelle quelle(String code) {
        return register.finde(code, false).orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
    }

    private Quelle gmailQuelle(String code) {
        Quelle quelle = quelle(code);
        if (quelle.typ() != QuellenTyp.GMAIL_LABEL) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
        return quelle;
    }

    private String bezug(String code) {
        return QuellenBezug.allgemein(aufloesung.schema(), code);
    }

    private String gmailBezug(Quelle quelle, GmailLabelKonfiguration konfiguration) {
        return QuellenBezug.gmail(aufloesung.schema(), quelle.code(), konfiguration);
    }

    private GmailLabelKonfiguration gmailKonfigurationPruefen(String json) {
        try {
            return gmailKonfigurationLeser.lesen(json);
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.KONFIGURATION_UNGUELTIG);
        }
    }

    /** Ein JSON-Objekt als Text; geprüft wird nur die Form, der Inhalt gehört zum Typ der Quelle. */
    static boolean konfigurationGueltig(String konfiguration) {
        if (konfiguration == null) {
            return true;
        }
        String text = konfiguration.strip();
        return text.length() <= Quelle.KONFIGURATION_MAX && text.startsWith("{") && text.endsWith("}");
    }

    private static <E extends Enum<E>> E aufzaehlung(Class<E> art, String wert) {
        try {
            return Enum.valueOf(art, wert == null ? "" : wert);
        } catch (IllegalArgumentException e) {
            throw new FachFehler(Fehlercode.ANFRAGE_UNGUELTIG);
        }
    }
}
