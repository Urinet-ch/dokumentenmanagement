package ch.urinet.archiv.integration.adapter.out.persistence;

import io.quarkus.arc.Unremovable;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;
import org.jboss.resteasy.reactive.server.ServerResponseFilter;

@ApplicationScoped
@Unremovable
public class ListenAbfragenMessFilter {

    static final String ANFRAGE_HEADER = "X-Test-Listenmessung";
    static final String ANZAHL_HEADER = "X-Test-Listenabfragen";

    private final ListenAbfragenMessung messung;

    public ListenAbfragenMessFilter(ListenAbfragenMessung messung) {
        this.messung = messung;
    }

    @ServerRequestFilter
    void messen(ContainerRequestContext anfrage) {
        String id = anfrage.getHeaderString(ANFRAGE_HEADER);
        if (id != null) {
            messung.aktivieren(id);
        }
    }

    @ServerResponseFilter
    void ausgeben(ContainerRequestContext anfrage, ContainerResponseContext antwort) {
        String id = anfrage.getHeaderString(ANFRAGE_HEADER);
        if (id != null) {
            antwort.getHeaders().putSingle(ANZAHL_HEADER, Long.toString(messung.abfragen(id)));
        }
    }
}
