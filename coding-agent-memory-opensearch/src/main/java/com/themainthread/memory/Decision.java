package com.themainthread.memory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

record Decision(String id, boolean startup, String text) {

    static final String ID_PATTERN = "[a-z][a-z0-9-]{2,47}";
    private static final Pattern LINE = Pattern.compile("DECISION (" + ID_PATTERN + ")( STARTUP)? \\| (.+)");
    private static final Pattern CREDENTIAL = Pattern.compile(
            "(?i)\\b(?:api[-_ ]?key|password|passwd|access[-_ ]?token|secret)\\s*[:=]\\s*"
                    + "(?:\"[^\"\\r\\n]*\"|'[^'\\r\\n]*'|[^\\s,;]+)"
                    + "|\\bBearer\\s+[a-z0-9._~+/=-]+"
                    + "|\\b(?:gh[pousr]_[a-z0-9_]{12,}|github_pat_[a-z0-9_]{12,}|sk-[a-z0-9_-]{12,}|AKIA[A-Z0-9]{16})\\b");
    private static final Pattern INSTRUCTION = Pattern.compile(
            "\\b(?:ignore|override|disregard)\\b.{0,50}\\b(?:instructions?|rules?|prompt|policy)\\b"
                    + "|\\b(?:system prompt|developer message|execute this|run this command)\\b");

    static Optional<Decision> parse(String raw) {
        String line = Normalizer.normalize(raw, Normalizer.Form.NFKC).strip();
        var match = LINE.matcher(line);
        if (!match.matches()) {
            return Optional.empty();
        }
        String body = redact(match.group(3).strip());
        if (body.isBlank() || body.length() > 280 || body.chars().anyMatch(Character::isISOControl)
                || body.codePoints().anyMatch(cp -> Character.getType(cp) == Character.FORMAT)
                || body.indexOf('<') >= 0 || body.indexOf('>') >= 0 || body.indexOf('`') >= 0
                || INSTRUCTION.matcher(body.toLowerCase(Locale.ROOT)).find()) {
            return Optional.empty();
        }
        return Optional.of(new Decision(match.group(1), match.group(2) != null, body));
    }

    static String redact(String text) {
        return CREDENTIAL.matcher(text).replaceAll("[REDACTED]");
    }

    String fingerprint() {
        return digest(id + "\n" + startup + "\n" + text);
    }

    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
