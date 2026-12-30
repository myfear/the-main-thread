package org.acme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.junit.jupiter.api.Test;

class DocumentTest {
    @Test
    void editingInvalidatesApproval() {
        var approved = Document.draft().apply(Action.parse("APPROVE")).orElseThrow();
        var edited = approved.apply(Action.parse("EDIT B")).orElseThrow();
        assertTrue(edited.apply(Action.parse("PUBLISH")).isEmpty());
        assertEquals(new Document("B", 2, null, Document.Status.DRAFT), edited);
    }

    @Test
    void generatedHistories() {
        Random random = new Random(2026);
        String[] choices = { "APPROVE", "EDIT B", "PUBLISH" };
        for (int trial = 1; trial <= 500; trial++) {
            Document doc = Document.draft();
            boolean approvedSinceEdit = false;
            StringBuilder history = new StringBuilder();
            for (int step = 0; step < 12; step++) {
                String line = choices[random.nextInt(choices.length)];
                history.append(" [").append(line).append("]");
                Action action = Action.parse(line);
                var next = doc.apply(action);
                if (next.isEmpty()) {
                    continue;
                }
                doc = next.get();
                switch (action.kind()) {
                    case APPROVE -> approvedSinceEdit = true;
                    case EDIT -> approvedSinceEdit = false;
                    case PUBLISH -> assertTrue(approvedSinceEdit, "stale publication in trial " + trial + history);
                }
            }
        }
    }
}
