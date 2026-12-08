package com.nexus.stream.logs;

import com.nexus.shared.model.TelemetryEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.apache.flink.configuration.Configuration;
import org.apache.flink.streaming.api.functions.ProcessFunction;
import org.apache.flink.util.Collector;
import org.apache.flink.util.OutputTag;

public final class LogPatternMatchFunction extends ProcessFunction<TelemetryEvent.LogTelemetryEvent, PatternMatchEvent> {

    private final PatternLibraryLoader loader;
    private final Duration reloadInterval;
    private final OutputTag<TelemetryEvent.LogTelemetryEvent> lateOutputTag;
    private transient AhoCorasickMatcher matcher;
    private transient long nextReloadEpochMillis;

    public LogPatternMatchFunction(PatternLibraryLoader loader, Duration reloadInterval) {
        this(loader, reloadInterval, null);
    }

    public LogPatternMatchFunction(
            PatternLibraryLoader loader,
            Duration reloadInterval,
            OutputTag<TelemetryEvent.LogTelemetryEvent> lateOutputTag
    ) {
        this.loader = loader;
        this.reloadInterval = reloadInterval;
        this.lateOutputTag = lateOutputTag;
    }

    @Override
    public void open(Configuration parameters) {
        reload();
    }

    @Override
    public void processElement(TelemetryEvent.LogTelemetryEvent log, Context context, Collector<PatternMatchEvent> out) {
        Long eventTime = context.timestamp();
        long currentWatermark = context.timerService().currentWatermark();
        if (lateOutputTag != null && eventTime != null && currentWatermark > Long.MIN_VALUE && eventTime < currentWatermark) {
            context.output(lateOutputTag, log);
            return;
        }

        if (System.currentTimeMillis() >= nextReloadEpochMillis) {
            reload();
        }

        List<LogPattern> matches = matcher.findMatches(log.body());
        for (LogPattern pattern : matches) {
            out.collect(new PatternMatchEvent(
                    log.tenantId(),
                    log.serviceName(),
                    log.environment(),
                    log.eventId(),
                    "alert-pattern-" + log.eventId() + "-" + pattern.id(),
                    pattern.id(),
                    pattern.expression(),
                    pattern.severity(),
                    pattern.description(),
                    log.body(),
                    Instant.now(),
                    Map.of(
                            "trace_id", log.traceId(),
                            "span_id", log.spanId(),
                            "pattern_id", pattern.id()
                    )
            ));
        }
    }

    private void reload() {
        List<LogPattern> patterns = loader.load();
        matcher = patterns.isEmpty() ? AhoCorasickMatcher.empty() : new AhoCorasickMatcher(patterns);
        nextReloadEpochMillis = System.currentTimeMillis() + reloadInterval.toMillis();
    }
}
