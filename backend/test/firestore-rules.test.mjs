import {readFile} from 'node:fs/promises';
import {before, after, beforeEach, test} from 'node:test';
import assert from 'node:assert/strict';
import {initializeTestEnvironment, assertFails, assertSucceeds} from '@firebase/rules-unit-testing';
import {doc, setDoc, getDoc, deleteDoc, collection, getDocs, serverTimestamp, updateDoc} from 'firebase/firestore';
let env;
before(async()=>{ env=await initializeTestEnvironment({projectId:'demo-fitme-rules',firestore:{host:'127.0.0.1',port:8085,rules:await readFile(new URL('../../firestore.rules',import.meta.url),'utf8')}}); });
beforeEach(async()=>{await env.clearFirestore();});
after(async()=>{await env?.cleanup();});
const db=(uid, verified=true)=>env.authenticatedContext(uid,{email_verified:verified}).firestore();
const scan=()=>({schemaVersion:1,createdAt:serverTimestamp(),model:'test-model',analysisJson:'{}'});
const profile=()=>({displayName:'Alice',schemaVersion:1,createdAt:serverTimestamp(),updatedAt:serverTimestamp()});
test('profile creation and own reads work; another UID and anonymous users are denied',async()=>{
  await assertSucceeds(setDoc(doc(db('alice'),'users/alice'),profile()));
  await assertSucceeds(getDoc(doc(db('alice'),'users/alice')));
  await assertFails(getDoc(doc(db('bob'),'users/alice')));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(),'users/alice')));
  await assertFails(setDoc(doc(db('bob'),'users/alice'),profile()));
});
test('unverified account may repair its profile but cannot read or save private scans',async()=>{
  const user=db('alice',false);
  await assertSucceeds(setDoc(doc(user,'users/alice'),profile()));
  await assertFails(setDoc(doc(user,'users/alice/scans/one'),scan()));
  await assertFails(getDocs(collection(user,'users/alice/scans')));
});
test('scan history and deletion are restricted to owner, including list queries',async()=>{
  await assertSucceeds(setDoc(doc(db('alice'),'users/alice/scans/one'),scan()));
  assert.equal((await assertSucceeds(getDocs(collection(db('alice'),'users/alice/scans')))).size,1);
  await assertFails(getDocs(collection(db('bob'),'users/alice/scans')));
  await assertFails(deleteDoc(doc(db('bob'),'users/alice/scans/one')));
  await assertSucceeds(deleteDoc(doc(db('alice'),'users/alice/scans/one')));
});
test('favorites cannot be read or modified by a different account',async()=>{
  const value={schemaVersion:1,savedAt:serverTimestamp(),recordJson:'{"kind":"SEARCH"}'};
  await assertSucceeds(setDoc(doc(db('alice'),'users/alice/favorites/item'),value));
  await assertFails(getDoc(doc(db('bob'),'users/alice/favorites/item')));
  await assertFails(setDoc(doc(db('bob'),'users/alice/favorites/item'),value));
  await assertSucceeds(deleteDoc(doc(db('alice'),'users/alice/favorites/item')));
});
test('unexpected fields, password storage and oversized scans are rejected',async()=>{
  await assertFails(setDoc(doc(db('alice'),'users/alice'),{...profile(),password:'no-plaintext-passwords'}));
  await assertFails(setDoc(doc(db('alice'),'users/alice/scans/one'),{...scan(),imageUrl:'https://example.com/private.jpg'}));
  await assertFails(setDoc(doc(db('alice'),'users/alice/scans/one'),{...scan(),analysisJson:'x'.repeat(60001)}));
  await assertFails(setDoc(doc(db('alice'),'public/anything'),{data:true}));
});
test('shopping snapshots fit the existing scan fields and favorite size and verification limits remain enforced',async()=>{
  const payload=JSON.stringify({storageVersion:2,analysis:{status:'OK'},shopping:[{itemId:'shirt',products:[{url:'https://shop.example.com/item'}]}]});
  await assertSucceeds(setDoc(doc(db('alice'),'users/alice/scans/shopping'),{...scan(),analysisJson:payload}));
  await assertFails(setDoc(doc(db('alice'),'users/alice/scans/extra'),{...scan(),shopping:[]}));
  await assertFails(setDoc(doc(db('alice'),'users/alice/favorites/large'),{schemaVersion:1,savedAt:serverTimestamp(),recordJson:'x'.repeat(12001)}));
  await assertFails(setDoc(doc(db('alice',false),'users/alice/favorites/unverified'),{schemaVersion:1,savedAt:serverTimestamp(),recordJson:'{}'}));
});
test('style preferences synchronize while creation timestamp is immutable',async()=>{
  const user=db('alice'); const ref=doc(user,'users/alice'); await setDoc(ref,profile());
  await assertSucceeds(updateDoc(ref,{stylePreferences:['Formal','Minimalist'],updatedAt:serverTimestamp()}));
  await assertFails(updateDoc(ref,{stylePreferences:['arbitrary-style'],updatedAt:serverTimestamp()}));
  await assertFails(updateDoc(ref,{createdAt:serverTimestamp(),updatedAt:serverTimestamp()}));
});
