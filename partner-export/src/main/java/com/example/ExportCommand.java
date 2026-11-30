package com.example;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

import io.quarkus.arc.Unremovable;
import io.quarkus.picocli.runtime.annotations.TopCommand;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

@TopCommand
@Command(name = "partner-export", mixinStandardHelpOptions = true,
        description = "Seal, inspect or open a partner design export.",
        subcommands = { ExportCommand.Seal.class, ExportCommand.Inspect.class, ExportCommand.Open.class })
public class ExportCommand implements Runnable {
    private static final int MAX_PLAINTEXT = 1024 * 1024;
    private static final int MAX_ENVELOPE = MAX_PLAINTEXT + 16 * 1024;

    @Spec
    CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    abstract static class FileCommand implements Callable<Integer> {
        @Option(names = "--in", required = true, paramLabel = "FILE")
        Path input;

        @Spec
        CommandSpec spec;

        @Override
        public Integer call() {
            try {
                execute();
                return 0;
            } catch (Exception failure) {
                spec.commandLine().getErr().println(spec.name() + ": " + failure.getMessage());
                return 1;
            }
        }

        abstract void execute() throws Exception;

        byte[] readInput(int limit) throws IOException {
            try (var stream = Files.newInputStream(input)) {
                byte[] data = stream.readNBytes(limit + 1);
                if (data.length > limit) {
                    throw new IOException("input exceeds " + limit + " bytes");
                }
                return data;
            }
        }
    }

    abstract static class WriteCommand extends FileCommand {
        @Option(names = "--out", required = true, paramLabel = "FILE")
        Path output;

        void writeOutput(byte[] data) throws IOException {
            Path target = output.toAbsolutePath();
            Path temporary = Files.createTempFile(target.getParent(), ".partner-export-", ".tmp");
            try {
                Files.write(temporary, data);
                Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }
    }

    @Dependent
    @Unremovable
    @Command(name = "seal", mixinStandardHelpOptions = true, description = "Encrypt for the configured public key.")
    static class Seal extends WriteCommand {
        private final ExportConfig config;

        @Inject
        Seal(ExportConfig config) {
            this.config = config;
        }

        @Override
        void execute() throws Exception {
            String key = config.recipientPublicKey()
                    .filter(value -> !value.isBlank())
                    .orElseThrow(() -> new IllegalArgumentException("set export.recipient-public-key or EXPORT_RECIPIENT_PUBLIC_KEY"));
            writeOutput(Envelope.seal(readInput(MAX_PLAINTEXT), Path.of(key)));
        }
    }

    @Command(name = "inspect", mixinStandardHelpOptions = true, description = "Print the envelope header without a key.")
    static class Inspect extends FileCommand {
        @Override
        void execute() throws Exception {
            spec.commandLine().getOut().println(Envelope.inspect(readInput(MAX_ENVELOPE)));
        }
    }

    @Command(name = "open", mixinStandardHelpOptions = true, description = "Authenticate and decrypt with a local private key.")
    static class Open extends WriteCommand {
        @Option(names = "--key", required = true, paramLabel = "PRIVATE-PEM")
        Path key;

        @Override
        void execute() throws Exception {
            byte[] encoded = readInput(MAX_ENVELOPE);
            byte[] plaintext;
            try {
                plaintext = Envelope.open(encoded, key);
            } catch (FileSystemException failure) {
                throw failure;
            } catch (Exception failure) {
                throw new IOException("could not authenticate envelope with the supplied key", failure);
            }
            if (plaintext.length > MAX_PLAINTEXT) {
                throw new IOException("plaintext exceeds " + MAX_PLAINTEXT + " bytes");
            }
            writeOutput(plaintext);
        }
    }
}
