package dev.oj.worker.client;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import dev.oj.contract.JudgeEndpoints;
import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.config.WorkerProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class JudgeApiClientBiMatTest {

    private static final String SECRET = "moc-secret-" + "z".repeat(32);
    private static final String SHA = "a".repeat(64);

    private final List<HttpServer> may = new ArrayList<>();

    @AfterEach
    void tatMay() {
        may.forEach(m -> m.stop(0));
    }

    @Test
    @DisplayName("★ BM-87 · worker gửi secret trong header, không bao giờ trên URL — URL nằm trong nhật ký truy cập và câu lỗi")
    void secret_chi_o_header() throws IOException {
        var url = new AtomicReference<String>();
        var header = new AtomicReference<String>();
        JudgeApiClient client = client(mo(x -> {
            url.set(x.getRequestURI().toString());
            header.set(x.getRequestHeaders().getFirst(JudgeEndpoints.SECRET_HEADER));
            traLoi(x, 200, "3 4");
        }));

        assertThat(client.fetchTestdata(SHA)).asString().isEqualTo("3 4");
        assertThat(header.get()).isEqualTo(SECRET);
        assertThat(url.get()).isEqualTo(JudgeEndpoints.TESTDATA + "/" + SHA);
    }

    @Test
    @DisplayName("★ BM-87 · API trả 401, 403, 404, 500 → ngoại lệ (cả chuỗi nguyên nhân) không mang secret, không chép thân phản hồi")
    void loi_khong_mang_secret() throws IOException {
        for (int ma : new int[]{401, 403, 404, 500}) {
            JudgeApiClient client = client(mo(x -> traLoi(x, ma, "MOC-THAN-PHAN-HOI")));

            var vet = new StringWriter();
            catchThrowable(() -> client.fetchTestdata(SHA)).printStackTrace(new PrintWriter(vet));

            assertThat(vet.toString()).as("HTTP %d", ma).contains(String.valueOf(ma))
                    .doesNotContain(SECRET, "MOC-THAN-PHAN-HOI", SHA);
        }
    }

    private int mo(HttpHandler xuLy) throws IOException {
        HttpServer m = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        m.createContext("/", xuLy);
        m.start();
        may.add(m);
        return m.getAddress().getPort();
    }

    private static void traLoi(HttpExchange x, int ma, String than) throws IOException {
        byte[] b = than.getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(ma, b.length == 0 ? -1 : b.length);
        x.getResponseBody().write(b);
        x.close();
    }

    private static JudgeApiClient client(int cong) {
        WorkerProperties g = WorkerFixtures.properties(Path.of("/tmp/oj-test-cache"));
        return new JudgeApiClient(new WorkerProperties(g.hostName(), g.arch(), g.slots(), g.lease(), g.progressInterval(),
                g.idlePoll(), g.shutdownGrace(), g.requestTimeout(), g.resultRetryMin(), g.resultRetryMax(),
                "http://127.0.0.1:" + cong, SECRET, g.hostFactor(), g.sandbox()), RestClient.builder());
    }
}
