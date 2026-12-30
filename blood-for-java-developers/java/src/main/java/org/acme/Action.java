package org.acme;

record Action(Kind kind, String body) {
    enum Kind { APPROVE, EDIT, PUBLISH }

    static Action parse(String line) {
        return switch (line) {
            case "APPROVE" -> new Action(Kind.APPROVE, "");
            case "PUBLISH" -> new Action(Kind.PUBLISH, "");
            default -> {
                if (!line.startsWith("EDIT ") || line.length() == 5) {
                    throw new IllegalArgumentException("Expected APPROVE, EDIT <body> or PUBLISH");
                }
                yield new Action(Kind.EDIT, line.substring(5));
            }
        };
    }
}
