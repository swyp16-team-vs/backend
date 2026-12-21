// Run against an open local BINARY test poll. Each successful iteration saves one vote.
// k6 run -e POLL_SLUG=my-test-poll -e RATE=20 -e SECONDS_TO_RUN=60 tests/performance/vote-submit.k6.js
import http from 'k6/http';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

const base = __ENV.BASE_URL || 'http://127.0.0.1:8080';
if (!/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(base)) throw Error('Expected a local HTTP origin');
if (!__ENV.POLL_SLUG) throw Error('Set POLL_SLUG to an open BINARY test poll');
const poll = base + '/api/v1/polls/' + encodeURIComponent(__ENV.POLL_SLUG);
const rate = Number(__ENV.RATE || 1);
const seconds = Number(__ENV.SECONDS_TO_RUN || 10);
if (![rate, seconds].every(n => Number.isSafeInteger(n) && n > 0)) throw Error('Invalid rate or duration');
const count = rate * seconds;
const created = new Counter('votes_created');
const success = new Rate('vote_success');
const latency = new Trend('successful_vote_ms', true);
export const options = {
  maxRedirects: 0,
  scenarios: { votes: { executor: 'constant-arrival-rate', rate, timeUnit: '1s',
    duration: seconds + 's', preAllocatedVUs: Math.min(count, rate * 4), maxVUs: count } },
  thresholds: { vote_success: ['rate==1'], votes_created: ['count==' + count], dropped_iterations: ['count==0'] },
};
export function setup() {
  const visitors = [];
  for (let i = 0; i < count; i++) {
    const r = http.get(poll, { jar: new http.CookieJar(), tags: { name: 'prepare_visitor' } });
    if (r.status !== 200 || !r.cookies.visitor_id?.length) throw Error('Visitor preparation failed: HTTP ' + r.status);
    visitors.push(r.cookies.visitor_id[0].value);
  }
  return visitors;
}
export default function (visitors) {
  const i = exec.scenario.iterationInTest;
  const body = { inputMethod: 'BUTTON', side: i % 2 ? 'B' : 'A', fullRead: false };
  const r = http.post(poll + '/votes', JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json', Origin: __ENV.ORIGIN || 'http://localhost:3000' },
    cookies: { visitor_id: visitors[i] }, tags: { name: 'submit_vote' },
  });
  success.add(r.status === 201);
  created.add(Number(r.status === 201));
  if (r.status === 201) latency.add(r.timings.duration);
  else console.error('Vote failed: HTTP ' + r.status);
}
