package ch.urinet.archiv.gemeinsam.adapter.in.rest;

public final class WebseitenPfade {
    public static final String ERFASSUNG_DOKUMENTE = "/public/v1/erfassung/dokumente";
    private WebseitenPfade() {
    }

    public static String intern(String restPfad, String pfad) {
        return (restPfad.endsWith("/") ? restPfad.substring(0, restPfad.length() - 1) : restPfad) + pfad;
    }
}
