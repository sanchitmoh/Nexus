package com.nexus.stream.logs;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AhoCorasickMatcherTest {

    @Test
    void matchesMultiplePatternsInOnePass() {
        AhoCorasickMatcher matcher = new AhoCorasickMatcher(List.of(
                new LogPattern("oom", "OutOfMemoryError", "CRITICAL", "JVM memory exhausted"),
                new LogPattern("deadline", "DEADLINE_EXCEEDED", "ERROR", "deadline breached")
        ));

        List<LogPattern> matches = matcher.findMatches("worker failed with OutOfMemoryError after DEADLINE_EXCEEDED");

        assertThat(matches).extracting(LogPattern::id).containsExactly("oom", "deadline");
    }

    @Test
    void matchesCaseInsensitively() {
        AhoCorasickMatcher matcher = new AhoCorasickMatcher(List.of(
                new LogPattern("refused", "ECONNREFUSED", "ERROR", "dependency refused connection")
        ));

        assertThat(matcher.findMatches("api saw econnrefused"))
                .extracting(LogPattern::id)
                .containsExactly("refused");
    }
}
