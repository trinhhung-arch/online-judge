package dev.oj.platform.config;

import dev.oj.OjApiApplication;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NhatKyProdTest {

    private static final String DONG_THUONG = "dong-thuong-cua-mot-request";

    @TempDir
    Path thuMuc;

    @Test
    @DisplayName("★ prod: nhật ký vào tệp xoay vòng có trần; stdout chỉ còn dòng khởi động mà khoi-dong-api.sh chờ")
    void prod_ghi_tep_xoay_vong_co_tran() throws Exception {
        Path tep = thuMuc.resolve("nhat-ky").resolve("api.log");
        Files.createDirectory(tep.getParent());
        Files.writeString(tep, "dong-cu\n".repeat(10_000));
        Path banCu = tep.resolveSibling("api.log." + LocalDate.now().minusDays(2) + ".0.gz");
        Files.write(banCu, new byte[200_000]);

        String stdout = chayOProd("--logging.file.name=" + tep,
                "--logging.logback.rollingpolicy.max-file-size=50KB",
                "--logging.logback.rollingpolicy.total-size-cap=100KB");

        assertThat(stdout).contains(" : Starting OjApiApplication ", " : Started OjApiApplication in ")
                .doesNotContain(DONG_THUONG);
        assertThat(Files.readString(tep)).contains(" : Starting OjApiApplication ", DONG_THUONG)
                .doesNotContain("dong-cu");
        try (var cacTep = Files.list(tep.getParent())) {
            assertThat(cacTep).as("tệp đầy đã nén thành một bản, bản cũ vượt tổng dung lượng đã xoá")
                    .hasSize(2).contains(tep).doesNotContain(banCu);
        }
    }

    private static String chayOProd(String... thamSo) throws Exception {
        List<String> lenh = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("java.class.path"),
                UngDungRong.class.getName(), "--spring.profiles.active=prod"));
        lenh.addAll(List.of(thamSo));
        Process p = new ProcessBuilder(lenh).redirectErrorStream(true).start();
        String ra = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(p.waitFor()).as(ra).isZero();
        return ra;
    }

    static class UngDungRong {

        public static void main(String[] args) {
            new SpringApplicationBuilder(UngDungRong.class).main(OjApiApplication.class)
                    .web(WebApplicationType.NONE).run(args);
            LoggerFactory.getLogger(NhatKyProdTest.class).info(DONG_THUONG);
        }
    }
}
