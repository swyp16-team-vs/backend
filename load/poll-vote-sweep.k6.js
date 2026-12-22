//최종 부하 시나리오.
//조회 80건/초, 신규·재방문 50:50을 유지하며 투표 속도를 바꿉니다.
//재방문자 2,400명의 쿠키를 먼저 준비
//실제 측정 시작·종료 시각을 UTC로 출력
//사전 할당 VU 합계 80, 최대 VU 합계 320
//신규와 재방문 각각의 조회·투표 p95도 따로 표시합니다

import http from 'k6/http';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

const base = __ENV.BASE_URL || 'http://127.0.0.1:8080';
const slug = __ENV.POLL_SLUG;
const origin = __ENV.ORIGIN || 'https://dev.judgevs.com';
const voteRate = Number(__ENV.VOTE_RPS || '0');

if (!/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(base)) {
  throw new Error('BASE_URL must point to a local HTTP server');
}
if (!slug) throw new Error('Set POLL_SLUG');
if (![0, 10, 20,22,24,28,26,30 ].includes(voteRate)) {
  throw new Error('VOTE_RPS must be 0, 10, 20,22,24,28,26,30');
}

const seconds = 60;
const visitsPerGroupPerSecond = 40;
const votesPerGroupPerSecond = voteRate / 2;
const readersPerGroupPerSecond = visitsPerGroupPerSecond - votesPerGroupPerSecond;

const visitsPerGroup = visitsPerGroupPerSecond * seconds;
const votesPerGroup = votesPerGroupPerSecond * seconds;
const readersPerGroup = readersPerGroupPerSecond * seconds;
const pollUrl = `${base}/api/v1/polls/${encodeURIComponent(slug)}`;

const detailRequests = new Counter('detail_requests');
const detailSuccess = new Rate('detail_success');
const detailMs = new Trend('successful_detail_ms', true);
const cookieIssued = new Rate('new_visitor_cookie_issued');
const votePosts = new Counter('vote_posts');
const votesCreated = new Counter('votes_created');
const voteMs = new Trend('successful_vote_ms', true);

function scenario(fn, rate) {
  return {
    executor: 'constant-arrival-rate',
    exec: fn,
    rate,
    timeUnit: '1s',
    duration: `${seconds}s`,
    preAllocatedVUs: rate,
    maxVUs: rate * 4,
    gracefulStop: '30s',
  };
}

const scenarios = {
  new_readers: scenario('newReader', readersPerGroupPerSecond),
  returning_readers: scenario('returningReader', readersPerGroupPerSecond),
};
if (voteRate > 0) {
  scenarios.new_voters = scenario('newVoter', votesPerGroupPerSecond);
  scenarios.returning_voters = scenario('returningVoter', votesPerGroupPerSecond);
}

const thresholds = {
  dropped_iterations: ['count==0'],
  new_visitor_cookie_issued: ['rate==1'],
};

for (const visitor of ['new', 'returning']) {
  const group = `{visitor:${visitor}}`;

  thresholds[`detail_requests${group}`] = [`count==${visitsPerGroup}`];
  thresholds[`detail_success${group}`] = ['rate==1'];

  // 그룹별 조회 p95를 출력한다. 조회 지연의 합격선은 별도로 두지 않는다.
  thresholds[`successful_detail_ms${group}`] = ['p(95)>=0'];

  if (voteRate > 0) {
    thresholds[`vote_posts${group}`] = [`count==${votesPerGroup}`];
    thresholds[`votes_created${group}`] = [`count==${votesPerGroup}`];
    thresholds[`successful_vote_ms${group}`] = ['p(95)<=200'];
  }
}

export const options = {
  maxRedirects: 0,
  setupTimeout: '15m',
  scenarios,
  thresholds,
};

export function setup() {
  const cookies = [];
  const startedAt = Date.now();

  for (let i = 0; i < visitsPerGroup; i++) {
    const response = http.get(pollUrl, {
      jar: new http.CookieJar(),
      tags: { name: 'prepare_cookie' },
    });

    const cookie = response.cookies.visitor_id?.[0]?.value;
    if (response.status !== 200 || !cookie) {
      throw new Error(`Cookie setup failed at ${i + 1}: HTTP ${response.status}`);
    }

    if (i === 0) {
      const poll = response.json('data');
      if (poll?.closed !== false || poll?.judgeType !== 'BINARY' ||
          poll?.viewerState !== 'VOTABLE') {
        throw new Error('Expected an open, votable BINARY poll');
      }
    }
    cookies.push(cookie);
  }

  const elapsed = ((Date.now() - startedAt) / 1000).toFixed(1);
  console.log(`SETUP_DONE utc=${new Date().toISOString()} seconds=${elapsed}`);
  return cookies;
}

function visit(visitor, cookie, shouldVote, index) {
  const tags = { visitor };
  const params = {
    jar: new http.CookieJar(),
    tags: { name: 'poll_detail', visitor },
  };
  if (cookie) params.cookies = { visitor_id: cookie };

  const detail = http.get(pollUrl, params);
  const detailOk = detail.status === 200;
  const issuedCookie = detail.cookies.visitor_id?.[0]?.value;

  detailRequests.add(1, tags);
  detailSuccess.add(detailOk, tags);
  if (detailOk) detailMs.add(detail.timings.duration, tags);
  if (visitor === 'new') cookieIssued.add(Boolean(issuedCookie));

  const voteCookie = issuedCookie || cookie;
  if (!shouldVote || !detailOk || !voteCookie) return;

  const response = http.post(
    `${pollUrl}/votes`,
    JSON.stringify({
      inputMethod: 'BUTTON',
      side: index % 2 === 0 ? 'A' : 'B',
      fullRead: false,
    }),
    {
      headers: { 'Content-Type': 'application/json', Origin: origin },
      cookies: { visitor_id: voteCookie },
      tags: { name: 'submit_vote', visitor },
    }
  );

  votePosts.add(1, tags);
  votesCreated.add(response.status === 201 ? 1 : 0, tags);
  if (response.status === 201) voteMs.add(response.timings.duration, tags);
}

export function newReader() {
  const i = exec.scenario.iterationInTest;
  if (i === 0) {
    const start = exec.scenario.startTime;
    console.log(`LOAD_START utc=${new Date(start).toISOString()} vote_rps=${voteRate}`);
    console.log(`LOAD_SCHEDULED_END utc=${new Date(start + seconds * 1000).toISOString()}`);
  }
  if (i < readersPerGroup) visit('new', null, false, i);
}

export function returningReader(cookies) {
  const i = exec.scenario.iterationInTest;
  if (i < readersPerGroup) visit('returning', cookies[i], false, i);
}

export function newVoter() {
  const i = exec.scenario.iterationInTest;
  if (i < votesPerGroup) visit('new', null, true, i);
}

export function returningVoter(cookies) {
  const i = exec.scenario.iterationInTest;
  if (i < votesPerGroup) {
    visit('returning', cookies[readersPerGroup + i], true, i);
  }
}

export function teardown() {
  console.log(`LOAD_FINISHED utc=${new Date().toISOString()}`);
}
