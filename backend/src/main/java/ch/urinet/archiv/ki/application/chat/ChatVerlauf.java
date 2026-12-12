package ch.urinet.archiv.ki.application.chat;

import ch.urinet.archiv.gemeinsam.domain.FachFehler;
import ch.urinet.archiv.gemeinsam.domain.Fehlercode;
import ch.urinet.archiv.ki.application.WissenschatZugang;
import ch.urinet.archiv.ki.domain.chat.ChatNachricht;
import ch.urinet.archiv.ki.domain.chat.ChatRolle;
import ch.urinet.archiv.ki.domain.chat.Chatmodus;
import ch.urinet.archiv.ki.domain.chat.Gespraech;
import ch.urinet.archiv.ki.domain.chat.GespraechKopf;
import ch.urinet.archiv.ki.domain.chat.Quelle;
import ch.urinet.archiv.ki.domain.chat.VerlaufEintrag;
import ch.urinet.archiv.sicherheit.application.Sichtbarkeit;
import ch.urinet.archiv.sicherheit.domain.Benutzer;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Gesprächsliste und Verlauf (design.md «Vertrag Welle 7», Verlauf): jeder sieht nur seine eigenen Gespräche, auch der
 * Inhaber keine fremden (Entscheid Fabian 14.11.2026, E3). Ein fremdes oder unbekanntes Gespräch ergibt 404.
 * <p>
 * Ohne Freischaltung der Wissensbasis (Spec 04, Req 22.6, 22.7) fehlen Gespräche im Modus {@code WISSEN} in der Liste,
 * ihr Verlauf ergibt 403 {@code WISSEN_NICHT_FREIGESCHALTET}; Gespräche im Modus {@code ARCHIV} bleiben lesbar.
 */
@ApplicationScoped
public class ChatVerlauf {

    public static final int LISTE = 20;
    public static final String ANTWORT_AUSGEBLENDET =
            "[Antwort ausgeblendet: Eine Quelle ist nicht mehr sichtbar.]";

    private final ChatSpeicher speicher;
    private final WissenschatZugang wissenschat;
    private final Sichtbarkeit dokumentSichtbarkeit;

    public ChatVerlauf(ChatSpeicher speicher, WissenschatZugang wissenschat,
                       Sichtbarkeit dokumentSichtbarkeit) {
        this.speicher = speicher;
        this.wissenschat = wissenschat;
        this.dokumentSichtbarkeit = dokumentSichtbarkeit;
    }

    public record SichtbarerVerlauf(Gespraech gespraech, Set<UUID> sichtbareDokumente) {
        public SichtbarerVerlauf {
            sichtbareDokumente = Set.copyOf(sichtbareDokumente);
        }
    }

    public record ModellVerlauf(List<VerlaufEintrag> verlauf, List<UUID> geseheneDokumente,
                               List<UUID> nummerierteTreffer, List<UUID> kontextDokumente) {
        public ModellVerlauf {
            verlauf = List.copyOf(verlauf);
            geseheneDokumente = List.copyOf(geseheneDokumente);
            nummerierteTreffer = List.copyOf(nummerierteTreffer);
            kontextDokumente = List.copyOf(kontextDokumente);
        }
    }

    public List<GespraechKopf> gespraeche(Benutzer benutzer) {
        List<GespraechKopf> liste = speicher.gespraeche(benutzer.id(), LISTE);
        return wissenVerfuegbar() ? liste
                : liste.stream().filter(kopf -> kopf.modus() != Chatmodus.WISSEN).toList();
    }

    public SichtbarerVerlauf gespraech(Benutzer benutzer, UUID id) {
        Gespraech gespraech = speicher.gespraech(id, benutzer.id())
                .orElseThrow(() -> new FachFehler(Fehlercode.NICHT_GEFUNDEN));
        if (gespraech.kopf().modus() == Chatmodus.WISSEN) {
            wissenschat.freischaltungPruefen();
        }
        List<ChatWerkzeugDokument> werkzeugDokumente = speicher.werkzeugDokumente(id);
        List<UUID> alleIds = new ArrayList<>(dokumentIds(gespraech.nachrichten()));
        werkzeugDokumente.stream().map(ChatWerkzeugDokument::dokumentId).filter(Objects::nonNull).forEach(alleIds::add);
        Set<UUID> sichtbareDokumente = dokumentSichtbarkeit.sichtbareDokumentIds(
                benutzer, alleIds);
        Map<Long, Set<UUID>> werkzeugIds = werkzeugIdsNachricht(werkzeugDokumente);
        Set<Long> unvollstaendigeNachrichten = unvollstaendigeNachrichten(werkzeugDokumente);
        List<ChatNachricht> nachrichten = gespraech.nachrichten().stream()
                .map(n -> antwortAusblenden(n, sichtbareDokumente, werkzeugIds, unvollstaendigeNachrichten)).toList();
        return new SichtbarerVerlauf(new Gespraech(gespraech.kopf(), nachrichten), sichtbareDokumente);
    }

    /** Verlauf für den nächsten Modellaufruf nach derselben aktuellen Dokumentensicht wie beim REST-Verlauf. */
    public ModellVerlauf fuerModell(Benutzer benutzer, UUID gespraech, int anzahl, boolean wissen) {
        List<ChatNachricht> nachrichten = speicher.verlaufNachrichten(gespraech, anzahl, wissen);
        List<ChatWerkzeugDokument> werkzeugDokumente = speicher.werkzeugDokumente(gespraech).stream()
                .filter(w -> wissen || !WerkzeugAuswahl.wissenswerkzeug(w.werkzeug())).toList();
        List<UUID> alleIds = new ArrayList<>(dokumentIds(nachrichten));
        werkzeugDokumente.stream().map(ChatWerkzeugDokument::dokumentId).filter(Objects::nonNull).forEach(alleIds::add);
        Set<UUID> sichtbareDokumente = dokumentSichtbarkeit.sichtbareDokumentIds(benutzer, alleIds);
        Map<Long, Set<UUID>> werkzeugIds = werkzeugIdsNachricht(werkzeugDokumente);
        Set<Long> unvollstaendigeNachrichten = unvollstaendigeNachrichten(werkzeugDokumente);

        List<ChatNachricht> sichtbareNachrichten = nachrichten.stream()
                .map(n -> antwortAusblenden(n, sichtbareDokumente, werkzeugIds, unvollstaendigeNachrichten)).toList();
        List<VerlaufEintrag> verlauf = VerlaufEintrag.normalisieren(sichtbareNachrichten.stream()
                .map(n -> new VerlaufEintrag(n.rolle(), n.inhalt())).toList());
        Set<UUID> kontextDokumente = new LinkedHashSet<>();
        boolean begonnen = false;
        for (int i = 0; i < sichtbareNachrichten.size(); i++) {
            ChatNachricht n = sichtbareNachrichten.get(i);
            if (n.rolle() == ChatRolle.BENUTZER) {
                begonnen = true;
            } else if (begonnen && n == nachrichten.get(i)) {
                // Nur unveränderte Einträge werden in den Kontext übernommen.
                n.quellen().forEach(q -> kontextDokumente.addAll(dokumentIds(q)));
                kontextDokumente.addAll(werkzeugIds.getOrDefault(n.id(), Set.of()));
                n.kontextDokumente().ifPresent(kontextDokumente::addAll);
            }
        }
        List<ChatWerkzeugDokument> sichtbareWerkzeugDokumente = werkzeugDokumente.stream()
                .filter(w -> w.dokumentId() != null && sichtbareDokumente.contains(w.dokumentId())).toList();
        List<UUID> geseheneDokumente = sichtbareWerkzeugDokumente.stream()
                .map(ChatWerkzeugDokument::dokumentId).distinct().toList();
        List<UUID> nummerierteTreffer = sichtbareWerkzeugDokumente.stream()
                .filter(w -> WerkzeugAuswahl.DOKUMENTE_SUCHEN.equals(w.werkzeug()))
                .map(ChatWerkzeugDokument::dokumentId).distinct().toList();
        return new ModellVerlauf(verlauf, geseheneDokumente, nummerierteTreffer, List.copyOf(kontextDokumente));
    }

    private static ChatNachricht antwortAusblenden(ChatNachricht nachricht, Set<UUID> sichtbareDokumente,
                                                   Map<Long, Set<UUID>> werkzeugIds,
                                                   Set<Long> unvollstaendigeNachrichten) {
        boolean quelleUnsichtbar = nachricht.quellen().stream().flatMap(q -> dokumentIds(q).stream())
                .anyMatch(id -> !sichtbareDokumente.contains(id));
        boolean werkzeugquelleUnsichtbar = werkzeugIds.getOrDefault(nachricht.id(), Set.of()).stream()
                .anyMatch(id -> !sichtbareDokumente.contains(id));
        boolean unvollstaendig = unvollstaendigeNachrichten.contains(nachricht.id());
        boolean kontextUnsichtbar = nachricht.kontextDokumente().isEmpty()
                || nachricht.kontextDokumente().orElseThrow().stream()
                .anyMatch(id -> !sichtbareDokumente.contains(id));
        if (nachricht.rolle() != ChatRolle.ASSISTENT
                || (!quelleUnsichtbar && !werkzeugquelleUnsichtbar && !unvollstaendig && !kontextUnsichtbar)) {
            return nachricht;
        }
        return new ChatNachricht(nachricht.id(), nachricht.rolle(), ANTWORT_AUSGEBLENDET,
                nachricht.quellen().stream().filter(q -> !(q instanceof Quelle.Stand)).toList(),
                nachricht.status(), nachricht.zeit(), false);
    }

    private static Map<Long, Set<UUID>> werkzeugIdsNachricht(List<ChatWerkzeugDokument> dokumente) {
        return dokumente.stream().filter(d -> d.dokumentId() != null).collect(Collectors.groupingBy(
                ChatWerkzeugDokument::nachrichtId,
                Collectors.mapping(ChatWerkzeugDokument::dokumentId, Collectors.toUnmodifiableSet())));
    }

    private static Set<Long> unvollstaendigeNachrichten(List<ChatWerkzeugDokument> dokumente) {
        return dokumente.stream().filter(ChatWerkzeugDokument::sichtUnvollstaendig)
                .map(ChatWerkzeugDokument::nachrichtId).collect(Collectors.toUnmodifiableSet());
    }

    private static Set<UUID> dokumentIds(Collection<ChatNachricht> nachrichten) {
        Set<UUID> ids = new LinkedHashSet<>();
        nachrichten.stream().flatMap(n -> n.quellen().stream()).forEach(q -> ids.addAll(dokumentIds(q)));
        nachrichten.forEach(n -> n.kontextDokumente().ifPresent(ids::addAll));
        return Set.copyOf(ids);
    }

    private static Set<UUID> dokumentIds(Quelle quelle) {
        return switch (quelle) {
            case Quelle.Dokument d -> Set.of(d.id());
            case Quelle.Wissen w -> w.dokumente().stream().map(Quelle.Dokument::id)
                    .collect(Collectors.toUnmodifiableSet());
            case Quelle.Stand ignored -> Set.of();
        };
    }

    /**
     * Wissen für den Mandanten der Anfrage freigeschaltet? Ohne Freischaltung zeigt der Verlauf Quellen auf
     * Wissensseiten ohne Titel und Link und bietet keine Analyse an (Spec 04, Req 22.5, 22.7).
     */
    public boolean wissenVerfuegbar() {
        return wissenschat.freigeschaltet();
    }
}
