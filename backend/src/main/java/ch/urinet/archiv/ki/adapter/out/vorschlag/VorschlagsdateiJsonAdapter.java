package ch.urinet.archiv.ki.adapter.out.vorschlag;

import ch.urinet.archiv.ki.application.VorschlagsdateiPort;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class VorschlagsdateiJsonAdapter implements VorschlagsdateiPort {

    @Override
    public Vorschlagsdatei lesen(byte[] bytes) {
        return VorschlagsdateiJson.lesen(bytes);
    }

    @Override
    public byte[] schreiben(Vorschlagsdatei datei) {
        return VorschlagsdateiJson.schreiben(datei);
    }
}
