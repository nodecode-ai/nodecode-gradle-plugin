package ai.nodecode.gradle;

import ai.nodecode.ModelInfo;
import ai.nodecode.NodecodeClient;
import ai.nodecode.NodecodeException;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.UntrackedTask;

import java.time.Duration;

/**
 * Verifies connectivity to the configured Nodecode API endpoint by listing available models.
 */
@UntrackedTask(because = "Probes live remote Nodecode API reachability and model availability.")
public abstract class NodecodeCheckConnectionTask extends DefaultTask {

    /**
     * API base URL to probe.
     *
     * @return base URL property
     */
    @Input
    public abstract Property<String> getBaseUrl();

    /**
     * Optional API key; public model listing works with or without an API key.
     *
     * @return API key property
     */
    @Internal
    public abstract Property<String> getApiKey();

    /**
     * Request timeout in seconds.
     *
     * @return timeout seconds property
     */
    @Input
    public abstract Property<Integer> getTimeoutSeconds();

    /**
     * Executes the connection check against {@code GET /v1/models}.
     */
    @TaskAction
    public void checkConnection() {
        String safeBaseUrl = EndpointSafety.validateBaseUrl(getBaseUrl().get());
        String key = getApiKey().getOrNull();
        boolean hasKey = key != null && !key.isBlank();

        NodecodeClient.Builder builder = NodecodeClient.builder()
                .baseUrl(safeBaseUrl)
                .requestTimeout(Duration.ofSeconds(Math.max(5, getTimeoutSeconds().get())))
                .userAgent("nodecode-cyber-plugin/0.1.0");
        if (hasKey) {
            builder.apiKey(key.trim());
        } else {
            builder.apiKey("");
        }

        long startNanos = System.nanoTime();
        try {
            ModelInfo.ModelList models = builder.build().listModels();
            long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
            getLogger().lifecycle(
                    "Nodecode API reachable at {} ({} ms, {} models, apiKey={})",
                    safeBaseUrl,
                    elapsedMs,
                    models.data().size(),
                    hasKey ? "configured" : "not set"
            );
            for (ModelInfo model : models.data()) {
                getLogger().lifecycle(
                        "  - {} (context={})",
                        model.id(),
                        model.contextLength() != null ? model.contextLength() : "unknown"
                );
            }
        } catch (NodecodeException e) {
            throw new GradleException(
                    "Nodecode API check failed (HTTP " + e.statusCode() + "): "
                            + EndpointSafety.redactSecrets(e.getMessage()),
                    e
            );
        } catch (RuntimeException e) {
            throw new GradleException(
                    "Nodecode API check failed: " + EndpointSafety.redactSecrets(e.getMessage()),
                    e
            );
        }
    }
}
