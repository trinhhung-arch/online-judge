package dev.oj.worker.compile;

import dev.oj.worker.cache.DiskLru;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

public final class CompileCache {

    private static final Logger log = LoggerFactory.getLogger(CompileCache.class);

    private final Path root;
    private final DiskLru lru;

    public CompileCache(Path root, long maxBytes) {
        this.root = root;
        this.lru = new DiskLru(root, maxBytes);
    }

    public Optional<byte[]> find(String key) {
        Path file = root.resolve(key);
        if (!lru.touch(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readAllBytes(file));
        } catch (IOException e) {
            log.warn("Không đọc được cache biên dịch {} — biên dịch lại: {}", key, e.toString());
            return Optional.empty();
        }
    }

    public void store(String key, byte[] binary) {
        try {
            Path temporary = Files.createTempFile(root, "bin-", ".part");
            Files.write(temporary, binary);
            Files.move(temporary, root.resolve(key), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            lru.add(root.resolve(key), binary.length);
        } catch (IOException e) {
            log.warn("Không ghi được cache biên dịch {}: {}", key, e.toString());
        }
    }
}
