package ai.nodecode.gradle;

import ai.nodecode.ChatCompletionRequest;
import ai.nodecode.ChatCompletionResponse;
import ai.nodecode.NodecodeClient;
import ai.nodecode.NodecodeException;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.work.DisableCachingByDefault;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Audits configured project source files using Nodecode Cyber v1 and writes a Markdown security report.
 */
@DisableCachingByDefault(because = "Calls the live Nodecode Cyber v1 inference API.")
public abstract class NodecodeSecurityReviewTask extends DefaultTask {

    /**
     * Nodecode API key.
     *
     * @return API key property
     */
    @Internal
    public abstract Property<String> getApiKey();

    /**
     * Nodecode API base URL.
     *
     * @return base URL property
     */
    @Input
    public abstract Property<String> getBaseUrl();

    /**
     * Model identifier to invoke.
     *
     * @return model property
     */
    @Input
    public abstract Property<String> getModel();

    /**
     * Maximum output tokens.
     *
     * @return max tokens property
     */
    @Input
    public abstract Property<Integer> getMaxTokens();

    /**
     * Optional sampling temperature.
     *
     * @return temperature property
     */
    @Input
    @Optional
    public abstract Property<Double> getTemperature();

    /**
     * HTTP request timeout in seconds.
     *
     * @return timeout property
     */
    @Input
    public abstract Property<Integer> getTimeoutSeconds();

    /**
     * Per-file byte limit.
     *
     * @return max file bytes property
     */
    @Input
    public abstract Property<Integer> getMaxFileBytes();

    /**
     * Total prompt byte limit.
     *
     * @return max total bytes property
     */
    @Input
    public abstract Property<Integer> getMaxTotalBytes();

    /**
     * Whether HIGH or CRITICAL findings fail the task.
     *
     * @return fail-on-high-severity property
     */
    @Input
    public abstract Property<Boolean> getFailOnHighSeverity();

    /**
     * Whether to include model reasoning in the report.
     *
     * @return include-reasoning property
     */
    @Input
    public abstract Property<Boolean> getIncludeReasoning();

    /**
     * System prompt for the audit.
     *
     * @return system prompt property
     */
    @Input
    public abstract Property<String> getSystemPrompt();

    /**
     * Project root directory used to compute relative file paths.
     *
     * @return project directory property
     */
    @Internal
    public abstract DirectoryProperty getProjectDirectory();

    /**
     * Candidate files and directories to audit.
     *
     * @return review files collection
     */
    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getReviewFiles();

    /**
     * Output Markdown report destination.
     *
     * @return report file property
     */
    @OutputFile
    public abstract RegularFileProperty getReportFile();

    /**
     * Collects safe source files, calls Nodecode Cyber v1, writes the Markdown report,
     * and enforces {@link #getFailOnHighSeverity()} when enabled.
     */
    @TaskAction
    public void runSecurityReview() {
        String safeBaseUrl = EndpointSafety.validateBaseUrl(getBaseUrl().get());
        String key = getApiKey().getOrNull();
        if (key == null || key.isBlank()) {
            throw new GradleException(
                    "Nodecode API key is required. Set NODECODE_API_KEY, -Pnodecode.apiKey=..., or nodecode { apiKey.set(...) }."
            );
        }

        SourceCollector.CollectionResult collected;
        try {
            collected = SourceCollector.collect(
                    getProjectDirectory().get().getAsFile().toPath(),
                    getReviewFiles().getFiles(),
                    getMaxFileBytes().get(),
                    getMaxTotalBytes().get()
            );
        } catch (IOException e) {
            throw new GradleException("Failed to collect source files for Nodecode review: " + e.getMessage(), e);
        }

        if (collected.files().isEmpty()) {
            throw new GradleException(
                    "No eligible source files found for Nodecode security review (skipped "
                            + collected.skipped().size() + " files). Configure nodecode.reviewFiles or -Pnodecode.files."
            );
        }

        StringBuilder userPrompt = new StringBuilder();
        userPrompt.append("Audit the following ")
                .append(collected.files().size())
                .append(" source file(s) for security and reliability issues:\n\n");
        for (SourceCollector.CollectedFile file : collected.files()) {
            userPrompt.append("=== FILE: ").append(file.relativePath()).append(" ===\n");
            userPrompt.append(file.content());
            if (!file.content().endsWith("\n")) {
                userPrompt.append("\n");
            }
            userPrompt.append("\n");
        }

        ChatCompletionRequest.Builder reqBuilder = ChatCompletionRequest.builder()
                .model(getModel().get())
                .addSystemMessage(getSystemPrompt().get())
                .addUserMessage(userPrompt.toString())
                .maxTokens(getMaxTokens().get());
        if (getTemperature().isPresent()) {
            reqBuilder.temperature(getTemperature().get());
        }

        NodecodeClient client = NodecodeClient.builder()
                .apiKey(key.trim())
                .baseUrl(safeBaseUrl)
                .requestTimeout(Duration.ofSeconds(Math.max(10, getTimeoutSeconds().get())))
                .userAgent("nodecode-cyber-plugin/0.1.0")
                .build();

        ChatCompletionResponse response;
        try {
            response = client.chatCompletion(reqBuilder.build());
        } catch (NodecodeException e) {
            throw new GradleException(
                    "Nodecode security review API error (HTTP " + e.statusCode() + "): "
                            + EndpointSafety.redactSecrets(e.getMessage()),
                    e
            );
        } catch (RuntimeException e) {
            throw new GradleException(
                    "Nodecode security review failed: " + EndpointSafety.redactSecrets(e.getMessage()),
                    e
            );
        }

        String answer = response.firstContent() == null ? "" : response.firstContent().trim();
        String reasoning = response.firstReasoning();
        Path reportPath = getReportFile().get().getAsFile().toPath();
        String markdown = renderReport(collected, response, answer, reasoning);
        try {
            if (reportPath.getParent() != null) {
                Files.createDirectories(reportPath.getParent());
            }
            Files.writeString(reportPath, markdown, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new GradleException("Failed to write Nodecode security report to " + reportPath, e);
        }

        getLogger().lifecycle(
                "Nodecode security review complete ({} files audited, {} skipped). Report: {}",
                collected.files().size(),
                collected.skipped().size(),
                reportPath
        );
        getLogger().lifecycle("\n{}", answer);

        if (Boolean.TRUE.equals(getFailOnHighSeverity().get())
                && SeverityDetector.hasHighOrCriticalFinding(answer)) {
            throw new GradleException(
                    "Nodecode security review reported HIGH or CRITICAL findings. See report: " + reportPath
            );
        }
    }

    private String renderReport(
            SourceCollector.CollectionResult collected,
            ChatCompletionResponse response,
            String answer,
            String reasoning
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Nodecode Security Review Report\n\n");
        sb.append("- **Timestamp:** ").append(Instant.now()).append("\n");
        sb.append("- **Model:** `").append(response.model() != null ? response.model() : getModel().get()).append("`\n");
        sb.append("- **Files audited:** ").append(collected.files().size())
                .append(" (").append(collected.totalBytes()).append(" bytes)\n");
        sb.append("- **Files skipped:** ").append(collected.skipped().size()).append("\n");
        if (response.usage() != null) {
            sb.append("- **Tokens:** prompt=").append(response.usage().promptTokens())
                    .append(", completion=").append(response.usage().completionTokens())
                    .append(", cached=").append(response.usage().cachedTokens()).append("\n");
        }
        sb.append("\n## Audited Files\n\n");
        for (SourceCollector.CollectedFile file : collected.files()) {
            sb.append("- `").append(file.relativePath()).append("` (").append(file.byteLength()).append(" B)\n");
        }
        if (!collected.skipped().isEmpty()) {
            sb.append("\n## Skipped Files\n\n");
            for (Map.Entry<String, String> entry : collected.skipped().entrySet()) {
                sb.append("- `").append(entry.getKey()).append("`: ").append(entry.getValue()).append("\n");
            }
        }
        if (Boolean.TRUE.equals(getIncludeReasoning().get()) && reasoning != null && !reasoning.isBlank()) {
            sb.append("\n## Model Reasoning\n\n").append(reasoning.trim()).append("\n");
        }
        sb.append("\n## Findings\n\n").append(answer).append("\n");
        return sb.toString();
    }
}
