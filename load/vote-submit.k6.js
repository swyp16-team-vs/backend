// 투표만 초당 20건씩 10분 보냈을 때
// 모두 성공
import http from 'k6/http';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

const base = __ENV.BASE_URL || 'http://127.0.0.1:8080';
const origin = __ENV.ORIGIN || 'https://dev.judgevs.com';
const slug = __ENV.POLL_SLUG;

if (!/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(base)) {
  throw new Error('BASE_URL must point to a local HTTP server');
}

if (!slug) {
  throw new Error('Set POLL_SLUG to an open BINARY test poll');
}

const pollUrl = `${base}/api/v1/polls/${encodeURIComponent(slug)}`;
const rate = Number(__ENV.RATE || 20);
const seconds = Number(__ENV.SECONDS_TO_RUN || 600);

if (![rate, seconds].every((value) => Number.isSafeInteger(value) && value > 0)) {
  throw new Error('RATE and SECONDS_TO_RUN must be positive integers');
}

const totalVotes = rate * seconds;
const totalMinutes = Math.ceil(seconds / 60);

const votesCreated = new Counter('votes_created');
const voteSuccess = new Rate('vote_success');
const successfulVoteMs = new Trend('successful_vote_ms', true);
const cookieSetupMs = new Trend('cookie_setup_ms', true);

function minuteLabel(index) {
  return `m${String(index + 1).padStart(2, '0')}`;
}

const thresholds = {
  votes_created: [`count==${totalVotes}`],
  vote_success: ['rate==1'],
  dropped_iterations: ['count==0'],
};

for (let index = 0; index < totalMinutes; index++) {
  const minute = minuteLabel(index);
  thresholds[`successful_vote_ms{minute:${minute}}`] = ['p(95)<=200'];
}

export const options = {
  maxRedirects: 0,
  setupTimeout: '15m',
  scenarios: {
    votes: {
      executor: 'constant-arrival-rate',
      rate,
      timeUnit: '1s',
      duration: `${seconds}s`,
      preAllocatedVUs: Math.min(totalVotes, rate * 4),
      maxVUs: Math.min(totalVotes, rate * 8),
    },
  },
  thresholds,
};

export function setup() {
  const startedAt = Date.now();
  const visitors = [];

  for (let i = 0; i < totalVotes; i++) {
    // 방문자마다 새 쿠키 저장소를 사용해 독립된 visitor_id를 발급받는다.
    const response = http.get(pollUrl, {
      jar: new http.CookieJar(),
      tags: { name: 'prepare_visitor' },
    });

    const cookie = response.cookies.visitor_id?.[0]?.value;
    if (response.status !== 200 || !cookie) {
      throw new Error(
        `Visitor preparation failed at ${i + 1}/${totalVotes}: HTTP ${response.status}`
      );
    }

    if (i === 0) {
      const poll = response.json('data');
      if (poll?.judgeType !== 'BINARY' || poll?.closed !== false ||
          poll?.viewerState !== 'VOTABLE') {
        throw new Error('The test poll must be open, BINARY, and votable');
      }
    }

    visitors.push(cookie);
  }

  const elapsedMs = Date.now() - startedAt;
  cookieSetupMs.add(elapsedMs);
  console.log(`Prepared ${visitors.length} visitors in ${(elapsedMs / 1000).toFixed(1)}s`);
  return visitors;
}

export default function (visitors) {
  const index = exec.scenario.iterationInTest;

  // 종료 경계에서 반복이 한 번 더 시작돼도 추가 투표는 보내지 않는다.
  if (index >= visitors.length) return;

  // 쿠키 준비가 끝난 뒤, 투표 시나리오에서 요청을 시작한 시각을 기준으로 한다.
  const elapsedMs = Date.now() - exec.scenario.startTime;
  const minute = minuteLabel(Math.floor(elapsedMs / 60000));

  const body = {
    inputMethod: 'BUTTON',
    side: index % 2 === 0 ? 'A' : 'B',
    fullRead: false,
  };

  const response = http.post(`${pollUrl}/votes`, JSON.stringify(body), {
    headers: {
      'Content-Type': 'application/json',
      Origin: origin,
    },
    cookies: { visitor_id: visitors[index] },
    tags: { name: 'submit_vote' },
  });

  const created = response.status === 201;
  voteSuccess.add(created);
  votesCreated.add(created ? 1 : 0);

  if (created) {
    successfulVoteMs.add(response.timings.duration, { minute });
  } else {
    console.error(`Vote ${index + 1} failed: HTTP ${response.status}`);
  }
}
