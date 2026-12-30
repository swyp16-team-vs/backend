// 사연 수정이 AI 검사를 기다리는 동안 피드 조회가 받는 영향을 측정한다.
// 피드 조회를 일정하게 유지하면서 기준 구간이 지난 뒤 수정 요청을 한꺼번에 보낸다.
// run.mjs가 사연, 토큰, 쿠키를 준비하고 실행한다.
import http from 'k6/http';
import exec from 'k6/execution';

const base = __ENV.BASE_URL;
if (!/^http:\/\/127\.0\.0\.1:\d+$/.test(base || '')) {
  throw new Error('BASE_URL must point to a local HTTP server');
}

const targets = JSON.parse(__ENV.TARGETS);
const visitor = __ENV.VISITOR_ID;
const baselineSeconds = Number(__ENV.BASELINE_SECONDS);
const observeSeconds = Number(__ENV.OBSERVE_SECONDS);
const feedRate = 5;

export const options = {
  scenarios: {
    feed: {
      executor: 'constant-arrival-rate',
      exec: 'feed',
      rate: feedRate,
      timeUnit: '1s',
      duration: `${baselineSeconds + observeSeconds}s`,
      // 조회가 오래 멈춰도 도착 속도를 유지해야 지연이 숨지 않는다.
      preAllocatedVUs: 600,
      gracefulStop: '180s',
    },
    edits: {
      executor: 'per-vu-iterations',
      exec: 'edit',
      vus: targets.length,
      iterations: 1,
      startTime: `${baselineSeconds}s`,
      maxDuration: `${observeSeconds + 180}s`,
    },
  },
  thresholds: { dropped_iterations: ['count==0'] },
};

export function feed() {
  http.get(`${base}/api/v1/polls`, {
    cookies: { visitor_id: visitor },
    timeout: '180s',
    tags: { name: 'feed' },
  });
}

export function edit() {
  const index = exec.scenario.iterationInTest;
  const target = targets[index];
  const body = {
    title: `부하 측정용 제목 ${target.slug} ${index + 1}`,
    reasonOptions: [
      { side: 'A', body: '측정용 이유 A' },
      { side: 'B', body: '측정용 이유 B' },
    ],
  };
  const response = http.patch(`${base}/api/v1/polls/${target.slug}`, JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${target.token}` },
    timeout: '180s',
    tags: { name: 'edit' },
  });
  console.log(`edit ${index + 1}: HTTP ${response.status} ${Math.round(response.timings.duration)}ms`);
}
