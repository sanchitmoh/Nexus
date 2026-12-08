package com.nexus.stream.logs;

import java.io.Serializable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;

public final class AhoCorasickMatcher implements Serializable {

    private final Node root = new Node();

    public AhoCorasickMatcher(List<LogPattern> patterns) {
        for (LogPattern pattern : patterns) {
            add(pattern);
        }
        buildFailureLinks();
    }

    public static AhoCorasickMatcher empty() {
        return new AhoCorasickMatcher(List.of());
    }

    public List<LogPattern> findMatches(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        Node current = root;
        List<LogPattern> matches = new ArrayList<>();

        for (int index = 0; index < normalized.length(); index++) {
            char character = normalized.charAt(index);
            while (current != root && !current.children.containsKey(character)) {
                current = current.failure;
            }
            current = current.children.getOrDefault(character, root);
            matches.addAll(current.outputs);
        }

        return matches;
    }

    private void add(LogPattern pattern) {
        if (pattern.expression().isBlank()) {
            return;
        }
        String expression = pattern.expression().toLowerCase(Locale.ROOT);
        Node current = root;
        for (int index = 0; index < expression.length(); index++) {
            char character = expression.charAt(index);
            current = current.children.computeIfAbsent(character, unused -> new Node());
        }
        current.outputs.add(pattern);
    }

    private void buildFailureLinks() {
        Queue<Node> queue = new ArrayDeque<>();
        root.failure = root;

        for (Node child : root.children.values()) {
            child.failure = root;
            queue.add(child);
        }

        while (!queue.isEmpty()) {
            Node current = queue.remove();
            for (Map.Entry<Character, Node> entry : current.children.entrySet()) {
                char character = entry.getKey();
                Node child = entry.getValue();
                Node fallback = current.failure;
                while (fallback != root && !fallback.children.containsKey(character)) {
                    fallback = fallback.failure;
                }
                if (fallback.children.containsKey(character) && fallback.children.get(character) != child) {
                    child.failure = fallback.children.get(character);
                } else {
                    child.failure = root;
                }
                child.outputs.addAll(child.failure.outputs);
                queue.add(child);
            }
        }
    }

    private static final class Node implements Serializable {
        private final Map<Character, Node> children = new HashMap<>();
        private final List<LogPattern> outputs = new ArrayList<>();
        private Node failure;
    }
}
