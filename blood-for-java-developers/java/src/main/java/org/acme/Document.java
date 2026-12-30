package org.acme;

import java.util.Optional;

record Document(String body, long revision, Long approvedRevision, Status status) {
    enum Status { DRAFT, APPROVED, PUBLISHED }

    static Document draft() {
        return new Document("A", 1, null, Status.DRAFT);
    }

    Optional<Document> apply(Action action) {
        if (status == Status.PUBLISHED) {
            return Optional.empty();
        }
        return switch (action.kind()) {
            case APPROVE -> status == Status.DRAFT
                    ? Optional.of(new Document(body, revision, revision, Status.APPROVED))
                    : Optional.empty();
            case EDIT -> Optional.of(new Document(action.body(), revision + 1, null, Status.DRAFT));
            case PUBLISH -> approvedRevision != null && approvedRevision == revision
                    ? Optional.of(new Document(body, revision, approvedRevision, Status.PUBLISHED))
                    : Optional.empty();
        };
    }
}
