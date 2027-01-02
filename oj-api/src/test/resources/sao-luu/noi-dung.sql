-- Mỗi bảng một dòng: số dòng và mã băm của toàn bộ nội dung. Thêm vị trí từng sequence, vì nó quyết định id kế tiếp.
SELECT c.relname || ' ' || (xpath('/row/d/text()', query_to_xml(format(
           'SELECT count(*) || '' '' || coalesce(md5(string_agg(md5(t::text), '''' ORDER BY md5(t::text))), ''-'') AS d FROM %I t',
           c.relname), false, true, '')))[1]::text
  FROM pg_class c
 WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r'
UNION ALL
SELECT sequencename || ' -> ' || coalesce(last_value::text, '-') FROM pg_sequences WHERE schemaname = 'public'
 ORDER BY 1;
