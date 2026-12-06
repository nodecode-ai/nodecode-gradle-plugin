package ai.nodecode.gradle;

import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;

/**
 * Configuration DSL for the {@code ai.nodecode.cyber} plugin.
 *
 * <pre>{@code
 * nodecode {
 *     model.set("nodecode-cyber-v1")
 *     failOnHighSeverity.set(true)
 * }
 * }</pre>
 */
public abstract class NodecodeExtension {

    /** Default system prompt used by {@code nodecodeSecurityReview}. */
    public static final String DEFAULT_SYSTEM_PROMPT =
            "You are a senior JVM application security engineer. Audit the supplied project source files "
                    + "for concrete vulnerabilities, injection flaws, unsafe deserialization, broken authentication, "
                    + "secret handling defects, SSRF, path traversal, and concurrency bugs. "
                    + "Prefix each confirmed finding on its own bullet line with [CRITICAL], [HIGH], [MEDIUM], or [LOW], "
                    + "citing the exact file path and concrete remediation. "
                    + "If no issues exist, reply clearly that no HIGH or CRITICAL vulnerabilities were found.";

    /**
     * Nodecode API key ({@code sk-nc-...}). Defaults to Gradle property {@code nodecode.apiKey}
     * or environment variable {@code NODECODE_API_KEY}.
     *
     * @return API key property
     */
    public abstract Property<String> getApiKey();

    /**
     * Nodecode API base URL. Defaults to {@code https://api.nodecode.ai/v1}.
     *
     * @return base URL property
     */
    public abstract Property<String> getBaseUrl();

    /**
     * Model identifier to query. Defaults to {@code nodecode-cyber-v1}.
     *
     * @return model property
     */
    public abstract Property<String> getModel();

    /**
     * Maximum output tokens per completion (covers reasoning and final answer). Defaults to {@code 2048}.
     *
     * @return max tokens property
     */
    public abstract Property<Integer> getMaxTokens();

    /**
     * Optional sampling temperature.
     *
     * @return temperature property
     */
    public abstract Property<Double> getTemperature();

    /**
     * HTTP request timeout in seconds. Defaults to {@code 120}.
     *
     * @return timeout seconds property
     */
    public abstract Property<Integer> getTimeoutSeconds();

    /**
     * Maximum bytes read from any single source file. Defaults to {@code 65536} (64 KiB).
     *
     * @return max file bytes property
     */
    public abstract Property<Integer> getMaxFileBytes();

    /**
     * Maximum cumulative bytes sent across all source files in one review run.
     * Defaults to {@code 262144} (256 KiB).
     *
     * @return max total bytes property
     */
    public abstract Property<Integer> getMaxTotalBytes();

    /**
     * When {@code true}, {@code nodecodeSecurityReview} fails the build if any {@code [CRITICAL]}
     * or {@code [HIGH]} finding is reported. Defaults to {@code false}.
     *
     * @return fail-on-high-severity property
     */
    public abstract Property<Boolean> getFailOnHighSeverity();

    /**
     * When {@code true}, includes model reasoning text in the generated Markdown report.
     * Defaults to {@code false}.
     *
     * @return include-reasoning property
     */
    public abstract Property<Boolean> getIncludeReasoning();

    /**
     * When {@code true}, automatically adds {@code ai.nodecode:nodecode-java:<sdkVersion>} to the
     * {@code implementation} configuration when the Java plugin is applied. Defaults to {@code false}.
     *
     * @return auto-add-SDK property
     */
    public abstract Property<Boolean> getAutoAddSdkDependency();

    /**
     * Version of {@code ai.nodecode:nodecode-java} added when {@link #getAutoAddSdkDependency()} is enabled.
     * Defaults to {@code 0.1.0}.
     *
     * @return SDK version property
     */
    public abstract Property<String> getSdkVersion();

    /**
     * System prompt supplied to {@code nodecodeSecurityReview}.
     *
     * @return system prompt property
     */
    public abstract Property<String> getSystemPrompt();

    /**
     * Files or directories audited by {@code nodecodeSecurityReview}.
     * Defaults to {@code src/main} when not explicitly configured.
     *
     * @return review file collection
     */
    public abstract ConfigurableFileCollection getReviewFiles();

    /**
     * Output Markdown report file written by {@code nodecodeSecurityReview}.
     * Defaults to {@code build/reports/nodecode/security-review.md}.
     *
     * @return report file property
     */
    public abstract RegularFileProperty getReportFile();
}
