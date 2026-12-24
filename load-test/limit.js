// How much the shop can take: the load rises step by step, and the result shows from which step it becomes too slow.
// How to run it: README.md, "Load test". The gateway must be started with higher limits per visitor.
import exec from 'k6/execution';
import http from 'k6/http';
import { buy, setup as findProducts, BASE, CUSTOMERS, HOSTS, ok } from './shop.js';

/** What is asked for, and its steps: requests per second, or customers who buy at the same time. */
const KINDS = {
  // The home page and product pages, rendered by the web server
  pages: { steps: [25, 50, 100, 200, 400], limit: 800 },
  // What the browser asks for while somebody searches and opens products
  api: { steps: [100, 200, 400, 800, 1600], limit: 500 },
  orders: { steps: [7, 14, 28, 56], limit: 500 },
};
const KIND = __ENV.KIND || 'pages';
const { steps, limit } = KINDS[KIND];
const SECONDS = Number(__ENV.SECONDS || 12);

const scenario = (step, number) => ({
  exec: KIND,
  startTime:  `${number * (SECONDS + (KIND === 'orders' ? 6 : 0))}s`,
  tags: { step: String(step) },
  ...(KIND === 'orders'
    ? { executor: 'constant-vus', vus: step, duration: `${SECONDS}s`, gracefulStop: '5s' }
    : {
        executor: 'constant-arrival-rate',
        rate: step,
        duration: `${SECONDS}s`,
        preAllocatedVUs: Math.min(step, 400),
        maxVUs: Math.min(step * 2, 1000),
        gracefulStop: '2s',
      }),
});

export const options = {
  hosts: HOSTS,
  noCookiesReset: true,
  scenarios: Object.fromEntries(steps.map((step, number) => [`step_${step}`, scenario(step, number)])),
  // One line per step in the result
  thresholds: Object.fromEntries(
    steps.flatMap((step) => [
      [`http_req_duration{step:${step}}`, [`p(95)<${limit}`]],
      [`http_req_failed{step:${step}}`, ['rate<0.01']],
      [`http_reqs{step:${step}}`, ['count>=0']],
      ...(KIND === 'orders'
        ? [
            [`order_ready_to_pay{step:${step}}`, ['p(95)<6000']],
            [`order_paid{step:${step}}`, ['p(95)<6000']],
          ]
        : []),
    ]),
  ),
};

export function setup() {
  return findProducts(KIND === 'orders' ? Math.max(...steps) : 0);
}

const anyOf = (list) => list[Math.floor(Math.random() * list.length)];

export function pages({ slugs }) {
  ok(http.get(Math.random() < 0.4 ? `${BASE}/` : `${BASE}/products/${anyOf(slugs)}`));
}

export function api({ slugs }) {
  const paths = [
    '/api/v1/products?q=a&sort=PRICE_ASC&page=0',
    '/api/v1/products?page=0',
    '/api/v1/categories',
    `/api/v1/products/${anyOf(slugs)}`,
    `/api/v1/products/${anyOf(slugs)}`,
  ];
  ok(http.get(`${BASE}${anyOf(paths)}`, { tags: { name: 'api' } }));
}

/** Everybody in a step has an own product, and several of them share one account. */
export function orders(data) {
  const place = (exec.vu.idInTest - 1) % Math.max(...steps);
  buy(data, CUSTOMERS[place % CUSTOMERS.length], place);
}
