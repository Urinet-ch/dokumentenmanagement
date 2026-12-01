package ch.urinet.archiv.stapel.adapter.out.persistence;

import ch.urinet.archiv.stapel.application.StapelTrennungSpeicher;
import ch.urinet.archiv.stapel.domain.AnalysierteSeite;
import ch.urinet.archiv.stapel.domain.TrennblattCode;
import ch.urinet.archiv.stapel.domain.StapelTrenner;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistiert Trennung, Dokumentverweise und Meldungen atomar im aktuellen Mandantenschema. */
@ApplicationScoped
public class PanacheStapelTrennungSpeicher implements StapelTrennungSpeicher {
    private final Instance<EntityManager> entityManager;
    private final String anweisungZeitgrenze;
    private final String sperreWartezeit;

    public PanacheStapelTrennungSpeicher(Instance<EntityManager> entityManager,
                                         @ConfigProperty(name = "archiv.stapel.trennung.anweisung-zeitgrenze")
                                         Duration anweisung,
                                         @ConfigProperty(name = "archiv.stapel.trennung.sperre-wartezeit")
                                         Duration sperre) {
        if (anweisung.toMillis() < 1 || sperre.toMillis() < 1) {
            throw new IllegalArgumentException("Zeitgrenzen für Stapeltrennung müssen mindestens 1 ms sein");
        }
        this.entityManager = entityManager;
        this.anweisungZeitgrenze = anweisung.toMillis() + "ms";
        this.sperreWartezeit = sperre.toMillis() + "ms";
    }

    @Override
    @Transactional
    public Optional<Stapel> laden(UUID id) {
        Objects.requireNonNull(id, "id");
        EntityManager em = entityManager.get();
        List<Object[]> stapelZeilen = em.createNativeQuery("""
                select profil, status, s3_schluessel, s3_version, sha256, groesse
                from stapel where id = :id for update
                """).setParameter("id", id).getResultList();
        if (stapelZeilen.isEmpty()) {
            return Optional.empty();
        }
        Object[] stapel = stapelZeilen.getFirst();
        @SuppressWarnings("unchecked")
        List<Object[]> seitenZeilen = em.createNativeQuery("""
                select nr, typ, qr_inhalt, tinte_anteil_genau, knapp_leer
                from stapel_seite where stapel_id = :id order by nr
                """).setParameter("id", id).getResultList();
        List<AnalysierteSeite> seiten = new ArrayList<>(seitenZeilen.size());
        for (Object[] zeile : seitenZeilen) {
            int nummer = ((Number) zeile[0]).intValue();
            AnalysierteSeite.Typ typ = AnalysierteSeite.Typ.valueOf((String) zeile[1]);
            String inhalt = (String) zeile[2];
            TrennblattCode code = inhalt == null ? null : TrennblattCode.lesen(inhalt)
                    .orElseThrow(() -> new IllegalStateException("Ungültiger Trennblattcode im Stapelprotokoll"));
            BigDecimal tinte = (BigDecimal) zeile[3];
            if (tinte == null) {
                throw new IllegalStateException("Tintenanteil fehlt im Stapelprotokoll");
            }
            AnalysierteSeite seite = new AnalysierteSeite(nummer, typ, code, tinte);
            if (!Objects.equals(zeile[4], seite.knappLeer())) {
                throw new IllegalStateException("Kennzeichnung knapp_leer stimmt nicht mit der Seitenanalyse überein");
            }
            seiten.add(seite);
        }
        return Optional.of(new Stapel(id, StapelTrenner.Profil.valueOf((String) stapel[0]), (String) stapel[1],
                (String) stapel[2], (String) stapel[3], (String) stapel[4], ((Number) stapel[5]).longValue(),
                seiten));
    }

    @Override
    @Transactional
    public Set<String> aktiveArten() {
        @SuppressWarnings("unchecked")
        List<String> codes = entityManager.get().createNativeQuery(
                "select code from dokumentart where aktiv order by code").getResultList();
        return Set.copyOf(new HashSet<>(codes));
    }

    @Override
    public void zeitgrenzenSetzen() {
        EntityManager em = entityManager.get();
        em.createNativeQuery("select set_config('statement_timeout', :wert, true)")
                .setParameter("wert", anweisungZeitgrenze).getSingleResult();
        em.createNativeQuery("select set_config('lock_timeout', :wert, true)")
                .setParameter("wert", sperreWartezeit).getSingleResult();
    }

    @Override
    @Transactional
    public void anhalten(UUID id, Meldung meldung) {
        Objects.requireNonNull(id, "id");
        String meldungen = json(List.of(meldung));
        int aktualisiert = entityManager.get().createNativeQuery("""
                update stapel set status = 'ANGEHALTEN', meldungen = meldungen || cast(:meldungen as jsonb)
                where id = :id and status = 'ANALYSIERT'
                """).setParameter("id", id).setParameter("meldungen", meldungen).executeUpdate();
        if (aktualisiert != 1) {
            throw new IllegalStateException("Stapel kann nicht angehalten werden");
        }
    }

    @Override
    @Transactional
    public void getrennt(UUID id, StapelTrenner.Ergebnis ergebnis, List<Zuordnung> zuordnungen,
                         List<Meldung> meldungen) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(ergebnis, "ergebnis");
        List<Zuordnung> geprueft = List.copyOf(zuordnungen);
        EntityManager em = entityManager.get();
        for (Zuordnung zuordnung : geprueft) {
            int von = zuordnung.seiten().getFirst();
            int bis = zuordnung.seiten().getLast();
            int dokument = em.createNativeQuery("""
                    update dokument set stapel_id = :stapel, stapel_von = :von, stapel_bis = :bis
                    where id = :dokument and quelle = 'SCAN' and status = 'NEU'
                      and stapel_id is null and stapel_von is null and stapel_bis is null
                    """).setParameter("stapel", id).setParameter("von", von).setParameter("bis", bis)
                    .setParameter("dokument", zuordnung.dokumentId()).executeUpdate();
            if (dokument != 1) {
                throw new IllegalStateException("Erfasstes Dokument kann dem Stapel nicht zugeordnet werden");
            }
            for (int i = 0; i < zuordnung.seiten().size(); i++) {
                int seite = em.createNativeQuery("""
                        update stapel_seite set dokument_id = :dokument, seite_im_dokument = :seite
                        where stapel_id = :stapel and nr = :nr and dokument_id is null
                        """).setParameter("dokument", zuordnung.dokumentId())
                        .setParameter("seite", i + 1).setParameter("stapel", id)
                        .setParameter("nr", zuordnung.seiten().get(i)).executeUpdate();
                if (seite != 1) {
                    throw new IllegalStateException("Seite kann dem Dokument nicht zugeordnet werden");
                }
            }
        }
        int aktualisiert = em.createNativeQuery("""
                update stapel set status = 'GETRENNT', seiten = :gesamt, inhalt = :inhalt, trenn = :trenn,
                    ordner = :ordner, leer = :leer, dokumente = :dokumente, bilanz_ok = true,
                    meldungen = meldungen || cast(:meldungen as jsonb)
                where id = :id and status = 'ANALYSIERT'
                """).setParameter("gesamt", ergebnis.bilanz().gesamt())
                .setParameter("inhalt", ergebnis.bilanz().inhalt())
                .setParameter("trenn", ergebnis.bilanz().trenn())
                .setParameter("ordner", ergebnis.bilanz().ordner())
                .setParameter("leer", ergebnis.bilanz().leer())
                .setParameter("dokumente", geprueft.size())
                .setParameter("meldungen", json(meldungen))
                .setParameter("id", id).executeUpdate();
        if (aktualisiert != 1) {
            throw new IllegalStateException("Stapel kann nicht als getrennt gespeichert werden");
        }
    }

    private static String json(List<Meldung> meldungen) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < meldungen.size(); i++) {
            Meldung meldung = Objects.requireNonNull(meldungen.get(i), "meldung");
            if (!meldung.code().matches("[A-Z0-9_]{1,64}")) {
                throw new IllegalArgumentException("Ungültiger Stapelprotokoll-Code");
            }
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"code\":\"").append(meldung.code()).append('"');
            if (meldung.seite() != null) {
                json.append(",\"seite\":").append(meldung.seite());
            }
            json.append('}');
        }
        return json.append(']').toString();
    }
}
