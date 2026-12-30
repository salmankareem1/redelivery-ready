package io.github.salmankareem1.redelivery.documents.reading;

/** Reading failed: the message is for people; any output and usage are kept on the extraction record. */
public class SheetReadingException extends Exception {

    private final transient SheetReader.Result partial;

    public SheetReadingException(String message, SheetReader.Result partial, Throwable cause) {
        super(message, cause);
        this.partial = partial;
    }

    public SheetReadingException(String message) {
        this(message, null, null);
    }

    /** Output and usage, if the model answered at all; otherwise null. */
    public SheetReader.Result partial() {
        return partial;
    }
}
