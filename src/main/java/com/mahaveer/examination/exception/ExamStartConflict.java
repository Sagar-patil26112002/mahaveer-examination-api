package com.mahaveer.examination.exception;

public class ExamStartConflict extends IllegalStateException {
    public enum Reason { NOT_OPEN, CLOSED, FULLSCREEN_REQUIRED, ANOTHER_SESSION }

    private final Reason reason;

    public ExamStartConflict(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
