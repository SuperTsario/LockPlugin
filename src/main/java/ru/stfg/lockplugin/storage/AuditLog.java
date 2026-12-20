package ru.stfg.lockplugin.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;

/** Only the writer thread touches the audit files; recent lines are available immediately. */
public final class AuditLog implements AutoCloseable {
    private static final int LIMIT = 1000;
    private final Deque<String> recent = new ArrayDeque<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "LockPlugin-audit");
        thread.setDaemon(true);
        return thread;
    });
    private final Path folder;
    private final Logger logger;

    public AuditLog(Path folder, Logger logger) throws IOException {
        this.folder = folder; this.logger = logger;
        Files.createDirectories(folder);
        try (var stream = Files.list(folder)) {
            var files = stream.filter(p -> p.getFileName().toString().matches("\\d{4}-\\d{2}-\\d{2}\\.log")).sorted(Comparator.reverseOrder()).toList();
            List<String> lines = new ArrayList<>();
            for (Path file : files) {
                try (var reader = Files.lines(file, StandardCharsets.UTF_8)) {
                    Deque<String> tail = new ArrayDeque<>();
                    reader.forEach(line -> { tail.addLast(line); if (tail.size() > LIMIT) tail.removeFirst(); });
                    lines.addAll(0, tail);
                }
                if (lines.size() >= LIMIT) break;
            }
            lines.stream().skip(Math.max(0, lines.size() - LIMIT)).forEach(recent::addLast);
        }
    }

    public void log(String action, String actor, String detail) {
        String date = LocalDate.now().toString();
        String clean = (LocalDateTime.now().withNano(0) + " " + action + " actor=" + actor + " " + detail)
                .replace('\n', ' ').replace('\r', ' ');
        recent.addLast(clean);
        if (recent.size() > LIMIT) recent.removeFirst();
        writer.execute(() -> {
            try {
                Files.writeString(folder.resolve(date + ".log"), clean + System.lineSeparator(),
                        StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) { logger.severe("Audit write failed: " + e.getMessage()); }
        });
    }

    public List<String> tail(int count) {
        return recent.stream().skip(Math.max(0, recent.size() - Math.min(count, LIMIT))).toList();
    }

    @Override public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) logger.warning("Audit writer did not finish in 10 seconds");
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
