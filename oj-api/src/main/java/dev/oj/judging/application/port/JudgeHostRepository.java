package dev.oj.judging.application.port;

import dev.oj.contract.HostBenchmarkDto;

import java.time.Instant;

public interface JudgeHostRepository {

    boolean recordBenchmark(HostBenchmarkDto benchmark);

    void markSeen(String hostName, Instant luc);
}
