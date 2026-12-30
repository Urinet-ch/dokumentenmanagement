package ch.urinet.archiv.verarbeitung.application;

import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.Verarbeitungsergebnis;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import ch.urinet.archiv.konfiguration.application.KonfigurationLesen;
import ch.urinet.archiv.konfiguration.domain.Konfiguration;
import ch.urinet.archiv.ki.application.LokalerVorschlagPort;
import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.verarbeitung.domain.AuftragTyp;
import ch.urinet.archiv.verarbeitung.domain.Nutzlast;
import org.junit.jupiter.api.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class VerarbeitungSpeichernLokalZuerstTest {
    private static final UUID DOKUMENT = UUID.randomUUID();
    private static final Auftrag AUFTRAG = new Auftrag(1, new MandantCode("urinet"),
            VerarbeitenHandler.TYP, new Nutzlast(Map.of(VerarbeitenHandler.DOKUMENT_ID, DOKUMENT)), 1);
    private static final Verarbeitungsergebnis ERGEBNIS =
            new Verarbeitungsergebnis("hash", "pdfa", "version", false, null, 1, "synthetischer Volltext");

    @Test
    void lokalZuerstStelltOhneVorschlagBereitUndReihtKeinenKiAuftragEin() {
        var gespeichert = new AtomicReference<ErgebnisAufruf>();
        var auftraege = new ArrayList<AuftragTyp>();
        var speichern = speichern("lokal-zuerst", true, false, gespeichert, auftraege, new ArrayList<>());

        assertThat(speichern.ergebnisSpeichern(AUFTRAG, DOKUMENT, ERGEBNIS, false)).isTrue();

        assertThat(gespeichert.get()).isEqualTo(new ErgebnisAufruf(DokumentStatus.EINGANGSKORB, true));
        assertThat(auftraege).isEmpty();
    }

    @Test
    void onlineBleibtStandardUndReihtWieBisherDenKiAuftragEin() {
        var gespeichert = new AtomicReference<ErgebnisAufruf>();
        var auftraege = new ArrayList<AuftragTyp>();
        var speichern = speichern(null, true, false, gespeichert, auftraege, new ArrayList<>());

        assertThat(speichern.ergebnisSpeichern(AUFTRAG, DOKUMENT, ERGEBNIS, false)).isTrue();

        assertThat(gespeichert.get()).isEqualTo(new ErgebnisAufruf(DokumentStatus.VERARBEITUNG, false));
        assertThat(auftraege).containsExactly(VerarbeitungSpeichern.KI_VORSCHLAG);
    }

    @Test
    void lokalZuerstLaesstEinenMitgeliefertenVorschlagImBestehendenPfad() {
        var gespeichert = new AtomicReference<ErgebnisAufruf>();
        var auftraege = new ArrayList<AuftragTyp>();
        var speichern = speichern("lokal-zuerst", false, true, gespeichert, auftraege, new ArrayList<>());

        assertThat(speichern.ergebnisSpeichern(AUFTRAG, DOKUMENT, ERGEBNIS, false)).isTrue();

        assertThat(gespeichert.get()).isEqualTo(new ErgebnisAufruf(DokumentStatus.VERARBEITUNG, false));
        assertThat(auftraege).containsExactly(VerarbeitungSpeichern.KI_VORSCHLAG);
    }

    @Test
    void kiFolgeauftragTraegtDieGespeicherteDokumentversion() {
        var gespeichert = new AtomicReference<ErgebnisAufruf>();
        var auftraege = new ArrayList<AuftragTyp>();
        var nutzlasten = new ArrayList<Nutzlast>();
        var speichern = speichern(null, true, false, gespeichert, auftraege, nutzlasten);

        assertThat(speichern.ergebnisSpeichern(AUFTRAG, DOKUMENT, ERGEBNIS, false)).isTrue();

        assertThat(nutzlasten).hasSize(1);
        assertThat(nutzlasten.getFirst().zahl(VerarbeitenHandler.DOKUMENT_VERSION).orElseThrow()).isEqualTo(2);
    }

    private static VerarbeitungSpeichern speichern(String modus, boolean kiFreigegeben, boolean vorschlagVorhanden,
                                                    AtomicReference<ErgebnisAufruf> gespeichert,
                                                    List<AuftragTyp> auftraege, List<Nutzlast> nutzlasten) {
        DokumentVerarbeitungPort dokumente = proxy(DokumentVerarbeitungPort.class, (proxy, methode, argumente) -> {
            if (methode.getName().equals("ergebnisSpeichern") && argumente.length == 4) {
                gespeichert.set(new ErgebnisAufruf((DokumentStatus) argumente[2], (boolean) argumente[3]));
                return OptionalInt.of(2);
            }
            throw new AssertionError("Unerwarteter Aufruf: " + methode.getName());
        });
        LokalerVorschlagPort vorschlaege = proxy(LokalerVorschlagPort.class, (proxy, methode, argumente) -> {
            if (methode.getName().equals("vorhanden")) {
                return vorschlagVorhanden;
            }
            throw new AssertionError("Unerwarteter Aufruf: " + methode.getName());
        });
        var auftragService = new AuftragService(null, null, null, null) {
            @Override
            public void anspruchSichern(Auftrag auftrag) {
            }

            @Override
            public boolean hatHandler(AuftragTyp typ) {
                return typ.equals(VerarbeitungSpeichern.KI_VORSCHLAG);
            }

            @Override
            public long einreihen(AuftragTyp typ, Nutzlast nutzlast) {
                auftraege.add(typ);
                nutzlasten.add(nutzlast);
                return auftraege.size();
            }
        };
        return new VerarbeitungSpeichern(dokumente, auftragService, konfiguration(modus, kiFreigegeben), vorschlaege,
                3, Duration.ofMinutes(15));
    }

    private static KonfigurationLesen konfiguration(String modus, boolean kiFreigegeben) {
        var einstellungen = new Konfiguration.Einstellungen("12-31", null, null, null, null, null, null,
                new Konfiguration.ErstklassifizierungEinstellungen(modus));
        var wert = new Konfiguration(1, einstellungen, List.of(), List.of(), List.of(),
                new Konfiguration.KiTexte("", "", kiFreigegeben));
        return () -> wert;
    }

    private static <T> T proxy(Class<T> typ, InvocationHandler handler) {
        return typ.cast(Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[] {typ}, handler));
    }

    private record ErgebnisAufruf(DokumentStatus status, boolean lokalBereitstellen) {
    }
}
