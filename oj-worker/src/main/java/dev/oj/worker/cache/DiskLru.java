package dev.oj.worker.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

public final class DiskLru {

    private static final Logger log = LoggerFactory.getLogger(DiskLru.class);

    private final long maxBytes;
    private final Map<Path, Long> sizes = new LinkedHashMap<>(16, 0.75f, true);
    private long total;

    public DiskLru(Path root, long maxBytes) {
        this.maxBytes = maxBytes;
        try {
            Files.createDirectories(root);
            try (var files = Files.walk(root)) {
                files.map(Path::toFile)
                        .filter(File::isFile)
                        .sorted(Comparator.comparingLong(File::lastModified))
                        .forEachOrdered(file -> add(file.toPath(), file.length()));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Không mở được thư mục cache " + root, e);
        }
    }

    public synchronized boolean touch(Path file) {
        if (sizes.get(file) == null) {
            return false;
        }
        if (Files.isRegularFile(file)) {
            return true;
        }
        total -= sizes.remove(file);
        return false;
    }

    public synchronized void add(Path file, long bytes) {
        Long previous = sizes.put(file, bytes);
        total += bytes - (previous == null ? 0 : previous);
        var oldestFirst = sizes.entrySet().iterator();
        while (total > maxBytes && sizes.size() > 1) {
            var oldest = oldestFirst.next();
            try {
                Files.deleteIfExists(oldest.getKey());
            } catch (IOException e) {
                log.warn("Không xoá được {} khỏi cache: {}", oldest.getKey(), e.toString());
            }
            total -= oldest.getValue();
            oldestFirst.remove();
        }
    }
}
