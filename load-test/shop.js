// Visitors who look around and customers who buy, pay by wallet and cancel again, all at the same time.
// How to run it: README.md, "Load test". It needs the demo data of scripts/seed-demo.mjs.
//
// Everything it buys is cancelled, so stock and money return; the orders stay in the history.
import { check, fail, group, sleep } from 'k6';
import http from 'k6/http';
import { Trend } from 'k6/metrics';

export const BASE = __ENV.BASE_URL || 'http://localhost:4200';
const VISITORS = Number(__ENV.VISITORS || 40);
/** One at a time per account, because an account has one cart. customer8 is blocked. */
export const CUSTOMERS = [
  'customer1',
  'customer2',
  'customer3',
  'customer4',
  'customer5',
  'customer6',
  'customer7',
];
const REALM = JSON.parse(open('../docker/keycloak/realm-export.json'));
const PASSWORD = REALM.users.find((user) => user.username === 'customer1').credentials[0].value;

/** In a container "localhost" is the container itself; the shop and Keycloak run on the host. */
const HOST = open('/etc/hosts')
  .split('\n')
  .map((line) => line.trim().split(/\s+/))
  .find(([address, name]) => name === 'host.docker.internal' && address.includes('.'));

export const HOSTS = HOST ? { localhost: HOST[0] } : {};

const orderPlaced = new Trend('order_ready_to_pay', true);
const orderPaid = new Trend('order_paid', true);

export const options = {
  // A customer signs in once, not before every order
  noCookiesReset: true,
  hosts: HOSTS,
  scenarios: {
    visitors: {
      executor: 'ramping-vus',
      exec: 'visit',
      stages: [
        { duration: '10s', target: VISITORS },
        { duration: '40s', target: VISITORS },
        { duration: '5s', target: 0 },
      ],
    },
    ...Object.fromEntries(
      CUSTOMERS.map((username, number) => [
        username,
        {
          executor: 'constant-vus',
          exec: 'buy',
          vus: 1,
          duration: '50s',
          env: { USERNAME: username, NUMBER: String(number) },
        },
      ]),
    ),
  },
  thresholds: {
    checks: ['rate>0.99'],
    http_req_failed: ['rate<0.01'],
    'http_req_duration{kind:page}': ['p(95)<800'],
    'http_req_duration{kind:api}': ['p(95)<500'],
    // Kafka and the outbox (polled every second) are in between
    order_ready_to_pay: ['p(95)<6000'],
    order_paid: ['p(95)<6000'],
  },
};

const API = { tags: { kind: 'api' } };
const PAGE = { tags: { kind: 'page' } };

export function setup(wanted) {
  // k6 calls it without a number
  const count = Number.isInteger(wanted) ? wanted : CUSTOMERS.length;
  const products = http.get(`${BASE}/api/v1/products?size=50`, API).json('items');
  if (!products || products.length === 0) {
    fail(`No products at ${BASE}`);
  }
  // Every customer gets a well stocked variant
  const ids = products.map((product) => product.slug);
  const variants = [];
  for (const slug of ids) {
    const product = http.get(`${BASE}/api/v1/products/${slug}`, API).json();
    const query = product.variants.map((variant) => `variantIds=${variant.id}`).join('&');
    const stock = http.get(`${BASE}/api/v1/inventory/availability?${query}`, API).json();
    variants.push(...stock.filter((item) => item.available >= 5).map((item) => item.variantId));
    if (variants.length >= count) {
      break;
    }
  }
  return { slugs: ids, variants };
}

export function visit({ slugs }) {
  const slug = slugs[Math.floor(Math.random() * slugs.length)];
  group('home page', () => ok(http.get(`${BASE}/`, PAGE)));
  sleep(0.5 + Math.random());
  group('search', () => {
    ok(http.get(`${BASE}/api/v1/products?q=a&sort=PRICE_ASC&page=0`, API));
    ok(http.get(`${BASE}/api/v1/categories`, API));
  });
  sleep(0.5 + Math.random());
  group('product page', () => ok(http.get(`${BASE}/products/${slug}`, PAGE)));
  sleep(0.5 + Math.random());
}

let signedIn = false;

export function buy({ variants }, username = __ENV.USERNAME, number = Number(__ENV.NUMBER)) {
  if (!signedIn) {
    signIn(username);
    signedIn = true;
  }
  const variantId = variants[number % variants.length];
  send('POST', '/api/v1/wallet/top-ups', { amount: 5000, outcome: 'SUCCESS' });
  send('POST', '/api/v1/cart/items', { variantId, quantity: 1 });
  const { grandTotal } = send('POST', '/api/v1/checkout/preview', {
    variantIds: [variantId],
    couponCodes: [],
    postalCode: '10110',
  });
  const placed = Date.now();
  const checkout = send('POST', '/api/v1/checkout', {
    variantIds: [variantId],
    couponCodes: [],
    expectedTotal: grandTotal,
    recipientName: 'Load Test',
    phone: '0810000000',
    address: 'Load test, Bangkok',
    postalCode: '10110',
  });
  waitFor(checkout.id, 'PENDING_PAYMENT');
  orderPlaced.add(Date.now() - placed);

  const paid = Date.now();
  // The payment service may hear about the checkout a moment later
  for (let attempt = 0; attempt < 20; attempt++) {
    const answer = http.get(`${BASE}/api/v1/payments/${checkout.id}`, {
      ...API,
      responseCallback: http.expectedStatuses(200, 404),
    });
    if (answer.status === 200) {
      break;
    }
    sleep(0.25);
  }
  send('POST', `/api/v1/payments/${checkout.id}/charge-wallet`, {});
  const { orders } = waitFor(checkout.id, 'PAID');
  orderPaid.add(Date.now() - paid);
  for (const order of orders) {
    send('POST', `/api/v1/orders/${order.id}/cancel`, { refundToWallet: true });
  }
  sleep(1);
}

function signIn(username) {
  const form = http.get(`${BASE}/oauth2/authorization/keycloak`, { tags: { kind: 'login' } });
  const answer = form.submitForm({
    formSelector: '#kc-form-login',
    fields: { username, password: PASSWORD },
    params: { tags: { kind: 'login' } },
  });
  const session = http.get(`${BASE}/api/v1/auth/session`, API);
  if (!check(session, { 'signed in': (response) => response.json('authenticated') === true })) {
    fail(`${username} could not sign in (${answer.status})`);
  }
}

function send(method, path, body) {
  const csrf = http.get(`${BASE}/api/v1/auth/csrf`, API).json();
  const response = http.request(method, `${BASE}${path}`, JSON.stringify(body), {
    ...API,
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': crypto.randomUUID(),
      [csrf.headerName]: csrf.token,
    },
  });
  if (!ok(response)) {
    fail(`${method} ${path}: ${response.status} ${response.body}`);
  }
  return response.body ? response.json() : null;
}

function waitFor(checkoutId, status) {
  for (let attempt = 0; attempt < 60; attempt++) {
    const checkout = http.get(`${BASE}/api/v1/checkout/${checkoutId}`, API).json();
    if (checkout.status === status) {
      return checkout;
    }
    if (checkout.status === 'CANCELLED') {
      break;
    }
    sleep(0.25);
  }
  return fail(`Checkout ${checkoutId} did not become ${status}`);
}

export function ok(response) {
  return check(response, { 'status is 2xx': ({ status }) => status >= 200 && status < 300 });
}
