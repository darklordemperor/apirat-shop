import {
  AngularNodeAppEngine,
  createNodeRequestHandler,
  isMainModule,
  writeResponseToNodeResponse,
} from '@angular/ssr/node';
import express from 'express';
import cluster from 'node:cluster';
import { randomBytes } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { request as httpRequest } from 'node:http';
import { join } from 'node:path';
import { Failure } from './app/core/browser-reports';
import { contentSecurityPolicy, NONCE_PLACEHOLDER, SECURITY_HEADERS } from './security-headers';
import { webManifest } from './manifest';
import { PageStore, RenderedPage } from './page-store';
import { robotsTxt, SitemapContent, sitemapXml } from './seo';
import { ServerFailures } from './server-failures';
import { SourcePositions } from './source-positions';

const browserDistFolder = join(import.meta.dirname, '../browser');

const app = express();
const angularApp = new AngularNodeAppEngine();

/** False under `ng serve`, which adds inline scripts of its own that the policy would block. */
const isProductionServer = isMainModule(import.meta.url) || !!process.env['pm_id'];
const keycloakOrigin = new URL(process.env['KEYCLOAK_PUBLIC_BASE_URL'] ?? 'http://localhost:8180')
  .origin;
/** The address customers use; search engines and link previews need full addresses. */
const { origin: publicOrigin, protocol: publicProtocol } = new URL(
  process.env['PUBLIC_BASE_URL'] ?? 'http://localhost:4200',
);

app.disable('x-powered-by');
/** How many proxies of our own stand between customers and this server; each adds to X-Forwarded-For. */
app.set('trust proxy', Number(process.env['TRUSTED_PROXY_HOPS'] ?? 0));
app.use((_req, res, next) => {
  res.set(SECURITY_HEADERS);
  next();
});

/**
 * Production counterpart of proxy.conf.json: forwards BFF paths to api-gateway for the browser and
 * for SSR requests, which resolve relative URLs against this server. The Host header is kept so the
 * OAuth2 redirect and the session cookie stay on the frontend origin.
 */
const GATEWAY_ATTEMPTS = 3;
const gatewayUrl = new URL(process.env['API_GATEWAY_INTERNAL_URL'] ?? 'http://localhost:8080');

const positions = new SourcePositions(join(import.meta.dirname, '../maps'));
const failures = new ServerFailures(gatewayUrl, positions);

/** Reports of browsers name positions in the built files. Only this server knows where that is in the code. */
const READ_REPORTS_PER_MINUTE = 60;
let reportsLeft = READ_REPORTS_PER_MINUTE;
setInterval(() => (reportsLeft = READ_REPORTS_PER_MINUTE), 60_000).unref();
app.post(
  '/api/v1/browser-reports',
  express.text({ type: 'application/json', limit: '64kb' }),
  (req, _res, next) => {
    // Anybody can send them, and it takes a moment. The gateway limits them by address, after this
    if (typeof req.body === 'string') {
      if (reportsLeft > 0 && req.body.includes('.js:')) {
        reportsLeft--;
        req.body = positions.ofBrowser(req.body);
      }
      req.headers['content-length'] = String(Buffer.byteLength(req.body));
      delete req.headers['transfer-encoding'];
      delete req.headers['content-encoding'];
    }
    next();
  },
);

app.use((req, res, next) => {
  if (!/^\/(api|oauth2|login)\//.test(req.url)) {
    next();
    return;
  }
  // The gateway trusts forwarding headers, so never pass on ones a client made up. It limits requests per address
  // and leaves out this server, which asks itself while it renders a page.
  const headers = {
    ...Object.fromEntries(
      Object.entries(req.headers).filter(([name]) => !/^(x-)?forwarded/.test(name)),
    ),
    // The proxy in front of this server ends HTTPS, and the login returns to the address with it
    'x-forwarded-proto': publicProtocol.slice(0, -1),
    'x-forwarded-host': req.headers.host ?? '',
    'x-forwarded-for': (req.ip ?? '').replace(/^::ffff:/, ''),
  };
  const send = (attempt: number): void => {
    const upstream = httpRequest(
      {
        hostname: gatewayUrl.hostname,
        port: gatewayUrl.port || 80,
        method: req.method,
        path: req.url,
        headers,
      },
      (response) => {
        res.writeHead(response.statusCode ?? 502, response.headers);
        response.pipe(res);
      },
    );
    const abort = () => upstream.destroy();
    upstream.on('error', () => {
      res.off('close', abort);
      if (res.headersSent) {
        res.destroy();
      } else if (attempt < GATEWAY_ATTEMPTS && !req.readableDidRead && !res.destroyed) {
        // Nothing of the request was sent, or it only reads: another gateway may take it
        setTimeout(() => send(attempt + 1), 200);
      } else {
        res.status(502).json({ status: 502, title: 'Bad Gateway' });
      }
    });
    res.on('close', abort);
    if (req.method === 'GET' || req.method === 'HEAD') {
      upstream.end();
    } else if (typeof req.body === 'string') {
      upstream.end(req.body);
    } else {
      // The body leaves only when somebody is there
      upstream.on('socket', (socket) => {
        if (socket.connecting) {
          socket.once('connect', () => req.pipe(upstream));
        } else {
          req.pipe(upstream);
        }
      });
    }
  };
  send(1);
});

app.get('/robots.txt', (_req, res) => {
  res.type('text/plain').send(robotsTxt(publicOrigin));
});

app.get(['/manifest.webmanifest', '/en/manifest.webmanifest'], (req, res) => {
  res
    .type('application/manifest+json')
    .send(JSON.stringify(webManifest(req.path.startsWith('/en/') ? 'en' : 'th')));
});

const SITEMAP_MAX_AGE_MS = 10 * 60 * 1000;
let sitemap: { readonly xml: Promise<string>; readonly loadedAt: number } | undefined;

/** Kept for a while: it can be long, and anyone may ask for it. */
app.get('/sitemap.xml', (_req, res) => {
  if (!sitemap || Date.now() - sitemap.loadedAt > SITEMAP_MAX_AGE_MS) {
    sitemap = { xml: loadSitemap(), loadedAt: Date.now() };
  }
  sitemap.xml.then(
    (xml) => res.type('application/xml').send(xml),
    () => {
      sitemap = undefined;
      res.status(503).end();
    },
  );
});

async function loadSitemap(): Promise<string> {
  const response = await fetch(new URL('/api/v1/products/sitemap', gatewayUrl), {
    signal: AbortSignal.timeout(10_000),
  });
  if (!response.ok) {
    throw new Error(`The catalog answered ${response.status}`);
  }
  return sitemapXml(publicOrigin, (await response.json()) as SitemapContent);
}

/**
 * Serve static files from /browser
 */
app.use(
  express.static(browserDistFolder, {
    maxAge: '1y',
    index: false,
    redirect: false,
    setHeaders: (res, path) => {
      // These keep their names when they change
      if (/[\\/](sw\.js|offline\.html)$/.test(path)) {
        res.set('Cache-Control', 'no-cache');
      }
    },
  }),
);

/** The link to the other language. Remembering the choice here works before the page is ready to react to clicks. */
app.use((req, res, next) => {
  const url = new URL(req.path.replace(/^\/+/, '/') + req.url.slice(req.path.length), publicOrigin);
  const language = url.searchParams.get('lang');
  if (req.method !== 'GET' || (language !== 'th' && language !== 'en')) {
    next();
    return;
  }
  url.searchParams.delete('lang');
  res
    .cookie('lang', language, { maxAge: 31_536_000_000, sameSite: 'lax' })
    .set('Cache-Control', 'no-store')
    // Browsers drop "/.". Without it, a path with two slashes, as from "/x/..//other.site", would be another website
    .redirect(302, `/.${url.pathname}${url.search}`);
});

/**
 * Thai pages have no language in their address. Whoever chose English gets the same page below /en/, wherever the link
 * or the login that led here came from. The dev server has only one language.
 */
app.use((req, res, next) => {
  if (
    !isProductionServer ||
    req.method !== 'GET' ||
    /^\/en(\/|$)/.test(req.path) ||
    !/(^|;\s*)lang=en(;|$)/.test(req.headers.cookie ?? '')
  ) {
    next();
    return;
  }
  res.set('Cache-Control', 'no-store').redirect(302, `/en${req.url}`);
});

const pages = new PageStore({
  keepMs: Number(process.env['PAGE_CACHE_SECONDS'] ?? 5) * 1000,
  keepWhenBusyMs: 60_000,
  maxPages: 300,
  maxRendering: 20,
});

/** What pages behind the login are, too: the browser does all the work. */
const pageForBrowsers = (language: 'th' | 'en'): RenderedPage => ({
  status: 200,
  headers: { 'Content-Type': 'text/html;charset=UTF-8', 'Content-Language': language },
  html: readFileSync(
    join(browserDistFolder, language === 'en' ? 'en/index.csr.html' : 'index.csr.html'),
    'utf8',
  ),
});

/** What the application can ask for while it renders a page here. */
const requestContext = {
  publicOrigin,
  reportFailure: (failure: Failure) => failures.report(failure),
};

/**
 * Handle all other requests by rendering the Angular application.
 */
app.use((req, res, next) => {
  if (!isProductionServer || req.method !== 'GET') {
    angularApp
      .handle(req, requestContext)
      .then((response) => (response ? writeResponseToNodeResponse(response, res) : next()))
      .catch(next);
    return;
  }
  const cookies = req.headers.cookie ?? '';
  const render = async (): Promise<RenderedPage | null> => {
    const response = await angularApp.handle(req, requestContext);
    return (
      response && {
        status: response.status,
        headers: Object.fromEntries(response.headers),
        html: await response.text(),
      }
    );
  };
  pages
    .get(`${req.headers.host} ${req.url}`, /(^|;\s*)APIRAT_SESSION=/.test(cookies), render)
    .then((page) => {
      if (page === null) {
        next();
        return;
      }
      send(
        page === 'busy' ? pageForBrowsers(/^\/en(\/|$)/.test(req.path) ? 'en' : 'th') : page,
        cookies,
        res,
      );
    })
    .catch((error: unknown) => {
      const { message, stack = '' } = error instanceof Error ? error : new Error(String(error));
      failures.report({ page: 'other', message, stack });
      next(error);
    });
});

/**
 * Gives every page its own nonce, and the policy that allows only scripts with it. Also the colours that somebody chose
 * (see core/theme.ts): set by a script, they would flash first.
 */
function send(page: RenderedPage, cookies: string, res: express.Response): void {
  const nonce = randomBytes(16).toString('base64');
  const theme = /(?:^|;\s*)theme=(light|dark)(?:;|$)/.exec(cookies)?.[1];
  res
    .status(page.status)
    .set(page.headers)
    .set('Content-Security-Policy', contentSecurityPolicy(nonce, keycloakOrigin))
    .removeHeader('Content-Length');
  res.end(
    page.html
      .replaceAll(NONCE_PLACEHOLDER, nonce)
      .replace('<html', theme ? `<html data-theme="${theme}"` : '<html'),
  );
}

/** Takes no new requests and finishes those it has. Live updates stay open, so it does not wait without end. */
function endAfter(finish: (done: () => void) => void): void {
  finish(() => process.exit(0));
  setTimeout(() => process.exit(0), 10_000);
}

/** One process uses one core. Rendering pages can use more, and each process needs its own memory. */
const processes = Number(process.env['WEB_PROCESSES'] ?? 1);

/**
 * Start the server if this module is the main entry point, or it is ran via PM2.
 * The server listens on the port defined by the `PORT` environment variable, or defaults to 4000.
 */
if (isProductionServer && processes > 1 && cluster.isPrimary) {
  for (let i = 0; i < processes; i++) {
    cluster.fork();
  }
  cluster.on('exit', (worker, code, signal) => {
    if (!worker.exitedAfterDisconnect) {
      console.error(`A process of the web server ended (${signal ?? code}), starting another one`);
      // Not at once: a mistake in the settings would otherwise start them without end
      setTimeout(() => cluster.fork(), 1000);
    }
  });
  process.on('SIGTERM', () => endAfter((done) => cluster.disconnect(done)));
} else if (isProductionServer) {
  const port = process.env['PORT'] || 4000;
  const server = app.listen(port, (error) => {
    if (error) {
      throw error;
    }

    console.log(`Node Express server listening on http://localhost:${port}`);
  });
  if (cluster.isPrimary) {
    process.on('SIGTERM', () => endAfter((done) => server.close(done)));
  }
}

/**
 * Request handler used by the Angular CLI (for dev-server and during build) or Firebase Cloud Functions.
 */
export const reqHandler = createNodeRequestHandler(app);
