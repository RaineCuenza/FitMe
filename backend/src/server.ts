import {createServer, type IncomingMessage, type ServerResponse} from 'node:http';
import {pathToFileURL} from 'node:url';
import {initializeApp, applicationDefault} from 'firebase-admin/app';
import {getAuth} from 'firebase-admin/auth';
import {getAppCheck} from 'firebase-admin/app-check';
import sharp from 'sharp';
import {ServiceError, searchProvider} from './provider.js';
import {ProviderBudget, ShoppingCache, searchInput, searchShopping, type ShoppingResults} from './shopping.js';

export class RequestBudget {
  private window = 0; private total = 0; private users = new Map<string, number>();
  take(uid: string, now = Date.now()) {
    const window = Math.floor(now / 3_600_000);
    if (window !== this.window) { this.window = window; this.total = 0; this.users.clear(); }
    const used = this.users.get(uid) ?? 0;
    if (used >= 8 || this.total >= 40) throw new ServiceError(429, 'Visual search quota reached. Use marketplace searches.');
    this.users.set(uid, used + 1); this.total++;
  }
}
type Dependencies = {verify: (id: string, appCheck: string) => Promise<string>; search: (image: Buffer, signal: AbortSignal) => Promise<unknown>;
  shopping?: (query: string, signal: AbortSignal) => Promise<ShoppingResults>; configured: boolean};
function send(res: ServerResponse, code: number, body: unknown) { if (!res.destroyed) { res.writeHead(code, {'Content-Type': 'application/json', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff'}); res.end(JSON.stringify(body)); } }
async function imageBytes(req: IncomingMessage) {
  if (req.headers['content-type'] !== 'image/jpeg') throw new ServiceError(415, 'Upload a JPEG crop.');
  if (Number(req.headers['content-length'] ?? 0) > 500_000) throw new ServiceError(413, 'Image too large.');
  let size = 0; const parts: Buffer[] = [];
  for await (const chunk of req) { size += chunk.length; if (size > 500_000) throw new ServiceError(413, 'Image too large.'); parts.push(chunk); }
  const raw = Buffer.concat(parts);
  if (raw[0] !== 0xff || raw[1] !== 0xd8) throw new ServiceError(415, 'Invalid JPEG image.');
  try {
    const clean = await sharp(raw, {limitInputPixels: 4_000_000, animated: false}).rotate().resize({width: 1000, height: 1000, fit: 'inside', withoutEnlargement: true}).jpeg({quality: 80}).toBuffer();
    if (clean.length > 500_000) throw new Error(); return clean;
  } catch { throw new ServiceError(415, 'Invalid or oversized image.'); }
}
async function shoppingInput(req: IncomingMessage) {
  if (req.headers['content-type']?.split(';')[0]?.trim() !== 'application/json') throw new ServiceError(415, 'Send a JSON clothing search.');
  if (Number(req.headers['content-length'] ?? 0) > 4096) throw new ServiceError(413, 'Search request is too large.');
  let size = 0; const parts: Buffer[] = [];
  for await (const chunk of req) { size += chunk.length; if (size > 4096) throw new ServiceError(413, 'Search request is too large.'); parts.push(chunk); }
  let raw: unknown;
  try { raw = JSON.parse(Buffer.concat(parts).toString('utf8')); }
  catch { throw new ServiceError(400, 'Invalid search request.'); }
  return searchInput(raw);
}
async function untilAbort<T>(promise: Promise<T>, signal: AbortSignal): Promise<T> {
  signal.throwIfAborted();
  return new Promise<T>((resolve, reject) => {
    const abort = () => reject(new ServiceError(504, 'Visual search timed out. Try later.'));
    signal.addEventListener('abort', abort, {once:true});
    promise.then(resolve, reject).finally(() => signal.removeEventListener('abort', abort));
  });
}
export function makeServer(deps: Dependencies, deadlineMs = 45_000) {
  const budget = new RequestBudget(), cache = new ShoppingCache(); let active = 0;
  const server = createServer(async (req, res) => {
    if (req.method === 'GET' && req.url === '/health') { send(res, 200, {status: 'ok'}); return; }
    const keywordSearch = req.url === '/v1/shopping/search';
    if (req.method !== 'POST' || (!keywordSearch && req.url !== '/v1/visual-search')) { send(res, 404, {error: 'Not found.'}); return; }
    const controller = new AbortController(); const timeout = setTimeout(() => controller.abort(), deadlineMs);
    res.on('close', () => { if (!res.writableEnded) controller.abort(); });
    let acquired = false;
    try {
      const authorization = req.headers.authorization ?? '', appCheck = req.headers['x-firebase-appcheck'];
      if (!authorization.startsWith('Bearer ') || typeof appCheck !== 'string' || authorization.length > 8192 || appCheck.length > 8192) throw new ServiceError(401, 'Authentication required.');
      if (active >= 3) throw new ServiceError(429, 'Visual search is busy. Try later.');
      active++; acquired = true;
      let uid: string;
      try { uid = await untilAbort(deps.verify(authorization.slice(7), appCheck), controller.signal); }
      catch (error) { if (controller.signal.aborted) throw error; throw new ServiceError(403, 'Account or app verification failed.'); }
      if (!deps.configured || (keywordSearch && !deps.shopping)) throw new ServiceError(503, 'Shopping is not configured. Use marketplace searches.');
      budget.take(uid);
      if (keywordSearch) {
        const input = await untilAbort(shoppingInput(req), controller.signal);
        controller.signal.throwIfAborted();
        const key = `${input.category}:${input.query.toLowerCase()}`;
        send(res, 200, await untilAbort(cache.get(key, signal => deps.shopping!(input.query, signal), controller.signal), controller.signal));
      } else {
        const image = await untilAbort(imageBytes(req), controller.signal);
        controller.signal.throwIfAborted();
        send(res, 200, await untilAbort(deps.search(image, controller.signal), controller.signal));
      }
    } catch (error) {
      const known = error instanceof ServiceError;
      send(res, known ? error.status : controller.signal.aborted ? 504 : 502,
        {error: known ? error.publicMessage : 'Visual search is unavailable. Use marketplace searches.'});
    } finally { clearTimeout(timeout); if (acquired) active--; }
  });
  server.requestTimeout = 50_000; server.headersTimeout = 10_000; server.maxHeadersCount = 30;
  return server;
}
if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const projectId = process.env.FIREBASE_PROJECT_ID, appId = process.env.FIREBASE_APP_ID;
  if (!projectId || !appId) throw new Error('Set FIREBASE_PROJECT_ID and FIREBASE_APP_ID.');
  if (process.env.NODE_ENV === 'production' && process.env.FIREBASE_AUTH_EMULATOR_HOST) throw new Error('Emulator authentication is prohibited in production.');
  initializeApp({credential: applicationDefault(), projectId});
  const providerBudget = new ProviderBudget(process.env.SHOPPING_BUDGET_PATH ?? '.shopping-budget.json');
  const server = makeServer({configured: Boolean(process.env.SERPAPI_KEY), verify: async (id, appCheck) => {
    const [user, app] = await Promise.all([getAuth().verifyIdToken(id, true), getAppCheck().verifyToken(appCheck)]);
    if (!user.email_verified || app.appId !== appId) throw new Error('Unauthorized'); return user.uid;
  }, search: (image, signal) => searchProvider(image, process.env.SERPAPI_KEY!, signal, fetch, () => providerBudget.take()),
    shopping: (query, signal) => searchShopping(query, process.env.SERPAPI_KEY!, signal, providerBudget)});
  server.listen(Number(process.env.PORT ?? 8080), process.env.HOST ?? '127.0.0.1', () => console.info('FitMe visual search proxy listening.'));
}
