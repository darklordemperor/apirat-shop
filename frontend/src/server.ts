import {
  AngularNodeAppEngine,
  createNodeRequestHandler,
  isMainModule,
  writeResponseToNodeResponse,
} from '@angular/ssr/node';
import express from 'express';
import { request as httpRequest } from 'node:http';
import { join } from 'node:path';

const browserDistFolder = join(import.meta.dirname, '../browser');

const app = express();
const angularApp = new AngularNodeAppEngine();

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
  // The gateway trusts forwarding headers, so never pass on ones a client made up
  const headers = Object.fromEntries(
    Object.entries(req.headers).filter(([name]) => !/^(x-)?forwarded/.test(name)),
  );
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
    .handle(req)
    .then((response) =>
      response ? writeResponseToNodeResponse(response, res) : next(),
    )
    .catch(next);
});

/**
 * Start the server if this module is the main entry point, or it is ran via PM2.
 * The server listens on the port defined by the `PORT` environment variable, or defaults to 4000.
 */
if (isMainModule(import.meta.url) || process.env['pm_id']) {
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
