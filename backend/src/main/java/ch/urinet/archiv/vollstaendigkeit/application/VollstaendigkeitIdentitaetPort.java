package ch.urinet.archiv.vollstaendigkeit.application;

import java.util.UUID;

public interface VollstaendigkeitIdentitaetPort {

    UUID gruppe(byte[] geheimnis, String regel, String art, String gruppenschluessel);

    VollstaendigkeitBegruendungen.Schluessel luecke(
            byte[] geheimnis, String regel, int geschaeftsjahr, String art, String gruppe, String fehlend);
}
