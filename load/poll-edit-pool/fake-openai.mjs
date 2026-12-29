// OpenAI Responses API를 흉내 내는 로컬 서버. 요청마다 정해진 시간 뒤에 정상 응답한다.
import http from 'node:http';

const ANSWERS = {
  meaningless_check: { meaningless: false },
  ai_verdict: { decision: 'A', summary: ['측정용 판결 첫째 줄', '측정용 판결 둘째 줄'] },
};

export function startFakeOpenAi(port, delayMs) {
  const received = {};
  const server = http.createServer((request, response) => {
    let raw = '';
    request.on('data', (chunk) => (raw += chunk));
    request.on('end', () => {
      const name = JSON.parse(raw).text?.format?.name;
      received[name] = (received[name] ?? 0) + 1;
      const answer = ANSWERS[name];
      setTimeout(() => {
        response.writeHead(answer ? 200 : 400, { 'Content-Type': 'application/json' });
        response.end(
          JSON.stringify(
            answer
              ? {
                  status: 'completed',
                  output: [{ content: [{ type: 'output_text', text: JSON.stringify(answer) }] }],
                }
              : { error: 'unknown schema' }
          )
        );
      }, delayMs);
    });
  });
  return new Promise((resolve) =>
    server.listen(port, '127.0.0.1', () => resolve({ received, close: () => server.close() }))
  );
}
