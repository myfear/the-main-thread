package org.acme;

import java.io.IOException;
import java.nio.file.Path;

@FunctionalInterface
interface Repository {
    void replace(Path path, String content) throws IOException;
}
