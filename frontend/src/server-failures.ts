import { randomUUID } from 'node:crypto';
import { Failure } from './app/core/browser-reports';
import { SourcePositions } from './source-positions';

const MINUTE_MS = 60_000;
/** Each page that fails asks for the same again, and a broken page is asked for often. */
const MAX_PER_MINUTE = 20;

/** Tells the shop about errors while this server renders a page, in the same way as browsers do. */
export class ServerFailures {
  private known = new Set<string>();
  private since = 0;

  constructor(
    private readonly gatewayUrl: URL,
    private readonly positions: SourcePositions,
  ) {}

  report({ page, message, stack }: Failure): void {
    if (Date.now() - this.since > MINUTE_MS) {
      this.known.clear();
      this.since = Date.now();
    }
    if (this.known.has(message) || this.known.size >= MAX_PER_MINUTE) {
      return;
    }
    this.known.add(message);
    // The gateway only wants to see that the cookie and the header come from the same website
    const token = randomUUID();
    fetch(new URL('/api/v1/browser-reports', this.gatewayUrl), {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Cookie: `XSRF-TOKEN=${token}`,
        'X-XSRF-TOKEN': token,
      },
      body: JSON.stringify({
        page: 'other',
        failures: [
          { page: `server/${page}`.slice(0, 60), message, stack: this.positions.ofServer(stack) },
        ],
      }),
      signal: AbortSignal.timeout(5_000),
    })
      .then((answer) => answer.text())
      // It is in the output of this server, too
      .catch(() => undefined);
  }
}
