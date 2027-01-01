package ch.urinet.archiv.ki.adapter.out.persistence;

import ch.urinet.archiv.ki.adapter.json.ChatJson;
import ch.urinet.archiv.ki.application.chat.ChatSpeicher;
import ch.urinet.archiv.ki.application.chat.ChatAnalyseDaten;
import ch.urinet.archiv.ki.application.chat.ChatAnalyseLesen;
import ch.urinet.archiv.ki.application.chat.ChatWerkzeugDokument;
import ch.urinet.archiv.ki.application.chat.WiederholteAntwort;
import ch.urinet.archiv.ki.domain.chat.Aufgeraeumt;
import ch.urinet.archiv.ki.domain.chat.ChatAntwort;
import ch.urinet.archiv.ki.domain.chat.ChatBewertung;
import ch.urinet.archiv.ki.domain.chat.ChatEreignis;
import ch.urinet.archiv.ki.domain.chat.ChatSteuerBewertung;
import ch.urinet.archiv.ki.domain.chat.Chatmodus;
import ch.urinet.archiv.ki.domain.chat.ChatNachricht;
import ch.urinet.archiv.ki.domain.chat.ChatRolle;
import ch.urinet.archiv.ki.domain.chat.ChatStatus;
import ch.urinet.archiv.ki.domain.chat.Gespraech;
import ch.urinet.archiv.ki.domain.chat.GespraechKopf;
import ch.urinet.archiv.ki.domain.chat.Quelle;
import ch.urinet.archiv.mandant.application.MandantAufloesung;
import io.agroal.api.AgroalDataSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * {@code m_<code>.chat_gespraech} und {@code chat_nachricht} des Mandanten aus Anmeldung oder Kontext (Changeset 027,
 * Schema immer qualifiziert). Jede Anweisung mit eigener Zeitgrenze ({@value #ZEITGRENZE_S} s). Verbindungen nur je
 * Anweisung bzw. bis zum Ende der Transaktion, nie über den Stream.
 */
@ApplicationScoped
public class JdbcChatSpeicher implements ChatSpeicher {

    static final int ZEITGRENZE_S = 30;
    private static final Pattern SCHEMA = Pattern.compile("^m_[a-z0-9_]+$");
    private static final ZoneId ZUERICH = ZoneId.of("Europe/Zurich");
    private static final Logger LOG = Logger.getLogger(JdbcChatSpeicher.class);

    private final Instance<AgroalDataSource> datenquelle;
    private final MandantAufloesung aufloesung;

    public JdbcChatSpeicher(Instance<AgroalDataSource> datenquelle, MandantAufloesung aufloesung) {
        this.datenquelle = datenquelle;
        this.aufloesung = aufloesung;
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void benutzerSperren(String benutzer) {
        String s = schema();
        abfragen("select pg_advisory_xact_lock(hashtextextended(?, 0))", z -> null, "chat:" + s + ":" + benutzer);
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public Optional<Chatmodus> gespraechSperren(UUID gespraech, String benutzer) {
        return abfragen("select modus from " + schema() + ".chat_gespraech where id = ? and benutzer = ? for update",
                z -> Chatmodus.valueOf(z.getString(1)), gespraech, benutzer).stream().findFirst();
    }

    @Override
    public Optional<Instant> grenzFrage(String benutzer, Instant seit, int grenze) {
        String s = schema();
        return abfragen("select zeit from (select n.zeit from " + s + ".chat_nachricht n join " + s
                        + ".chat_gespraech g on g.id = n.gespraech_id "
                        + "where g.benutzer = ? and n.rolle = 'BENUTZER' and n.zeit > ? union all "
                        + "select zeit from " + s + ".chat_frage_limit where benutzer = ? and zeit > ?) fragen "
                        + "order by zeit desc offset ? limit 1",
                z -> z.getTimestamp(1).toInstant(), benutzer, Timestamp.from(seit), benutzer,
                Timestamp.from(seit), grenze - 1)
                .stream().findFirst();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void frageRegistrieren(UUID lauf, UUID gespraech, String benutzer, Instant zeit) {
        String s = schema();
        aendern("delete from " + s + ".chat_frage_limit where zeit <= ?",
                Timestamp.from(zeit.minus(Duration.ofHours(1))));
        aendern("insert into " + s + ".chat_frage_limit (lauf_id, benutzer, zeit) values (?, ?, ?)",
                lauf, benutzer, Timestamp.from(zeit));
        geaendert(s, gespraech, zeit);
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void steuerwerkzeugVormerken(UUID gespraech, UUID lauf) {
        String s = schema();
        if (aendern("update " + schema() + ".chat_gespraech set verlauf_vollstaendig = false where id = ?",
                gespraech) != 1) {
            throw new IllegalStateException("Gespräch nicht vorhanden");
        }
        if (aendern("update " + s + ".chat_frage_limit set steuerantwort = true where lauf_id = ?", lauf) != 1) {
            throw new IllegalStateException("Chat-Lauf nicht vorhanden");
        }
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public boolean steuerlaufBewertungSperren(UUID lauf, String benutzer) {
        return !abfragen("select lauf_id from " + schema()
                        + ".chat_frage_limit where lauf_id = ? and benutzer = ? and steuerantwort for update",
                rs -> rs.getObject(1, UUID.class), lauf, benutzer).isEmpty();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void steuerBewertungSpeichern(ChatSteuerBewertung bewertung) {
        aendern("insert into " + schema() + ".chat_steuer_bewertung "
                        + "(lauf_id, rolle, kennzeichen, sterne, grund, zeit) "
                        + "values (?, ?, ?, ?, ?, ?) on conflict (lauf_id) do update set "
                        + "rolle = excluded.rolle, kennzeichen = excluded.kennzeichen, sterne = excluded.sterne, "
                        + "grund = excluded.grund",
                bewertung.laufId(), bewertung.rolle(), ChatSteuerBewertung.KENNZEICHEN,
                bewertung.sterne(), bewertung.grund() == null ? null : bewertung.grund().name(),
                Timestamp.from(bewertung.zeit()));
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public long durchgangSpeichern(UUID lauf, UUID gespraech, String frage, Instant frageZeit, ChatAntwort antwort,
                                   Instant antwortZeit, UUID wiederholung) {
        String s = schema();
        titelSetzenWennLeer(gespraech, ch.urinet.archiv.ki.domain.chat.Gespraechstitel.aus(frage));
        frageSpeichern(gespraech, frage, frageZeit);
        long id = antwortEinfuegen(s, gespraech, antwort, antwortZeit);
        if (wiederholung != null) {
            aendern("update " + s + ".chat_nachricht set wiederholung_id = ? where id = ?", wiederholung, id);
        }
        aendern("delete from " + s + ".chat_frage_limit where lauf_id = ?", lauf);
        return id;
    }

    @Override
    public Optional<WiederholteAntwort> wiederholteAntwort(UUID wiederholung, String benutzer) {
        String s = schema();
        return abfragen("select g.id, n.id, n.tokens_ein, n.tokens_aus from " + s + ".chat_nachricht n join " + s
                        + ".chat_gespraech g on g.id = n.gespraech_id where n.wiederholung_id = ? and g.benutzer = ?",
                z -> {
                    Integer ein = z.getObject(3, Integer.class);
                    Integer aus = z.getObject(4, Integer.class);
                    return new WiederholteAntwort(z.getObject(1, UUID.class), z.getLong(2),
                            ein == null || aus == null ? Optional.empty() : Optional.of(new ChatEreignis.Ende(ein, aus)));
                }, wiederholung, benutzer).stream().findFirst();
    }

    @Override
    public void gespraechAnlegen(UUID id, String benutzer, String titel, Chatmodus modus, Instant zeit) {
        aendern("insert into " + schema() + ".chat_gespraech "
                + "(id, benutzer, titel, modus, erstellt, geaendert, verlauf_vollstaendig) "
                + "values (?, ?, ?, ?, ?, ?, true)", id, benutzer, titel, modus.name(), Timestamp.from(zeit),
                Timestamp.from(zeit));
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public Optional<UUID> leeresGespraechSperren(String benutzer, Chatmodus modus) {
        String s = schema();
        return abfragen("select id from " + s + ".chat_gespraech g where g.benutzer = ? and g.modus = ? "
                        + "and g.verlauf_vollstaendig "
                        + "and not exists (select 1 from " + s + ".chat_nachricht n where n.gespraech_id = g.id) "
                        + "order by g.erstellt desc, g.id limit 1 for update of g",
                z -> z.getObject(1, UUID.class), benutzer, modus.name()).stream().findFirst();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void titelSetzenWennLeer(UUID gespraech, String titel) {
        String s = schema();
        aendern("update " + s + ".chat_gespraech g set titel = ? where g.id = ? and not exists "
                + "(select 1 from " + s + ".chat_nachricht n where n.gespraech_id = g.id)", titel, gespraech);
    }

    @Override
    public List<ChatNachricht> verlaufNachrichten(UUID gespraech, int anzahl, boolean wissen) {
        String s = schema();
        String wissenFilter = wissen ? "" : """
                and not (n.rolle = 'ASSISTENT' and exists (
                    select 1 from %1$s.chat_nachricht w
                    where w.gespraech_id = n.gespraech_id and w.rolle = 'ASSISTENT' and w.id <= n.id
                      and coalesce(jsonb_path_exists(w.werkzeuge,
                          '$[*] ? (@.name starts with "wissen_")'), false)
                ))
                """.formatted(s);
        List<ChatNachricht> neueste = abfragen("select n.id, n.rolle, n.inhalt, n.quellen::text, n.status, n.zeit, "
                        + "n.kontext_dokumente::text "
                        + "from " + s + ".chat_nachricht n where n.gespraech_id = ? and n.inhalt <> '' "
                        + wissenFilter + "order by n.id desc limit ?",
                z -> {
                    ChatRolle rolle = ChatRolle.valueOf(z.getString(2));
                    return new ChatNachricht(z.getLong(1), rolle, z.getString(3),
                            ChatJson.quellenLesen(z.getString(4)), Optional.ofNullable(z.getString(5))
                            .map(ChatStatus::valueOf), z.getTimestamp(6).toInstant(), false,
                            kontextDokumenteLesen(z.getLong(1), rolle, z.getString(7)));
                },
                gespraech, anzahl);
        List<ChatNachricht> verlauf = new ArrayList<>(neueste);
        Collections.reverse(verlauf);
        return verlauf;
    }

    @Override
    public List<ChatWerkzeugDokument> werkzeugDokumente(UUID gespraech) {
        String s = schema();
        return abfragen("select nachricht.id, aufruf.wert ->> 'name', dokument.id::uuid, "
                        + "(aufruf.wert ->> 'name' in ('kennzahl', 'offene_posten', 'vollstaendigkeit') "
                        + "and aufruf.wert -> 'sichtVollstaendig' is distinct from 'true'::jsonb) from " + s
                        + ".chat_nachricht nachricht "
                        + "cross join lateral jsonb_array_elements(nachricht.werkzeuge) with ordinality "
                        + "as aufruf(wert, nr_aufruf) "
                        + "left join lateral jsonb_array_elements_text(aufruf.wert -> 'dokumentIds') "
                        + "with ordinality as dokument(id, nr_dokument) on true "
                        + "where nachricht.gespraech_id = ? and nachricht.rolle = 'ASSISTENT' "
                        + "and (dokument.id is not null or (aufruf.wert ->> 'name' in ('kennzahl', 'offene_posten', 'vollstaendigkeit') "
                        + "and aufruf.wert -> 'sichtVollstaendig' is distinct from 'true'::jsonb)) "
                        + "order by nachricht.id, aufruf.nr_aufruf, dokument.nr_dokument",
                z -> new ChatWerkzeugDokument(z.getLong(1), z.getString(2), z.getObject(3, UUID.class),
                        z.getBoolean(4)), gespraech);
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void frageSpeichern(UUID gespraech, String frage, Instant zeit) {
        String s = schema();
        aendern("insert into " + s + ".chat_nachricht (gespraech_id, rolle, inhalt, zeit) values (?, 'BENUTZER', ?, ?)",
                gespraech, frage, Timestamp.from(zeit));
        geaendert(s, gespraech, zeit);
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public long antwortSpeichern(UUID gespraech, ChatAntwort antwort, Instant zeit) {
        String s = schema();
        return antwortEinfuegen(s, gespraech, antwort, zeit);
    }

    private long antwortEinfuegen(String s, UUID gespraech, ChatAntwort antwort, Instant zeit) {
        long id = abfragen("insert into " + s + ".chat_nachricht (gespraech_id, rolle, inhalt, werkzeuge, quellen, tokens_ein, "
                        + "tokens_aus, status, zeit, kontext_vollstaendig, zeit_bis_erster_text_ms, modellkennung, "
                        + "systemprompt_version, kontext_dokumente) "
                        + "values (?, 'ASSISTENT', ?, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb) returning id",
                z -> z.getLong(1),
                gespraech, antwort.inhalt(), ChatJson.werkzeuge(antwort.werkzeuge()), ChatJson.quellen(antwort.quellen()),
                antwort.tokens().map(t -> (Object) t.tokensEin()).orElse(Leer.INT),
                antwort.tokens().map(t -> (Object) t.tokensAus()).orElse(Leer.INT), antwort.status().name(),
                Timestamp.from(zeit), antwort.kontextVollstaendig(), antwort.zeitBisErstemTextMs(),
                antwort.modellkennung(), antwort.systempromptVersion(), ChatJson.dokumentIds(antwort.kontextDokumente())).getFirst();
        geaendert(s, gespraech, zeit);
        return id;
    }

    @Override
    public List<GespraechKopf> gespraeche(String benutzer, int anzahl) {
        String s = schema();
        // ein angelegtes, noch nicht gefragtes Gespräch erscheint erst mit seiner ersten Frage in der Liste
        return abfragen("select id, titel, geaendert, modus from " + s + ".chat_gespraech g where benutzer = ? "
                        + "and exists (select 1 from " + s + ".chat_nachricht n where n.gespraech_id = g.id) "
                        + "order by geaendert desc, id limit ?",
                z -> new GespraechKopf(z.getObject(1, UUID.class), z.getString(2), z.getTimestamp(3).toInstant(),
                        Chatmodus.valueOf(z.getString(4))),
                benutzer, anzahl);
    }

    @Override
    public Optional<Gespraech> gespraech(UUID id, String benutzer) {
        String s = schema();
        Optional<GespraechKopf> kopf = abfragen("select id, titel, geaendert, modus from " + s + ".chat_gespraech "
                        + "where id = ? and benutzer = ?",
                z -> new GespraechKopf(z.getObject(1, UUID.class), z.getString(2), z.getTimestamp(3).toInstant(),
                        Chatmodus.valueOf(z.getString(4))),
                id, benutzer).stream().findFirst();
        return kopf.map(k -> {
            record Zeile(long id, ChatRolle rolle, String inhalt, String quellen, String status, Instant zeit,
                         boolean nachweis, String werkzeuge, boolean verlauf, String kontextDokumente) { }
            List<Zeile> zeilen = abfragen("select n.id, n.rolle, n.inhalt, n.quellen::text, n.status, n.zeit, "
                            + "n.kontext_vollstaendig, n.werkzeuge::text, g.verlauf_vollstaendig, n.kontext_dokumente::text from " + s
                            + ".chat_nachricht n join " + s + ".chat_gespraech g on g.id = n.gespraech_id "
                            + "where n.gespraech_id = ? and g.benutzer = ? order by n.id",
                    z -> new Zeile(z.getLong(1), ChatRolle.valueOf(z.getString(2)), z.getString(3), z.getString(4),
                            z.getString(5), z.getTimestamp(6).toInstant(), z.getBoolean(7), z.getString(8),
                            z.getBoolean(9), z.getString(10)), id, benutzer);
            List<ChatNachricht> nachrichten = new ArrayList<>();
            boolean erlaubt = true;
            for (Zeile z : zeilen) {
                erlaubt &= z.verlauf();
                if (z.rolle() == ChatRolle.ASSISTENT) {
                    erlaubt &= z.nachweis();
                    if (erlaubt) {
                        erlaubt = ChatJson.analyseWerkzeugeLesen(z.werkzeuge()).stream()
                                .allMatch(ChatAnalyseLesen::werkzeugZulaessig);
                    }
                }
                nachrichten.add(new ChatNachricht(z.id(), z.rolle(), z.inhalt(), ChatJson.quellenLesen(z.quellen()),
                        Optional.ofNullable(z.status()).map(ChatStatus::valueOf), z.zeit(),
                        erlaubt && z.rolle() == ChatRolle.ASSISTENT && "OK".equals(z.status()),
                        kontextDokumenteLesen(z.id(), z.rolle(), z.kontextDokumente())));
            }
            return new Gespraech(k, nachrichten);
        });
    }

    private static Optional<List<UUID>> kontextDokumenteLesen(long nachrichtId, ChatRolle rolle, String json) {
        if (rolle != ChatRolle.ASSISTENT) {
            return Optional.empty();
        }
        try {
            return Optional.of(ChatJson.dokumentIdsLesen(json));
        } catch (IllegalStateException e) {
            LOG.warnf("Chat-Kontextnachweis der Nachricht %d ist unlesbar; Antwort wird ausgeblendet", nachrichtId);
            return Optional.empty();
        }
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public Optional<ChatAnalyseDaten> analyseDaten(long nachrichtId, String benutzer) {
        String s = schema();
        record Ziel(UUID gespraech, String inhalt, String status, boolean vollstaendig, String quellen,
                    String kontextDokumente) { }
        Optional<Ziel> ziel = abfragen("select g.id, n.inhalt, n.status, g.verlauf_vollstaendig, n.quellen::text, "
                        + "n.kontext_dokumente::text "
                        + "from " + s + ".chat_nachricht n join " + s
                        + ".chat_gespraech g on g.id = n.gespraech_id "
                        + "where n.id = ? and n.rolle = 'ASSISTENT' and g.benutzer = ? for update of g",
                z -> new Ziel(z.getObject(1, UUID.class), z.getString(2), z.getString(3), z.getBoolean(4),
                        z.getString(5), z.getString(6)), nachrichtId, benutzer).stream().findFirst();
        if (ziel.isEmpty()) {
            return Optional.empty();
        }
        record Antwort(boolean vollstaendig, String werkzeuge) { }
        List<Antwort> antworten = abfragen("select kontext_vollstaendig, werkzeuge::text from " + s
                        + ".chat_nachricht where gespraech_id = ? and rolle = 'ASSISTENT' and id <= ? order by id",
                z -> new Antwort(z.getBoolean(1), z.getString(2)), ziel.get().gespraech(), nachrichtId);
        boolean vollstaendig = ziel.get().vollstaendig() && ziel.get().kontextDokumente() != null
                && antworten.stream().allMatch(Antwort::vollstaendig);
        List<ChatAnalyseDaten.Werkzeug> werkzeuge = vollstaendig
                ? antworten.stream().flatMap(a -> ChatJson.analyseWerkzeugeLesen(a.werkzeuge()).stream()).toList()
                : List.of();
        List<ChatAnalyseDaten.Quelle> quellen = new ArrayList<>();
        if (vollstaendig) {
            for (Quelle quelle : ChatJson.quellenLesen(ziel.get().quellen())) {
                switch (quelle) {
                    case Quelle.Dokument d -> quellen.add(new ChatAnalyseDaten.Quelle(d.id(), null));
                    case Quelle.Wissen w -> {
                        quellen.add(new ChatAnalyseDaten.Quelle(null, w.pfad()));
                        w.dokumente().forEach(d -> quellen.add(new ChatAnalyseDaten.Quelle(d.id(), null)));
                    }
                    case Quelle.Stand ignored -> { }
                }
            }
            ChatJson.dokumentIdsLesen(ziel.get().kontextDokumente())
                    .forEach(id -> quellen.add(new ChatAnalyseDaten.Quelle(id, null)));
        }
        return Optional.of(new ChatAnalyseDaten(ziel.get().inhalt(), ziel.get().status(), vollstaendig,
                werkzeuge, quellen));
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public boolean bewertbareAntwortSperren(long nachrichtId, String benutzer) {
        return !abfragen("select 1 from " + schema() + ".chat_nachricht n join " + schema()
                        + ".chat_gespraech g on g.id = n.gespraech_id where n.id = ? and n.rolle = 'ASSISTENT' "
                        + "and n.status = 'OK' and g.benutzer = ? for update of n, g",
                z -> 1, nachrichtId, benutzer).isEmpty();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public Optional<ChatBewertung> bewertung(long nachrichtId, String benutzer) {
        String s = schema();
        return abfragen("select b.nachricht_id, b.sterne, b.grund, b.freitext, b.erstellt, b.geaendert from " + s
                        + ".chat_bewertung b join " + s + ".chat_nachricht n on n.id = b.nachricht_id join " + s
                        + ".chat_gespraech g on g.id = n.gespraech_id where b.nachricht_id = ? and b.benutzer = ? "
                        + "and n.rolle = 'ASSISTENT' and n.status = 'OK' and g.benutzer = ?",
                z -> new ChatBewertung(z.getLong(1), z.getInt(2), grund(z.getString(3)), z.getString(4),
                        z.getTimestamp(5).toInstant(), z.getTimestamp(6).toInstant()),
                nachrichtId, benutzer, benutzer).stream().findFirst();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public OptionalLong bewertungVersuchRegistrieren(String benutzer, Instant jetzt, int grenze, Instant seit) {
        String s = schema();
        abfragen("select pg_advisory_xact_lock(hashtextextended(?, 0))", z -> null,
                "chat-bewertung:" + s + ":" + benutzer);
        aendern("delete from " + s + ".chat_bewertung_versuch where zeit <= ?", Timestamp.from(seit));
        record Zaehler(long anzahl, Instant aelteste) { }
        Zaehler zaehler = abfragen("select count(*), min(zeit) from " + s
                        + ".chat_bewertung_versuch where benutzer = ? and zeit > ?",
                z -> new Zaehler(z.getLong(1), z.getTimestamp(2) == null ? null : z.getTimestamp(2).toInstant()),
                benutzer, Timestamp.from(seit)).getFirst();
        if (zaehler.anzahl() >= grenze) {
            long sekunden = Duration.between(jetzt, zaehler.aelteste().plus(Duration.ofHours(1))).toSeconds();
            return OptionalLong.of(Math.max(1, sekunden + 1));
        }
        aendern("insert into " + s + ".chat_bewertung_versuch (benutzer, zeit) values (?, ?)",
                benutzer, Timestamp.from(jetzt));
        return OptionalLong.empty();
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public void bewertungSpeichern(ChatBewertung bewertung, String benutzer) {
        aendern("insert into " + schema() + ".chat_bewertung "
                        + "(nachricht_id, benutzer, sterne, grund, freitext, erstellt, geaendert) "
                        + "values (?, ?, ?, ?, ?, ?, ?) on conflict (nachricht_id, benutzer) do update set "
                        + "sterne = excluded.sterne, grund = excluded.grund, freitext = excluded.freitext, "
                        + "geaendert = excluded.geaendert",
                bewertung.nachrichtId(), benutzer, bewertung.sterne(),
                bewertung.grund() == null ? null : bewertung.grund().name(), bewertung.freitext(),
                Timestamp.from(bewertung.erstellt()), Timestamp.from(bewertung.geaendert()));
    }

    @Override
    @Transactional(Transactional.TxType.MANDATORY)
    public boolean bewertungLoeschen(long nachrichtId, String benutzer) {
        return aendern("delete from " + schema() + ".chat_bewertung b using " + schema()
                        + ".chat_nachricht n join " + schema() + ".chat_gespraech g on g.id = n.gespraech_id "
                        + "where b.nachricht_id = n.id and n.id = ? and b.benutzer = ? and n.rolle = 'ASSISTENT' "
                        + "and n.status = 'OK' and g.benutzer = ?",
                nachrichtId, benutzer, benutzer) == 1;
    }

    /**
     * In einer Transaktion: Nachrichten vor der Grenze, danach Gespräche ohne Nachrichten, deren letzte Änderung vor der
     * Grenze liegt. Die Bedingung auf {@code geaendert} schützt ein Gespräch, in das gerade eine neue Frage kommt
     * ({@link #gespraechSperren} sperrt die Zeile, {@link #frageRegistrieren} setzt {@code geaendert}).
     */
    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public Aufgeraeumt aufraeumen(Instant grenze) {
        String s = schema();
        aendern("update " + s + ".chat_gespraech g set verlauf_vollstaendig = false "
                + "where g.verlauf_vollstaendig and exists (select 1 from " + s
                + ".chat_nachricht n where n.gespraech_id = g.id and n.zeit < ?)", Timestamp.from(grenze));
        int nachrichten = aendern("delete from " + s + ".chat_nachricht where zeit < ?", Timestamp.from(grenze));
        int gespraeche = aendern("delete from " + s + ".chat_gespraech g where g.geaendert < ? and not exists "
                + "(select 1 from " + s + ".chat_nachricht n where n.gespraech_id = g.id)", Timestamp.from(grenze));
        aendern("delete from " + s + ".chat_steuer_bewertung where zeit < ?",
                Timestamp.from(grenze.atZone(ZUERICH).toLocalDate().atStartOfDay(ZUERICH).toInstant()));
        aendern("delete from " + s + ".chat_frage_limit where zeit < ?", Timestamp.from(grenze));
        return new Aufgeraeumt(nachrichten, gespraeche);
    }

    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public int steuerlaufLimitsAufraeumen(Instant grenze) {
        String s = schema();
        int geloescht = aendern("delete from " + s + ".chat_frage_limit where steuerantwort and zeit <= ?",
                Timestamp.from(grenze));
        aendern("delete from " + s + ".chat_bewertung_versuch where zeit <= ?", Timestamp.from(grenze));
        aendern("update " + s + ".chat_steuer_bewertung set zeit = date_trunc('day', zeit, 'Europe/Zurich') "
                + "where zeit <> (date_trunc('day', zeit at time zone 'Europe/Zurich') "
                + "at time zone 'Europe/Zurich')");
        return geloescht;
    }

    private void geaendert(String s, UUID gespraech, Instant zeit) {
        aendern("update " + s + ".chat_gespraech set geaendert = greatest(geaendert, ?) where id = ?",
                Timestamp.from(zeit), gespraech);
    }

    private String schema() {
        String schema = aufloesung.schema();
        if (!SCHEMA.matcher(schema).matches()) {
            throw new IllegalStateException("Chat ohne Mandanten-Schema");
        }
        return schema;
    }

    private static ChatBewertung.Grund grund(String grund) {
        return grund == null ? null : ChatBewertung.Grund.valueOf(grund);
    }

    /** SQL-NULL für eine Ganzzahl-Spalte. */
    private enum Leer {
        INT
    }

    @FunctionalInterface
    private interface Zeile<T> {
        T lesen(ResultSet zeile) throws SQLException;
    }

    private int aendern(String sql, Object... werte) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement befehl = verbindung.prepareStatement(sql)) {
            befehl.setQueryTimeout(ZEITGRENZE_S);
            setzen(befehl, werte);
            return befehl.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Chat nicht geschrieben", e);
        }
    }

    private <T> List<T> abfragen(String sql, Zeile<T> zeile, Object... werte) {
        try (Connection verbindung = datenquelle.get().getConnection();
             PreparedStatement abfrage = verbindung.prepareStatement(sql)) {
            abfrage.setQueryTimeout(ZEITGRENZE_S);
            setzen(abfrage, werte);
            List<T> liste = new ArrayList<>();
            try (ResultSet z = abfrage.executeQuery()) {
                while (z.next()) {
                    liste.add(zeile.lesen(z));
                }
            }
            return liste;
        } catch (SQLException e) {
            throw new IllegalStateException("Chat nicht gelesen", e);
        }
    }

    private static void setzen(PreparedStatement befehl, Object... werte) throws SQLException {
        for (int i = 0; i < werte.length; i++) {
            switch (werte[i]) {
                case UUID uuid -> befehl.setObject(i + 1, uuid, Types.OTHER);
                case Leer leer -> befehl.setNull(i + 1, Types.INTEGER);
                case null -> befehl.setNull(i + 1, Types.NULL);
                default -> befehl.setObject(i + 1, werte[i]);
            }
        }
    }
}
