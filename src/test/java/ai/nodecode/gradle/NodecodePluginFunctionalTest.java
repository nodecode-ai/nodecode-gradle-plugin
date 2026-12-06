package ai.nodecode.gradle;

import com.sun.net.httpserver.HttpServer;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class NodecodePluginFunctionalTest {

    private HttpServer server;
    private String baseUrl;
    private final AtomicReference<String> lastAuthHeader = new AtomicReference<>();
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>();
    private final AtomicReference<String> chatReply = new AtomicReference<>(
            "- [LOW] Consider closing resources explicitly in App.java.\nNo HIGH or CRITICAL vulnerabilities were found."
    );

    @BeforeEach
    void startStubServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/models", exchange -> {
            byte[] resp = """
                    {"object":"list","data":[{"id":"nodecode-cyber-v1","object":"model","created":1730000000,"owned_by":"foresight-labs","context_length":1000000}]}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });
        server.createContext("/v1/chat/completions", exchange -> {
            lastAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastRequestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String escapedReply = chatReply.get()
                    .replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n");
            byte[] resp = ("""
                    {
                      "id": "chatcmpl-test",
                      "object": "chat.completion",
                      "created": 1730000000,
                      "model": "nodecode-cyber-v1",
                      "choices": [{
                        "index": 0,
                        "message": {
                          "role": "assistant",
                          "content": "%s",
                          "reasoning": "Checked all submitted Java files."
                        },
                        "finish_reason": "stop"
                      }],
                      "usage": {"prompt_tokens": 120, "completion_tokens": 35, "total_tokens": 155}
                    }
                    """.formatted(escapedReply)).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(resp);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    @AfterEach
    void stopStubServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void checkConnectionSupportsConfigurationCacheReuse(@TempDir Path projectDir) throws Exception {
        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"demo\"\n");
        Files.writeString(projectDir.resolve("build.gradle.kts"), """
                plugins {
                    id("ai.nodecode.cyber")
                }
                nodecode {
                    baseUrl.set("%s")
                }
                """.formatted(baseUrl));

        BuildResult first = GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withArguments("nodecodeCheckConnection", "--configuration-cache")
                .build();

        assertEquals(TaskOutcome.SUCCESS, first.task(":nodecodeCheckConnection").getOutcome());
        assertTrue(first.getOutput().contains("nodecode-cyber-v1"));
        assertTrue(first.getOutput().contains("Configuration cache entry stored."));

        BuildResult second = GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withArguments("nodecodeCheckConnection", "--configuration-cache")
                .build();

        assertEquals(TaskOutcome.SUCCESS, second.task(":nodecodeCheckConnection").getOutcome());
        assertTrue(second.getOutput().contains("Configuration cache entry reused."));
    }

    @Test
    void securityReviewWritesReportAndSkipsSecrets(@TempDir Path projectDir) throws Exception {
        Path src = projectDir.resolve("src/main/java/demo");
        Files.createDirectories(src);
        Files.writeString(src.resolve("App.java"), "package demo;\nclass App { String ok() { return \"hi\"; } }\n");
        Files.writeString(src.resolve(".env"), "SECRET_TOKEN=must_never_be_uploaded\n");

        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"demo\"\n");
        Files.writeString(projectDir.resolve("build.gradle.kts"), """
                plugins {
                    id("ai.nodecode.cyber")
                }
                nodecode {
                    baseUrl.set("%s")
                    apiKey.set("sk-nc-test-key-123456")
                    includeReasoning.set(true)
                }
                """.formatted(baseUrl));

        BuildResult result = GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withArguments("nodecodeSecurityReview", "--configuration-cache")
                .build();

        assertEquals(TaskOutcome.SUCCESS, result.task(":nodecodeSecurityReview").getOutcome());
        assertEquals("Bearer sk-nc-test-key-123456", lastAuthHeader.get());
        assertTrue(lastRequestBody.get().contains("App.java"));
        assertFalse(lastRequestBody.get().contains("must_never_be_uploaded"));

        Path report = projectDir.resolve("build/reports/nodecode/security-review.md");
        assertTrue(Files.exists(report));
        String reportText = Files.readString(report);
        assertTrue(reportText.contains("App.java"));
        assertTrue(reportText.contains("Checked all submitted Java files."));
        assertTrue(reportText.contains("No HIGH or CRITICAL vulnerabilities were found."));
    }

    @Test
    void securityReviewFailsBuildWhenFailOnHighSeverityEnabled(@TempDir Path projectDir) throws Exception {
        chatReply.set("- [HIGH] SQL injection in Repo.java via string concatenation.");
        Path src = projectDir.resolve("src/main/java/demo");
        Files.createDirectories(src);
        Files.writeString(src.resolve("Repo.java"), "class Repo { String q(String u) { return \"SELECT * \" + u; } }\n");

        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"demo\"\n");
        Files.writeString(projectDir.resolve("build.gradle.kts"), """
                plugins {
                    id("ai.nodecode.cyber")
                }
                nodecode {
                    baseUrl.set("%s")
                    apiKey.set("sk-nc-test-key-123456")
                    failOnHighSeverity.set(true)
                }
                """.formatted(baseUrl));

        BuildResult failed = GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withArguments("nodecodeSecurityReview")
                .buildAndFail();

        assertEquals(TaskOutcome.FAILED, failed.task(":nodecodeSecurityReview").getOutcome());
        assertTrue(failed.getOutput().contains("HIGH or CRITICAL findings"));
    }

    @Test
    void askTaskSendsPromptAndWritesOutputFile(@TempDir Path projectDir) throws Exception {
        chatReply.set("Use parameterized PreparedStatement queries.");
        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"demo\"\n");
        Files.writeString(projectDir.resolve("build.gradle.kts"), """
                plugins {
                    id("ai.nodecode.cyber")
                }
                nodecode {
                    baseUrl.set("%s")
                    apiKey.set("sk-nc-test-key-123456")
                }
                """.formatted(baseUrl));

        BuildResult result = GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withArguments(
                        "nodecodeAsk",
                        "-Pnodecode.prompt=How do I prevent SQLi in JDBC?",
                        "-Pnodecode.output=build/nodecode-answer.txt",
                        "--configuration-cache"
                )
                .build();

        assertEquals(TaskOutcome.SUCCESS, result.task(":nodecodeAsk").getOutcome());
        String saved = Files.readString(projectDir.resolve("build/nodecode-answer.txt"));
        assertTrue(saved.contains("PreparedStatement"));
    }

    @Test
    void rejectsNonHttpsRemoteBaseUrl(@TempDir Path projectDir) throws Exception {
        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"demo\"\n");
        Files.writeString(projectDir.resolve("build.gradle.kts"), """
                plugins {
                    id("ai.nodecode.cyber")
                }
                nodecode {
                    baseUrl.set("http://api.example.com/v1")
                }
                """);

        BuildResult failed = GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withArguments("nodecodeCheckConnection")
                .buildAndFail();

        assertTrue(failed.getOutput().contains("must use https://"));
    }

    @Test
    void autoAddSdkDependencyWiresNodecodeJavaOnImplementation(@TempDir Path projectDir) throws Exception {
        Files.writeString(projectDir.resolve("settings.gradle.kts"), "rootProject.name = \"demo\"\n");
        Files.writeString(projectDir.resolve("build.gradle.kts"), """
                plugins {
                    java
                    id("ai.nodecode.cyber")
                }
                nodecode {
                    autoAddSdkDependency.set(true)
                }
                tasks.register("printImplDeps") {
                    val deps = configurations.named("implementation").map { cfg ->
                        cfg.dependencies.map { "${it.group}:${it.name}:${it.version}" }
                    }
                    doLast {
                        println("IMPL_DEPS=" + deps.get().joinToString(","))
                    }
                }
                """);

        BuildResult result = GradleRunner.create()
                .withProjectDir(projectDir.toFile())
                .withPluginClasspath()
                .withArguments("printImplDeps", "--configuration-cache")
                .build();

        assertEquals(TaskOutcome.SUCCESS, result.task(":printImplDeps").getOutcome());
        assertTrue(result.getOutput().contains("IMPL_DEPS=ai.nodecode:nodecode-java:0.1.0"));
    }
}
