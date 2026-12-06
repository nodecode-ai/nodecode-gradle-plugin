package ai.nodecode.gradle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SeverityDetectorTest {

    @Test
    void detectsCriticalAndHighFindings() {
        assertTrue(SeverityDetector.hasHighOrCriticalFinding("- [HIGH] SQL injection in UserDao.java"));
        assertTrue(SeverityDetector.hasHighOrCriticalFinding("- **[CRITICAL]** Command injection in ShellRunner.java"));
        assertTrue(SeverityDetector.hasHighOrCriticalFinding("Severity: High - hardcoded JWT secret"));
    }

    @Test
    void ignoresLowMediumAndNegationLines() {
        assertFalse(SeverityDetector.hasHighOrCriticalFinding("- [LOW] Minor style issue\n- [MEDIUM] Missing timeout"));
        assertFalse(SeverityDetector.hasHighOrCriticalFinding("No HIGH or CRITICAL vulnerabilities were found."));
        assertFalse(SeverityDetector.hasHighOrCriticalFinding("Zero critical issues detected."));
        assertFalse(SeverityDetector.hasHighOrCriticalFinding(""));
    }
}
