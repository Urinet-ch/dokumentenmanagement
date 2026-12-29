package ch.urinet.archiv;

/**
 * Aufteilung der Backend-Szenarien: {@link SzenarienTest} läuft die Szenarien mit {@link #ABGRENZUNG}; die übrigen
 * ausser den isolierten Stream-Szenarien teilen sich {@link SzenarienRest2Test} (mit {@link #ABGRENZUNG_REST},
 * {@link #SHARD_4}) und {@link SzenarienRestTest} (alles andere, auch neue Spec-Tags und Szenarien ohne Spec-Tag,
 * {@link #SHARD_2}). {@link #SHARD_3} läuft in
 * {@link ch.urinet.archiv.integration.WebseitenDateiMessfallTest}, damit dessen verlängertes Leerlauflimit die übrigen
 * Webseiten-Szenarien nicht beeinflusst. {@link #SHARD_5} läuft mit verkürztem Lese-Stream-Zeitlimit.
 * Die Browser-Szenarien sind für zwei isolierte CI-Jobs aufgeteilt;
 * {@code SzenarienShardTest} beweist für beide Aufteilungen, dass jedes Szenario genau einmal läuft.
 */
public final class SzenarienShards {

    /**
     * Was nie in den Backend-Szenarien läuft: Browser-Szenarien, Sicherung (eigener Lauf), Mandantenbericht,
     * Sichtbarkeit der Wissensbasis und Google-Broker-Anmeldungen (je eigene Klasse), WordPress (eigener Runner)
     * sowie Szenarien, die bis zur Umsetzung ihrer Abhängigkeit ausdrücklich offen bleiben.
     */
    public static final String AUSGENOMMEN =
            "not @browser and not @sicherung and not @mandant-bericht and not @wissen-sichtbarkeit"
                    + " and not @google-oidc and not @wordpress and not @MandantenIsolationIT"
                    + " and not @chat-parallel-stress";

    /** Tag-Ausdruck, der Shard 1 von Shard 2 trennt. */
    public static final String ABGRENZUNG = "@spec-01 or @chat-auswertung";

    /**
     * Tag-Ausdruck, der die übrigen Szenarien auf zwei Runner teilt (ergänzt 25.12.2026, Auftrag Fabian): Spec 03, 09
     * und 14 liefen in Lauf 51818013014 zusammen rund 282 s, der Rest von {@link SzenarienRestTest} ebenfalls rund 282 s.
     */
    public static final String ABGRENZUNG_REST = "@spec-03 or @spec-09 or @spec-14";

    private static final String STANDARD = AUSGENOMMEN
            + " and not @webseiten-datei-messfall and not @lese-stream-zeitlimit";

    public static final String SHARD_1 = STANDARD + " and (" + ABGRENZUNG + ")";
    public static final String SHARD_2 = STANDARD + " and not (" + ABGRENZUNG + ") and not (" + ABGRENZUNG_REST + ")";

    public static final String SHARD_3 = "@webseiten-datei-messfall";

    /** Zweite Hälfte der übrigen Szenarien ({@link SzenarienRest2Test}); Nummer 4, weil 3 der Messfall ist. */
    public static final String SHARD_4 = STANDARD + " and not (" + ABGRENZUNG + ") and (" + ABGRENZUNG_REST + ")";

    public static final String SHARD_5 = "@lese-stream-zeitlimit";

    /** Synchron mit der Browser-Matrix im CI-Workflow. */
    public static final String BROWSER_BASIS = "@browser and not @flaky";
    public static final String BROWSER_SHARD_1 = BROWSER_BASIS + " and (@spec-01 or @spec-06)";
    public static final String BROWSER_SHARD_2 = BROWSER_BASIS + " and not (@spec-01 or @spec-06)";

    private SzenarienShards() {
    }
}
