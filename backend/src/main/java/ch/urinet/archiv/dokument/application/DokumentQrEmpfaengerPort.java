package ch.urinet.archiv.dokument.application;

import ch.urinet.archiv.ablage.domain.Ablageort;
import ch.urinet.archiv.dokument.application.DokumentVerarbeitungPort.SwissQrDaten;

import java.util.List;
import java.util.UUID;

/** Zugriff auf PDF/A-Dateien und QR-Daten für die idempotente Nachberechnung des Zahlungsempfängers. */
public interface DokumentQrEmpfaengerPort {

    /** {@code ort} ist {@code null}, wenn der gespeicherte Schlüssel keinen bekannten Ablageort hat. */
    record Kandidat(UUID id, int jahr, Ablageort ort, String s3Schluessel, String s3Version, String sha256) {
    }

    /** Liefert Dokumente ohne gespeicherten Zahlungsempfänger, nach ID fortgesetzt. */
    List<Kandidat> kandidaten(UUID nachId, int limit);

    /** Ergänzt QR-Daten nur, wenn der Empfänger noch fehlt und die gelesene PDF/A-Version unverändert ist. */
    boolean qrDatenErgaenzen(Kandidat kandidat, SwissQrDaten qrDaten);
}
