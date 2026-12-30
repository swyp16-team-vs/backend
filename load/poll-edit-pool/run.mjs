// 앱, 가짜 OpenAI, k6를 띄워 시나리오를 반복 측정한다. 로컬 전용이다.
// plan 항목은 종류:동시 수정 수:관찰 초다. same은 같은 사연, distinct는 작성자까지 서로 다른 사연이다.
//   node run.mjs --out <결과 폴더> --plan same:1:60,same:5:60,same:10:120,distinct:10:120 --repeat 3 [--pool 20] [--ai-delay 3000]
// 전용 MySQL 컨테이너와 빌드된 bootJar가 필요하다.
//   docker run -d --name vs-load-120 -e MYSQL_DATABASE=vs -e MYSQL_USER=vs -e MYSQL_PASSWORD=vs -e MYSQL_ROOT_PASSWORD=root -p 127.0.0.1:33120:3306 mysql:8.4
import { spawn, execFileSync } from 'node:child_process';
import { createHash, createHmac, randomBytes } from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseArgs } from 'node:util';
import { startFakeOpenAi } from './fake-openai.mjs';

const here = path.dirname(fileURLToPath(import.meta.url));
const { values: args } = parseArgs({
  options: {
    out: { type: 'string' },
    plan: { type: 'string', default: 'same:1:60,same:5:60,same:10:120,distinct:10:120' },
    repeat: { type: 'string', default: '3' },
    pool: { type: 'string' },
    'ai-delay': { type: 'string', default: '3000' },
    jar: { type: 'string', default: path.join(here, '../../build/libs/vs-0.0.1-SNAPSHOT.jar') },
  },
});
if (!args.out) throw new Error('--out is required');
const out = path.resolve(args.out);
fs.mkdirSync(out, { recursive: true });

const CONTAINER = 'vs-load-120';
const DB_PORT = 33120;
const APP_PORT = 18120;
const ADMIN_PORT = 18121;
const AI_PORT = 18122;
const AI_DELAY_MS = Number(args['ai-delay']);
const BASELINE_SECONDS = 15;
const app = `http://127.0.0.1:${APP_PORT}`;
const jwtSecret = randomBytes(32);
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const sha256 = (value) => createHash('sha256').update(value).digest('hex');

function sql(statement) {
  return execFileSync(
    'docker',
    ['exec', '-i', CONTAINER, 'mysql', '-uroot', '-proot', '--default-character-set=utf8mb4', '-N', '-B', 'vs'],
    { input: statement, encoding: 'utf8', stdio: ['pipe', 'pipe', 'pipe'] }
  ).trim();
}

function token(memberId, deviceId) {
  const encode = (value) => Buffer.from(JSON.stringify(value)).toString('base64url');
  const now = Math.floor(Date.now() / 1000);
  const unsigned = `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode({
    iss: 'load-test',
    sub: String(memberId),
    device_id: String(deviceId),
    iat: now,
    exp: now + 3600,
  })}`;
  return `${unsigned}.${createHmac('sha256', jwtSecret).update(unsigned).digest('base64url')}`;
}

function startApp() {
  // 저장소의 .env를 읽지 않도록 빈 폴더에서 실행하고, 외부 연동 값은 모두 가짜로 채운다.
  const cwd = fs.mkdtempSync(path.join(os.tmpdir(), 'vs-load-'));
  const settings = {
    'server.port': APP_PORT,
    'management.server.port': ADMIN_PORT,
    'management.endpoints.web.exposure.include': 'health,metrics',
    'spring.datasource.url': `jdbc:mysql://127.0.0.1:${DB_PORT}/vs`,
    'spring.datasource.username': 'vs',
    'spring.datasource.password': 'vs',
    'openai.base-url': `http://127.0.0.1:${AI_PORT}`,
    'openai.api-key': 'fake',
    'openai.model': 'fake-model',
    'vs.alert.slack-webhook-url': '',
    'vs.rate-limit.enabled': 'false',
    'auth.frontend-origin': 'http://localhost:3000',
    'auth.agreements.minimum-age': '1',
    'auth.agreements.terms': '1',
    'auth.agreements.privacy': '1',
    'auth.jwt.issuer': 'load-test',
    'auth.kakao.client-id': 'fake',
    'auth.kakao.client-secret': 'fake',
    'auth.kakao.redirect-uri': 'http://localhost:3000/callback',
    'auth.kakao.app-id': '1',
    'auth.kakao.primary-admin-key': 'fake',
    'auth.kakao.withdrawal-digest-secret': randomBytes(32).toString('base64'),
    ...(args.pool ? { 'spring.datasource.hikari.maximum-pool-size': args.pool } : {}),
  };
  const env = { ...process.env, JWT_SECRET: jwtSecret.toString('base64'), JWT_ISSUER: 'load-test' };
  const log = fs.openSync(path.join(out, 'app.log'), 'w');
  return spawn(
    'java',
    ['-jar', path.resolve(args.jar), ...Object.entries(settings).map(([key, value]) => `--${key}=${value}`)],
    { cwd, env, stdio: ['ignore', log, log] }
  );
}

async function metric(name) {
  const response = await fetch(`http://127.0.0.1:${ADMIN_PORT}/actuator/metrics/${name}`);
  if (!response.ok) throw new Error(`metric ${name}: HTTP ${response.status}`);
  return (await response.json()).measurements[0].value;
}

async function pool() {
  const [active, pending, timeout, max] = await Promise.all(
    ['active', 'pending', 'timeout', 'max'].map((name) => metric(`hikaricp.connections.${name}`))
  );
  return { t: Date.now(), active, pending, timeout, max };
}

async function waitUntil(check, seconds, what) {
  for (let i = 0; i < seconds; i++) {
    if (await check().catch(() => false)) return;
    await sleep(1000);
  }
  throw new Error(`timed out waiting for ${what}`);
}

let sequence = Date.now();
function insertAuthor() {
  const key = `load-${sequence++}`;
  const visitor = `visitor-${key}`;
  const [memberId, deviceId] = sql(`
    INSERT INTO device (visitor_cookie_digest) VALUES (UNHEX('${sha256(visitor)}'));
    SET @device = LAST_INSERT_ID();
    INSERT INTO member (kakao_subject, nickname, device_id, level_id)
      SELECT '${key}', '${key}', @device, id FROM level WHERE level_number = 1;
    SELECT LAST_INSERT_ID(), @device;`).split('\t');
  return { memberId, deviceId, visitor, token: token(memberId, deviceId) };
}

function insertPoll(author) {
  const slug = `load-${sequence++}`;
  sql(`
    INSERT INTO poll (author_id, author_device_id, slug, title, category, judge_type, option_a, option_b, body,
                      visibility, created_at, expires_at)
      VALUES (${author.memberId}, ${author.deviceId}, '${slug}', '측정용 사연', 'DAILY', 'BINARY', '선택지 A',
              '선택지 B', '측정용 본문', 'PUBLIC', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6) + INTERVAL 3 DAY);
    SET @poll = LAST_INSERT_ID();
    INSERT INTO reason_option (public_id, poll_id, side, body, display_order)
      VALUES ('${randomBytes(11).toString('hex')}', @poll, 'A', '기타', 1),
             ('${randomBytes(11).toString('hex')}', @poll, 'B', '기타', 1);
    INSERT INTO ai_verdict (poll_id, poll_revision, status, requested_at, decision_value, body, model,
                            prompt_version, generated_at)
      VALUES (@poll, 1, 'READY', UTC_TIMESTAMP(6), 10, '측정용 판결', 'fake-model', 'seed', UTC_TIMESTAMP(6));`);
  return slug;
}

async function prepare(kind, count) {
  sql('DELETE FROM ai_call; DELETE FROM review;');
  const authors = Array.from({ length: kind === 'distinct' ? count : 1 }, insertAuthor);
  // 하루 첫 인증 요청의 출석 기록이 측정에 섞이지 않게 미리 출석시킨다.
  for (const author of authors) {
    const response = await fetch(`${app}/api/v1/polls`, {
      headers: { Authorization: `Bearer ${author.token}`, Cookie: `visitor_id=${author.visitor}` },
    });
    if (response.status !== 200) throw new Error(`author check failed: HTTP ${response.status}`);
  }
  const targets = authors.map((author) => ({ slug: insertPoll(author), token: author.token }));
  return {
    visitor: authors[0].visitor,
    targets: kind === 'distinct' ? targets : Array.from({ length: count }, () => targets[0]),
  };
}

const quantile = (values, q) => {
  const sorted = [...values].sort((a, b) => a - b);
  return sorted.length ? sorted[Math.max(0, Math.ceil(sorted.length * q) - 1)] : null;
};
const feedStats = (requests) => ({
  count: requests.length,
  failed: requests.filter((r) => r.status !== 200).length,
  p95Ms: Math.round(quantile(requests.map((r) => r.ms), 0.95)),
  maxMs: Math.round(Math.max(...requests.map((r) => r.ms))),
});

function readRequests(file) {
  return fs
    .readFileSync(file, 'utf8')
    .split('\n')
    .filter((line) => line.includes('"metric":"http_req_duration"') && line.includes('"type":"Point"'))
    .map((line) => JSON.parse(line).data)
    .map(({ time, value, tags }) => ({
      name: tags.name,
      status: Number(tags.status),
      ms: value,
      start: Date.parse(time) - value,
      end: Date.parse(time),
    }));
}

function summarize({ run, requests, samples, received, exitCode }) {
  const feed = requests.filter((r) => r.name === 'feed');
  const edits = requests.filter((r) => r.name === 'edit').sort((a, b) => a.end - b.end);
  const burst = Math.min(...edits.map((r) => r.start));
  const seconds = (t) => Math.round((t - burst) / 100) / 10;
  const after = samples.filter((s) => s.t >= burst - 1000);
  const waiting = after.filter((s) => s.pending > 0);
  // 회복 시점: 마지막 연결 대기, 마지막으로 500ms를 넘거나 실패한 피드 응답 중 늦은 쪽
  const slow = feed.filter((r) => r.end >= burst && (r.ms > 500 || r.status !== 200));
  const marks = [...waiting.map((s) => s.t), ...slow.map((r) => r.end)];
  const rows = (query) =>
    Object.fromEntries(sql(query).split('\n').filter(Boolean).map((line) => line.split('\t')));
  return {
    run,
    k6ExitCode: exitCode,
    feedBefore: feedStats(feed.filter((r) => r.start < burst)),
    feedFirst60s: feedStats(feed.filter((r) => r.start >= burst && r.start < burst + 60_000)),
    feedAfterAll: feedStats(feed.filter((r) => r.start >= burst)),
    edits: edits.map((r) => ({ status: r.status, ms: Math.round(r.ms), endAtSec: seconds(r.end) })),
    editOk: edits.filter((r) => r.status === 200).length,
    editFailed: edits.filter((r) => r.status !== 200).length,
    pool: {
      max: samples[0].max,
      maxActive: Math.max(...after.map((s) => s.active)),
      maxPending: Math.max(...after.map((s) => s.pending)),
      timeouts: samples.at(-1).timeout - samples[0].timeout,
      pendingSeconds: waiting.length,
    },
    recoveredAtSec: marks.length ? seconds(Math.max(...marks)) : 0,
    aiCalls: rows('SELECT status, COUNT(*) FROM ai_call GROUP BY status'),
    reviews: Number(sql('SELECT COUNT(*) FROM review')),
    fakeAiReceived: received,
  };
}

async function measure({ kind, count, observeSeconds, repeat }, java, ai) {
  const run = `${kind}-${count}-r${repeat}`;
  await waitUntil(async () => {
    const now = await pool();
    return now.active === 0 && now.pending === 0;
  }, 120, 'idle pool');
  const { visitor, targets } = await prepare(kind, count);
  for (const key of Object.keys(ai.received)) delete ai.received[key];

  const raw = path.join(out, `${run}.k6.json`);
  const k6 = spawn('k6', ['run', '--quiet', '--out', `json=${raw}`, path.join(here, 'poll-edit-pool.k6.js')], {
    env: {
      ...process.env,
      BASE_URL: app,
      TARGETS: JSON.stringify(targets),
      VISITOR_ID: visitor,
      BASELINE_SECONDS: String(BASELINE_SECONDS),
      OBSERVE_SECONDS: String(observeSeconds),
      K6_NO_USAGE_REPORT: 'true',
    },
    stdio: ['ignore', fs.openSync(path.join(out, `${run}.k6.log`), 'w'), 'inherit'],
  });
  const exited = new Promise((resolve) => k6.on('exit', resolve));

  const samples = [];
  const sampler = setInterval(() => pool().then((s) => samples.push(s), () => {}), 1000);
  const dumps = [10, 40].map((second) =>
    setTimeout(() => {
      const dump = execFileSync('jcmd', [String(java.pid), 'Thread.print'], { maxBuffer: 1 << 28 });
      fs.writeFileSync(path.join(out, `${run}.threads-${second}s.txt`), dump);
    }, (BASELINE_SECONDS + second) * 1000)
  );
  const exitCode = await exited;
  clearInterval(sampler);
  dumps.forEach(clearTimeout);

  const summary = summarize({ run, requests: readRequests(raw), samples, received: { ...ai.received }, exitCode });
  fs.writeFileSync(path.join(out, `${run}.pool.json`), JSON.stringify(samples));
  fs.writeFileSync(path.join(out, `${run}.summary.json`), JSON.stringify(summary, null, 2));
  console.log(JSON.stringify(summary));
}

const ai = await startFakeOpenAi(AI_PORT, AI_DELAY_MS);
const java = startApp();
try {
  await waitUntil(async () => (await fetch(`http://127.0.0.1:${ADMIN_PORT}/actuator/health`)).ok, 120, 'app');
  const reader = insertAuthor();
  for (let i = 0; i < 30; i++) insertPoll(reader);
  // JIT과 연결 생성 비용이 첫 회차에 섞이지 않게 예열한다.
  for (let i = 0; i < 300; i++) {
    await (await fetch(`${app}/api/v1/polls`, { headers: { Cookie: `visitor_id=${reader.visitor}` } })).text();
  }
  for (let repeat = 1; repeat <= Number(args.repeat); repeat++) {
    for (const step of args.plan.split(',')) {
      const [kind, count, observeSeconds] = step.split(':');
      await measure({ kind, count: Number(count), observeSeconds: Number(observeSeconds), repeat }, java, ai);
    }
  }
} finally {
  java.kill();
  ai.close();
}
