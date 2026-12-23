import {
  AngularNodeAppEngine,
  createNodeRequestHandler,
  isMainModule,
  writeResponseToNodeResponse,
} from '@angular/ssr/node';
import express from 'express';
import { randomBytes } from 'node:crypto';
import { request as httpRequest } from 'node:http';
import { join } from 'node:path';
import { contentSecurityPolicy, NONCE_PLACEHOLDER, SECURITY_HEADERS } from './security-headers';
import { robotsTxt, SitemapContent, sitemapXml } from './seo';

const browserDistFolder = join(import.meta.dirname, '../browser');

const app = express();
const angularApp = new AngularNodeAppEngine();

/** False under `ng serve`, which adds inline scripts of its own that the policy would block. */
const isProductionServer = isMainModule(import.meta.url) || !!process.env['pm_id'];
const keycloakOrigin = new URL(process.env['KEYCLOAK_PUBLIC_BASE_URL'] ?? 'http://localhost:8180')
  .origin;
/** The address customers use; search engines and link previews need full addresses. */
const publicOrigin = new URL(process.env['PUBLIC_BASE_URL'] ?? 'http://localhost:4200').origin;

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
const gatewayUrl = new URL(process.env['API_GATEWAY_INTERNAL_URL'] ?? 'http://localhost:8080');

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
    'x-forwarded-for': (req.ip ?? '').replace(/^::ffff:/, ''),
  };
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
  upstream.on('error', () => {
    if (res.headersSent) {
      res.destroy();
    } else {
      res.status(502).json({ status: 502, title: 'Bad Gateway' });
    }
  });
  res.on('close', () => upstream.destroy());
  req.pipe(upstream);
});

app.get('/robots.txt', (_req, res) => {
  res.type('text/plain').send(robotsTxt(publicOrigin));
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
  }),
);

/**
 * Handle all other requests by rendering the Angular application.
 */
app.use((req, res, next) => {
  angularApp
    .handle(req, { publicOrigin })
    .then(async (response) =>
      response ? writeResponseToNodeResponse(await withPolicy(response), res) : next(),
    )
    .catch(next);
});

/** Gives every page its own nonce, and the policy that allows only scripts with it. */
async function withPolicy(response: Response): Promise<Response> {
  if (!isProductionServer || !response.headers.get('Content-Type')?.startsWith('text/html')) {
    return response;
  }
  const nonce = randomBytes(16).toString('base64');
  const headers = new Headers(response.headers);
  headers.set('Content-Security-Policy', contentSecurityPolicy(nonce, keycloakOrigin));
  headers.delete('Content-Length');
  const html = (await response.text()).replaceAll(NONCE_PLACEHOLDER, nonce);
  return new Response(html, { status: response.status, headers });
}

/**
 * Start the server if this module is the main entry point, or it is ran via PM2.
 * The server listens on the port defined by the `PORT` environment variable, or defaults to 4000.
 */
if (isProductionServer) {
  const port = process.env['PORT'] || 4000;
  app.listen(port, (error) => {
    if (error) {
      throw error;
    }

    console.log(`Node Express server listening on http://localhost:${port}`);
  });
}

/**
 * Request handler used by the Angular CLI (for dev-server and during build) or Firebase Cloud Functions.
 */
export const reqHandler = createNodeRequestHandler(app);
