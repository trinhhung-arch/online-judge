package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class MaTranQuyenHttpIT extends HttpIT {

    private enum Muc { KHACH, USER, SETTER, ADMIN }

    private record Cua(Muc muc, String phuongThuc, String mau, String than) {

        String ten() {
            return phuongThuc + " " + mau;
        }

        String duong(String id) {
            return mau.replace("{khoa}", "khong-co-khoa-nay").replaceAll("\\{[^}]+}", id);
        }
    }

    private static final String TEP = "--x\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.zip\""
            + "\r\n\r\nx\r\n--x--\r\n";

    private static final String DE = """
            {"code":"MT-QUYEN","title":"t","statementMd":"x"}""";

    private static final String BANG = """
            KHACH  GET    /api/v1/auth/captcha
            KHACH  POST   /api/v1/auth/register {"handle":"mt-quyen","email":"mt@oj.test","displayName":"t"}
            KHACH  POST   /api/v1/auth/login {"dinhDanh":"khong-co"}
            KHACH  POST   /api/v1/auth/refresh {"refreshToken":"bia"}
            KHACH  POST   /api/v1/auth/logout {"refreshToken":"bia"}
            KHACH  GET    /api/v1/problems
            KHACH  GET    /api/v1/problems/{code}
            KHACH  GET    /api/v1/contests
            KHACH  GET    /api/v1/contests/{slug}
            KHACH  GET    /api/v1/contests/{contestId}/standings
            KHACH  GET    /api/v1/languages
            KHACH  GET    /api/v1/status
            USER   GET    /api/v1/me
            USER   PATCH  /api/v1/me {"displayName":"t"}
            USER   POST   /api/v1/me/password {}
            USER   GET    /api/v1/me/2fa
            USER   POST   /api/v1/me/2fa/bat-dau {}
            USER   POST   /api/v1/me/2fa/xac-nhan {"ma":"000000"}
            USER   DELETE /api/v1/me/2fa {"ma":"000000"}
            USER   POST   /api/v1/me/xac-minh-email
            USER   POST   /api/v1/me/xac-minh-email/xac-nhan {"ma":"000000"}
            USER   POST   /api/v1/submissions {"problemId":1,"languageCode":"cpp20","source":"int main(){}"}
            USER   GET    /api/v1/submissions
            USER   GET    /api/v1/submissions/{id}
            USER   GET    /api/v1/submissions/{id}/stream
            USER   POST   /api/v1/contests/{contestId}/register
            USER   GET    /api/v1/contests/{contestId}/standings/stream
            SETTER POST   /api/v1/problems DE
            SETTER PUT    /api/v1/problems/{problemId} DE
            SETTER DELETE /api/v1/problems/{problemId}
            SETTER GET    /api/v1/problems/{problemId}/edit
            SETTER POST   /api/v1/problems/{problemId}/publish
            SETTER POST   /api/v1/problems/{problemId}/retire
            SETTER GET    /api/v1/problems/{problemId}/testdata
            SETTER POST   /api/v1/problems/{problemId}/testdata TEP
            SETTER POST   /api/v1/contests {"slug":"mt-quyen","title":"t","format":"ICPC"}
            SETTER POST   /api/v1/contests/{contestId}/problems {"problemId":1,"label":"A","points":100}
            SETTER POST   /api/v1/contests/{contestId}/problems/new {"de":DE,"label":"A","points":100}
            SETTER DELETE /api/v1/contests/{contestId}/problems/{problemId}
            SETTER GET    /api/v1/jobs
            SETTER GET    /api/v1/jobs/{jobId}
            SETTER POST   /api/v1/jobs/{jobId}/cancel
            ADMIN  GET    /api/v1/admin/users
            ADMIN  POST   /api/v1/admin/users/{userId}/anonymize
            ADMIN  POST   /api/v1/admin/users/{userId}/role {"vaiTro":"ADMIN"}
            ADMIN  POST   /api/v1/admin/users/{userId}/active {"hoatDong":false}
            ADMIN  POST   /api/v1/admin/problems/{problemId}/rejudge
            ADMIN  POST   /api/v1/admin/submissions/{submissionId}/hide
            ADMIN  POST   /api/v1/admin/submissions/{submissionId}/unhide
            ADMIN  GET    /api/v1/admin/audit-log
            ADMIN  GET    /api/v1/admin/ops
            ADMIN  GET    /api/v1/admin/settings
            ADMIN  POST   /api/v1/admin/settings/{khoa} {"bat":false}
            ADMIN  POST   /api/v1/contests/{contestId}/reveal
            ADMIN  POST   /api/v1/contests/{contestId}/standings/rebuild
            """;

    private static final List<Cua> CAC_CUA = BANG.lines().map(dong -> {
        String[] o = dong.trim().split("\\s+", 4);
        String than = o.length < 4 ? null : "TEP".equals(o[3]) ? TEP : o[3].replace("DE", DE);
        return new Cua(Muc.valueOf(o[0]), o[1], o[2], than);
    }).toList();

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping bangDuong;

    @Test
    @DisplayName("★ BM-40 · bảng quyền dưới đây khớp TỪNG endpoint đang phục vụ — thêm một cửa mà quên khai vai trò là đỏ")
    void khong_cua_nao_chua_khai() {
        List<String> that = new ArrayList<>();
        bangDuong.getHandlerMethods().keySet().forEach(cua -> cua.getPatternValues().forEach(mau ->
                cua.getMethodsCondition().getMethods().forEach(pt -> that.add(pt + " " + mau))));

        assertThat(that).filteredOn(c -> c.contains(" /api/"))
                .containsExactlyInAnyOrderElementsOf(CAC_CUA.stream().map(Cua::ten).toList());
        assertThat(that).as("cửa ngoài /api/ chỉ có năm endpoint của worker")
                .filteredOn(c -> !c.contains(" /api/"))
                .allMatch(c -> c.contains(" /internal/judge/")).hasSize(5);
    }

    @Test
    @DisplayName("★ BM-41 · khách gọi mọi cửa cần đăng nhập → 401 auth.chua_dang_nhap, không việc nào xảy ra")
    void khach() {
        biChan(null, Muc.KHACH, 401, "auth.chua_dang_nhap");
    }

    @Test
    @DisplayName("★ BM-41 · USER gọi mọi cửa của SETTER và ADMIN → 403 auth.thieu_quyen, không việc nào xảy ra")
    void user() {
        biChan(bearerDev(), Muc.USER, 403, "auth.thieu_quyen");
    }

    @Test
    @DisplayName("★ BM-41 · SETTER gọi mọi cửa của ADMIN → 403 auth.thieu_quyen, không việc nào xảy ra")
    void setter() {
        biChan(bearer(SETTER_ID, "setter", Role.SETTER), Muc.SETTER, 403, "auth.thieu_quyen");
    }

    @Test
    @DisplayName("★ BM-42 · ADMIN chưa bật hai lớp gọi mọi cửa của ADMIN → 403 auth.can_hai_lop, không việc nào xảy ra")
    void admin_chua_hai_lop() {
        AdminHaiLop.go(jdbc);
        biChan(bearer(ADMIN_ID, "admin", Role.ADMIN), Muc.SETTER, 403, "auth.can_hai_lop");
    }

    @Test
    @DisplayName("★ BM-43 · đúng vai trò tối thiểu thì qua được cổng quyền ở MỌI cửa — để các ca bị chặn ở trên không xanh vì đường dẫn sai")
    void dung_vai_tro_thi_qua() {
        List<String> sai = new ArrayList<>();
        for (Cua cua : CAC_CUA) {
            String token = switch (cua.muc()) {
                case KHACH -> null;
                case USER -> bearerDev();
                case SETTER -> bearer(SETTER_ID, "setter", Role.SETTER);
                case ADMIN -> bearer(ADMIN_ID, "admin", Role.ADMIN);
            };
            var res = goi(cua, token, "999999");
            String ma = ma(res);
            if (ma.startsWith("auth.") || ma.equals("resource.not_found") || ma.equals("request.rejected")
                    || res.statusCode() >= 500 && !ma.equals("identity.khong_gui_duoc_thu")) {
                sai.add(cua.ten() + " → " + res.statusCode() + " " + ma);
            }
        }
        assertThat(sai).isEmpty();
    }

    private void biChan(String token, Muc vai, int trangThai, String maLoi) {
        String truoc = trangThaiHeThong();
        List<Cua> phaiChan = CAC_CUA.stream().filter(c -> c.muc().compareTo(vai) > 0).toList();
        List<String> sai = new ArrayList<>();
        for (Cua cua : phaiChan) {
            var res = goi(cua, token, "1");
            if (res.statusCode() != trangThai || !ma(res).equals(maLoi)) {
                sai.add(cua.ten() + " → " + res.statusCode() + " " + ma(res));
            }
        }
        assertThat(phaiChan).as("danh sách rỗng thì ca này không đo gì").hasSizeGreaterThan(10);
        assertThat(sai).isEmpty();
        assertThat(trangThaiHeThong()).as("bị chặn mà dữ liệu vẫn đổi là chặn sau khi đã làm").isEqualTo(truoc);
    }

    private HttpResponse<String> goi(Cua cua, String token, String id) {
        List<String> tieuDe = new ArrayList<>(List.of("Content-Type",
                TEP.equals(cua.than()) ? "multipart/form-data; boundary=x" : "application/json"));
        if (token != null) {
            tieuDe.addAll(List.of("Authorization", token));
        }
        return guiTho(cua.phuongThuc(), cua.duong(id), cua.than(), tieuDe.toArray(String[]::new));
    }

    private static final Pattern MA = Pattern.compile("\"code\":\"([^\"]+)\"");

    private static String ma(HttpResponse<String> res) {
        Matcher m = MA.matcher(res.body());
        return m.find() ? m.group(1) : "";
    }

    private String trangThaiHeThong() {
        return jdbc.sql("""
                SELECT 'user ' || id || handle || role || status || display_name || password_hash FROM users
                UNION ALL SELECT 'de ' || id || code || title || status || current_testdata_version FROM problems
                UNION ALL SELECT 'ky thi ' || id || slug FROM contests
                UNION ALL SELECT 'bai ' || id || status || (hidden_at IS NULL) FROM submissions
                UNION ALL SELECT 'viec ' || id || type || status FROM jobs
                UNION ALL SELECT 'cong tac ' || key || value FROM system_settings
                UNION ALL SELECT 'nhat ky ' || id || action FROM audit_log
                ORDER BY 1
                """).query(String.class).list().stream().collect(Collectors.joining("\n"));
    }
}
