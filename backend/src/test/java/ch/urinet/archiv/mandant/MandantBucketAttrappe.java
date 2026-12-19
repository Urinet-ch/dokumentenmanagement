package ch.urinet.archiv.mandant;

import ch.urinet.archiv.mandant.application.MandantBucket;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

@Alternative
@ApplicationScoped
public class MandantBucketAttrappe implements MandantBucket {
    @Override
    public void einrichten(String bucket) {
    }

    @Override
    public boolean entfernenWennLeer(String bucket) {
        return true;
    }
}
