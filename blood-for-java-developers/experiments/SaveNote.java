import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

class SaveNote {
    static Instant saveNote(Path path, String content) throws IOException {
        Instant timestamp = Instant.EPOCH;
        Files.writeString(path, content);
        return timestamp;
    }

    public static void main(String[] args) throws IOException {
        Path path = Path.of(args[0]);
        Instant saved = saveNote(path, "hi");
        if (saved == null || !Files.readString(path).equals("hi")) {
            throw new AssertionError("save failed");
        }
    }
}
