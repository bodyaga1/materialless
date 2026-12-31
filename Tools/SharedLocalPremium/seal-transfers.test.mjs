import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { generateKeyPairSync, sign, verify } from "node:crypto";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";

const owner = generateKeyPairSync("ec", { namedCurve:"prime256v1" });
const rootPin = owner.publicKey.export({type:"spki",format:"der"}).toString("base64");
const source = readFileSync(new URL("./worker.js",import.meta.url),"utf8")
  .replace(/const transferCatalogueKey = "[^"]+";/, 'const transferCatalogueKey = "' + rootPin + '";');
const {default:worker} = await import("data:text/javascript;base64,"+Buffer.from(source).toString("base64"));
const schema = readFileSync(new URL("./seal-transfers.sql",import.meta.url),"utf8");
const overflow = -(1n<<63n) + 2n*(1n<<52n), pioneerOverflow = overflow+(1n<<52n);
const seal = (kind,n) => "materialless Supporter #"+String(n).padStart(4,"0")+" · 2026-12-29"+(kind ? " · "+kind : "");
const orbit = seal("Orbit",1), guitar = seal("GuitarYui",1), orbit2=seal("Orbit",2);
const row = (id,...captions) => ({id:BigInt(id), badges:captions.map(text=>({doc:0,text}))});
const catalog = (revision,rows) => {
  const sorted = rows.slice().sort((a,b)=>a.id<b.id?-1:a.id>b.id?1:0);
  const bytes = "materialless-badges-v1\n"+revision+"\n"+sorted.map(r=>r.id+r.badges.map(b=>"|"+b.doc+"|"+b.text).join("")+"\n").join("");
  const signature = sign("sha256",Buffer.from(bytes),owner.privateKey).toString("base64");
  // Raw numeric overflow wire ID (not a JS double/string).
  return '{"updated":'+revision+',"users":['+sorted.map(r=>'{"id":'+r.id+',"badges":'+JSON.stringify(r.badges)+'}').join(",")+'],"sig":'+JSON.stringify(signature)+'}';
};

async function setup(t,rows=[row(10,orbit,seal("",4),seal("NewYear2027",1)),row(overflow+10n,guitar),row(pioneerOverflow+10n,seal("Pioneer",1)),row(14,orbit2)], migrate=true) {
  const sqlite=new DatabaseSync(":memory:");
  sqlite.exec("CREATE TABLE sessions(token_hash TEXT, telegram_user_id INTEGER)");
  if(migrate){sqlite.exec(schema);sqlite.exec(schema);}
  const DB={
    prepare(sql) {
      function stmt(args) {return {sql,args, async first(){return sqlite.prepare(sql).get(...args);},
        async all(){return {results:sqlite.prepare(sql).all(...args)};},
        async run(){return {meta:sqlite.prepare(sql).run(...args)};}};}
      return {...stmt([]),bind(...args){return stmt(args);}};
    },
    async batch(statements) {
      sqlite.exec("BEGIN");
      try {const result=statements.map(({sql,args})=>({results:sqlite.prepare(sql).all(...args)}));sqlite.exec("COMMIT");return result;}
      catch(e){sqlite.exec("ROLLBACK");throw e;}
    }
  };
  for (const id of [10,11,12,13,14,15]) {
    const hash=Buffer.from(await crypto.subtle.digest("SHA-256",new TextEncoder().encode("tok"+id))).toString("hex");
    sqlite.prepare("INSERT INTO sessions VALUES (?,?)").run(hash,id);
  }
  const transferKey=generateKeyPairSync("ec",{namedCurve:"prime256v1"});
  const env={DB,SEAL_TRANSFER_ISSUER_PKCS8:transferKey.privateKey.export({type:"pkcs8",format:"der"}).toString("base64")};
  let revision=100, payload=catalog(revision,rows), time=Date.parse("2026-12-29T12:00:00Z");
  let onFetch=null, fetches=0, fallbackPayload=null, primaryUnavailable=false;
  t.mock.method(Date,"now",()=>time);
  t.mock.method(globalThis,"fetch",async url=>{
    assert.match(url,/^https:\/\/raw\.githubusercontent\.com\/bodyaga1\/materialless-badges\/(?:main|refs\/heads\/main)\/badges\.json\?ml_transfer=/);
    fetches++;
    if(onFetch)onFetch();
    const fallback=url.includes("/refs/heads/main/");
    if (primaryUnavailable && !fallback) return new Response("temporary", {status:503});
    return new Response(fallback && fallbackPayload !== null ? fallbackPayload : payload,{status:200});
  });
  const call=async(path,id=0,body)=>{
    const response=await worker.fetch(new Request("https://worker.test/v1/seals/transfers/"+path,{
      method:body===undefined?"GET":"POST",headers:id?{Authorization:"Bearer tok"+id}:{},body:body===undefined?undefined:JSON.stringify(body)
    }),env);
    return {status:response.status,...await response.json()};
  };
  const make=(sender,recipient,caption,id=crypto.randomUUID())=>call("offer",sender,{recipient,caption,id});
  const proofValid=p=>{
    const canonical="materialless-seal-transfer-v1\n"+[p.revision,p.catalogue,p.version,p.issued,p.expires].join("\n")+"\n"+
      p.rows.map(r=>[r.origin,r.caption,r.holder,r.sequence,r.invalidated].join("|")+"\n").join("");
    return verify("sha256",Buffer.from(canonical),transferKey.publicKey,Buffer.from(p.signature,"base64"));
  };
  return {sqlite,env,call,make,proofValid,fetchCount:()=>fetches,
    advance(ms){time+=ms;},update(newRows){payload=catalog(++revision,newRows);},
    forge(text){payload=text;},setFetch(fn){onFetch=fn;},old(){payload=catalog(100,rows);},
    fallbackUnavailable(value){primaryUnavailable=value;},fallback(rows){fallbackPayload=catalog(revision,rows);}};
}

test("public proof fails closed until transfer schema is installed, then recovers without linking", async t=>{
  const {sqlite,call,proofValid}=await setup(t,undefined,false);
  assert.equal((await call("proof")).status,500);
  sqlite.exec(schema);
  sqlite.exec(schema);
  const proof=await call("proof");
  assert.equal(proof.status,200);
  assert.ok(proofValid(proof));
  assert.deepEqual(proof.rows,[]);
  assert.equal((await call("inbox")).status,401);
});

test("two-party transfer, lossless guitar overflow, preservation, private pending, replay and re-gifting", async t=>{
  const {sqlite,env,call,make,proofValid,fetchCount,advance}=await setup(t);
  const secret=env.SEAL_TRANSFER_ISSUER_PKCS8;
  delete env.SEAL_TRANSFER_ISSUER_PKCS8;
  assert.equal((await call("proof")).status,503);
  env.SEAL_TRANSFER_ISSUER_PKCS8=secret;env.NEW_YEAR_ISSUER_PKCS8=secret;
  assert.equal((await call("proof")).status,503);
  delete env.NEW_YEAR_ISSUER_PKCS8;
  const initial=await call("proof");assert.equal(initial.status,200);assert.ok(proofValid(initial));assert.deepEqual(initial.rows,[]);
  assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM ml_seal_transfer_origins").get().n,3);
  assert.equal((await call("proof")).version,initial.version);assert.equal(fetchCount(),1);
  assert.equal((await call("inbox")).status,401);
  assert.equal((await make(10,10,orbit)).status,400);
  assert.equal((await make(10,999,orbit)).error,"recipient_unlinked");
  assert.equal((await make(10,11,seal("NewYear2027",1))).status,400);
  assert.equal((await make(10,11,seal("Pioneer",1))).status,400);
  assert.equal((await make(10,11,seal("",4))).status,400);
  const requestId=crypto.randomUUID(), offer=await make(10,11,orbit,requestId);
  assert.equal(offer.status,200);assert.equal(offer.offer.state,"pending");
  assert.equal((await make(10,11,orbit,requestId)).offer.id,requestId);
  assert.equal((await make(10,12,orbit,requestId)).status,409);
  assert.equal((await make(10,12,orbit)).status,409);
  assert.equal((await call("inbox",12)).offers.length,0);
  assert.equal((await call("inbox",11)).offers[0].sender,10);
  assert.equal(JSON.stringify(await call("proof")).includes(requestId),false);
  assert.equal(sqlite.prepare("SELECT holder FROM ml_seal_transfer_effective WHERE caption=?").get(orbit).holder,10);
  assert.equal((await call("accept",10,{id:requestId})).status,404);
  assert.equal((await call("accept",12,{id:requestId})).status,404);
  const accepts=await Promise.all([call("accept",11,{id:requestId}),call("accept",11,{id:requestId})]);
  for(const a of accepts){assert.equal(a.status,200);assert.ok(proofValid(a.proof));assert.equal(a.offer.state,"accepted");}
  assert.equal(accepts[0].proof.rows[0].holder,11);assert.equal(accepts[0].proof.rows[0].caption,orbit);
  assert.equal(accepts[0].proof.rows[0].sequence,1);
  assert.equal(sqlite.prepare("SELECT holder FROM ml_seal_transfer_effective WHERE caption=?").get(orbit).holder,11);
  assert.equal((await make(10,12,orbit)).status,409);
  assert.equal((await make(11,14,orbit)).status,409); // recipient already owns Orbit
  advance(60_000);
  const onward=await make(11,12,orbit);assert.equal(onward.status,200);
  const second=await call("accept",12,{id:onward.offer.id});assert.ok(proofValid(second.proof));
  assert.equal(second.proof.rows[0].sequence,2);assert.equal(second.proof.rows[0].holder,12);
  assert.equal((await call("accept",11,{id:requestId})).proof.rows[0].holder,12);
  const guit=await make(10,11,guitar);assert.equal(guit.status,200);
  const got=await call("accept",11,{id:guit.offer.id});assert.equal(got.status,200);assert.ok(proofValid(got.proof));
  assert.equal(got.proof.rows.find(r=>r.caption===guitar).holder,11);
});

test("race for one same-kind recipient, stale sender/recipient session, cancellation and expiry",async t=>{
  const {sqlite,call,make,setFetch,advance}=await setup(t);
  const left=await make(10,11,orbit),right=await make(14,11,orbit2);
  assert.equal(left.status,200);assert.equal(right.status,200);
  const both=await Promise.all([call("accept",11,{id:left.offer.id}),call("accept",11,{id:right.offer.id})]);
  assert.deepEqual(both.map(r=>r.status).sort(),[200,409]);
  assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM ml_seal_transfer_effective WHERE holder=11 AND kind='Orbit'").get().n,1);
  const pending=await make(10,12,guitar);assert.equal(pending.status,200);
  sqlite.prepare("DELETE FROM sessions WHERE telegram_user_id=10").run();
  assert.equal((await call("accept",12,{id:pending.offer.id})).status,409);
  assert.equal((await call("decline",12,{id:pending.offer.id})).offer.state,"declined");
  assert.equal(sqlite.prepare("SELECT holder FROM ml_seal_transfer_effective WHERE caption=?").get(guitar).holder,10);
  // Revoke recipient after initial auth but during fresh catalogue fetch.
  await call("cancel",14,{id:right.offer.id});
  const owner=sqlite.prepare("SELECT holder FROM ml_seal_transfer_effective WHERE caption=?").get(orbit2).holder;
  const newOffer=await make(owner,13,orbit2);assert.equal(newOffer.status,200);
  setFetch(()=>sqlite.prepare("DELETE FROM sessions WHERE telegram_user_id=13").run());
  assert.equal((await call("accept",13,{id:newOffer.offer.id})).status,401);
  setFetch(null);
  advance(24*60*60_000+1);
  assert.equal((await call("inbox",owner)).offers.find(x=>x.id===newOffer.offer.id).state,"expired");
  assert.notEqual(sqlite.prepare("SELECT holder FROM ml_seal_transfer_effective WHERE caption=?").get(orbit2).holder,13);
});

test("fresh owner signature, rollback prevention, revocation tombstone and duplicate-kind rejection",async t=>{
  const {sqlite,call,make,update,forge,old,advance}=await setup(t);
  const a=await make(10,11,orbit);
  assert.equal((await call("accept",11,{id:a.offer.id})).status,200);
  const before=await make(11,12,orbit);assert.equal(before.status,200);
  // Remove original root before the second acceptance.
  update([row(overflow+10n,guitar),row(14,orbit2)]);
  assert.equal((await call("accept",12,{id:before.offer.id})).status,409);
  const revoked=await call("proof");assert.equal(revoked.rows.find(x=>x.caption===orbit).invalidated,1);
  assert.equal(sqlite.prepare("SELECT 1 FROM ml_seal_transfer_effective WHERE caption=?").get(orbit),undefined);
  update([row(10,orbit),row(overflow+10n,guitar),row(14,orbit2)]);
  assert.equal((await make(10,13,orbit)).status,409); // same root reintroduced; tombstone remains
  update([row(10,orbit,orbit2),row(overflow+10n,guitar)]);
  assert.equal((await make(10,13,orbit)).status,409); // duplicate kind rejected
  assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM ml_seal_transfer_origins WHERE kind='Orbit'").get().n,0);
  old();assert.equal((await make(10,13,guitar)).status,503); // older signed catalogue not accepted
  forge('{"updated":999,"users":[],"sig":"AAAA"}');
  assert.equal((await make(10,13,guitar)).status,503); // invalid owner signature
  advance(31_000);assert.equal((await call("proof")).status,503);
});

test("reserved zero is not a transferable origin and blocks ordinary gifts of the same kind", async t=>{
  const zero=seal("Orbit",0), gold=seal("SupporterGold",0), diamond=seal("SupporterDiamond",0), silver=seal("SupporterSilver",0);
  const tierOverflow=pioneerOverflow+(1n<<52n);
  const {sqlite,call,make,update,advance}=await setup(t,[row(10,orbit),row(14,zero),row(tierOverflow+14n,gold,diamond,silver)]);
  assert.equal((await call("proof")).status,200);
  assert.equal(sqlite.prepare("SELECT COUNT(*) AS n FROM ml_seal_transfer_origins").get().n,1);
  assert.equal((await make(14,11,zero)).status,400);
  assert.equal((await make(14,11,gold)).status,400);
  assert.equal((await make(14,11,diamond)).status,400);
  assert.equal((await make(14,11,silver)).status,400);
  assert.equal((await make(10,14,orbit)).status,409);
  const pending=await make(10,11,orbit);assert.equal(pending.status,200);
  // A fresh official #0000 grant to recipient before acceptance blocks the offer.
  update([row(10,orbit),row(11,zero),row(tierOverflow+11n,gold,diamond,silver)]);
  assert.equal((await call("accept",11,{id:pending.offer.id})).status,409);
  assert.equal((await call("cancel",10,{id:pending.offer.id})).status,200);
  const next=await make(10,12,orbit);assert.equal(next.status,200);
  assert.equal((await call("accept",12,{id:next.offer.id})).status,200);
  update([row(10,orbit),row(12,zero)]);
  advance(60_000);
  const proof=await call("proof");assert.equal(proof.status,200);
  assert.equal(proof.rows[0].invalidated,1);
});

test("proof recovers from an unavailable or stale raw CDN without rolling back signed head", async t => {
  const {sqlite,call,proofValid,advance,update,old,fallback,fallbackUnavailable}=await setup(t);
  const initial=await call("proof"); assert.equal(initial.status,200);
  advance(31_000); update([row(10,orbit),row(14,orbit2)]);
  fallback([row(10,orbit),row(14,orbit2)]);
  fallbackUnavailable(true);
  const next=await call("proof");
  assert.equal(next.status,200); assert.ok(proofValid(next)); assert.equal(next.revision,101);
  advance(31_000); fallbackUnavailable(false); old();
  const recovered=await call("proof");
  assert.equal(recovered.status,200); assert.ok(proofValid(recovered)); assert.equal(recovered.revision,101);
  assert.equal(sqlite.prepare("SELECT revision FROM ml_seal_transfer_head").get().revision,101);
});
