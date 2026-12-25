package ch.urinet.archiv.sicherheit.application;

public class ZugangSpeicherfehler extends RuntimeException {

    public ZugangSpeicherfehler(String meldung, Throwable ursache) {
        super(meldung, ursache);
    }
}
