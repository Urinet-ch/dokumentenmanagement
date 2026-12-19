package ch.urinet.archiv.keycloak;

import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.Provider;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;

@Provider
@PreMatching
@Priority(Priorities.AUTHENTICATION)
public class VerwaltungszugangFilter implements ContainerRequestFilter {

    @Context
    HttpServerRequest request;

    @Override
    public void filter(ContainerRequestContext context) {
        String path = context.getUriInfo().getPath();
        if (path.equals("/admin") || path.startsWith("/admin/")
                || path.equals("/realms/master") || path.startsWith("/realms/master/")) {
            if (!intern()) {
                context.abortWith(Response.status(Response.Status.NOT_FOUND).build());
            }
        }
    }

    private boolean intern() {
        if (request == null || request.localAddress() == null) {
            return false;
        }
        try {
            InetAddress lokal = InetAddress.getByName(request.localAddress().host());
            if (lokal.isLoopbackAddress()) {
                return true;
            }
            String name = System.getenv("ARCHIV_KC_INTERN_NAME");
            return name != null && !name.isBlank()
                    && Arrays.asList(InetAddress.getAllByName(name)).contains(lokal);
        } catch (UnknownHostException e) {
            return false;
        }
    }
}
