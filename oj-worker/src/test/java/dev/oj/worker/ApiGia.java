package dev.oj.worker;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.HostBenchmarkDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeProgressDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Sha256;
import dev.oj.contract.Verdict;
import dev.oj.worker.client.JudgeApiClient;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * API nằm trong bộ nhớ: giao bài từ một hàng đợi và giữ kết quả. Bài nhận {@code IE} được trả về hàng tối đa hai lần,
 * như {@code oj.judge.max-ie-retries} của API thật. Đặt {@link #loiXinViec} hay {@link #loiNhanKetQua} là API "chết".
 */
public class ApiGia extends JudgeApiClient {

    private static final int LUOT_CHAM_LAI_IE = 2;

    public final BlockingQueue<JudgeJobDto> hangDoi = new LinkedBlockingQueue<>();
    public final List<JudgeResultDto> daNhan = Collections.synchronizedList(new ArrayList<>());
    public final List<HostBenchmarkDto> phepDo = Collections.synchronizedList(new ArrayList<>());
    public final AtomicInteger soLanXin = new AtomicInteger();
    public final AtomicInteger soLanIe = new AtomicInteger();

    public volatile RuntimeException loiXinViec;
    public volatile RuntimeException loiNhanKetQua;

    private final Map<Long, JudgeJobDto> daGiao = new ConcurrentHashMap<>();
    private final Map<Long, Integer> ieCuaBai = new ConcurrentHashMap<>();
    private final Map<String, byte[]> boTest = new ConcurrentHashMap<>();

    public ApiGia() {
        super(WorkerFixtures.properties(Path.of(System.getProperty("java.io.tmpdir"), "oj-worker-test")),
                RestClient.builder());
        for (String noiDung : List.of("3 4\n", "7\n", "20 22\n", "42\n")) {
            boTest.put(Sha256.hexOf(noiDung), noiDung.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Override
    public Optional<JudgeJobDto> claim(ClaimRequestDto request) {
        soLanXin.incrementAndGet();
        if (loiXinViec != null) {
            throw loiXinViec;
        }
        Optional<JudgeJobDto> bai = Optional.ofNullable(hangDoi.poll());
        bai.ifPresent(b -> daGiao.put(b.submissionId(), b));
        return bai;
    }

    @Override
    public void reportResult(JudgeResultDto ketQua) {
        if (loiNhanKetQua != null) {
            throw loiNhanKetQua;
        }
        if (ketQua.verdict() == Verdict.IE) {
            soLanIe.incrementAndGet();
            if (ieCuaBai.merge(ketQua.submissionId(), 1, Integer::sum) <= LUOT_CHAM_LAI_IE) {
                hangDoi.add(daGiao.get(ketQua.submissionId()));
                return;
            }
        }
        daNhan.add(ketQua);
    }

    @Override
    public byte[] fetchTestdata(String sha256) {
        return boTest.get(sha256);
    }

    @Override
    public void reportProgress(JudgeProgressDto tienDo) {
    }

    @Override
    public void reportBenchmark(HostBenchmarkDto lanDo) {
        phepDo.add(lanDo);
    }
}
