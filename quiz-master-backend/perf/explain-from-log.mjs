// Phase 14d helper: runs EXPLAIN (ANALYZE, BUFFERS) for every distinct SELECT an app log shows (JdbcTemplate and Hibernate), against the perf schema.
// Start the app with these logging switches, use the app (for example node perf/endpoint-timing.mjs), then:
//   LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_JDBC_CORE=TRACE LOGGING_LEVEL_ORG_HIBERNATE_SQL=DEBUG LOGGING_LEVEL_ORG_HIBERNATE_ORM_JDBC_BIND=TRACE
//   node perf/explain-from-log.mjs app.log out.txt     (needs PGPASSWORD, DB_USERNAME in the environment and psql on the path or PSQL set)
import fs from 'node:fs';
import { spawnSync } from 'node:child_process';

const [logFile, outFile] = process.argv.slice(2);
const PSQL = process.env.PSQL || 'C:/Program Files/PostgreSQL/18/bin/psql.exe';
const lines = fs.readFileSync(logFile, 'utf8').split(/\r?\n/);
const byThread = new Map();
const statements = []; // {sql, params[]}

const head = /^\S+\s+(?:DEBUG|TRACE)\s+\d+ --- \[[^\]]*\]\s+\[([^\]]+)\]\s+(\S+)\s*:\s(.*)$/;
for (const line of lines) {
  const m = head.exec(line);
  if (!m) continue;
  const [, thread, logger, msg] = m;
  let sm = /^Executing prepared SQL statement \[(.*)\]$/.exec(msg);
  if (sm) { const s = { sql: sm[1], params: [] }; byThread.set(thread, s); statements.push(s); continue; }
  if (logger === 'org.hibernate.SQL') { const s = { sql: msg, params: [] }; byThread.set(thread, s); statements.push(s); continue; }
  const cur = byThread.get(thread);
  if (!cur) continue;
  let pm = /Setting SQL statement parameter value: column index (\d+), parameter value \[(.*)\], value class \[(.*)\], SQL type/.exec(msg);
  if (pm) { cur.params[Number(pm[1]) - 1] = { v: pm[2], cls: pm[3] }; continue; }
  pm = /^binding parameter \((\d+):(\w+)\) <- \[(.*)\]$/.exec(msg);
  if (pm) cur.params[Number(pm[1]) - 1] = { v: pm[3], cls: pm[2], hib: true };
}

function literal(p) {
  if (!p) return 'NULL';
  if (p.v === 'null') return 'NULL';
  const numeric = /Long|Integer|Short|BigDecimal|Double|Float|BIGINT|INTEGER|SMALLINT|NUMERIC|DECIMAL|DOUBLE|FLOAT/.test(p.cls);
  if (numeric) return p.v;
  if (/Boolean|BOOLEAN/.test(p.cls)) return p.v;
  if (/Timestamp/.test(p.cls) && !p.hib) return `'${p.v.replace('.0', '')}+05:30'::timestamptz`;
  return `'${p.v.replace(/'/g, "''")}'`;
}

const seen = new Map();
for (const s of statements) {
  if (!/^\s*(select|with)\b/i.test(s.sql)) continue;
  const key = s.sql.replace(/\s+/g, ' ');
  if (!seen.has(key)) seen.set(key, s);
}

const out = [];
let n = 0;
for (const [key, s] of seen) {
  let i = 0;
  const sql = key.replace(/\?/g, () => literal(s.params[i++]));
  const script = `BEGIN;\nEXPLAIN (ANALYZE, BUFFERS) ${sql};\nROLLBACK;\n`;
  const r = spawnSync(PSQL, ['-h', 'localhost', '-U', process.env.DB_USERNAME, '-d', 'quizmaster', '-X', '-q', '-A', '-t'],
    { input: script, encoding: 'utf8', env: { ...process.env, PGOPTIONS: '-c search_path=perf' }, maxBuffer: 64 * 1024 * 1024 });
  const text = (r.stdout || '') + (r.stderr || '');
  const m = /Execution Time: ([\d.]+) ms/.exec(text);
  const time = m ? Number(m[1]) : -1;
  const seq = [...text.matchAll(/Seq Scan on (\w+)/g)].map((x) => x[1]);
  out.push({ n: ++n, time, seq, sql, text });
}
out.sort((a, b) => b.time - a.time);
let report = `distinct SELECTs: ${out.length}\n\n`;
for (const o of out) report += `### ${o.time} ms  seq scans: ${o.seq.join(',') || '-'}\n${o.sql}\n${o.text}\n`;
fs.writeFileSync(outFile, report);
console.log(`distinct SELECTs: ${out.length}`);
for (const o of out.slice(0, 40)) console.log(`${String(o.time).padStart(9)} ms  seq: ${(o.seq.join(',') || '-').padEnd(24)} ${o.sql.slice(0, 110)}`);
