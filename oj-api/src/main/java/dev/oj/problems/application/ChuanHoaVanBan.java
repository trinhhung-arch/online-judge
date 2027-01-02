package dev.oj.problems.application;

import dev.oj.problems.domain.ProblemsException;

import java.util.Arrays;

/**
 * Đưa tệp test soạn trên Windows về kiểu Linux: bỏ BOM ở đầu tệp, bỏ {@code \r} ở cuối dòng. Bài nộp
 * đọc và in {@code \n}, nên để nguyên thì checker {@code exact} chấm WA cả bài đúng.
 */
final class ChuanHoaVanBan {

    private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    /**
     * Sửa ngay trên mảng nhận vào, vì một tệp test có thể tới 64MB. Không có gì để đổi thì trả lại
     * chính mảng ấy. {@code \r} nằm giữa dòng là dữ liệu của đề, giữ nguyên.
     */
    static byte[] kieuLinux(String tenTep, byte[] tep) {
        int ghi = 0;
        for (int doc = coBom(tep) ? BOM.length : 0; doc < tep.length; doc++) {
            byte b = tep[doc];
            if (b == 0) {
                throw ProblemsException.khongHopLe("problem.test_khong_phai_utf8",
                        "Tệp " + tenTep + " không phải văn bản UTF-8 (có byte 0). Lệnh '>' của Windows "
                                + "PowerShell ghi ra UTF-16. Lưu lại tệp bằng UTF-8 rồi nạp lại gói.");
            }
            if (b == '\n') {
                ghi = boCr(tep, ghi);
            }
            tep[ghi++] = b;
        }
        ghi = boCr(tep, ghi);
        return ghi == tep.length ? tep : Arrays.copyOf(tep, ghi);
    }

    private static boolean coBom(byte[] tep) {
        return tep.length >= BOM.length && Arrays.equals(tep, 0, BOM.length, BOM, 0, BOM.length);
    }

    private static int boCr(byte[] tep, int dai) {
        while (dai > 0 && tep[dai - 1] == '\r') {
            dai--;
        }
        return dai;
    }

    private ChuanHoaVanBan() {
    }
}
