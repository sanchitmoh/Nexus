package com.nexus.schemacheck;

import io.confluent.kafka.schemaregistry.client.CachedSchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchemaProvider;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

/**
 * CI gate: fails the build when a local protobuf schema would break compatibility with what is
 * registered in Schema Registry. Run before merge so no producer/consumer ships an incompatible
 * schema. Exit 0 = all compatible; exit 1 = an incompatibility (or a missing subject with
 * {@code --fail-on-missing}, or a registry error).
 */
@Command(
        name = "schema-check",
        mixinStandardHelpOptions = true,
        description = "Verify local protobuf schemas are compatible with Schema Registry.")
public class SchemaCheckApp implements Callable<Integer> {

    @Option(names = "--registry-url", defaultValue = "http://localhost:8081",
            description = "Schema Registry URL (default: ${DEFAULT-VALUE}).")
    String registryUrl;

    @Option(names = "--subjects", split = ",",
            description = "Only check these subjects (default: all known Nexus subjects).")
    Set<String> subjectFilter;

    @Option(names = "--fail-on-missing", defaultValue = "false",
            description = "Treat an unregistered subject as a failure.")
    boolean failOnMissing;

    @Override
    public Integer call() {
        SchemaRegistryClient client = new CachedSchemaRegistryClient(
                List.of(registryUrl), 100, List.of(new ProtobufSchemaProvider()), Map.of());
        return run(new SchemaCompatibilityChecker(client), NexusSchemas.defaultSubjects());
    }

    /** Package-visible so tests can drive it with a stubbed checker + schema list. */
    int run(SchemaCompatibilityChecker checker, List<SubjectSchema> allSubjects) {
        List<SubjectSchema> subjects = allSubjects.stream()
                .filter(s -> subjectFilter == null || subjectFilter.contains(s.subject()))
                .collect(Collectors.toList());

        if (subjects.isEmpty()) {
            System.err.println("No matching subjects to check.");
            return 1;
        }

        int exitCode = 0;
        for (CheckResult result : checker.check(subjects)) {
            boolean failed = switch (result.status()) {
                case INCOMPATIBLE, ERROR -> true;
                case MISSING -> failOnMissing;
                case COMPATIBLE -> false;
            };
            exitCode = failed ? 1 : exitCode;
            System.out.printf("[%s] %-24s %s%n",
                    failed ? "FAIL" : result.status() == CheckResult.Status.MISSING ? "WARN" : " OK ",
                    result.subject(), result.detail());
        }
        System.out.println(exitCode == 0 ? "schema-check passed" : "schema-check FAILED");
        return exitCode;
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new SchemaCheckApp()).execute(args));
    }
}
