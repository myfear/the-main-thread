import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Applies one deliberate source bug, or reverses that exact change. Run from the module root. */
public class Change {

    private static final String SOURCE = "src/main/java/com/themainthread/invoice/";

    private static final Map<String, Edit> EDITS = Map.of(
            "amount-boundary", new Edit("InvoiceRiskCalculator.java",
                    "invoice.amount().compareTo(new BigDecimal(\"4000.00\")) >= 0",
                    "invoice.amount().compareTo(new BigDecimal(\"4000.00\")) > 0"),
            "stored-risk", new Edit("InvoiceService.java", "invoice.risk = risk;", "invoice.risk = Risk.LOW;"),
            "fraud-path", new Edit("FraudScoreClient.java", "@Path(\"/risk\")", "@Path(\"/risks\")"));

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !(args[0].equals("apply") || args[0].equals("revert"))
                || !EDITS.containsKey(args[1])) {
            throw new IllegalArgumentException(
                    "Usage: java scenarios/Change.java apply|revert amount-boundary|stored-risk|fraud-path");
        }
        if (!Files.readString(Path.of("pom.xml")).contains("<artifactId>quarkus-test-boundaries</artifactId>")) {
            throw new IllegalStateException("Run from the quarkus-test-boundaries module root");
        }

        Edit edit = EDITS.get(args[1]);
        String before = args[0].equals("apply") ? edit.correct() : edit.broken();
        String after = args[0].equals("apply") ? edit.broken() : edit.correct();
        Path path = Path.of(SOURCE, edit.file());
        String source = Files.readString(path);
        int position = source.indexOf(before);
        if (position < 0 || source.indexOf(before, position + before.length()) >= 0) {
            throw new IllegalStateException("Expected exactly one matching line in " + path + "; no file changed");
        }
        Files.writeString(path, source.substring(0, position) + after + source.substring(position + before.length()));
        System.out.println(args[0] + " " + args[1] + ": " + path);
    }

    private record Edit(String file, String correct, String broken) {
    }
}
