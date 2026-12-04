package ch.urinet.archiv.mandant.domain;

/** Eintrag im Mandantenregister ({@code public.mandant}). */
public record Mandant(MandantCode code, String name, String schema, String bucket,
                      Geschaeftsjahresende geschaeftsjahresende, boolean aktiv,
                      MandantVerwaltungsrollen verwaltungsrollen, boolean privatmandant) {

    public Mandant(MandantCode code, String name, String schema, String bucket,
                   Geschaeftsjahresende geschaeftsjahresende, boolean aktiv) {
        this(code, name, schema, bucket, geschaeftsjahresende, aktiv, MandantVerwaltungsrollen.STANDARD, false);
    }

    public Mandant(MandantCode code, String name, String schema, String bucket,
                   Geschaeftsjahresende geschaeftsjahresende, boolean aktiv,
                   MandantVerwaltungsrollen verwaltungsrollen) {
        this(code, name, schema, bucket, geschaeftsjahresende, aktiv, verwaltungsrollen, false);
    }
}
