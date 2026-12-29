package ch.urinet.archiv.ki.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Transportform eines Rohvorschlags; die Prüfung des JSON erfolgt beim Lesen. */
public record Vorschlagsdatei(String sha256, String modell, Map<String, Wert> felder) {
    public static final String FORMAT = "urinet-vorschlag-v1";
    public static final int MAX_BYTES = 64 * 1024;
    private static final Pattern MODELLNAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._/:@+-]{0,99}");

    public static boolean modellnameZulaessig(String modell) {
        return modell != null && MODELLNAME.matcher(modell).matches();
    }

    public record Wert(Object wert, BigDecimal sicherheit) {
        @Override
        public String toString() {
            return "Wert[...]";
        }
    }

    public Vorschlagsdatei {
        felder = Collections.unmodifiableMap(new LinkedHashMap<>(felder));
    }

    @Override
    public String toString() {
        return "Vorschlagsdatei[felder=" + felder.size() + "]";
    }

    public static Vorschlagsdatei aus(String sha256, String modell, Rohvorschlag roh) {
        if (!roh.steuerVorschlaege().isEmpty()) {
            throw new IllegalArgumentException("Steuervorschläge sind im Format v1 nicht enthalten");
        }
        Map<String, Wert> felder = new LinkedHashMap<>();
        hinzufuegen(felder, "art", roh.art(), roh.sicherheit().get(Feld.ART));
        hinzufuegen(felder, "titel", roh.titel(), roh.sicherheit().get(Feld.TITEL));
        hinzufuegen(felder, "datum", roh.datum(), roh.sicherheit().get(Feld.DATUM));
        hinzufuegen(felder, "partnerName", roh.partnerName(), roh.sicherheit().get(Feld.PARTNER));
        hinzufuegen(felder, "partnerUid", roh.partnerUid(), null);
        hinzufuegen(felder, "partnerIban", roh.partnerIban(), null);
        hinzufuegen(felder, "partnerEmail", roh.partnerEmail(), null);
        hinzufuegen(felder, "belegnummer", roh.belegnummer(), roh.sicherheit().get(Feld.BELEGNUMMER));
        hinzufuegen(felder, "richtung", roh.richtung(), roh.sicherheit().get(Feld.RICHTUNG));
        hinzufuegen(felder, "betrag", roh.betrag(), roh.sicherheit().get(Feld.BETRAG));
        hinzufuegen(felder, "waehrung", roh.waehrung(), roh.sicherheit().get(Feld.WAEHRUNG));
        hinzufuegen(felder, "faelligkeit", roh.faelligkeit(), roh.sicherheit().get(Feld.FAELLIGKEIT));
        hinzufuegen(felder, "qrReferenz", roh.qrReferenz(), null);
        hinzufuegen(felder, "vertraulichkeit", roh.vertraulichkeit(), roh.sicherheit().get(Feld.VERTRAULICHKEIT));
        hinzufuegen(felder, "tags", roh.tags(), null);
        roh.dynamischeWerte().forEach((name, wert) ->
                hinzufuegen(felder, name, wert, roh.dynamischeSicherheit().get(name)));
        roh.dynamischeSicherheit().forEach((name, sicherheit) ->
                felder.putIfAbsent(name, new Wert(null, sicherheit)));
        return new Vorschlagsdatei(sha256, modell, felder);
    }

    private static void hinzufuegen(Map<String, Wert> felder, String name, Object wert, BigDecimal sicherheit) {
        if (wert != null || sicherheit != null) {
            felder.put(name, new Wert(wert, sicherheit));
        }
    }

    public Rohvorschlag rohvorschlag() {
        Map<Feld, BigDecimal> sicherheiten = new EnumMap<>(Feld.class);
        for (Feld feld : Feld.values()) {
            if (feld != Feld.QR_REFERENZ && feld != Feld.TAGS && felder.containsKey(feld.schluessel())) {
                BigDecimal sicherheit = felder.get(feld.schluessel()).sicherheit();
                if (sicherheit != null) {
                    sicherheiten.put(feld, sicherheit);
                }
            }
        }
        Map<String, Object> dynamisch = new LinkedHashMap<>();
        Map<String, BigDecimal> dynamischeSicherheit = new LinkedHashMap<>();
        felder.forEach((name, eintrag) -> {
            if (name.startsWith("zusatz.") || name.startsWith("klassifikationen.")) {
                if (eintrag.wert() != null) {
                    dynamisch.put(name, eintrag.wert());
                }
                if (eintrag.sicherheit() != null) {
                    dynamischeSicherheit.put(name, eintrag.sicherheit());
                }
            }
        });
        List<String> tags = new ArrayList<>();
        if (wert("tags") instanceof List<?> liste) {
            liste.forEach(tag -> tags.add((String) tag));
        }
        return new Rohvorschlag(text("art"), text("titel"), text("datum"), text("partnerName"),
                text("partnerUid"), text("partnerIban"), text("partnerEmail"), text("belegnummer"),
                text("richtung"), (BigDecimal) wert("betrag"), text("waehrung"), text("faelligkeit"),
                text("qrReferenz"), text("vertraulichkeit"), tags, sicherheiten, dynamisch, dynamischeSicherheit);
    }

    private Object wert(String name) {
        Wert feld = felder.get(name);
        return feld == null ? null : feld.wert();
    }

    private String text(String name) {
        return (String) wert(name);
    }
}
