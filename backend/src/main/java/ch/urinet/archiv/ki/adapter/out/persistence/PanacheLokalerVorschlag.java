package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.adapter.out.vorschlag.VorschlagsdateiJson;
import ch.urinet.archiv.ki.application.LokalerVorschlagPort;
import ch.urinet.archiv.ki.domain.Vorschlagsdatei;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class PanacheLokalerVorschlag implements LokalerVorschlagPort {
    private final Instance<EntityManager> em;

    public PanacheLokalerVorschlag(Instance<EntityManager> em) {
        this.em = em;
    }

    @Override
    public Eingelesen einlesen(Path datei) {
        try (var eingabe = Files.newInputStream(datei)) {
            byte[] daten = eingabe.readNBytes(Vorschlagsdatei.MAX_BYTES + 1);
            return new Eingelesen(VorschlagsdateiJson.lesen(daten), daten);
        } catch (IOException e) {
            throw new IllegalStateException("Vorschlagsdatei nicht lesbar", e);
        }
    }

    @Override
    public void speichern(UUID dokumentId, Eingelesen vorschlag) {
        String json = new String(vorschlag.daten(), StandardCharsets.UTF_8);
        int aktualisiert = em.get().createNativeQuery("update dokument set lokaler_vorschlag = :json, lokales_modell = :modell "
                        + "where id = :id and status = 'NEU' and lokaler_vorschlag is null")
                .setParameter("json", json).setParameter("modell", vorschlag.vorschlag().modell())
                .setParameter("id", dokumentId).executeUpdate();
        if (aktualisiert != 1) {
            throw new IllegalStateException("Lokaler Vorschlag konnte nicht gespeichert werden");
        }
    }

    @Override
    public Optional<Vorschlagsdatei> lesen(UUID dokumentId) {
        @SuppressWarnings("unchecked")
        List<String> zeilen = em.get().createNativeQuery("select lokaler_vorschlag from dokument where id = :id")
                .setParameter("id", dokumentId).getResultList();
        if (zeilen.isEmpty() || zeilen.getFirst() == null) {
            return Optional.empty();
        }
        return Optional.of(VorschlagsdateiJson.lesen(zeilen.getFirst().getBytes(StandardCharsets.UTF_8)));
    }

    @Override
    public boolean vorhanden(UUID dokumentId) {
        Number anzahl = (Number) em.get().createNativeQuery(
                        "select count(*) from dokument where id = :id and lokaler_vorschlag is not null")
                .setParameter("id", dokumentId).getSingleResult();
        return anzahl.longValue() != 0;
    }
}
