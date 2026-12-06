package ai.nodecode.gradle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SourceCollectorTest {

    @Test
    void skipsSecretsBinariesAndOversizedFiles(@TempDir Path tempDir) throws Exception {
        Path srcDir = tempDir.resolve("src/main/java");
        Files.createDirectories(srcDir);

        Files.writeString(srcDir.resolve("App.java"), "class App {}\n", StandardCharsets.UTF_8);
        Files.writeString(srcDir.resolve(".env"), "NODECODE_API_KEY=sk-nc-never-send\n", StandardCharsets.UTF_8);
        Files.writeString(srcDir.resolve("server.pem"), "-----BEGIN PRIVATE KEY-----\n", StandardCharsets.UTF_8);
        Files.writeString(srcDir.resolve("vault.kdbx"), "keepass-vault\n", StandardCharsets.UTF_8);
        Files.writeString(srcDir.resolve("gradle.properties"), "gradle.publish.secret=nope\n", StandardCharsets.UTF_8);
        Files.write(srcDir.resolve("logo.bin"), new byte[]{0x42, 0x00, 0x7f, 0x10});
        Files.writeString(srcDir.resolve("Huge.java"), "x".repeat(500), StandardCharsets.UTF_8);

        SourceCollector.CollectionResult result = SourceCollector.collect(
                tempDir,
                List.of(srcDir.toFile()),
                200,
                1000
        );

        assertEquals(1, result.files().size());
        assertEquals("src/main/java/App.java", result.files().get(0).relativePath());
        assertEquals(6, result.skipped().size());
        assertTrue(result.skipped().keySet().stream().anyMatch(k -> k.endsWith(".env")));
        assertTrue(result.skipped().keySet().stream().anyMatch(k -> k.endsWith("server.pem")));
        assertTrue(result.skipped().keySet().stream().anyMatch(k -> k.endsWith("vault.kdbx")));
        assertTrue(result.skipped().keySet().stream().anyMatch(k -> k.endsWith("gradle.properties")));
        assertTrue(result.skipped().keySet().stream().anyMatch(k -> k.endsWith("logo.bin")));
        assertTrue(result.skipped().keySet().stream().anyMatch(k -> k.endsWith("Huge.java")));
    }

    @Test
    void enforcesTotalByteCapDeterministically(@TempDir Path tempDir) throws Exception {
        Files.writeString(tempDir.resolve("A.java"), "a".repeat(60), StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("B.java"), "b".repeat(60), StandardCharsets.UTF_8);

        SourceCollector.CollectionResult result = SourceCollector.collect(
                tempDir,
                List.of(tempDir.toFile()),
                100,
                100
        );

        assertEquals(1, result.files().size());
        assertEquals("A.java", result.files().get(0).relativePath());
        assertTrue(result.skipped().containsKey("B.java"));
    }
}
