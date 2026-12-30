package org.acme;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
class FileRepository implements Repository {
    @Override
    public void replace(Path path, String content) throws IOException {
        Path temp = Files.createTempFile(path.toAbsolutePath().getParent(), ".publish-", ".tmp");
        try {
            Files.writeString(temp, content);
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            throw new IOException("Atomic move unavailable for " + path, e);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
