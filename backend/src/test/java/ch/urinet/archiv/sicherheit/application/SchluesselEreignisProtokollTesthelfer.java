package ch.urinet.archiv.sicherheit.application;

import ch.urinet.archiv.mandant.domain.MandantCode;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnis;
import ch.urinet.archiv.protokoll.application.BenutzerVerzeichnisPflege;
import ch.urinet.archiv.protokoll.application.ZugriffProtokoll;
import ch.urinet.archiv.protokoll.domain.VerzeichnisEintrag;

import java.util.List;
import java.util.Optional;

public final class SchluesselEreignisProtokollTesthelfer {

    private SchluesselEreignisProtokollTesthelfer() {
    }

    public static SchluesselEreignisProtokoll mitProtokoll(ZugriffProtokoll protokoll) {
        return new SchluesselEreignisProtokoll(protokoll, new SchluesselEreignisSchreiber(protokoll),
                benutzerVerzeichnis(null, null), Optional::empty);
    }

    public static BenutzerVerzeichnisPflege benutzerVerzeichnis(String kennung, String name) {
        return new BenutzerVerzeichnisPflege(new BenutzerVerzeichnis() {
            @Override
            public Optional<VerzeichnisEintrag> letzter(Optional<MandantCode> mandant, String benutzer) {
                if (!benutzer.equals(kennung) || name == null) {
                    return Optional.empty();
                }
                return Optional.of(new VerzeichnisEintrag(1, java.time.Instant.EPOCH, kennung, Optional.of(name),
                        Optional.of("INHABER"), java.time.Instant.EPOCH, Optional.empty(),
                        VerzeichnisEintrag.Anlass.AKTION, Optional.empty()));
            }

            @Override
            public void einfuegen(Optional<MandantCode> mandant, Neu neu) {
            }

            @Override
            public List<VerzeichnisEintrag> liste() {
                return List.of();
            }

            @Override
            public void sperren(Optional<MandantCode> mandant, String benutzer, Sperre sperre) {
            }
        });
    }
}
