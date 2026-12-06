package ai.nodecode.gradle;

import ai.nodecode.NodecodeModels;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.Directory;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.provider.Provider;
import org.gradle.api.provider.ProviderFactory;

import java.util.Arrays;
import java.util.List;

/**
 * Gradle plugin {@code ai.nodecode.cyber} integrating the Nodecode Cyber v1 API
 * and {@code ai.nodecode:nodecode-java} SDK into JVM projects.
 */
public class NodecodePlugin implements Plugin<Project> {

    /** Task group assigned to all Nodecode tasks. */
    public static final String TASK_GROUP = "nodecode";

    @Override
    public void apply(Project project) {
        ProviderFactory providers = project.getProviders();
        NodecodeExtension ext = project.getExtensions().create("nodecode", NodecodeExtension.class);

        ext.getApiKey().convention(
                providers.gradleProperty("nodecode.apiKey")
                        .orElse(providers.environmentVariable("NODECODE_API_KEY"))
        );
        ext.getBaseUrl().convention(
                providers.gradleProperty("nodecode.baseUrl")
                        .orElse(NodecodeModels.DEFAULT_BASE_URL)
        );
        ext.getModel().convention(
                providers.gradleProperty("nodecode.model")
                        .orElse(NodecodeModels.CYBER_V1)
        );
        ext.getMaxTokens().convention(2048);
        ext.getTimeoutSeconds().convention(120);
        ext.getMaxFileBytes().convention(65_536);
        ext.getMaxTotalBytes().convention(262_144);
        ext.getFailOnHighSeverity().convention(false);
        ext.getIncludeReasoning().convention(false);
        ext.getAutoAddSdkDependency().convention(false);
        ext.getSdkVersion().convention("0.1.0");
        ext.getSystemPrompt().convention(NodecodeExtension.DEFAULT_SYSTEM_PROMPT);
        ext.getReportFile().convention(
                project.getLayout().getBuildDirectory().file("reports/nodecode/security-review.md")
        );

        Provider<String> cliFilesProp = providers.gradleProperty("nodecode.files");

        project.getTasks().register("nodecodeCheckConnection", NodecodeCheckConnectionTask.class, task -> {
            task.setGroup(TASK_GROUP);
            task.setDescription("Verifies connectivity to the configured Nodecode API endpoint and lists models.");
            task.getBaseUrl().convention(ext.getBaseUrl());
            task.getApiKey().convention(ext.getApiKey());
            task.getTimeoutSeconds().convention(ext.getTimeoutSeconds());
        });

        project.getTasks().register("nodecodeSecurityReview", NodecodeSecurityReviewTask.class, task -> {
            task.setGroup(TASK_GROUP);
            task.setDescription("Runs a Zero Data Retention security review on project source files via Nodecode Cyber v1.");
            task.getApiKey().convention(ext.getApiKey());
            task.getBaseUrl().convention(ext.getBaseUrl());
            task.getModel().convention(ext.getModel());
            task.getMaxTokens().convention(ext.getMaxTokens());
            task.getTemperature().convention(ext.getTemperature());
            task.getTimeoutSeconds().convention(ext.getTimeoutSeconds());
            task.getMaxFileBytes().convention(ext.getMaxFileBytes());
            task.getMaxTotalBytes().convention(ext.getMaxTotalBytes());
            task.getFailOnHighSeverity().convention(ext.getFailOnHighSeverity());
            task.getIncludeReasoning().convention(ext.getIncludeReasoning());
            task.getSystemPrompt().convention(ext.getSystemPrompt());
            task.getProjectDirectory().set(project.getLayout().getProjectDirectory());
            task.getReportFile().convention(ext.getReportFile());

            Directory projectDir = project.getLayout().getProjectDirectory();
            Directory defaultSrcMain = projectDir.dir("src/main");
            ConfigurableFileCollection configuredFiles = ext.getReviewFiles();
            if (cliFilesProp.isPresent()) {
                for (String item : splitCommaList(cliFilesProp.get())) {
                    task.getReviewFiles().from(projectDir.file(item));
                }
            } else {
                task.getReviewFiles().from(configuredFiles);
                task.getReviewFiles().from(providers.provider(() ->
                        configuredFiles.isEmpty() ? List.of(defaultSrcMain) : List.of()
                ));
            }
        });

        project.getTasks().register("nodecodeAsk", NodecodeAskTask.class, task -> {
            task.setGroup(TASK_GROUP);
            task.setDescription("Sends a prompt (with optional source files) to Nodecode Cyber v1 or Decide v1.");
            task.getApiKey().convention(ext.getApiKey());
            task.getBaseUrl().convention(ext.getBaseUrl());
            task.getModel().convention(ext.getModel());
            task.getPrompt().convention(providers.gradleProperty("nodecode.prompt"));
            task.getMaxTokens().convention(ext.getMaxTokens());
            task.getTemperature().convention(ext.getTemperature());
            task.getTimeoutSeconds().convention(ext.getTimeoutSeconds());
            task.getMaxFileBytes().convention(ext.getMaxFileBytes());
            task.getMaxTotalBytes().convention(ext.getMaxTotalBytes());
            task.getProjectDirectory().set(project.getLayout().getProjectDirectory());

            Provider<String> outputProp = providers.gradleProperty("nodecode.output");
            if (outputProp.isPresent()) {
                task.getOutputFile().convention(
                        project.getLayout().getProjectDirectory().file(outputProp.get())
                );
            }
            if (cliFilesProp.isPresent()) {
                for (String item : splitCommaList(cliFilesProp.get())) {
                    task.getContextFiles().from(project.getLayout().getProjectDirectory().file(item));
                }
            }
        });

        project.getPluginManager().withPlugin("java", ignored ->
                project.afterEvaluate(p -> {
                    if (Boolean.TRUE.equals(ext.getAutoAddSdkDependency().get())) {
                        String coordinate = "ai.nodecode:nodecode-java:" + ext.getSdkVersion().get();
                        p.getDependencies().add("implementation", coordinate);
                    }
                })
        );
    }

    private static List<String> splitCommaList(String raw) {
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
