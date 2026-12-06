package ai.nodecode.gradle;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Collects UTF-8 source files for review while automatically skipping secret/credential
 * files, binary files, and oversized payloads.
 */
public final class SourceCollector {

    private static final Set<String> SECRET_EXTENSIONS = Set.of(
            ".pem", ".key", ".p12", ".pfx", ".jks", ".keystore", ".truststore",
            ".kdbx", ".token", ".der", ".crt", ".cer", ".ppk"
    );

    private static final Set<String> EXCLUDED_SEGMENTS = Set.of(
            ".git", ".gradle", "build", "node_modules", "target", ".idea"
    );

    private SourceCollector() {
    }

    /**
     * One collected text file ready to be included in a review prompt.
     *
     * @param relativePath project-relative slash-normalized path
     * @param content UTF-8 file contents
     * @param byteLength byte size of the file
     */
    public record CollectedFile(String relativePath, String content, int byteLength) {
    }

    /**
     * Collection outcome including included files and skipped paths with reasons.
     *
     * @param files included source files sorted by path
     * @param skipped map of skipped relative paths to human-readable skip reasons
     * @param totalBytes total bytes across included files
     */
    public record CollectionResult(
            List<CollectedFile> files,
            Map<String, String> skipped,
            int totalBytes
    ) {
    }

    /**
     * Checks whether a file path matches a known credential, keystore, or secret pattern.
     *
     * @param path file path to inspect
     * @return {@code true} if the path must never be sent to an external endpoint
     */
    public static boolean isSensitivePath(Path path) {
        String name = path.getFileName() == null ? "" : path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.equals(".env") || name.startsWith(".env.") || name.endsWith(".env")) {
            return true;
        }
        if (name.equals("id_rsa") || name.startsWith("id_rsa.")
                || name.equals("id_ed25519") || name.startsWith("id_ed25519.")
                || name.equals("id_ecdsa") || name.startsWith("id_ecdsa.")) {
            return true;
        }
        if (name.startsWith("secrets.") || name.equals("secrets")
                || name.equals(".netrc") || name.equals(".npmrc")
                || name.equals("gradle.properties")
                || name.contains("keystore") || name.contains("credentials")) {
            return true;
        }
        for (String ext : SECRET_EXTENSIONS) {
            if (name.endsWith(ext)) {
                return true;
            }
        }
        for (Path segment : path) {
            String s = segment.toString().toLowerCase(Locale.ROOT);
            if (s.equals(".ssh") || s.equals(".aws") || s.equals(".gnupg")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Collects text source files from candidate files and directories while enforcing
     * secret exclusions, binary detection, and size caps.
     *
     * @param baseDir project root directory for relative path rendering
     * @param candidates candidate files or directories
     * @param maxFileBytes maximum bytes per individual file
     * @param maxTotalBytes maximum cumulative bytes across all collected files
     * @return deterministic collection result
     * @throws IOException if directory traversal fails
     */
    public static CollectionResult collect(
            Path baseDir,
            Iterable<File> candidates,
            int maxFileBytes,
            int maxTotalBytes
    ) throws IOException {
        Path normalizedBase = baseDir.toAbsolutePath().normalize();
        List<Path> discovered = new ArrayList<>();
        for (File candidate : candidates) {
            if (candidate == null || !candidate.exists()) {
                continue;
            }
            Path p = candidate.toPath().toAbsolutePath().normalize();
            if (Files.isDirectory(p)) {
                try (var stream = Files.walk(p)) {
                    stream.filter(Files::isRegularFile)
                            .filter(path -> !hasExcludedSegment(normalizedBase, path))
                            .forEach(discovered::add);
                }
            } else if (Files.isRegularFile(p)) {
                discovered.add(p);
            }
        }

        discovered.sort(Comparator.comparing(path -> relativize(normalizedBase, path)));
        List<CollectedFile> included = new ArrayList<>();
        Map<String, String> skipped = new LinkedHashMap<>();
        int totalBytes = 0;

        for (Path path : discovered) {
            String rel = relativize(normalizedBase, path);
            if (isSensitivePath(path)) {
                skipped.put(rel, "sensitive or credential file");
                continue;
            }
            long size = Files.size(path);
            if (size == 0) {
                skipped.put(rel, "empty file");
                continue;
            }
            if (size > maxFileBytes) {
                skipped.put(rel, "exceeds maxFileBytes (" + size + " > " + maxFileBytes + ")");
                continue;
            }
            if (isLikelyBinary(path)) {
                skipped.put(rel, "binary file");
                continue;
            }
            if (totalBytes + size > maxTotalBytes) {
                skipped.put(rel, "exceeds maxTotalBytes cap (" + maxTotalBytes + ")");
                continue;
            }
            byte[] bytes = Files.readAllBytes(path);
            String content = new String(bytes, StandardCharsets.UTF_8);
            included.add(new CollectedFile(rel, content, bytes.length));
            totalBytes += bytes.length;
        }

        return new CollectionResult(List.copyOf(included), Map.copyOf(skipped), totalBytes);
    }

    private static boolean hasExcludedSegment(Path base, Path path) {
        Path rel = path.startsWith(base) ? base.relativize(path) : path;
        for (Path part : rel) {
            if (EXCLUDED_SEGMENTS.contains(part.toString().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLikelyBinary(Path path) throws IOException {
        byte[] buf = new byte[8192];
        try (InputStream in = Files.newInputStream(path)) {
            int read = in.read(buf);
            for (int i = 0; i < read; i++) {
                if (buf[i] == 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String relativize(Path base, Path path) {
        Path rel = path.startsWith(base) ? base.relativize(path) : path.getFileName();
        return rel.toString().replace(File.separatorChar, '/');
    }
}
