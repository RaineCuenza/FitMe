export class ServiceError extends Error {
  constructor(readonly status: number, readonly publicMessage: string) { super(publicMessage); }
}
type Json = Record<string, unknown>;
export const object = (value: unknown): Json => typeof value === 'object' && value !== null && !Array.isArray(value) ? value as Json : {};
export const text = (value: unknown, max = 300): string | null => typeof value === 'string' && value.trim().length > 0 && value.length <= max && !/[\u0000-\u001f\u007f]/.test(value) ? value.trim() : null;
export function webUrl(value: unknown): string | null {
  if (typeof value !== 'string' || value.length > 2048 || /[\s\\\u0000-\u001f\u007f]/.test(value)) return null;
  try {
    const u = new URL(value), host = u.hostname.toLowerCase();
    if (u.protocol !== 'https:' || u.username || u.password || u.port || !host.includes('.') ||
      /^[\d.]+$/.test(host) || host.includes(':') || /\.(local|localhost|internal|test|invalid)$/.test(host) ||
      host.endsWith('.') || u.searchParams.has('api_key') || u.searchParams.has('access_token')) return null;
    return u.href;
  } catch { return null; }
}
export function mapMatches(raw: unknown) {
  const matches = object(raw).visual_matches;
  if (!Array.isArray(matches)) return [];
  const products = matches.slice(0, 100).flatMap(value => {
    const item = object(value), price = object(item.price);
    const title = text(item.title), url = webUrl(item.link);
    if (!title || !url) return [];
    return [{title, url, source: text(item.source, 160), thumbnail: webUrl(item.thumbnail),
      price: text(price.value, 80), currency: text(price.currency, 20),
      inStock: typeof item.in_stock === 'boolean' ? item.in_stock : null,
      rating: typeof item.rating === 'number' && item.rating >= 0 && item.rating <= 5 ? item.rating : null,
      reviews: typeof item.reviews === 'number' && Number.isSafeInteger(item.reviews) && item.reviews >= 0 ? item.reviews : null}];
  });
  // Country preference does not prove Philippine shipping or stock.
  const ph = (url: string) => /(^|\.)(shopee\.ph|lazada\.com\.ph|zalora\.com\.ph)$/.test(new URL(url).hostname) ? 1 : 0;
  return products.filter((p, i) => products.findIndex(other => other.url === p.url) === i)
    .sort((a, b) => ph(b.url) - ph(a.url)).slice(0, 30);
}
export async function readJson(response: Response) {
  if (!response.ok) throw new ServiceError(response.status === 429 ? 429 : 502, 'Visual search is temporarily unavailable. Use marketplace searches.');
  const reader = response.body?.getReader(); if (!reader) throw new ServiceError(502, 'Empty provider response.');
  const parts: Uint8Array[] = []; let size = 0;
  try { while (true) { const result = await reader.read(); if (result.done) break; size += result.value.length;
    if (size > 2_000_000) throw new ServiceError(502, 'Invalid provider response.'); parts.push(result.value); }
  } finally { await reader.cancel(); }
  let result: Json;
  try {
    const parsed: unknown = JSON.parse(Buffer.concat(parts).toString('utf8'));
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) throw new Error();
    result = parsed as Json;
  } catch { throw new ServiceError(502, 'Invalid provider response.'); }
  if (result.error) throw new ServiceError(502, 'Visual search is unavailable. Use marketplace searches.');
  return result;
}
export async function searchProvider(image: Buffer, apiKey: string, signal: AbortSignal, fetcher: typeof fetch = fetch, beforeRequest: () => void = () => {}) {
  const form = new FormData(); form.set('api_key', apiKey); form.set('image', new Blob([new Uint8Array(image)], {type: 'image/jpeg'}), 'item.jpg');
  beforeRequest();
  const upload = await readJson(await fetcher('https://serpapi.com/image', {method: 'POST', body: form, signal, redirect: 'error'}));
  const imageId = text(upload.image_id, 512); if (!imageId) throw new ServiceError(502, 'Image upload failed.');
  const params = new URLSearchParams({engine: 'google_lens', type: 'visual_matches', image_id: imageId, country: 'ph', hl: 'en', safe: 'active', api_key: apiKey});
  // Never log this URL: it contains the server-only provider key.
  beforeRequest();
  const response = await readJson(await fetcher(`https://serpapi.com/search.json?${params}`, {signal, redirect: 'error'}));
  return {products: mapMatches(response)};
}
