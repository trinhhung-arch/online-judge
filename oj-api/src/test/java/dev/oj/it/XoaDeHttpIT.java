package dev.oj.it;

import dev.oj.platform.jobs.JobRunner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpMethod;
import org.springframework.util.LinkedMultiValueMap;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class XoaDeHttpIT extends SoanDeHttpIT {

    @Autowired JobRunner jobRunner;

    private int xoa(long id) {
        return gui(HttpMethod.DELETE, DE + "/" + id, chuDe(), null).getStatusCode().value();
    }

    private String soDongConLai() {
        return jdbc.sql("""
                SELECT concat_ws(' ', (SELECT count(*) FROM problems), (SELECT count(*) FROM testdata_versions),
                                 (SELECT count(*) FROM testcases), (SELECT count(*) FROM sample_testcase_contents),
                                 (SELECT count(*) FROM problem_tags))
                """).query(String.class).single();
    }

    @Test
    @DisplayName("★ XD-09 · XD-16 · xoá đề → 204, mọi dòng con đi theo, đề khác nguyên vẹn; xoá lần nữa → 404; audit còn giữ mã và tiêu đề")
    void xd09_xoa_sach() {
        String truoc = soDongConLai();
        String deKhac = dong(PROBLEM_ID);
        long id = deDaXuatBan("XD-09");
        long mau = testdata.themTestcase(id, 1, 2, true, "c".repeat(64), "d".repeat(64), 1, 1);
        testdata.themNoiDungSample(mau, "1 2", "3");
        jdbc.sql("INSERT INTO problem_tags (problem_id, tag_id) SELECT :id, id FROM tags WHERE slug = 'dp'")
                .param("id", id).update();
        assertThat(soDongConLai()).isNotEqualTo(truoc);

        assertThat(xoa(id)).isEqualTo(204);

        assertThat(soDongConLai()).isEqualTo(truoc);
        assertThat(dong(PROBLEM_ID)).isEqualTo(deKhac);
        assertThat(moSua(id)).containsEntry("code", "problem.not_found");
        assertThat(moDe("XD-09")).containsEntry("code", "problem.not_found");
        assertThat(xoa(id)).isEqualTo(404);
        assertThat(jdbc.sql("""
                SELECT detail ->> 'code' || ' ' || (detail ->> 'title') FROM audit_log
                 WHERE action = 'PROBLEM_DELETED'
                """).query(String.class).list()).containsExactly("XD-09 Diện tích hình tròn");
    }

    @Test
    @DisplayName("★ XD-10 · xoá xong thì mã đề dùng lại được; đề mới là đề trắng, không thừa hưởng bộ test hay ngày xuất bản")
    void xd10_dung_lai_ma() {
        long cu = deDaXuatBan("XD-10");
        assertThat(xoa(cu)).isEqualTo(204);

        long moi = taoDe(thanDe("xd-10"));

        assertThat(moi).isGreaterThan(cu);
        assertThat(jdbc.sql("""
                SELECT status || ' ' || current_testdata_version || ' ' || (published_at IS NULL)
                  FROM problems WHERE id = :id
                """).param("id", moi).query(String.class).single()).isEqualTo("DRAFT 0 true");
    }

    @Test
    @DisplayName("XD-11 · đề đã xuất bản mà chưa ai nộp, chưa vào kỳ thi nào → xoá được, biến khỏi danh sách")
    void xd11_da_xuat_ban_chua_ai_nop() {
        long id = deDaXuatBan("XD-11");
        assertThat(maDe(gui(HttpMethod.GET, DE, null, null).getBody())).contains("XD-11");

        assertThat(xoa(id)).isEqualTo(204);

        assertThat(maDe(gui(HttpMethod.GET, DE, null, null).getBody())).doesNotContain("XD-11");
    }

    @Test
    @DisplayName("★ XD-12 · xoá đề khi gói bộ test còn chờ nạp → job báo hỏng, không dựng lại đề hay để rơi dòng nào")
    void xd12_job_nap_con_cho() throws Exception {
        long conSong = taoDe(thanDe("XD-12-CON"));
        long biXoa = taoDe(thanDe("XD-12"));
        long jobBiXoa = napGoi(biXoa);
        long jobConSong = napGoi(conSong);
        assertThat(xoa(biXoa)).isEqualTo(204);

        assertThat(choXong(jobBiXoa)).isEqualTo("FAILED");
        assertThat(choXong(jobConSong)).as("cùng gói ấy, đề còn sống thì nạp được").isEqualTo("DONE");

        assertThat(jdbc.sql("SELECT DISTINCT problem_id FROM testdata_versions WHERE problem_id > 1")
                .query(Long.class).list()).containsExactly(conSong);
        assertThat(moSua(biXoa)).containsEntry("code", "problem.not_found");
    }

    private long napGoi(long id) throws IOException {
        var tep = new LinkedMultiValueMap<String, Object>();
        tep.add("file", new ByteArrayResource(goiHopLe()) {
            @Override
            public String getFilename() {
                return "goi.zip";
            }
        });
        var nhan = gui(HttpMethod.POST, DE + "/" + id + "/testdata", chuDe(), tep);
        assertThat(nhan.getStatusCode().value()).isEqualTo(202);
        return ((Number) nhan.getBody().get("jobId")).longValue();
    }

    private static byte[] goiHopLe() throws IOException {
        var ra = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(ra)) {
            for (var muc : Map.of("problem.yaml", "samples: []\n", "tests/01.in", "1\n", "tests/01.out", "1\n")
                    .entrySet()) {
                zip.putNextEntry(new ZipEntry(muc.getKey()));
                zip.write(muc.getValue().getBytes());
                zip.closeEntry();
            }
        }
        return ra.toByteArray();
    }

    private String choXong(long jobId) throws InterruptedException {
        batNhipNen(jobRunner);
        String trangThai = null;
        for (int lan = 0; lan < 150; lan++) {
            trangThai = jdbc.sql("SELECT status FROM jobs WHERE id = :id").param("id", jobId)
                    .query(String.class).single();
            if (List.of("DONE", "FAILED", "CANCELLED").contains(trangThai)) {
                break;
            }
            Thread.sleep(100);
        }
        return trangThai;
    }

    @Test
    @DisplayName("★ XD-15 · hai người cùng bấm xoá một đề → một người 204, một người 404, audit có đúng một dòng xoá")
    void xd15_xoa_cung_luc() {
        for (int lan = 0; lan < 5; lan++) {
            long id = taoDe(thanDe("XD-15"));
            var mot = CompletableFuture.supplyAsync(() -> xoa(id));
            var hai = CompletableFuture.supplyAsync(() -> xoa(id));

            assertThat(List.of(mot.join(), hai.join())).containsExactlyInAnyOrder(204, 404);
        }
        assertThat(audit()).filteredOn(dong -> dong.startsWith("PROBLEM_DELETED")).hasSize(5);
    }
}
