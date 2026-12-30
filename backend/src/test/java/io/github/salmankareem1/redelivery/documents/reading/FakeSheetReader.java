package io.github.salmankareem1.redelivery.documents.reading;

import io.github.salmankareem1.redelivery.documents.DocumentStorage.FileKind;
import java.util.ArrayDeque;
import java.util.Deque;

/** Returns queued answers instead of calling the API. */
class FakeSheetReader implements SheetReader {

    private final Deque<Object> answers = new ArrayDeque<>();
    int calls;

    void answer(String rawOutput) {
        answers.add(new Result(rawOutput, "end_turn", 2400, 700));
    }

    void fail(SheetReadingException e) {
        answers.add(e);
    }

    @Override
    public String model() {
        return "fake-model";
    }

    @Override
    public String effort() {
        return "high";
    }

    @Override
    public Result read(byte[] file, FileKind kind) throws SheetReadingException {
        calls++;
        Object next = answers.poll();
        if (next == null) {
            throw new IllegalStateException("No answer queued");
        }
        if (next instanceof SheetReadingException e) {
            throw e;
        }
        return (Result) next;
    }
}
