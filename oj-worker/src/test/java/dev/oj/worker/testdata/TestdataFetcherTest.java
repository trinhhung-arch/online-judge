package dev.oj.worker.testdata;

import dev.oj.contract.Sha256;
import dev.oj.worker.WorkerFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.FileSystemUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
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

    @Test
    @DisplayName("★ BN-09 · khởi động lại worker: tệp đã có trong cache thì không tải lại")
    void khoi_dong_lai_khong_tai_lai() throws Exception {
        byte[] noiDung = "3 4".getBytes();
        var soLanTai = new AtomicInteger();
        TestdataSource nguon = sha -> {
            soLanTai.incrementAndGet();
            return noiDung;
        };

        new TestdataFetcher(nguon, WorkerFixtures.properties(root)).fetch(Sha256.hexOf(noiDung));
        Path tep = new TestdataFetcher(nguon, WorkerFixtures.properties(root)).fetch(Sha256.hexOf(noiDung));

        assertThat(Files.readAllBytes(tep)).isEqualTo(noiDung);
        assertThat(soLanTai).hasValue(1);
    }

    @Test
    @DisplayName("★ BN-10 · ai đó xoá cả thư mục cache lúc worker đang chạy → tải lại, không hỏng bài nào")
    void xoa_ca_thu_muc_cache() throws Exception {
        byte[] noiDung = "3 4".getBytes();
        var fetcher = new TestdataFetcher(sha -> noiDung, WorkerFixtures.properties(root));
        fetcher.fetch(Sha256.hexOf(noiDung));

        FileSystemUtils.deleteRecursively(root.resolve("testdata"));

        assertThat(Files.readAllBytes(fetcher.fetch(Sha256.hexOf(noiDung)))).isEqualTo(noiDung);
    }
}
