import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mapMatches, readJson, searchProvider, ServiceError, webUrl} from '../src/provider.js';
import {RequestBudget, makeServer} from '../src/server.js';

test('only real returned fields are mapped; PH stores sort first', () => {
  const result = mapMatches({visual_matches: [{title:'Other shirt',link:'https://example.com/item'},
    {title:'PH shirt',link:'https://shopee.ph/item',source:'Shopee',price:{value:'₱500',currency:'PHP'},rating:4.5,in_stock:true},
    {title:'Unsafe',link:'javascript:alert(1)'}, {title:'PH shirt',link:'https://shopee.ph/item'}]});
  assert.equal(result.length, 2); assert.equal(result[0]?.price,'₱500'); assert.equal(result[0]?.inStock,true);
  assert.equal(result[1]?.price,null); assert.equal(result[1]?.rating,null); assert.equal(result[1]?.source,null);
  assert.equal(webUrl('https://user:secret@example.com'),null);
});
test('per-account budget prevents repeated requests', () => {
  const budget = new RequestBudget(); for(let i=0;i<8;i++) budget.take('alice', 1_000_000);
  assert.throws(()=>budget.take('alice',1_000_000)); budget.take('bob',1_000_000); budget.take('alice',4_000_000);
});
test('provider receives uploaded image ID and PH localization without a public image URL', async () => {
  let calls=0;
  const fake: typeof fetch = async (input, init) => {
    calls++;
    if(calls===1) { assert.equal(input,'https://serpapi.com/image'); assert.equal(init?.method,'POST'); return Response.json({image_id:'uploaded-id'}); }
    const url = new URL(String(input)); assert.equal(url.searchParams.get('image_id'),'uploaded-id'); assert.equal(url.searchParams.get('country'),'ph'); assert.equal(url.searchParams.get('type'),'visual_matches'); assert.equal(url.searchParams.has('url'),false);
    return Response.json({visual_matches:[{title:'Actual shirt',link:'https://example.com/shirt'}]});
  };
  const result=await searchProvider(Buffer.from('image'),'test-key',new AbortController().signal,fake);
  assert.equal(result.products[0]?.title,'Actual shirt'); assert.equal(calls,2);
});
test('provider quota and malformed responses fail without exposing credentials', async () => {
  await assert.rejects(()=>searchProvider(Buffer.from('x'),'secret',new AbortController().signal,async()=>new Response('',{status:429})), /unavailable/);
  await assert.rejects(()=>searchProvider(Buffer.from('x'),'secret',new AbortController().signal,async()=>Response.json({error:'key secret invalid'})), /unavailable/);
});
test('provider JSON must be an object rather than a successful empty fallback', async () => {
  for (const body of [null, [], 'secret provider body', 42, true]) {
    await assert.rejects(() => readJson(Response.json(body)), (error: unknown) =>
      error instanceof ServiceError && error.status === 502 && error.publicMessage === 'Invalid provider response.');
  }
  assert.deepEqual(await readJson(Response.json({shopping_results:[]})), {shopping_results:[]});
});
test('HTTP proxy rejects missing and invalid identity before calling paid provider', async () => {
  let calls=0; const server=makeServer({configured:true, verify:async()=>{throw new Error('bad token');},search:async()=>{calls++;return {};}});
  await new Promise<void>(resolve=>server.listen(0,'127.0.0.1',resolve)); const address=server.address(); assert.ok(address&&typeof address==='object');
  try {
    const url=`http://127.0.0.1:${address.port}/v1/visual-search`;
    assert.equal((await fetch(url,{method:'POST'})).status,401);
    assert.equal((await fetch(url,{method:'POST',headers:{Authorization:'Bearer invalid','X-Firebase-AppCheck':'invalid'}})).status,403);
    assert.equal(calls,0);
  } finally { server.closeAllConnections(); await new Promise<void>(resolve=>server.close(()=>resolve())); }
});
test('authorization has a deadline and cannot hang the request', async () => {
  const server=makeServer({configured:true,verify:()=>new Promise(()=>{}),search:async()=>({})},30);
  await new Promise<void>(resolve=>server.listen(0,'127.0.0.1',resolve)); const address=server.address(); assert.ok(address&&typeof address==='object');
  try {
    const result=await fetch(`http://127.0.0.1:${address.port}/v1/visual-search`,{method:'POST',headers:{Authorization:'Bearer token','X-Firebase-AppCheck':'token'}});
    assert.equal(result.status,504);
  } finally { server.closeAllConnections(); await new Promise<void>(resolve=>server.close(()=>resolve())); }
});
test('unconfigured proxy and non-image inputs fall back without calling provider', async () => {
  let calls=0; const server=makeServer({configured:false,verify:async()=>'alice',search:async()=>{calls++;return {};}});
  await new Promise<void>(resolve=>server.listen(0,'127.0.0.1',resolve)); const address=server.address(); assert.ok(address&&typeof address==='object');
  try {
    const result=await fetch(`http://127.0.0.1:${address.port}/v1/visual-search`,{method:'POST',headers:{Authorization:'Bearer token','X-Firebase-AppCheck':'token'}});
    assert.equal(result.status,503); assert.equal(calls,0);
  } finally { server.closeAllConnections(); await new Promise<void>(resolve=>server.close(()=>resolve())); }
});
test('proxy enforces image type and size and re-encodes before forwarding', async () => {
  const sharp=(await import('sharp')).default;
  let calls=0;
  const server=makeServer({configured:true,verify:async()=>'alice',search:async(image)=>{
    calls++; const metadata=await sharp(image).metadata(); assert.equal(metadata.format,'jpeg'); assert.equal(metadata.exif,undefined); return {products:[]};
  }});
  await new Promise<void>(resolve=>server.listen(0,'127.0.0.1',resolve)); const address=server.address(); assert.ok(address&&typeof address==='object');
  const headers={Authorization:'Bearer token','X-Firebase-AppCheck':'token','Content-Type':'image/jpeg'};
  const url=`http://127.0.0.1:${address.port}/v1/visual-search`;
  try {
    assert.equal((await fetch(url,{method:'POST',headers,body:'not a JPEG'})).status,415);
    assert.equal((await fetch(url,{method:'POST',headers,body:Buffer.alloc(500001)})).status,413);
    const image=await sharp({create:{width:10,height:10,channels:3,background:'#ffffff'}}).jpeg().toBuffer();
    assert.equal((await fetch(url,{method:'POST',headers,body:new Uint8Array(image)})).status,200); assert.equal(calls,1);
  } finally { server.closeAllConnections(); await new Promise<void>(resolve=>server.close(()=>resolve())); }
});
