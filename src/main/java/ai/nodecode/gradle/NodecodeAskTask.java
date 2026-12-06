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

/**
 * Sends a one-shot prompt (with optional source file context) to Nodecode Cyber v1 or Decide v1.
 */
@DisableCachingByDefault(because = "Calls the live Nodecode inference API for interactive prompts.")
public abstract class NodecodeAskTask extends DefaultTask {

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
     * Prompt text supplied via {@code -Pnodecode.prompt=...} or task configuration.
     *
     * @return prompt property
     */
    @Input
    @Optional
    public abstract Property<String> getPrompt();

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
     * Per-file byte limit for attached context files.
     *
     * @return max file bytes property
     */
    @Input
    public abstract Property<Integer> getMaxFileBytes();

    /**
     * Total byte limit for attached context files.
     *
     * @return max total bytes property
     */
    @Input
    public abstract Property<Integer> getMaxTotalBytes();

    /**
     * Project root directory for relative path rendering.
     *
     * @return project directory property
     */
    @Internal
    public abstract DirectoryProperty getProjectDirectory();

    /**
     * Optional files attached as context (filtered for secrets and binaries).
     *
     * @return context files collection
     */
    @InputFiles
    @Optional
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getContextFiles();

    /**
     * Optional file path to write the response text.
     *
     * @return output file property
     */
    @OutputFile
    @Optional
    public abstract RegularFileProperty getOutputFile();

    /**
     * Executes the prompt request against Nodecode.
     */
    @TaskAction
    public void ask() {
        String safeBaseUrl = EndpointSafety.validateBaseUrl(getBaseUrl().get());
        String key = getApiKey().getOrNull();
        if (key == null || key.isBlank()) {
            throw new GradleException(
                    "Nodecode API key is required. Set NODECODE_API_KEY, -Pnodecode.apiKey=..., or nodecode { apiKey.set(...) }."
            );
        }
        String rawPrompt = getPrompt().getOrNull();
        if (rawPrompt == null || rawPrompt.isBlank()) {
            throw new GradleException(
                    "Prompt is required. Pass -Pnodecode.prompt=\"Your question\" or configure tasks.nodecodeAsk.prompt."
            );
        }

        StringBuilder fullPrompt = new StringBuilder(rawPrompt.trim());
        if (!getContextFiles().isEmpty()) {
            try {
                SourceCollector.CollectionResult collected = SourceCollector.collect(
                        getProjectDirectory().get().getAsFile().toPath(),
                        getContextFiles().getFiles(),
                        getMaxFileBytes().get(),
                        getMaxTotalBytes().get()
                );
                if (!collected.files().isEmpty()) {
                    fullPrompt.append("\n\nAttached project files:\n");
                    for (SourceCollector.CollectedFile file : collected.files()) {
                        fullPrompt.append("\n=== FILE: ").append(file.relativePath()).append(" ===\n")
                                .append(file.content()).append("\n");
                    }
                }
            } catch (IOException e) {
                throw new GradleException("Failed to read attached context files: " + e.getMessage(), e);
            }
        }

        ChatCompletionRequest.Builder reqBuilder = ChatCompletionRequest.builder()
                .model(getModel().get())
                .addUserMessage(fullPrompt.toString())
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
                    "Nodecode API error (HTTP " + e.statusCode() + "): "
                            + EndpointSafety.redactSecrets(e.getMessage()),
                    e
            );
        } catch (RuntimeException e) {
            throw new GradleException(
                    "Nodecode request failed: " + EndpointSafety.redactSecrets(e.getMessage()),
                    e
            );
        }

        String answer = response.firstContent() == null ? "" : response.firstContent().trim();
        getLogger().lifecycle("{}", answer);

        if (getOutputFile().isPresent()) {
            Path outPath = getOutputFile().get().getAsFile().toPath();
            try {
                if (outPath.getParent() != null) {
                    Files.createDirectories(outPath.getParent());
                }
                Files.writeString(outPath, answer + "\n", StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new GradleException("Failed to write Nodecode response to " + outPath, e);
            }
        }
    }
}
