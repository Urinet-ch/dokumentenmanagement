package ch.urinet.archiv.mandant.adapter.out.persistence;

import ch.urinet.archiv.gemeinsam.application.MandantSchemaPort;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class MandantSchemaPortAdapter implements MandantSchemaPort {

    private final MandantAufloesung aufloesung;

    public MandantSchemaPortAdapter(MandantAufloesung aufloesung) {
        this.aufloesung = aufloesung;
    }

    @Override
    public String schema() {
        return aufloesung.schema();
    }
}
