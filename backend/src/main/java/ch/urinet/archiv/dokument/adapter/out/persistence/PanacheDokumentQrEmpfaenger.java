package ch.urinet.archiv.dokument.adapter.out.persistence;

import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.dokument.application.DokumentQrEmpfaengerPort;
import ch.urinet.archiv.dokument.application.DokumentQrEmpfaengerPort.Kandidat;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.SwissQrDaten;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Liest und ergänzt QR-Daten im Schema des aktuellen Mandanten. Dokumente mit offenem oder laufendem
 * {@code KI_VORSCHLAG}-Auftrag oder mit offener, nicht abgelaufener {@code klassifizierung_sperre} bleiben aussen vor,
 * weil {@code version + 1} den laufenden Vorschlag bzw. das Zurückschreiben vom Mac (409) sonst an seiner
 * Versionsprüfung scheitern liesse.
 */
@ApplicationScoped
@Transactional(Transactional.TxType.REQUIRES_NEW)
public class PanacheDokumentQrEmpfaenger implements DokumentQrEmpfaengerPort {

    private final Instance<EntityManager> entityManager;

    public PanacheDokumentQrEmpfaenger(Instance<EntityManager> entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public List<Kandidat> kandidaten(UUID nachId, int limit) {
        if (limit < 1 || limit > 500) {
            throw new IllegalArgumentException("Ungültige Seitengrösse");
        }
        @SuppressWarnings("unchecked")
        List<Object[]> zeilen = em().createNativeQuery("""
                        select id, extract(year from eingang at time zone 'Europe/Zurich')::int,
                            s3_pdfa, s3_version_pdfa, sha256_pdfa
                        from dokument
                        where id > :nachId and status <> 'VERWORFEN' and not pdfa_fehlt
                            and s3_pdfa is not null and s3_version_pdfa is not null and sha256_pdfa is not null
                            and nullif(btrim(qr_daten #>> '{qrCode,zahlungsempfaenger}'), '') is null
                            and not exists (select 1 from public.auftrag a
                                join public.mandant m on m.code = a.mandant
                                where m.schema_name = current_schema()
                                    and a.typ = 'KI_VORSCHLAG' and a.status in ('OFFEN', 'LAEUFT')
                                    and a.nutzlast->>'dokumentId' = dokument.id::text)
                            and not exists (select 1 from klassifizierung_sperre s
                                where s.dokument_id = dokument.id and s.status = 'OFFEN'
                                    and s.ablauf > clock_timestamp())
                        order by id limit :limit""")
                .setParameter("nachId", nachId)
                .setParameter("limit", limit)
                .getResultList();
        return zeilen.stream().map(PanacheDokumentQrEmpfaenger::kandidat).toList();
    }

    @Override
    public boolean qrDatenErgaenzen(Kandidat kandidat, SwissQrDaten qrDaten) {
        if (qrDaten == null || !qrDaten.gueltig() || qrDaten.qrCode() == null
                || qrDaten.qrCode().zahlungsempfaenger() == null
                || qrDaten.qrCode().zahlungsempfaenger().isBlank()) {
            throw new IllegalArgumentException("Nur ein gültiger QR-Code mit Zahlungsempfänger kann gespeichert werden");
        }
        return em().createNativeQuery("""
                        update dokument
                        set qr_daten = coalesce(qr_daten, '{}'::jsonb) || cast(:qrDaten as jsonb),
                            version = version + 1, geaendert = clock_timestamp()
                        where id = :id and s3_pdfa = :schluessel and s3_version_pdfa = :s3Version
                            and sha256_pdfa = :sha256 and status <> 'VERWORFEN'
                            and nullif(btrim(qr_daten #>> '{qrCode,zahlungsempfaenger}'), '') is null
                            and not exists (select 1 from public.auftrag a
                                join public.mandant m on m.code = a.mandant
                                where m.schema_name = current_schema()
                                    and a.typ = 'KI_VORSCHLAG' and a.status in ('OFFEN', 'LAEUFT')
                                    and a.nutzlast->>'dokumentId' = dokument.id::text)
                            and not exists (select 1 from klassifizierung_sperre s
                                where s.dokument_id = dokument.id and s.status = 'OFFEN'
                                    and s.ablauf > clock_timestamp())""")
                .setParameter("qrDaten", PanacheDokumentVerarbeitung.qrJson(qrDaten))
                .setParameter("id", kandidat.id())
                .setParameter("schluessel", kandidat.s3Schluessel())
                .setParameter("s3Version", kandidat.s3Version())
                .setParameter("sha256", kandidat.sha256())
                .executeUpdate() == 1;
    }

    private static Kandidat kandidat(Object[] zeile) {
        String schluessel = (String) zeile[2];
        Ablageort ort;
        if (schluessel.startsWith("archiv/")) {
            ort = Ablageort.ARCHIV;
        } else if (schluessel.startsWith("eingang/")) {
            ort = Ablageort.EINGANG;
        } else {
            // unbekannter Präfix: Der Lauf zählt das Dokument als «nicht lesbar», statt an der ganzen Seite zu scheitern
            ort = null;
        }
        return new Kandidat((UUID) zeile[0], ((Number) zeile[1]).intValue(), ort, schluessel,
                (String) zeile[3], (String) zeile[4]);
    }

    private EntityManager em() {
        return entityManager.get();
    }
}
