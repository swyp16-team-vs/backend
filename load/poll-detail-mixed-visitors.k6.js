// 조회 단독 실험
// 방문자는 기존 + 신규 가 반반으로 혼합

import http from 'k6/http';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

const base = __ENV.BASE_URL || 'http://127.0.0.1:8080';
const slug = __ENV.POLL_SLUG;

if (!/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(base)) {
  throw new Error('BASE_URL must point to a local HTTP server');
}
if (!slug) {
  throw new Error('Set POLL_SLUG to the test poll slug');
}

const rate = 80;
const seconds = 60;
const total = rate * seconds;
const perGroup = total / 2;
const pollUrl = `${base}/api/v1/polls/${encodeURIComponent(slug)}`;

const detailRequests = new Counter('detail_requests');
const detailSuccess = new Rate('detail_success');
const detailMs = new Trend('successful_detail_ms', true);
const newCookieIssued = new Rate('new_visitor_cookie_issued');

export const options = {
  maxRedirects: 0,
  setupTimeout: '15m',
  scenarios: {
    readers: {
      executor: 'constant-arrival-rate',
      rate,
      timeUnit: '1s',
      duration: `${seconds}s`,
      preAllocatedVUs: 80,
      maxVUs: 320,
      gracefulStop: '30s',
    },
  },
  thresholds: {
    dropped_iterations: ['count==0'],
    'detail_requests{visitor:new}': [`count==${perGroup}`],
    'detail_requests{visitor:returning}': [`count==${perGroup}`],
    'detail_success{visitor:new}': ['rate==1'],
    'detail_success{visitor:returning}': ['rate==1'],
    new_visitor_cookie_issued: ['rate==1'],

    // 두 그룹의 p95를 요약에 따로 표시한다. 지연 시간 합격선은 두지 않는다.
    'successful_detail_ms{visitor:new}': ['p(95)>=0'],
    'successful_detail_ms{visitor:returning}': ['p(95)>=0'],
  },
};

export function setup() {
  const cookies = [];
  const startedAt = Date.now();

  for (let i = 0; i < perGroup; i++) {
    const response = http.get(pollUrl, {
      jar: new http.CookieJar(),
      tags: { name: 'prepare_returning_visitor' },
    });

    const cookie = response.cookies.visitor_id?.[0]?.value;
    if (response.status !== 200 || !cookie) {
      throw new Error(
        `Cookie preparation failed at ${i + 1}/${perGroup}: HTTP ${response.status}`
      );
    }
    cookies.push(cookie);
  }

  const elapsed = ((Date.now() - startedAt) / 1000).toFixed(1);
  console.log(`Prepared ${cookies.length} returning visitors in ${elapsed}s`);
  return cookies;
}

export default function (cookies) {
  const index = exec.scenario.iterationInTest;
  if (index >= total) return;

  const returning = index % 2 === 1;
  const visitor = returning ? 'returning' : 'new';
  const params = {
    jar: new http.CookieJar(),
    tags: { name: 'poll_detail', visitor },
  };

  if (returning) {
    // 각 재방문자는 준비 단계에서 받은 자기 쿠키를 한 번 사용한다.
    params.cookies = { visitor_id: cookies[Math.floor(index / 2)] };
  }

  const response = http.get(pollUrl, params);
  const ok = response.status === 200;

  detailRequests.add(1, { visitor });
  detailSuccess.add(ok, { visitor });
  if (ok) detailMs.add(response.timings.duration, { visitor });

  if (!returning) {
    newCookieIssued.add(Boolean(response.cookies.visitor_id?.[0]?.value));
  }
}
