package ch.urinet.archiv.stapel.application;

import org.junit.jupiter.api.Test;

class StapelDokumentErzeugerTest {
    @Test
    void alsEinDokumentUebernahmeEnthaeltAlleOriginalseiten() throws Exception {
        StapelTrennungSchritte schritte = new StapelTrennungSchritte();
        try {
            schritte.stapelAnalysieren();
            schritte.alsEinDokumentAuftragAusfuehren();
            schritte.alleOriginalseitenSindEinDokument();
        } finally {
            schritte.aufraeumen();
        }
    }

    @Test
    void abgelehnterAuszugHaeltStapelOhneAuftragsfehlerAn() throws Exception {
        StapelTrennungSchritte schritte = new StapelTrennungSchritte();
        try {
            schritte.stapelAnalysieren();
            schritte.zweiterAuszugAbgelehnt();
            schritte.trennAuftragAusfuehren();
            schritte.ablehnungPruefen();
        } finally {
            schritte.aufraeumen();
        }
    }

    @Test
    void angehaltenerStapelKannNeuAnalysiertWerden() throws Exception {
        StapelTrennungSchritte schritte = new StapelTrennungSchritte();
        try {
            schritte.angehalteneAktionAusfuehren(false);
        } finally {
            schritte.aufraeumen();
        }
    }

    @Test
    void angehaltenerStapelKannAlsEinDokumentUebernommenWerden() throws Exception {
        StapelTrennungSchritte schritte = new StapelTrennungSchritte();
        try {
            schritte.angehalteneAktionAusfuehren(true);
        } finally {
            schritte.aufraeumen();
        }
    }

    @Test
    void wiederholtNachErfassungsfehlerDieTrennungOhneErneuteSeitenanalyse() throws Exception {
        StapelTrennungSchritte schritte = new StapelTrennungSchritte();
        try {
            schritte.wiederholungNachFehlerAnalysiertNichtErneut();
        } finally {
            schritte.aufraeumen();
        }
    }
}
