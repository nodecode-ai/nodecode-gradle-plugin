package ai.nodecode.gradle;

import java.util.regex.Pattern;

/**
 * Detects whether a security review report contains actionable CRITICAL or HIGH findings
 * while avoiding false positives on negation statements.
 */
public final class SeverityDetector {

    private static final Pattern FINDING_TAG_PATTERN = Pattern.compile(
            "(?im)^(?:\\s*[-*#0-9.]+\\s*)?(?:\\*\\*)?\\[(CRITICAL|HIGH)](?:\\*\\*)?(?:\\s|:|$)"
    );
    private static final Pattern SEVERITY_LABEL_PATTERN = Pattern.compile(
            "(?im)^\\s*(?:[-*]\\s*)?(?:\\*\\*)?Severity(?:\\*\\*)?\\s*:\\s*(?:\\*\\*)?(CRITICAL|HIGH)\\b"
    );
    private static final Pattern NEGATION_LINE_PATTERN = Pattern.compile(
            "(?i)\\b(no|zero|none|without)\\b.{0,40}\\b(critical|high)\\b"
    );

    private SeverityDetector() {
    }

    /**
     * Returns {@code true} when {@code reportText} reports at least one CRITICAL or HIGH finding.
     *
     * @param reportText markdown or plain-text model response
     * @return {@code true} if high or critical severity findings are present
     */
    public static boolean hasHighOrCriticalFinding(String reportText) {
        if (reportText == null || reportText.isBlank()) {
            return false;
        }
        for (String line : reportText.split("\\R")) {
            if (NEGATION_LINE_PATTERN.matcher(line).find()) {
                continue;
            }
            if (FINDING_TAG_PATTERN.matcher(line).find() || SEVERITY_LABEL_PATTERN.matcher(line).find()) {
                return true;
            }
        }
        return false;
    }
}
