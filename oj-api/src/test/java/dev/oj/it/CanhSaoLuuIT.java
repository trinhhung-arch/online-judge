package dev.oj.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CanhSaoLuuIT {

    private static final List<String> BON_PHEP_KIEM =
            List.of("kiem-wal", "sao-luu-db", "sao-luu-goc", "sao-luu-testdata");

    @Test
    @DisplayName("★ chỉ gửi nhịp khi cả bốn phép kiểm đạt, và báo hỏng khi nhịp không tới")
    void chi_gui_nhip_khi_ca_bon_phep_kiem_dat() throws IOException, InterruptedException {
        try (GenericContainer<?> may = new GenericContainer<>("postgres:16-alpine")
                .withCommand("sleep", "infinity")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../scripts/canh-sao-luu.sh", 0755), "/kiem/canh-sao-luu.sh")
                .withCopyToContainer(Transferable.of("#!/bin/sh\necho x >> /tmp/nhip\necho \"$TRA_LOI\"\n", 0755),
                        "/usr/local/bin/curl")) {
            for (String kiem : BON_PHEP_KIEM) {
                may.withCopyToContainer(
                        Transferable.of("#!/bin/sh\n[ \"$HONG\" != " + kiem + " ]\n", 0755), "/kiem/" + kiem + ".sh");
            }
            may.start();

            for (String kiem : BON_PHEP_KIEM) {
                assertThat(chay(may, "HONG=" + kiem + " TRA_LOI=OK /kiem/canh-sao-luu.sh").getExitCode())
                        .as("%s hỏng", kiem).isNotZero();
            }
            assertThat(chay(may, "test -e /tmp/nhip").getExitCode()).as("có phép hỏng mà vẫn gửi nhịp").isNotZero();

            assertThat(chay(may, "TRA_LOI=OK /kiem/canh-sao-luu.sh").getExitCode()).as("cả bốn đạt").isZero();
            assertThat(chay(may, "wc -l < /tmp/nhip").getStdout().trim()).as("số nhịp đã gửi").isEqualTo("1");
            assertThat(chay(may, "TRA_LOI='OK (not found)' /kiem/canh-sao-luu.sh").getExitCode())
                    .as("healthchecks.io trả 200 cả khi URL sai").isNotZero();
        }
    }

    private static ExecResult chay(GenericContainer<?> may, String lenh)
            throws IOException, InterruptedException {
        return may.execInContainer("sh", "-c", lenh);
    }
}
