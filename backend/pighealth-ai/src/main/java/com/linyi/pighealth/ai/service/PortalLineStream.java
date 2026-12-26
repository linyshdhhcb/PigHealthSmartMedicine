package com.linyi.pighealth.ai.service;

import com.linyi.pighealth.ai.vo.PortalAnswer;
import java.util.function.Consumer;

/** Authorize a complete, cited line before displaying it, even if the provider splits its citation. */
final class PortalLineStream implements Consumer<String> {
    private final StringBuilder pending = new StringBuilder();
    private final PortalEvidence evidence;
    private final int count;
    private final Consumer<String> publish;
    private int emitted;
    private boolean invalid;

    PortalLineStream(PortalEvidence evidence, int count, Consumer<String> publish) {
        this.evidence = evidence;
        this.count = count;
        this.publish = publish;
    }

    @Override
    public void accept(String content) {
        if (invalid) return;
        int from = pending.length();
        pending.append(content);
        for (int i = from; i < pending.length(); i++) {
            if (pending.charAt(i) != '\n') continue;
            var checked = evidence.validate(pending.substring(0, i + 1), count);
            if (checked.mode() != PortalAnswer.Mode.GENERATED) {
                invalid = true;
                return;
            }
            emit(checked.answer());
        }
    }

    PortalAnswer finish(String complete) {
        if (invalid || !complete.contentEquals(pending)) return evidence.readingGuide();
        var checked = evidence.validate(complete, count);
        if (checked.mode() == PortalAnswer.Mode.GENERATED) emit(checked.answer());
        return checked;
    }

    private void emit(String checked) {
        if (checked.length() > emitted) {
            publish.accept(checked.substring(emitted));
            emitted = checked.length();
        }
    }
}
