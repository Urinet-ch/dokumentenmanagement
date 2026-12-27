package ch.urinet.archiv.gemeinsam.adapter.out.persistence;

import java.util.regex.Pattern;

/** SQL-Ausdrücke für öffentliche Auszüge; die Textquelle ist ausschliesslich {@code volltext}. */
public final class OeffentlicherSuchauszugSql {

    private static final String MARKEN = "chr(2) || chr(3) || chr(31)";
    /** Zwischen zwei Fragmenten, damit Textstellen nicht aneinanderkleben. */
    private static final String TRENNER = "' … '";
    private static final String BLANK = "chr(12) || chr(13) || chr(10) || chr(9)";
    private static final Pattern ALIAS = Pattern.compile("^[a-z][a-z0-9_]{0,15}$");

    private OeffentlicherSuchauszugSql() {
    }

    public static String suchauszug(String alias, int zeichen, int maxFragmente, int maxWoerter, int minWoerter) {
        pruefen(alias, zeichen);
        if (maxFragmente < 1 || maxWoerter < 1 || minWoerter < 0 || minWoerter > maxWoerter) {
            throw new IllegalArgumentException("Ungültige Auszuggrenzen");
        }
        String sauber = sauber(alias, zeichen);
        return "translate(replace(ts_headline('german', " + sauber
                + ", websearch_to_tsquery('german', :begriff), 'StartSel=' || chr(2) || ', StopSel=' || chr(3) "
                + "|| ', FragmentDelimiter=' || chr(31) || ', MaxFragments=" + maxFragmente + ", MaxWords="
                + maxWoerter + ", MinWords=" + minWoerter + "'), chr(31), " + TRENNER + "), " + MARKEN + ", '')";
    }

    public static String anfang(String alias, int zeichen, int maxWoerter) {
        pruefen(alias, zeichen);
        if (maxWoerter < 1) {
            throw new IllegalArgumentException("Ungültige Auszuggrenze");
        }
        return "left(" + sauber(alias, zeichen) + ", " + maxWoerter + ")";
    }

    private static String sauber(String alias, int zeichen) {
        return "translate(translate(left(coalesce(" + alias + ".volltext, ''), " + zeichen + "), " + MARKEN
                + ", ''), " + BLANK + ", '    ')";
    }

    private static void pruefen(String alias, int zeichen) {
        if (alias == null || !ALIAS.matcher(alias).matches()) {
            throw new IllegalArgumentException("Ungültiger Alias");
        }
        if (zeichen < 1) {
            throw new IllegalArgumentException("Ungültige Textgrenze");
        }
    }
}
