package ch.urinet.archiv.dokument.domain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** SimHash des normalisierten Volltexts, gebildet aus Shingles mit je fünf Wörtern. */
public final class SimHash64 {

    private static final Pattern WORT = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final int MIN_TEXTZEICHEN = 200;
    private static final int SHINGLE_WOERTER = 5;

    private SimHash64() {
    }

    public static OptionalLong berechnen(String text) {
        if (text == null || text.length() < MIN_TEXTZEICHEN) {
            return OptionalLong.empty();
        }
        String normalisiert = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        Matcher matcher = WORT.matcher(normalisiert);
        List<String> woerter = new ArrayList<>();
        while (matcher.find()) {
            woerter.add(matcher.group());
        }
        if (woerter.size() < SHINGLE_WOERTER) {
            return OptionalLong.empty();
        }

        int[] gewichte = new int[Long.SIZE];
        for (int start = 0; start <= woerter.size() - SHINGLE_WOERTER; start++) {
            String shingle = String.join(" ", woerter.subList(start, start + SHINGLE_WOERTER));
            long hash = hash(shingle);
            for (int bit = 0; bit < Long.SIZE; bit++) {
                gewichte[bit] += (hash & (1L << bit)) == 0 ? -1 : 1;
            }
        }
        long ergebnis = 0;
        for (int bit = 0; bit < Long.SIZE; bit++) {
            if (gewichte[bit] > 0) {
                ergebnis |= 1L << bit;
            }
        }
        return OptionalLong.of(ergebnis);
    }

    public static int abstand(long links, long rechts) {
        return Long.bitCount(links ^ rechts);
    }

    private static long hash(String shingle) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(shingle.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(digest).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 ist nicht verfügbar", e);
        }
    }
}
