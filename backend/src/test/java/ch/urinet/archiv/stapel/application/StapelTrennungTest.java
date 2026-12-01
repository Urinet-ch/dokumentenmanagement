package ch.urinet.archiv.stapel.application;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class StapelTrennungTest {
    private final StapelTrennungSchritte schritte = new StapelTrennungSchritte();

    @AfterEach
    void aufraeumen() throws Exception {
        schritte.aufraeumen();
    }

    @Test
    void abschlussauftragFolgtAufGetrennt() throws Exception {
        schritte.stapelAnalysieren();
        schritte.trennAuftragAusfuehren();
        schritte.trennungPruefen();
    }

    @Test
    void keinAbschlussauftragBeiErfassungsfehler() throws Exception {
        schritte.stapelAnalysieren();
        schritte.zweiteErfassungFehlschlaegt();
        schritte.trennAuftragAusfuehren();
        schritte.trennungsfehlerPruefen();
    }
}
