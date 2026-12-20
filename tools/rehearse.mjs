// Node 22+. Only loopback is allowed. Do not commit the generated account file.
import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';

const live = process.argv[2] === '--seed-volnet';
const base = 'http://127.0.0.1:' + (live ? '8080' : '18085') + '/api/v1';
const roles = ['organizer', 'coordinator', 'volunteer'];
const suffix = randomBytes(4).toString('hex');
const credentials = live ? '.env.demo.local' : 'target/rehearsal-'+suffix+'.json';
const accounts = Object.fromEntries(roles.map(role => [role, {
  email: role + '-' + suffix + '@example.invalid',
  password: randomBytes(24).toString('hex')
}]));
writeFileSync(credentials, JSON.stringify(accounts, null, 2), {flag: 'wx', mode: 0o600});
let token;
async function call(path, body, method = body === undefined ? 'GET' : 'POST') {
  const headers = token ? {Authorization:'Bearer '+token} : {};
  if (body && !(body instanceof FormData)) headers['Content-Type']='application/json';
  const res = await fetch(base+path, {headers,method,redirect:'error',
    body:body instanceof FormData ? body : JSON.stringify(body)});
  const result=await res.json();
  if (!res.ok) throw Error(path+' '+res.status+' '+result.message);
  return result.data;
}
async function login(role) {
  token=undefined;
  token=(await call('/auth/login',accounts[role])).accessToken;
}
const ids={};
for (const role of roles) {
  ids[role]=await call('/auth/register',{...accounts[role],displayName:'Demo '+role});
}
await login('organizer');
const orgId=await call('/organizations',{name:'Volnet Demo '+suffix});
await call('/organizations/'+orgId+'/members',{userId:ids.coordinator,role:'COORDINATOR'});
const member=(await call('/organizations/'+orgId+'/members')).find(m=>m.userId===ids.coordinator);
const sat=new Date();
sat.setUTCHours(0,0,0,0);
sat.setUTCDate(sat.getUTCDate()+13-sat.getUTCDay());
const at=minutes=>new Date(sat.getTime()+minutes*60000).toISOString();
const event=await call('/events',{orgId,title:'Volunteer weekend · '+suffix,location:'Chișinău',
  description:'Fictional demonstration event',starts:at(0),ends:at(2880),zone:'UTC',visibility:'PUBLIC'});
const path='/events/'+event.id;
await call(path+'/coordinators',{memberId:member.id});
await call(path+'/publish',{});
for (const name of ['voluntari.demo.csv','ture.csv']) {
  for(const stage of ['/preview','']){
    const form=new FormData();
    form.append('file',new Blob([readFileSync(resolve('src/test/resources',name))],{type:'text/csv'}),name);
    const result=await call(path+'/imports'+stage,form);
    if(name==='ture.csv')assert.deepEqual([result.shifts,result.minimum,result.maximum],[14,83,132]);
    else assert.deepEqual([result.registrations,result.uniqueVolunteers,result.duplicateRows],[7,5,2]);
  }
}
await login('volunteer');
const application=await call(path+'/applications',{availability:'sat morning',preference:'Înregistrare'});
await login('organizer');
await call('/applications/'+application+'/approve',{});
const preview=await call(path+'/assignments/generate',{});
await call(path+'/schedule/confirm',{versionId:preview.versionId});
await call(path+'/schedule/publish',{});
await login('coordinator');
const shift=(await call(path+'/assignments')).find(a=>a.displayName==='Demo volunteer');
assert.equal(shift.code,'T01');
if(!live){
  const action='/assignments/'+shift.id;
  await call(action+'/check-in?at='+at(510),{});
  await call(action+'/check-out?at='+at(720),{});
  await call(action+'/rating',{score:5},'PUT');
  await login('volunteer');
  assert.equal((await call('/me/statistics'))[0].xp,35);
}
token=undefined;
const schedule=await call('/public'+path+'/schedule');
assert.equal(schedule.length,14);
assert.equal(schedule.find(s=>s.shiftId==='T01').workedMinutes,live?0:210);
assert.doesNotMatch(JSON.stringify(schedule),/email|phone|rating|penalty|@/i);
console.log('Verified',event.title,'event ID',event.id,'schedule size',schedule.length,'credentials in',credentials);
