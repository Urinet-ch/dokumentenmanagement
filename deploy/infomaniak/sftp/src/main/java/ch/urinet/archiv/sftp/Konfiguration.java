package ch.urinet.archiv.sftp;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.time.Duration;

/**
 * Konfiguration des Dienstes aus Umgebungsvariablen. Sie enthalten nur Pfade und Schalter, nie Schlüssel:
 * Host-Schlüssel und autorisierte Schlüssel liegen als Secret-Dateien unter {@code /run/secrets/} (tech.md Regel 7,
 * Requirement 1.10). Öffentlich, weil die Szenarien des Backends den Dienst in-process starten (Aufgabe 27.3).
 *
 * @param port               Port im Container, über 1024, damit der Prozess ohne Root lauscht
 * @param wurzel             Wurzel des Eingangs; je Benutzer ein Ordner {@code <wurzel>/<scan-benutzer>}
 * @param hostSchluessel     Datei mit dem privaten Host-Schlüssel (OpenSSH- oder PEM-Format), wird nie erzeugt
 * @param schluesselDatei    Datei mit Zeilen {@code scan-<mandant> <typ> <schlüssel>}
 * @param aeltereVerfahren   ausdrücklich erlaubtes älteres Verfahren (nur ssh-rsa nach Spike 27.4, Standard leer)
 */
public record Konfiguration(int port, Path wurzel, Path hostSchluessel, Path schluesselDatei,
        List<String> aeltereVerfahren, int maxFehlanmeldungen, Duration fehlanmeldeFenster,
        Duration fehlanmeldeSperre, Duration sitzungsLeerlauf, Duration sitzungsMaxDauer,
        int maxSitzungen, long maxDateigroesseBytes, int maxDateienProSitzung,
        long maxGesamtgroesseProSitzungBytes, int maxSitzungenProStunde) {

    static final String PORT = "ARCHIV_SFTP_PORT";
    static final String WURZEL = "ARCHIV_SFTP_WURZEL";
    static final String HOSTSCHLUESSEL = "ARCHIV_SFTP_HOSTSCHLUESSEL";
    static final String SCHLUESSEL = "ARCHIV_SFTP_SCHLUESSEL";
    static final String AELTERE_VERFAHREN = "ARCHIV_SFTP_AELTERE_VERFAHREN";
    static final String MAX_FEHLANMELDUNGEN = "ARCHIV_SFTP_MAX_FEHLANMELDUNGEN";
    static final String FEHLANMELDE_FENSTER = "ARCHIV_SFTP_FEHLANMELDE_FENSTER";
    static final String FEHLANMELDE_SPERRZEIT = "ARCHIV_SFTP_FEHLANMELDE_SPERRZEIT";
    static final String SITZUNGS_LEERLAUF = "ARCHIV_SFTP_SITZUNGS_LEERLAUF";
    static final String SITZUNGS_MAX_DAUER = "ARCHIV_SFTP_SITZUNGS_MAX_DAUER";
    static final String MAX_SITZUNGEN = "ARCHIV_SFTP_MAX_SITZUNGEN";
    static final String MAX_SITZUNGEN_PRO_STUNDE = "ARCHIV_SFTP_MAX_SITZUNGEN_PRO_STUNDE";
    static final String MAX_DATEIGROESSE = "ARCHIV_SFTP_MAX_DATEIGROESSE_BYTES";
    static final String MAX_DATEIEN_PRO_SITZUNG = "ARCHIV_SFTP_MAX_DATEIEN_PRO_SITZUNG";
    static final String MAX_GESAMTGROESSE_PRO_SITZUNG = "ARCHIV_SFTP_MAX_GESAMTGROESSE_PRO_SITZUNG_BYTES";

    private static final Duration STANDARD_FEHLANMELDE_FENSTER = Duration.ofMinutes(10);
    private static final Duration STANDARD_FEHLANMELDE_SPERRZEIT = Duration.ofHours(1);
    private static final Duration STANDARD_SITZUNGS_LEERLAUF = Duration.ofMinutes(2);
    private static final Duration STANDARD_SITZUNGS_MAX_DAUER = Duration.ofMinutes(30);
    private static final long MAX_EINGANGSGROESSE = 200L * 1024 * 1024;
    private static final long STANDARD_MAX_DATEIGROESSE = MAX_EINGANGSGROESSE;
    private static final int STANDARD_MAX_DATEIEN_PRO_SITZUNG = 1;
    private static final long STANDARD_MAX_GESAMTGROESSE_PRO_SITZUNG = MAX_EINGANGSGROESSE;
    private static final int STANDARD_MAX_SITZUNGEN_PRO_STUNDE = 60;

    public Konfiguration {
        if (port <= 1024 || port > 65535) {
            throw new IllegalArgumentException(PORT + " muss zwischen 1025 und 65535 liegen (Dienst ohne Root)");
        }
        aeltereVerfahren = List.copyOf(aeltereVerfahren);
        if (aeltereVerfahren.stream().anyMatch(name -> !name.equals("ssh-rsa"))) {
            throw new IllegalArgumentException(AELTERE_VERFAHREN + " erlaubt ausschliesslich ssh-rsa");
        }
        if (maxFehlanmeldungen < 1 || maxSitzungen < 1 || maxDateigroesseBytes < 1
                || maxDateienProSitzung < 1 || maxGesamtgroesseProSitzungBytes < 1
                || maxSitzungenProStunde < 1) {
            throw new IllegalArgumentException("SFTP-Grenzwerte müssen positiv sein");
        }
        if (maxDateigroesseBytes > MAX_EINGANGSGROESSE) {
            throw new IllegalArgumentException(MAX_DATEIGROESSE + " darf die Scan-Eingangsgrenze nicht überschreiten");
        }
        if (maxGesamtgroesseProSitzungBytes > MAX_EINGANGSGROESSE) {
            throw new IllegalArgumentException(MAX_GESAMTGROESSE_PRO_SITZUNG
                    + " darf die Scan-Eingangsgrenze nicht überschreiten");
        }
        dauerPruefen(fehlanmeldeFenster, FEHLANMELDE_FENSTER);
        dauerPruefen(fehlanmeldeSperre, FEHLANMELDE_SPERRZEIT);
        dauerPruefen(sitzungsLeerlauf, SITZUNGS_LEERLAUF);
        dauerPruefen(sitzungsMaxDauer, SITZUNGS_MAX_DAUER);
    }

    public Konfiguration(int port, Path wurzel, Path hostSchluessel, Path schluesselDatei,
            List<String> aeltereVerfahren) {
        this(port, wurzel, hostSchluessel, schluesselDatei, aeltereVerfahren, 5,
                STANDARD_FEHLANMELDE_FENSTER, STANDARD_FEHLANMELDE_SPERRZEIT, STANDARD_SITZUNGS_LEERLAUF,
                STANDARD_SITZUNGS_MAX_DAUER, 4, STANDARD_MAX_DATEIGROESSE,
                STANDARD_MAX_DATEIEN_PRO_SITZUNG, STANDARD_MAX_GESAMTGROESSE_PRO_SITZUNG,
                STANDARD_MAX_SITZUNGEN_PRO_STUNDE);
    }

    public Konfiguration(int port, Path wurzel, Path hostSchluessel, Path schluesselDatei,
            List<String> aeltereVerfahren, int maxFehlanmeldungen, Duration fehlanmeldeFenster,
            Duration fehlanmeldeSperre, Duration sitzungsLeerlauf, Duration sitzungsMaxDauer,
            int maxSitzungen, long maxDateigroesseBytes) {
        this(port, wurzel, hostSchluessel, schluesselDatei, aeltereVerfahren, maxFehlanmeldungen,
                fehlanmeldeFenster, fehlanmeldeSperre, sitzungsLeerlauf, sitzungsMaxDauer, maxSitzungen,
                maxDateigroesseBytes, STANDARD_MAX_DATEIEN_PRO_SITZUNG, STANDARD_MAX_GESAMTGROESSE_PRO_SITZUNG,
                STANDARD_MAX_SITZUNGEN_PRO_STUNDE);
    }

    public Konfiguration(int port, Path wurzel, Path hostSchluessel, Path schluesselDatei,
            List<String> aeltereVerfahren, int maxFehlanmeldungen, Duration fehlanmeldeFenster,
            Duration fehlanmeldeSperre, Duration sitzungsLeerlauf, Duration sitzungsMaxDauer,
            int maxSitzungen, long maxDateigroesseBytes, int maxDateienProSitzung,
            long maxGesamtgroesseProSitzungBytes) {
        this(port, wurzel, hostSchluessel, schluesselDatei, aeltereVerfahren, maxFehlanmeldungen,
                fehlanmeldeFenster, fehlanmeldeSperre, sitzungsLeerlauf, sitzungsMaxDauer, maxSitzungen,
                maxDateigroesseBytes, maxDateienProSitzung, maxGesamtgroesseProSitzungBytes,
                STANDARD_MAX_SITZUNGEN_PRO_STUNDE);
    }

    static Konfiguration aus(Map<String, String> umgebung) {
        String port = umgebung.getOrDefault(PORT, "2222").trim();
        int nummer;
        try {
            nummer = Integer.parseInt(port);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(PORT + " ist keine Zahl", e);
        }
        String liste = umgebung.getOrDefault(AELTERE_VERFAHREN, "");
        List<String> aeltere = Arrays.stream(liste.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return new Konfiguration(nummer,
                Path.of(umgebung.getOrDefault(WURZEL, "/srv/eingang")),
                Path.of(umgebung.getOrDefault(HOSTSCHLUESSEL, "/run/secrets/archiv_sftp_hostkey")),
                Path.of(umgebung.getOrDefault(SCHLUESSEL, "/run/secrets/archiv_sftp_schluessel")),
                aeltere,
                positivInt(umgebung, MAX_FEHLANMELDUNGEN, 5),
                dauer(umgebung, FEHLANMELDE_FENSTER, STANDARD_FEHLANMELDE_FENSTER),
                dauer(umgebung, FEHLANMELDE_SPERRZEIT, STANDARD_FEHLANMELDE_SPERRZEIT),
                dauer(umgebung, SITZUNGS_LEERLAUF, STANDARD_SITZUNGS_LEERLAUF),
                dauer(umgebung, SITZUNGS_MAX_DAUER, STANDARD_SITZUNGS_MAX_DAUER),
                positivInt(umgebung, MAX_SITZUNGEN, 4),
                positivLong(umgebung, MAX_DATEIGROESSE, STANDARD_MAX_DATEIGROESSE),
                positivInt(umgebung, MAX_DATEIEN_PRO_SITZUNG, STANDARD_MAX_DATEIEN_PRO_SITZUNG),
                positivLong(umgebung, MAX_GESAMTGROESSE_PRO_SITZUNG,
                        STANDARD_MAX_GESAMTGROESSE_PRO_SITZUNG),
                positivInt(umgebung, MAX_SITZUNGEN_PRO_STUNDE, STANDARD_MAX_SITZUNGEN_PRO_STUNDE));
    }

    private static int positivInt(Map<String, String> umgebung, String name, int standard) {
        try {
            int wert = Integer.parseInt(umgebung.getOrDefault(name, Integer.toString(standard)).trim());
            if (wert < 1) {
                throw new NumberFormatException();
            }
            return wert;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " muss eine positive ganze Zahl sein", e);
        }
    }

    private static long positivLong(Map<String, String> umgebung, String name, long standard) {
        try {
            long wert = Long.parseLong(umgebung.getOrDefault(name, Long.toString(standard)).trim());
            if (wert < 1) {
                throw new NumberFormatException();
            }
            return wert;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(name + " muss eine positive ganze Zahl sein", e);
        }
    }

    private static Duration dauer(Map<String, String> umgebung, String name, Duration standard) {
        try {
            return Duration.parse(umgebung.getOrDefault(name, standard.toString()).trim());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(name + " muss eine ISO-8601-Dauer sein", e);
        }
    }

    private static void dauerPruefen(Duration dauer, String name) {
        if (dauer == null || dauer.isZero() || dauer.isNegative()) {
            throw new IllegalArgumentException(name + " muss grösser als null sein");
        }
    }
}
