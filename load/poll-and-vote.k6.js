// 전원 신규 방문자 실험
// 모든 방문자가 쿠키 없이 들어와서 poll 상세 조회 -> 투표

import http from 'k6/http';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

const base = __ENV.BASE_URL || 'http://127.0.0.1:8080';
const origin = __ENV.ORIGIN || 'https://dev.judgevs.com';
const slug = __ENV.POLL_SLUG;
const seconds = Number(__ENV.SECONDS_TO_RUN || 60);

if (!/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(base)) {
  throw new Error('BASE_URL must point to a local HTTP server');
}
if (!slug) throw new Error('Set POLL_SLUG to an open BINARY test poll');
if (!Number.isSafeInteger(seconds) || seconds < 1) {
  throw new Error('SECONDS_TO_RUN must be a positive integer');
}

const pollUrl = `${base}/api/v1/polls/${encodeURIComponent(slug)}`;
const readerRate = 60;
const voterRate = 20;

const detailCount = new Counter('detail_requests');
const detailSuccess = new Rate('detail_success');
const detailMs = new Trend('successful_detail_ms', true);
const votesCreated = new Counter('votes_created');
const voteSuccess = new Rate('vote_success');
const voteMs = new Trend('successful_vote_ms', true);

function minuteLabel(index) {
  return `m${String(index + 1).padStart(2, '0')}`;
}

const thresholds = {
  dropped_iterations: ['count==0'],
  detail_requests: [`count==${(readerRate + voterRate) * seconds}`],
  detail_success: ['rate==1'],
  votes_created: [`count==${voterRate * seconds}`],
  vote_success: ['rate==1'],
};

for (let i = 0; i < Math.ceil(seconds / 60); i++) {
  thresholds[`successful_vote_ms{minute:${minuteLabel(i)}}`] = ['p(95)<=200'];
}

function scenario(fn, rate) {
  return {
    executor: 'constant-arrival-rate',
    exec: fn,
    rate,
    timeUnit: '1s',
    duration: `${seconds}s`,
    preAllocatedVUs: rate,
    maxVUs: rate * 4,
  };
}

export const options = {
  maxRedirects: 0,
  scenarios: {
    readers: scenario('readOnly', readerRate),
    voters: scenario('readAndVote', voterRate),
  },
  thresholds,
};

// 매 방문자가 쿠키 없이 상세 화면에 처음 진입한다.
function readPoll() {
  const response = http.get(pollUrl, {
    jar: new http.CookieJar(),
    tags: { name: 'poll_detail' },
  });

  detailCount.add(1);
  detailSuccess.add(response.status === 200);
  if (response.status === 200) detailMs.add(response.timings.duration);
  return response;
}

export function readOnly() {
  if (exec.scenario.iterationInTest >= readerRate * seconds) return;
  readPoll();
}

export function readAndVote() {
  const index = exec.scenario.iterationInTest;
  if (index >= voterRate * seconds) return;

  const detail = readPoll();
  const visitor = detail.cookies.visitor_id?.[0]?.value;

  // 상세 조회나 쿠키 발급이 실패하면 이 방문자의 투표 흐름도 실패다.
  if (detail.status !== 200 || !visitor) {
    voteSuccess.add(false);
    votesCreated.add(0);
    return;
  }

  const elapsedMs = Date.now() - exec.scenario.startTime;
  const minute = minuteLabel(Math.floor(elapsedMs / 60000));
  const response = http.post(
    `${pollUrl}/votes`,
    JSON.stringify({
      inputMethod: 'BUTTON',
      side: index % 2 === 0 ? 'A' : 'B',
      fullRead: false,
    }),
    {
      headers: { 'Content-Type': 'application/json', Origin: origin },
      cookies: { visitor_id: visitor },
      tags: { name: 'submit_vote' },
    }
  );

  const created = response.status === 201;
  voteSuccess.add(created);
  votesCreated.add(created ? 1 : 0);
  if (created) voteMs.add(response.timings.duration, { minute });
}
