package ch.urinet.archiv;

/**
 * Aufteilung der Backend-Szenarien: {@link SzenarienTest} läuft die Szenarien mit {@link #ABGRENZUNG},
 * {@link SzenarienRestTest} alle übrigen ausser dem isolierten Webseiten-Messfall. Markierte Chat-Auswertungsfälle
 * laufen in Shard 2, damit der langsamere Shard 1 entlastet wird. {@link #SHARD_3} läuft in
 * {@link ch.urinet.archiv.integration.WebseitenDateiMessfallTest}, damit dessen verlängertes Leerlauflimit die übrigen
 * Webseiten-Szenarien nicht beeinflusst. Die Browser-Szenarien sind für zwei isolierte CI-Jobs aufgeteilt;
 * {@code SzenarienShardTest} beweist für beide Aufteilungen, dass jedes Szenario genau einmal läuft.
 */
public final class SzenarienShards {

    /**
     * Was nie in den Backend-Szenarien läuft: Browser-Szenarien, Sicherung (eigener Lauf), Mandantenbericht und
     * Sichtbarkeit der Wissensbasis und Google-Broker-Anmeldungen (je eigene Klasse), WordPress (eigener Runner).
     */
    public static final String AUSGENOMMEN =
            "not @browser and not @sicherung and not @mandant-bericht and not @wissen-sichtbarkeit"
                    + " and not @google-oidc and not @wordpress";

    /** Tag-Ausdruck, der Shard 1 von Shard 2 trennt. */
    public static final String ABGRENZUNG = "@spec-01 or (@chat-auswertung and not @ci-shard-2)";

    private static final String STANDARD = AUSGENOMMEN + " and not @webseiten-datei-messfall";

    public static final String SHARD_1 = STANDARD + " and (" + ABGRENZUNG + ")";
    public static final String SHARD_2 = STANDARD + " and not (" + ABGRENZUNG + ")";

    public static final String SHARD_3 = "@webseiten-datei-messfall";

    /** Synchron mit der Browser-Matrix im Patch {@code docs/betrieb/ci-beschleunigung-workflow.diff}. */
    public static final String BROWSER_BASIS = "@browser and not @flaky";
    public static final String BROWSER_SHARD_1 = BROWSER_BASIS + " and (@spec-01 or @spec-06)";
    public static final String BROWSER_SHARD_2 = BROWSER_BASIS + " and not (@spec-01 or @spec-06)";

    private SzenarienShards() {
    }
}
