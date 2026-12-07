package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.Sperrvorgabe;
import ch.urinet.archiv.dokument.application.DokumentPrueflaufPort;
import ch.urinet.archiv.dokument.domain.DokumentStatus;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * {@link DokumentPrueflaufPort} mit nativem SQL im Schema des Mandanten aus dem Kontext (ADR-002), nur lesend, in der
 * Transaktion des Aufrufers und mit {@code statement_timeout} je Methode.
 * <p>
 * Variante, Nr. und «im Manifest» folgen derselben Regel wie {@code JdbcManifestDaten.eintraege} (design.md «Umsetzung
 * (Aufgabe 5.2)»): Variante {@code lower(rolle)}, im Manifest nur Dateien mit {@code status = 'AKTIV'}; PDF/A als
 * {@code pdfa}/1, im Manifest, wenn {@code sha256_pdfa} gesetzt ist. Ein Konsistenztest hält beide Abfragen gleich.
 */
@ApplicationScoped
@Transactional(Transactional.TxType.MANDATORY)
public class PanacheDokumentPrueflauf implements DokumentPrueflaufPort {

    private static final String ARCHIV = "archiv/%";
    private static final String PDFA = "pdfa";
    private static final String STAPEL = "stapel";
    /** Kleinste UUID in der Ordnung von PostgreSQL (bytweise); Dokument-IDs sind zufällig, nie diese. */
    private static final UUID KLEINSTE = new UUID(0L, 0L);

    @Override
    public List<Pruefdokument> archivierte(Optional<UUID> nach, int anzahl) {
        zeitgrenze();
        var abfrage = em().createNativeQuery("""
                        select d.id, d.status, coalesce(a.gesetzliche_pflicht, true), d.aufbewahren_bis,
                            coalesce(d.frist_abgelaufen, false), d.s3_pdfa, d.s3_version_pdfa, d.sha256_pdfa,
                            d.archiviert, false, d.sperre_bis
                        from dokument d left join dokumentart a on a.code = d.art
                        where d.id > :nach and (d.s3_pdfa like :archiv or exists (select 1 from dokument_datei f
                            where f.dokument_id = d.id and f.s3_schluessel like :archiv))
                        union all
                        select t.id, 'ARCHIVIERT', t.gesetzliche_pflicht, t.aufbewahren_bis, false,
                            t.archiv_schluessel, t.archiv_version, t.sha256, t.abgeschlossen, true, t.sperre_bis
                        from stapel t
                        where t.id > :nach and t.status = 'ABGESCHLOSSEN' and t.archiv_schluessel like :archiv
                        order by 1 limit :anzahl""")
                .setParameter("nach", nach.orElse(KLEINSTE))
                .setParameter("archiv", ARCHIV).setParameter("anzahl", anzahl);
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = abfrage.getResultList();
        if (zeilen.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<Datei>> dateien = new LinkedHashMap<>();
        zeilen.forEach(z -> dateien.put((UUID) z[0], new ArrayList<>()));
        Set<UUID> dokumentIds = new HashSet<>();
        zeilen.stream().filter(z -> !(Boolean) z[9]).forEach(z -> dokumentIds.add((UUID) z[0]));
        if (!dokumentIds.isEmpty()) {
            @SuppressWarnings("unchecked")
            List<Object[]> dateiZeilen = em().createNativeQuery("""
                            select dokument_id, s3_schluessel, s3_version, sha256, lower(rolle), nr, status = 'AKTIV'
                            from dokument_datei
                            where dokument_id in (:ids) and s3_schluessel like :archiv
                            order by dokument_id, rolle, nr""")
                    .setParameter("ids", dokumentIds).setParameter("archiv", ARCHIV).getResultList();
            dateiZeilen.forEach(z -> dateien.get((UUID) z[0]).add(datei(z[1], z[2], z[3], (String) z[4],
                    ((Number) z[5]).intValue(), (Boolean) z[6])));
        }
        List<Pruefdokument> ergebnis = new ArrayList<>();
        for (Object[] z : zeilen) {
            UUID id = (UUID) z[0];
            List<Datei> liste = dateien.get(id);
            if ((Boolean) z[9]) {
                // archiviertes Stapel-Original (Spec 09, Req 5.6): eine Datei, im Manifest als Variante «stapel»
                liste.add(datei(z[5], z[6], z[7], STAPEL, 1, true));
            } else if (z[5] instanceof String pdfa && pdfa.startsWith("archiv/")) {
                liste.add(datei(z[5], z[6], z[7], PDFA, 1, z[7] != null));
            }
            ergebnis.add(new Pruefdokument(id, DokumentStatus.valueOf((String) z[1]),
                    new Sperrvorgabe((Boolean) z[2], datum(z[3]), (Boolean) z[4]),
                    Optional.ofNullable(zeitpunkt(z[8])), Optional.ofNullable(datum(z[10])), liste));
        }
        return ergebnis;
    }

    @Override
    public Set<Bekannt> bekannte(Collection<String> schluessel) {
        if (schluessel.isEmpty()) {
            return Set.of();
        }
        zeitgrenze();
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                        select s3_schluessel, s3_version from dokument_datei
                        where s3_schluessel in (:k) and s3_version is not null
                        union all
                        select s3_pdfa, s3_version_pdfa from dokument
                        where s3_pdfa in (:k) and s3_version_pdfa is not null
                        union all
                        select archiv_schluessel, archiv_version from stapel
                        where archiv_schluessel in (:k) and archiv_version is not null""")
                .setParameter("k", new HashSet<>(schluessel)).getResultList();
        Set<Bekannt> bekannt = new HashSet<>();
        zeilen.forEach(z -> bekannt.add(new Bekannt((String) z[0], (String) z[1])));
        return bekannt;
    }

    @Override
    public Set<String> inArchivierung(Collection<String> schluessel) {
        if (schluessel.isEmpty()) {
            return Set.of();
        }
        zeitgrenze();
        @SuppressWarnings("unchecked")
        List<String> zeilen = em().createNativeQuery("""
                        select archiv_schluessel from stapel
                        where archiv_schluessel in (:k) and archiv_version is null and status = 'GETRENNT'""")
                .setParameter("k", new HashSet<>(schluessel)).getResultList();
        return new HashSet<>(zeilen);
    }

    @Override
    public Map<UUID, DokumentStatus> status(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        zeitgrenze();
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("select id, status from dokument where id in (:ids)")
                .setParameter("ids", new HashSet<>(ids)).getResultList();
        Map<UUID, DokumentStatus> status = new HashMap<>();
        zeilen.forEach(z -> status.put((UUID) z[0], DokumentStatus.valueOf((String) z[1])));
        return status;
    }

    private static Datei datei(Object schluessel, Object versionId, Object sha256, String variante, int nr,
                               boolean imManifest) {
        return new Datei((String) schluessel, Optional.ofNullable((String) versionId),
                Optional.ofNullable((String) sha256), variante, nr, imManifest);
    }

    private static Instant zeitpunkt(Object wert) {
        return switch (wert) {
            case null -> null;
            case Instant i -> i;
            case OffsetDateTime o -> o.toInstant();
            case Timestamp t -> t.toInstant();
            default -> throw new IllegalStateException("Unerwarteter Typ für einen Zeitpunkt: "
                    + wert.getClass().getName());
        };
    }

    private void zeitgrenze() {
        em().createNativeQuery("select set_config('statement_timeout', '"
                + PanacheDokumentVerarbeitung.ZEITGRENZE + "', true)").getSingleResult();
    }

    private static LocalDate datum(Object wert) {
        return switch (wert) {
            case null -> null;
            case LocalDate l -> l;
            case Date d -> d.toLocalDate();
            default -> throw new IllegalStateException("Unerwarteter Typ für ein Datum: " + wert.getClass().getName());
        };
    }

    private static EntityManager em() {
        return DokumentEintrag.getEntityManager();
    }
}
