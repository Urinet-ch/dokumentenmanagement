package ch.urinet.archiv.stapel.application;

import ch.urinet.archiv.ablage.domain.AbgelegteDatei;
import ch.urinet.archiv.mandant.domain.MandantCode;

import java.util.UUID;

public interface StapelEmpfangSpeicher {
    void empfangen(UUID id, String sha256);

    boolean vorhanden(String sha256);

    void dublette(UUID id, String sha256);

    void anlegen(MandantCode mandant, UUID id, ScanProfil profil, String sha256, int seiten, String dateiname,
                 AbgelegteDatei datei);

    void fehler(UUID id, String grund);

    void sftpSitzungskontingentAlarm(UUID id);
}
