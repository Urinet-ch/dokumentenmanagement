package ch.urinet.archiv.gemeinsam.adapter.in.rest;

import io.quarkus.smallrye.openapi.OpenApiFilter;
import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.Operation;

import java.util.LinkedHashMap;

/** Entfernt bei markierten Operationen jede 400-Antwort, auch eine später bewusst dokumentierte. */
@OpenApiFilter(stages = {OpenApiFilter.RunStage.BUILD, OpenApiFilter.RunStage.RUNTIME_STARTUP})
public class OpenApiFehlerFilter implements OASFilter {
    private static final String AUTOMATISCHE_400_AUSBLENDEN = "x-urinet-hide-auto-400";

    @Override
    public Operation filterOperation(Operation operation) {
        var vorhandeneErweiterungen = operation.getExtensions();
        if (vorhandeneErweiterungen == null
                || !"true".equals(vorhandeneErweiterungen.get(AUTOMATISCHE_400_AUSBLENDEN))) {
            return operation;
        }
        var erweiterungen = new LinkedHashMap<>(vorhandeneErweiterungen);
        erweiterungen.remove(AUTOMATISCHE_400_AUSBLENDEN);
        operation.setExtensions(erweiterungen);

        var antworten = operation.getResponses();
        if (antworten != null && antworten.getAPIResponses() != null) {
            var gefilterteAntworten = OASFactory.createAPIResponses();
            antworten.getAPIResponses().forEach((code, antwort) -> {
                if (!"400".equals(code)) {
                    gefilterteAntworten.addAPIResponse(code, antwort);
                }
            });
            operation.setResponses(gefilterteAntworten);
        }
        return operation;
    }
}
