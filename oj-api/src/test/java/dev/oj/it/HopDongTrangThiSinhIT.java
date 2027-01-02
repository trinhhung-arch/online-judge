package dev.oj.it;

import dev.oj.contract.Verdict;
import dev.oj.identity.domain.MaTotp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

class HopDongTrangThiSinhIT extends PhongThiHttpIT {

    private static final Path MAU = Path.of("src/test/js/mau-tra-loi.json");

    @Autowired ObjectMapper json;

    private JsonNode mau;
    private long kyThi;

    @BeforeEach
    void docMau() throws IOException {
        mau = json.readTree(Files.readString(MAU));
        kyThi = dangThi("ICPC", null, List.of(USER_ID));
    }

    @Test
    @DisplayName("★ HD-01 · từ đăng nhập tới trang đề: API có đủ những trường mà test giao diện đang giả lập")
    void hd01_vao_thi() {
        khop("phien", json.valueToTree(login("dev", MAT_KHAU_DEV).getBody()));
        JsonNode dong = doc("/api/v1/contests").get("items").get(0);
        khop("dongKyThi", dong);
        khop("kyThi", doc("/api/v1/contests/" + dong.get("slug").asString()));
        khop("dongDe", doc("/api/v1/problems").get("items").get(0));
        khop("de", doc("/api/v1/problems/A-PLUS-B"));
        khop("ngonNgu", doc("/api/v1/languages"));
        khop("hoSo", doc("/api/v1/me"));
        khop("heThong", doc("/api/v1/status"));
    }

    @Test
    @DisplayName("★ HD-02 · nộp bài, chờ chấm, xem verdict, xem lịch sử: API và luồng trực tiếp có đủ những trường mà test giao diện đang giả lập")
    void hd02_nop_va_xem() throws Exception {
        var nhan = nop(bearerDev(), PROBLEM_ID, "cpp20", MA);
        assertThat(nhan.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        khop("nhanBai", json.valueToTree(nhan.getBody()));
        String bai = BAI_NOP + "/" + nhan.getBody().get("submissionId");
        khop("baiNop", doc(bai));

        try (var luong = new LuongSse(URI.create("http://localhost:" + port + bai + "/stream"), bearerDev())) {
            luong.awaitLineContaining("QUEUED");
            cham(mayChamNhan(), Verdict.WA, 40);
            khop("suKien", json.readTree(luong.awaitLineContaining("DONE").substring("data:".length())));
        }
        khop("baiNop", doc(bai));
        khop("dongBaiNop", doc(BAI_NOP).get("items").get(0));
    }

    @Test
    @DisplayName("★ HD-03 · tạo tài khoản, bật hai lớp, xem bảng xếp hạng: API có đủ những trường mà test giao diện đang giả lập")
    void hd03_tai_khoan_va_bang() {
        String matKhau = "x".repeat(16);
        khop("captcha", doc("/api/v1/auth/captcha"));
        khop("dangKy", gui("/api/v1/auth/register", bearerDev(), Map.of("handle", "nguyen-an",
                "email", "an@oj.test", "displayName", "An", "password", matKhau)));
        String token = "Bearer " + login("nguyen-an", matKhau).getBody().get("accessToken");
        khop("haiLop", doc("/api/v1/me/2fa"));
        JsonNode khoa = gui("/api/v1/me/2fa/bat-dau", token, Map.of("password", matKhau));
        khop("haiLopKhoa", khoa);
        khop("haiLopMa", gui("/api/v1/me/2fa/xac-nhan", token, Map.of("ma",
                MaTotp.luc(khoa.get("secretBase32").asString(), Instant.now().getEpochSecond()))));

        nopDuoc(bearerDev(), MA);
        cham(mayChamNhan(), Verdict.AC, 100);
        updater.capNhat(du.doc(kyThi));
        khop("bang", doc("/api/v1/contests/" + kyThi + "/standings"));
    }

    private JsonNode gui(String duong, String token, Map<String, ?> than) {
        return json.valueToTree(goi(http.post().uri(duong).header("Authorization", token).body(than)).getBody());
    }

    private JsonNode doc(String duong) {
        var res = guiTho("GET", duong, null, "Authorization", bearerDev());
        assertThat(res.statusCode()).as(duong).isEqualTo(200);
        return json.readTree(res.body());
    }

    private void khop(String ten, JsonNode that) {
        assertThat(truong("", that)).as("%s: sửa %s cho khớp rồi chạy lại test giao diện", ten, MAU)
                .containsAll(truong("", mau.get(ten)));
    }

    private static Set<String> truong(String goc, JsonNode n) {
        if (n.isArray()) {
            return truong(goc + "[]", n.path(0));
        }
        Set<String> cac = new TreeSet<>();
        n.properties().forEach(e -> {
            String duong = goc + "." + e.getKey();
            cac.add(duong);
            cac.addAll(truong(duong, e.getValue()));
        });
        return cac;
    }
}
