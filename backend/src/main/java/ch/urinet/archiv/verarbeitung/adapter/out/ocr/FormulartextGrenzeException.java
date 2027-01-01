package ch.urinet.archiv.verarbeitung.adapter.out.ocr;

/** Kennzeichnet Formulartext, der die begrenzte Zusatzmenge überschreitet. */
final class FormulartextGrenzeException extends IllegalStateException {
    FormulartextGrenzeException() {
        super("Formulartext-Grenze überschritten");
    }
}
