package com.nexus.stream.logs;

import java.util.List;

public final class StaticPatternLibraryLoader implements PatternLibraryLoader {

    private final List<LogPattern> patterns;

    public StaticPatternLibraryLoader(List<LogPattern> patterns) {
        this.patterns = patterns == null ? List.of() : List.copyOf(patterns);
    }

    public static StaticPatternLibraryLoader defaults() {
        return new StaticPatternLibraryLoader(List.of(
                new LogPattern("jvm-oom", "OutOfMemoryError", "CRITICAL", "JVM exhausted heap or native memory"),
                new LogPattern("db-timeout", "database timeout", "ERROR", "Database dependency timeout"),
                new LogPattern("deadline", "DEADLINE_EXCEEDED", "ERROR", "Request exceeded upstream deadline"),
                new LogPattern("conn-refused", "ECONNREFUSED", "ERROR", "Connection refused by dependency"),
                new LogPattern("k8s-oom", "OOMKilled", "CRITICAL", "Container was killed by Kubernetes OOM killer")
        ));
    }

    @Override
    public List<LogPattern> load() {
        return patterns;
    }
}
