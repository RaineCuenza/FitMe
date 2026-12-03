import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync, rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {makeServer} from '../src/server.js';
import {ServiceError} from '../src/provider.js';
import {mapShopping, mapStores, retailerUrl, searchInput, searchShopping, ShoppingCache, ProviderBudget, type ShoppingResults} from '../src/shopping.js';

// Synthetic provider fixtures only: these are never shipped as app recommendations.
const row = {title:'Fixture white shirt',link:'https://shopee.ph/product/123/456',source:'Shopee',price:'₱499',thumbnail:'https://images.example.com/shirt.jpg',rating:4.5,reviews:17};
const empty = (): ShoppingResults => ({products:[],provider:'test',fetchedAtMillis:1,notice:null});
const headers = {Authorization:'Bearer fixture-token','X-Firebase-AppCheck':'fixture-token','Content-Type':'application/json'};
function deferred<T>() {
  let resolve!: (value: T) => void;
  const promise = new Promise<T>(done => { resolve = done; });
  return {promise, resolve};
}

test('keyword input is bounded and cannot override the provider, country, or key', () => {
  assert.deepEqual(searchInput({query:'white   shirt',category:'TOP'}), {query:'white shirt',category:'TOP'});
  for (const input of [null, {}, {query:'a',category:'TOP'}, {query:'x'.repeat(241),category:'TOP'},
    {query:'white shirt',category:'PERSON'}, {query:'white\nshirt',category:'TOP'}, {query:'shirt',category:'TOP',api_key:'injected'}])
    assert.throws(() => searchInput(input), ServiceError);
});
test('product mapping rejects aggregators, private addresses and non-retailer pages', () => {
  for (const url of ['https://www.google.com/search?ibp=oshop', 'https://127.0.0.1/product', 'https://[::1]/product',
    'https://shop.local/product', 'https://user:secret@shopee.ph/product/1/2', 'https://shopee.ph/search?keyword=shirt',
    'https://serpapi.com/search.json?api_key=secret', 'https://www.pinterest.com/pin/1', 'https://store.com/',
    'https://2130706433/product', 'https://www.tiktok.com/@user/video/123']) assert.equal(retailerUrl(url), null, url);
  assert.equal(retailerUrl('https://www.google.com/url?url=https%3A%2F%2Fshopee.ph%2Fproduct%2F1%2F2'), 'https://shopee.ph/product/1/2');
  assert.equal(mapShopping({shopping_results:[row,{...row,link:'javascript:alert(1)'}]}).length,1);
});
test('merchant metadata stays with its actual offer, and unknown currency is not converted', () => {
  const result = mapStores({product_results:{title:'Fixture shirt',thumbnails:['https://images.example.com/shirt.jpg'],stores:[
    {name:'Lazada',link:'https://www.lazada.com.ph/products/fixture-i1.html',price:'₱599'},
    {name:'Other retailer',link:'https://shop.example.com/product/2',price:'$20'}]}},row);
  assert.equal(result[0]?.currency,'PHP'); assert.equal(result[0]?.rating,null); assert.equal(result[0]?.reviews,null);
  assert.equal(result[1]?.price,'$20'); assert.equal(result[1]?.currency,null);
  const minimal=mapShopping({shopping_results:[{title:'Fixture',source:'Store',link:'https://shop.example.com/item'}]})[0];
  assert.equal(minimal?.price,null); assert.equal(minimal?.thumbnail,null);
});
test('Google Shopping uses PH localization and bounded detail lookups for actual destinations', async () => {
  const calls: URL[]=[];
  const fetcher: typeof fetch = async (input) => {
    const url=new URL(String(input)); calls.push(url);
    if(url.searchParams.get('engine')==='google_shopping') {
      assert.equal(url.searchParams.get('gl'),'ph'); assert.equal(url.searchParams.get('q'),'white oversized shirt');
      return Response.json({shopping_results:[{...row,link:undefined,product_link:'https://www.google.com/search?ibp=oshop',immersive_product_page_token:'token-1'},
        {immersive_product_page_token:'token-2'}, {immersive_product_page_token:'token-3'}]});
    }
    return Response.json({product_results:{title:row.title,thumbnails:[row.thumbnail],stores:[{...row,name:row.source}]}});
  };
  const result=await searchShopping('white oversized shirt','server-secret',new AbortController().signal,new ProviderBudget(),fetcher);
  assert.equal(calls.length,3); assert.equal(result.products.length,1); assert.equal(result.products[0]?.url,row.link);
  assert.equal(JSON.stringify(result).includes('server-secret'),false);
});
test('direct merchant results avoid detail requests and preserve provider fields', async () => {
  let calls=0;
  const result=await searchShopping('white shirt','key',new AbortController().signal,new ProviderBudget(),async()=>{
    calls++;return Response.json({shopping_results:[row]});
  });
  assert.equal(calls,1); assert.equal(result.products[0]?.price,'₱499'); assert.equal(result.products[0]?.reviews,17);
});
test('quota, malformed responses, interruptions and empty results have honest outcomes', async () => {
  for (const fetcher of [async()=>new Response('',{status:429}), async()=>new Response('not JSON'),
    async()=>{throw new TypeError('network disconnected');}]) {
    await assert.rejects(()=>searchShopping('white shirt','key',new AbortController().signal,new ProviderBudget(),fetcher));
  }
  const result=await searchShopping('white shirt','key',new AbortController().signal,new ProviderBudget(),async()=>Response.json({shopping_results:[]}));
  assert.deepEqual(result.products,[]);
  const controller=new AbortController();controller.abort();
  await assert.rejects(()=>searchShopping('white shirt','key',controller.signal,new ProviderBudget(),async()=>{throw new Error('must not call');}));
});
test('cache coalesces concurrent requests, reuses successes, and retries failures', async () => {
  const cache=new ShoppingCache();let calls=0;
  const loader=async()=>{calls++; await new Promise(r=>setTimeout(r,15));return {...empty(),products:mapShopping({shopping_results:[row]})};};
  await Promise.all([cache.get('shirt',loader),cache.get('shirt',loader)]);await cache.get('shirt',loader);assert.equal(calls,1);
  await assert.rejects(()=>cache.get('jeans',async()=>{throw new Error('offline');}));
  await cache.get('jeans',loader);assert.equal(calls,2);
});
test('cancelling the first caller does not cancel another account sharing its search', async () => {
  const cache = new ShoppingCache();
  const firstCaller = new AbortController(), secondCaller = new AbortController();
  const loaded = deferred<ShoppingResults>();
  let providerSignal: AbortSignal | undefined, calls = 0;
  const loader = (signal: AbortSignal) => { calls++; providerSignal = signal; return loaded.promise; };
  const first = cache.get('shirt', loader, firstCaller.signal);
  const second = cache.get('shirt', loader, secondCaller.signal);
  firstCaller.abort();
  await assert.rejects(first, {name:'AbortError'});
  assert.equal(providerSignal?.aborted, false);
  const result = empty(); loaded.resolve(result);
  assert.deepEqual(await second, result);
  assert.equal(calls, 1);
});
test('abandoned shared searches abort and a late completion cannot replace a retry', async () => {
  const cache = new ShoppingCache(), caller = new AbortController();
  const old = deferred<ShoppingResults>(), retry = deferred<ShoppingResults>();
  let oldSignal: AbortSignal | undefined, calls = 0;
  const abandoned = cache.get('shirt', signal => { oldSignal = signal; return old.promise; }, caller.signal);
  await Promise.resolve();
  caller.abort();
  await assert.rejects(abandoned, {name:'AbortError'});
  assert.equal(oldSignal?.aborted, true);
  const loader = () => { calls++; return retry.promise; };
  const replacement = cache.get('shirt', loader);
  old.resolve({...empty(), notice:'stale'});
  // Let the abandoned loader settle while the new request is still pending.
  await new Promise(resolve => setImmediate(resolve));
  const shared = cache.get('shirt', loader);
  const result = {...empty(), notice:'fresh'}; retry.resolve(result);
  assert.deepEqual(await replacement, result);
  assert.deepEqual(await shared, result);
  assert.deepEqual(await cache.get('shirt', loader), result);
  assert.equal(calls, 1);
});
test('an already cancelled caller cannot start a provider request', async () => {
  const caller = new AbortController(); caller.abort(); let calls = 0;
  await assert.rejects(new ShoppingCache().get('shirt', async () => { calls++; return empty(); }, caller.signal), {name:'AbortError'});
  assert.equal(calls, 0);
});
test('provider allowance includes details, survives restart and fails closed at its ceiling', () => {
  const dir=mkdtempSync(join(tmpdir(),'fitme-budget-test-')), file=join(dir,'budget.json');
  try {
    const first=new ProviderBudget(file,2); first.take(1000);first.take(2000);
    const restarted=new ProviderBudget(file,2);assert.throws(()=>restarted.take(3000),ServiceError);
    restarted.take(32*86_400_000);
  } finally { rmSync(dir,{recursive:true,force:true}); }
});
async function withServer(configured: boolean, work: (url: string, calls: () => number) => Promise<void>, failing = false) {
  let count=0;
  const server=makeServer({configured,verify:async(id)=>{if(id==='invalid')throw new Error();return 'fixture-user';},search:async()=>({}),
    shopping:async()=>{count++; if(failing)throw new ServiceError(429,'Allowance reached.');return empty();}});
  await new Promise<void>(resolve=>server.listen(0,'127.0.0.1',resolve)); const address=server.address();assert.ok(address&&typeof address==='object');
  try {await work(`http://127.0.0.1:${address.port}/v1/shopping/search`,()=>count);}
  finally {server.closeAllConnections();await new Promise<void>(resolve=>server.close(()=>resolve()));}
}
test('keyword endpoint authenticates, validates, deduplicates and never leaks provider keys', async () => {
  await withServer(true,async(url,calls)=>{
    const body=JSON.stringify({query:'white shirt',category:'TOP'});
    assert.equal((await fetch(url,{method:'POST',body})).status,401);
    assert.equal((await fetch(url,{method:'POST',headers:{...headers,Authorization:'Bearer invalid'},body})).status,403);
    assert.equal((await fetch(url,{method:'POST',headers,body:'invalid'})).status,400);
    assert.equal((await fetch(url,{method:'POST',headers,body:'x'.repeat(4097)})).status,413);
    assert.equal(calls(),0);
    for(let i=0;i<2;i++) assert.equal((await fetch(url,{method:'POST',headers,body})).status,200);
    assert.equal(calls(),1);
  });
});
test('disconnecting one HTTP client leaves a shared shopping request available to another', {timeout:10_000}, async () => {
  const started = deferred<void>(), secondBodyRead = deferred<void>(), firstClosed = deferred<void>();
  const result = deferred<ShoppingResults>();
  const firstClient = new AbortController(), secondClient = new AbortController();
  let providerSignal: AbortSignal | undefined, calls = 0;
  const server = makeServer({configured:true, verify:async id=>id, search:async()=>({}),
    shopping:async (_query, signal) => {
      calls++; providerSignal = signal; started.resolve();
      await result.promise; signal.throwIfAborted(); return empty();
    }});
  server.on('request', (request, response) => {
    if (request.headers.authorization === 'Bearer second') request.on('end', () => secondBodyRead.resolve());
    if (request.headers.authorization === 'Bearer first') response.on('close', () => firstClosed.resolve());
  });
  await new Promise<void>(resolve=>server.listen(0,'127.0.0.1',resolve));
  const address=server.address(); assert.ok(address&&typeof address==='object');
  const url=`http://127.0.0.1:${address.port}/v1/shopping/search`;
  const body=JSON.stringify({query:'white shirt',category:'TOP'});
  try {
    const first=fetch(url,{method:'POST',headers:{...headers,Authorization:'Bearer first'},body,signal:firstClient.signal});
    const firstRejection=assert.rejects(first,{name:'AbortError'});
    await started.promise;
    const second=fetch(url,{method:'POST',headers:{...headers,Authorization:'Bearer second'},body,signal:secondClient.signal});
    // Observe the rejection too if an earlier assertion fails and cleanup aborts it.
    void second.catch(() => {});
    await secondBodyRead.promise;
    await new Promise(resolve=>setImmediate(resolve));
    firstClient.abort(); await firstRejection; await firstClosed.promise;
    await new Promise(resolve=>setImmediate(resolve));
    assert.equal(providerSignal?.aborted,false);
    result.resolve(empty());
    const response=await second;
    assert.equal(response.status,200);
    assert.deepEqual((await response.json() as ShoppingResults).products,[]);
    assert.equal(calls,1);
  } finally {
    firstClient.abort(); secondClient.abort(); result.resolve(empty());
    server.closeAllConnections(); await new Promise<void>(resolve=>server.close(()=>resolve()));
  }
});
test('unconfigured and exhausted shopping endpoints return usable fallback status codes', async () => {
  const body=JSON.stringify({query:'white shirt',category:'TOP'});
  await withServer(false,async(url,calls)=>{assert.equal((await fetch(url,{method:'POST',headers,body})).status,503);assert.equal(calls(),0);});
  await withServer(true,async(url)=>{assert.equal((await fetch(url,{method:'POST',headers,body})).status,429);},true);
});
