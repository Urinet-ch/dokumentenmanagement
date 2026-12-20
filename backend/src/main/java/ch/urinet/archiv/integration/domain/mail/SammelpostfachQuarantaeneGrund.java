package ch.urinet.archiv.integration.domain.mail;

/** Neutrale Quarantänegründe des Sammelpostfachs (Requirement 16.4). */
public enum SammelpostfachQuarantaeneGrund {
    NICHT_BESTAETIGT,
    ABSENDER,
    BETREFF_ABWEICHEND,
    MESSAGE_ID_ABSENDER_ABWEICHEND,
    ZERLEGUNG
}
