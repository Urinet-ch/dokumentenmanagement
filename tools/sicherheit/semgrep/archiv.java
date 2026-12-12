// Regeltest für archiv.yml (semgrep --test). Synthetisch, wird nicht kompiliert.
class ArchivRegelTest {
    void sperren(Object b) throws Exception {
        // ruleid: archiv-kein-bypass-governance
        b.bypassGovernanceRetention(true);
        // ok: archiv-kein-bypass-governance
        b.objectLockMode("COMPLIANCE");
    }

    void werkzeuge() throws Exception {
        // ruleid: archiv-shell-aufruf
        new ProcessBuilder("sh", "-c", "ocrmypdf eingang.pdf");
        // ruleid: archiv-shell-aufruf
        Runtime.getRuntime().exec("ls");
        // ok: archiv-shell-aufruf
        new ProcessBuilder("ocrmypdf", "--skip-text", "eingang.pdf", "ausgang.pdf");
    }

    void geheimnisse() {
        // ruleid: archiv-geheimnis-nicht-aus-umgebung
        String token = System.getenv("ARCHIV_API_TOKEN");
        // ok: archiv-geheimnis-nicht-aus-umgebung
        String datei = System.getenv("ARCHIV_TOKEN_DATEI");
    }

    @jakarta.ws.rs.GET
    // ruleid: archiv-mandant-nie-aus-anfrage
    void mandantAusHeader(@jakarta.ws.rs.HeaderParam("X-Mandant") String mandant) {}

    // ruleid: archiv-mandant-nie-aus-anfrage
    void mandantAusQuery(@QueryParam("mandant") String mandant) {}

    // ok: archiv-mandant-nie-aus-anfrage
    void jahr(@QueryParam("jahr") int jahr) {}
}
