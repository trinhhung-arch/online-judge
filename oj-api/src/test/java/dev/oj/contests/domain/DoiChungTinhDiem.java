package dev.oj.contests.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

public final class DoiChungTinhDiem {

    private static final List<String> VERDICT = List.of("AC", "WA", "TLE", "MLE", "RE", "CE", "IE");
    private static final Set<String> LAN_SAI = Set.of("WA", "TLE", "MLE", "RE");

    public static final Comparator<KetQua> THU_TU = Comparator
            .comparingInt(KetQua::tongDiem).reversed()
            .thenComparingInt(KetQua::penaltyGiay)
            .thenComparing(KetQua::lanGhiDiemCuoi,
                    Comparator.nullsLast(Comparator.<Instant>naturalOrder()));

    private DoiChungTinhDiem() {
    }

    public record Bai(long id, long nguoi, long de, String verdict, int diem, int thang,
                      Instant luc) {
    }

    public record KetQua(int tongDiem, int penaltyGiay, int soBaiDat, Instant lanGhiDiemCuoi) {
    }

    public static Map<Long, KetQua> tinh(String theThuc, List<Bai> cacBai, Instant batDau,
                                         int phutPhat, Map<Long, Integer> points) {
        Map<Long, KetQua> bang = new TreeMap<>();
        for (long nguoi : cacBai.stream().map(Bai::nguoi).distinct().toList()) {
            List<Bai> cua = cacBai.stream().filter(b -> b.nguoi() == nguoi)
                    .sorted(Comparator.comparingLong(Bai::id)).toList();
            bang.put(nguoi, "ICPC".equals(theThuc)
                    ? icpc(cua, batDau, phutPhat) : ioi(cua, points));
        }
        return bang;
    }

    public static int hang(Map<Long, KetQua> bang, long nguoi) {
        KetQua toi = bang.get(nguoi);
        return 1 + (int) bang.values().stream().filter(k -> THU_TU.compare(k, toi) < 0).count();
    }

    public static List<Bai> ngauNhien(long hat, int soBai, List<Long> nguoi, List<Long> de,
                                      Instant batDau, Duration thoiLuong) {
        Random r = new Random(hat);
        List<Bai> cac = new ArrayList<>();
        long giay = 0;
        for (int i = 1; i <= soBai; i++) {
            giay = Math.min(thoiLuong.toSeconds() - 1, giay + r.nextInt(180));
            String verdict = VERDICT.get(r.nextInt(VERDICT.size()));
            int diem = switch (verdict) {
                case "AC" -> 100;
                case "CE", "IE" -> 0;
                default -> r.nextInt(4) * 25;
            };
            cac.add(new Bai(i, nguoi.get(r.nextInt(nguoi.size())), de.get(r.nextInt(de.size())),
                    verdict, diem, 100, batDau.plusSeconds(giay)));
        }
        return cac;
    }

    private static KetQua icpc(List<Bai> cua, Instant batDau, int phutPhat) {
        int dat = 0;
        long phat = 0;
        Instant cuoi = null;
        for (long de : cacDe(cua)) {
            List<Bai> cuaDe = cua.stream().filter(b -> b.de() == de).toList();
            Bai ac = cuaDe.stream().filter(b -> "AC".equals(b.verdict())).findFirst().orElse(null);
            if (ac == null) {
                continue;
            }
            long sai = cuaDe.stream().filter(b -> b.id() < ac.id())
                    .filter(b -> LAN_SAI.contains(b.verdict())).count();
            dat++;
            phat += Duration.between(batDau, ac.luc()).toSeconds() / 60 * 60 + sai * phutPhat * 60;
            cuoi = cuoi == null || ac.luc().isAfter(cuoi) ? ac.luc() : cuoi;
        }
        return new KetQua(dat, Math.toIntExact(phat), dat, cuoi);
    }

    private static KetQua ioi(List<Bai> cua, Map<Long, Integer> points) {
        int tong = 0;
        int coDiem = 0;
        Instant cuoi = null;
        for (long de : cacDe(cua)) {
            List<Bai> cuaDe = cua.stream().filter(b -> b.de() == de).toList();
            int caoNhat = cuaDe.stream().mapToInt(b -> quyDoi(b, points)).max().orElse(0);
            if (caoNhat == 0) {
                continue;
            }
            Instant luc = cuaDe.stream().filter(b -> quyDoi(b, points) == caoNhat)
                    .findFirst().orElseThrow().luc();
            tong += caoNhat;
            coDiem++;
            cuoi = cuoi == null || luc.isAfter(cuoi) ? luc : cuoi;
        }
        return new KetQua(tong, 0, coDiem, cuoi);
    }

    private static int quyDoi(Bai b, Map<Long, Integer> points) {
        return Math.toIntExact(Math.floorDiv((long) b.diem() * points.get(b.de()), b.thang()));
    }

    private static List<Long> cacDe(List<Bai> cua) {
        return cua.stream().map(Bai::de).distinct().toList();
    }
}
