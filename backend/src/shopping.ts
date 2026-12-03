import {existsSync, readFileSync, writeFileSync, renameSync, mkdirSync} from 'node:fs';
import {dirname} from 'node:path';
import {ServiceError, object, text, webUrl, readJson} from './provider.js';

export type Product = {
  title: string; url: string; source: string; thumbnail: string | null;
  price: string | null; currency: string | null; inStock: boolean | null;
  rating: number | null; reviews: number | null; description: string | null;
};
export type ShoppingResults = {products: Product[]; provider: string; fetchedAtMillis: number; notice: string | null};
const categories = new Set(['TOP', 'BOTTOM', 'DRESS', 'OUTERWEAR', 'SHOES', 'BAG', 'ACCESSORY']);
export function searchInput(raw: unknown): {query: string; category: string} {
  const input = object(raw), query = text(input.query, 240);
  if (!query || query.length < 3 || !categories.has(String(input.category)) ||
    Object.keys(input).some(key => key !== 'query' && key !== 'category'))
    throw new ServiceError(400, 'Choose a clothing item with valid search keywords.');
  return {query: query.replace(/\s+/g, ' '), category: String(input.category)};
}

/** Only retailer destinations become product cards. Google catalog pages are not purchase URLs. */
export function retailerUrl(value: unknown): string | null {
  let url = webUrl(value); if (!url) return null;
  let parsed = new URL(url);
  if (/^(www\.)?google\.(com|com\.ph)$/.test(parsed.hostname) && parsed.pathname === '/url') {
    url = webUrl(parsed.searchParams.get('url') ?? parsed.searchParams.get('q'));
    if (!url) return null; parsed = new URL(url);
  }
  if (/(^|\.)(google\.[a-z.]+|serpapi\.com|youtube\.com|pinterest\.[a-z.]+|facebook\.com|instagram\.com)$/.test(parsed.hostname) ||
    parsed.pathname === '/' || /^\/(search|catalog)(\/|$)/i.test(parsed.pathname)) return null;
  if (/(^|\.)tiktok\.com$/.test(parsed.hostname) && !/\/(shop|product|view\/product)\//.test(parsed.pathname)) return null;
  return url;
}
function priority(url: string): number {
  const host = new URL(url).hostname;
  if (/(^|\.)(shopee\.ph|lazada\.com\.ph|zalora\.com\.ph)$/.test(host)) return 2;
  return /(^|\.)(uniqlo\.com|hm\.com|shop\.tiktok\.com)$/.test(host) ? 1 : 0;
}
const rating = (v: unknown) => typeof v === 'number' && Number.isFinite(v) && v >= 0 && v <= 5 ? v : null;
const reviews = (v: unknown) => typeof v === 'number' && Number.isSafeInteger(v) && v >= 0 ? v : null;
const currency = (v: unknown, price: string | null) => text(v, 3)?.toUpperCase() ?? (price && /₱|\bPHP\b/i.test(price) ? 'PHP' : null);
function product(raw: unknown, image?: unknown, description?: unknown): Product | null {
  const value = object(raw), title = text(value.title), url = retailerUrl(value.link ?? value.product_link), source = text(value.source ?? value.name, 160);
  if (!title || !url || !source) return null;
  const price = text(value.price, 80);
  return {title, url, source, thumbnail: webUrl(value.thumbnail ?? image), price, currency: currency(value.currency, price),
    inStock: typeof value.in_stock === 'boolean' ? value.in_stock : null, rating: rating(value.rating), reviews: reviews(value.reviews),
    description: text(value.snippet ?? description, 600)};
}
export function mapShopping(raw: unknown): Product[] {
  const entries = object(raw).shopping_results;
  return Array.isArray(entries) ? entries.slice(0, 30).flatMap(value => { const p = product(value); return p ? [p] : []; }) : [];
}
export function mapStores(raw: unknown, original: unknown): Product[] {
  const result = object(object(raw).product_results), base = object(original);
  const images = result.thumbnails;
  const image = Array.isArray(images) ? images[0] : images ?? base.thumbnail;
  const stores = result.stores;
  // Never combine a retailer's link with another retailer's price or review count.
  return Array.isArray(stores) ? stores.slice(0, 15).flatMap(value => {
    const store = object(value);
    const p = product({...store, title: store.title ?? result.title ?? base.title}, image, base.snippet);
    return p ? [p] : [];
  }) : [];
}
function ranked(products: Product[]) {
  return products.filter((p, i) => products.findIndex(other => other.url === p.url) === i)
    .sort((a, b) => priority(b.url) - priority(a.url)).slice(0, 6);
}

/** Counts every attempted upstream lookup, including detail lookups, before dispatch.
 * A durable single-instance ledger preserves a conservative rolling 31-day allowance. */
export class ProviderBudget {
  private attempts: number[] = [];
  constructor(private readonly path?: string, private readonly allowance = 200) {
    if (path && existsSync(path)) {
      const stored: unknown = JSON.parse(readFileSync(path, 'utf8'));
      if (!Array.isArray(stored) || stored.length > 10_000 || stored.some(t => typeof t !== 'number' || !Number.isFinite(t))) throw new Error('Invalid shopping budget ledger.');
      this.attempts = stored;
    }
  }
  take(now = Date.now()) {
    this.attempts = this.attempts.filter(t => t > now - 31 * 86_400_000);
    if (this.attempts.length >= this.allowance || this.attempts.filter(t => t > now - 3_600_000).length >= 40)
      throw new ServiceError(429, 'Shopping allowance reached. Marketplace searches are still available.');
    this.attempts.push(now);
    if (this.path) {
      mkdirSync(dirname(this.path), {recursive: true});
      writeFileSync(`${this.path}.tmp`, JSON.stringify(this.attempts), {mode: 0o600});
      renameSync(`${this.path}.tmp`, this.path);
    }
  }
}

export async function searchShopping(query: string, apiKey: string, signal: AbortSignal,
  budget: ProviderBudget, fetcher: typeof fetch = fetch): Promise<ShoppingResults> {
  async function search(params: Record<string, string>) {
    signal.throwIfAborted(); budget.take();
    const url = new URL('https://serpapi.com/search.json');
    url.search = new URLSearchParams({...params, api_key: apiKey}).toString();
    // Never log request URLs or provider response bodies: they can contain credentials.
    return readJson(await fetcher(url, {signal, redirect: 'error'}));
  }
  const raw = await search({engine: 'google_shopping', q: query, gl: 'ph', hl: 'en', google_domain: 'google.com.ph'});
  let products = mapShopping(raw), notice: string | null = null;
  const candidates = Array.isArray(raw.shopping_results) ? raw.shopping_results.slice(0, 10) : [];
  let lookups = 0;
  const seen = new Set<string>();
  for (const candidate of candidates) {
    if (products.length >= 6 || lookups >= 2) break;
    const row = object(candidate), token = text(row.immersive_product_page_token, 8000);
    if (product(row) || !token || seen.has(token)) continue;
    seen.add(token); lookups++;
    try { products.push(...mapStores(await search({engine: 'google_immersive_product', page_token: token}), row)); }
    catch (error) {
      if (signal.aborted) throw error;
      if (!products.length) throw error;
      notice = 'Some retailer details could not be loaded. Marketplace searches remain available.';
      break;
    }
  }
  return {products: ranked(products), provider: 'SerpApi / Google Shopping', fetchedAtMillis: Date.now(), notice};
}

/** Shared public catalog cache: no account IDs, tokens, images or raw provider payloads. */
type PendingSearch = {
  controller: AbortController;
  promise: Promise<ShoppingResults>;
  consumers: number;
  settled: boolean;
};
export class ShoppingCache {
  private entries = new Map<string, {expires: number; value: ShoppingResults}>();
  private pending = new Map<string, PendingSearch>();
  constructor(private readonly ttl = 30 * 60_000) {}
  async get(key: string, loader: (signal: AbortSignal) => Promise<ShoppingResults>, signal?: AbortSignal): Promise<ShoppingResults> {
    signal?.throwIfAborted();
    const cached = this.entries.get(key);
    if (cached && cached.expires > Date.now()) return cached.value;
    let active = this.pending.get(key);
    if (!active) {
      const controller = new AbortController();
      const request: PendingSearch = {
        controller, consumers: 0, settled: false,
        promise: Promise.resolve().then(() => loader(controller.signal)).then(value => {
          controller.signal.throwIfAborted();
          this.entries.delete(key);
          if (this.entries.size >= 128) this.entries.delete(this.entries.keys().next().value!);
          this.entries.set(key, {expires: Date.now() + (value.products.length ? this.ttl : 60_000), value});
          return value;
        }).finally(() => {
          request.settled = true;
          if (this.pending.get(key) === request) this.pending.delete(key);
        })
      };
      this.pending.set(key, request);
      active = request;
    }
    active.consumers++;
    try {
      if (!signal) return await active.promise;
      return await new Promise<ShoppingResults>((resolve, reject) => {
        const abort = () => reject(signal.reason);
        signal.addEventListener('abort', abort, {once: true});
        active.promise.then(resolve, reject).finally(() => signal.removeEventListener('abort', abort));
      });
    } finally {
      active.consumers--;
      // A request belongs to all its callers, not whichever account arrived first.
      if (active.consumers === 0 && !active.settled) {
        if (this.pending.get(key) === active) this.pending.delete(key);
        active.controller.abort();
      }
    }
  }
}
