package com.cvoptimizer.cv_backend.interview.voice;

/** A transcription that could not be done; the message is safe to show to the user. */
public class TranscriptionException extends RuntimeException {

    public enum Reason {
        /** No OpenAI key configured */
        UNAVAILABLE,
        /** Empty, too large or unsupported recording */
        INVALID_AUDIO,
        /** The speech-to-text call failed */
        FAILED
    }

    private final Reason reason;

    public TranscriptionException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
