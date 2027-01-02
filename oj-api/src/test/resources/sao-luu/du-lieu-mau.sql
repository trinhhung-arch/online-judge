-- Dữ liệu mẫu phủ mọi bảng. Bảng rỗng thì so nội dung trước và sau khôi phục không chứng minh được gì.

INSERT INTO users (handle, email, display_name, password_hash)
SELECT format('thi-sinh-%s', g), format('ts%s@oj.test', g), format(E'Thí sinh "%s" \\ ''Ầ ơ''\t|', g), repeat('x', 60)
  FROM generate_series(1, 200) g;
INSERT INTO users (handle, display_name, status) VALUES ('da-xoa', '[đã xoá]', 'ANONYMIZED');

INSERT INTO user_two_factor (user_id, secret_enc, enabled, last_step, confirmed_at)
VALUES (3, 'ban-ma-mau', TRUE, 58912345, now());
INSERT INTO user_scratch_code (user_id, code_hash) SELECT 3, md5(g::text) FROM generate_series(1, 8) g;
INSERT INTO email_verifications (user_id, code_sha256, expires_at)
VALUES (1, encode(sha256('ma'::bytea), 'hex'), now() + interval '1 hour');
INSERT INTO refresh_tokens (user_id, token_sha256, expires_at, user_agent, client_ip)
SELECT g, encode(sha256(g::text::bytea), 'hex'), now() + interval '7 days', 'Firefox', '10.0.0.1'
  FROM generate_series(1, 50) g;
UPDATE refresh_tokens SET revoked_at = now(), revoked_reason = 'ROTATED', replaced_by_id = 2 WHERE id = 1;
INSERT INTO login_attempts (handle_tried, client_ip, succeeded) VALUES ('dev', '2001:db8::1', FALSE);
INSERT INTO login_lockouts (client_ip, locked_until, reason) VALUES ('10.0.0.9', now() + interval '5 min', 'thử');

INSERT INTO host_benchmarks (host_id, host_factor, drift_pct, note) SELECT id, 1.037, -2.15, 'mẫu' FROM judge_hosts;
UPDATE judge_hosts SET last_seen_at = now(), host_factor = 1.037 WHERE is_reference;
INSERT INTO system_settings (key, value) VALUES ('mau', '{"bat": true, "so": 1.50}') ON CONFLICT (key) DO NOTHING;
INSERT INTO queue_metrics (sampled_at, queued_count, judging_count, oldest_wait_ms, live_workers, est_wait_ms)
VALUES (now(), 1, 1, 1200, 1, 900);

INSERT INTO problems (code, title, statement_md, statement_hash, time_limit_ms, memory_limit_kb, checker_type,
                      checker_epsilon, scoring_mode, feedback_level, status, owner_id, published_at,
                      current_testdata_version)
VALUES ('CHIA-DEU', 'Chia đều', E'Dòng 1\n\tDòng 2: \\ "nháy" \\.\n', repeat('b', 64), 2000, 262144, 'float',
        0.000001, 'SUBTASK', 'NONE', 'PUBLISHED', 2, now(), 1),
       ('DE-NHAP', 'Đề nháp', 'Chưa xong', repeat('c', 64), 1000, 65536, 'token',
        NULL, 'ALL_OR_NOTHING', 'TEST_INDEX', 'DRAFT', 2, NULL, 0);
INSERT INTO testdata_versions (problem_id, version, manifest_sha256, test_count, total_bytes, created_by, note)
VALUES (2, 1, repeat('d', 64), 40, 4000, 2, 'bản đầu');
INSERT INTO testcases (problem_id, testdata_version, ordinal, input_sha256, output_sha256, input_bytes, output_bytes)
SELECT 2, 1, g, encode(sha256(format('vao %s', g)::bytea), 'hex'), encode(sha256(format('ra %s', g)::bytea), 'hex'), 50, 50
  FROM generate_series(1, 40) g;
INSERT INTO subtasks (problem_id, testdata_version, ordinal, points, scoring)
VALUES (2, 1, 1, 40, 'MIN'), (2, 1, 2, 60, 'SUM');
INSERT INTO subtask_dependencies (subtask_id, depends_on_subtask_id)
SELECT b.id, a.id FROM subtasks a JOIN subtasks b ON b.ordinal = 2 WHERE a.ordinal = 1;
INSERT INTO problem_tags (problem_id, tag_id) SELECT 2, id FROM tags WHERE slug IN ('dp', 'math');
INSERT INTO rendered_statements (statement_hash, renderer_version, html) VALUES (repeat('b', 64), 'v1', '<p>Chia đều</p>');

INSERT INTO contests (slug, title, format, starts_at, ends_at, freeze_at, created_by)
VALUES ('dang-thi', 'Đang thi', 'ICPC', now() - interval '2 hours', now() + interval '1 hour', now() - interval '5 min', 3);
INSERT INTO contest_problems (contest_id, problem_id, label, points) VALUES (1, 1, 'A', 100), (1, 2, 'B', 200);
INSERT INTO contest_registrations (contest_id, user_id) SELECT 1, g FROM generate_series(4, 103) g;

INSERT INTO source_blobs (sha256, content, byte_size)
SELECT encode(sha256(convert_to(nguon, 'UTF8')), 'hex'), nguon, octet_length(nguon)
  FROM (SELECT format(E'// bài %s\nint main() { return %s; }\n// %s\\n', g, g, repeat(md5(g::text), 6)) AS nguon
          FROM generate_series(1, 3000) g) s;
INSERT INTO submissions (user_id, problem_id, contest_id, language_id, source_sha256, source_bytes, created_at, status,
                         attempt, testdata_version, verdict, score, max_score, failed_test_ordinal, time_ms, memory_kb,
                         judged_at)
SELECT 4 + (s.n % 100), 1 + (s.n % 2), CASE WHEN s.n % 3 = 0 THEN 1 END, 1, s.sha256, s.byte_size,
       now() - (3001 - s.n) * interval '2 seconds', 'DONE', 1, 1, CASE WHEN s.n % 4 = 0 THEN 'WA' ELSE 'AC' END,
       CASE WHEN s.n % 4 = 0 THEN 0 ELSE 100 END, 100, CASE WHEN s.n % 4 = 0 THEN 2 END, 15, 3400,
       now() - (3000 - s.n) * interval '2 seconds'
  FROM (SELECT row_number() OVER (ORDER BY sha256) AS n, sha256, byte_size FROM source_blobs) s ORDER BY s.n;
INSERT INTO judge_runs (submission_id, attempt, host_id, host_factor, language_id, testdata_version, verdict, score,
                        max_score, tests_run, time_ms, memory_kb, compile_log)
SELECT id, 1, 1, 1.037, 1, 1, verdict, score, max_score, 3, 15, 3400, CASE WHEN id % 50 = 0 THEN 'cảnh báo: \x' END
  FROM submissions;
INSERT INTO judge_run_subtasks (submission_id, attempt, subtask_ordinal, verdict, score, max_score)
SELECT id, 1, 1, 'AC', 40, 40 FROM submissions WHERE problem_id = 2;
UPDATE submissions SET hidden_at = now(), hidden_by = 3 WHERE id = 7;

-- Một bài đang chờ và một bài đang chấm dở lúc sao lưu.
WITH bai AS (
    INSERT INTO submissions (user_id, problem_id, language_id, source_sha256, source_bytes, status, attempt)
    SELECT 1, 1, 1, sha256, byte_size, trang_thai, luot
      FROM (SELECT sha256, byte_size FROM source_blobs LIMIT 1) b, (VALUES ('QUEUED', 0), ('JUDGING', 1)) v(trang_thai, luot)
    RETURNING id, status, attempt)
INSERT INTO judge_queue (submission_id, attempt, claimed_at, claimed_by_host, lease_until)
SELECT id, attempt, CASE status WHEN 'JUDGING' THEN now() END, CASE status WHEN 'JUDGING' THEN 1 END,
       CASE status WHEN 'JUDGING' THEN now() + interval '120 seconds' END
  FROM bai;

INSERT INTO contest_standings (contest_id, user_id, total_score, penalty_seconds, solved_count, last_scoring_at)
SELECT 1, g, g * 10, g * 60, 1, now() FROM generate_series(4, 103) g;
INSERT INTO contest_problem_standings (contest_id, user_id, problem_id, best_score, attempts_before_score, first_solved_at)
SELECT 1, g, 1, 100, g % 5, now() FROM generate_series(4, 103) g;
INSERT INTO contest_standings_frozen (contest_id, user_id, total_score, penalty_seconds, solved_count)
SELECT 1, g, g, g, 0 FROM generate_series(4, 103) g;
INSERT INTO contest_problem_standings_frozen (contest_id, user_id, problem_id, best_score, attempts_before_score,
                                              pending_after_freeze)
SELECT 1, g, 1, 0, 1, 2 FROM generate_series(4, 103) g;
INSERT INTO standings_drift_checks (contest_id, rows_checked, rows_mismatched, detail) VALUES (1, 100, 0, '[]');

INSERT INTO jobs (type, status, params, total_items, done_items, created_by, started_at, finished_at)
VALUES ('REJUDGE', 'DONE', '{"problemId": 1}', 10, 10, 3, now(), now());
INSERT INTO job_events (job_id, message, detail) VALUES (1, 'xong', '{"so": 10}');
INSERT INTO audit_log (actor_id, actor_role, action, entity_type, entity_id, detail, client_ip, occurred_at)
SELECT 3, 'ADMIN', 'MAU', 'submission', g, jsonb_build_object('g', g), '10.0.0.1',
       CASE WHEN g % 2 = 0 THEN now() ELSE now() - interval '400 days' END
  FROM generate_series(1, 100) g;
