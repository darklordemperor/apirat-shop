import { RenderMode, ServerRoute } from '@angular/ssr';

const onServer = (path: string): ServerRoute => ({ path, renderMode: RenderMode.Server });
const onClient = (path: string): ServerRoute => ({ path, renderMode: RenderMode.Client });

/** Only public pages are rendered on the server. Every other known page needs a login. */
export const serverRoutes: ServerRoute[] = [
  ...['', 'products/:slug', 'shops/:id'].map(onServer),
  ...[
    'cart',
    'checkout/**',
    'orders/**',
    'membership',
    'addresses',
    'security',
    'wishlist',
    'notifications',
    'messages/**',
    'wallet',
    'sell',
    'seller/**',
    'admin/**',
    'unauthorized',
  ].map(onClient),
  { path: '**', renderMode: RenderMode.Server, status: 404 },
];
