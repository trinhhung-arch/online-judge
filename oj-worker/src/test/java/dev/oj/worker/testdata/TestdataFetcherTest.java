package dev.oj.worker.testdata;

import dev.oj.contract.Sha256;
import dev.oj.worker.WorkerFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class TestdataFetcherTest {

    private static final int SLOT = 6;
    private static final int TEP_MOI_SLOT = 100;

    @TempDir
    Path root;

    @Test
    @DisplayName("★ sáu slot cùng tải bộ test mới: không slot nào hỏng")
    void nhieu_slot_cung_tai_bo_test_moi() throws Exception {
        Map<String, byte[]> kho = IntStream.range(0, SLOT * TEP_MOI_SLOT)
                .mapToObj(i -> ("tep " + i).getBytes())
                .collect(Collectors.toMap(Sha256::hexOf, noiDung -> noiDung));
        List<String> ten = List.copyOf(kho.keySet());
        TestdataFetcher fetcher = new TestdataFetcher(kho::get, WorkerFixtures.properties(root));

        List<Future<?>> slots = new ArrayList<>();
        try (var luong = Executors.newFixedThreadPool(SLOT)) {
            for (int s = 0; s < SLOT; s++) {
                List<String> phan = ten.subList(s * TEP_MOI_SLOT, (s + 1) * TEP_MOI_SLOT);
                slots.add(luong.submit(() -> {
                    for (String sha : phan) {
                        assertThat(Files.readAllBytes(fetcher.fetch(sha))).isEqualTo(kho.get(sha));
                    }
                    return null;
                }));
            }
        }
        for (Future<?> slot : slots) {
            slot.get();
        }
    }
}
