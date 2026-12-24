import { spawn } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';

const cwd = fileURLToPath(new URL('../',import.meta.url));
const project = 'mgl-e2e-'+randomBytes(6).toString('hex');
const compose = ['compose','--project-name',project,'--file','e2e/compose.yaml'];
const env = { ...process.env, COMPOSE_DISABLE_ENV_FILE:'1',
  MGL_TEST_PASS:randomBytes(24).toString('hex'),
  MGL_TEST_KEY:randomBytes(32).toString('base64'),
  MGL_TEST_JWT:randomBytes(48).toString('hex')
};
delete env.COMPOSE_ENV_FILES;

let active;
let cancelled = false;
function run(command,args,environment=env) {
  return new Promise((resolve,reject)=>{
    active=spawn(command,args,{cwd,env:environment,stdio:'inherit'});
    active.once('error',reject);
    active.once('close',code=>{
      active=undefined;
      if(code===0) resolve();
      else reject(new Error(command+' terminou com código '+code));
    });
  });
}
const docker=(...args)=>run('docker',[...compose,...args]);
for (const signal of ['SIGINT','SIGTERM']) process.once(signal,()=>{
  cancelled=true;
  active?.kill();
});
async function ready(){
  const until=Date.now()+180000;
  while(!cancelled && Date.now()<until){
    try {
      const res=await fetch('http://127.0.0.1:18141/readyz',{signal:AbortSignal.timeout(2500)});
      if(res.ok && (await res.json()).status==='UP') return;
    } catch { /* Spring is starting. */ }
    await delay(2000);
  }
  throw new Error('API de teste não ficou pronta ou execução interrompida.');
}

console.log('Projeto descartável:',project);
try {
  await docker('config','--quiet');
} catch {
  console.error('Confira se Docker Desktop e Docker Compose v2 estão instalados e disponíveis no terminal.');
  process.exit(1);
}
try {
  await docker('up','--build','--detach','--wait','--wait-timeout','240');
  await ready();
  if(cancelled) throw new Error('Interrompido');
  await run(process.execPath,['node_modules/@playwright/test/cli.js','test','--project=spring'],
    {...process.env,MGL_E2E_STACK:project});
} catch(err) {
  if(!cancelled) await docker('logs','--tail','60','api').catch(()=>{});
  throw err;
} finally {
  await docker('down','--volumes','--timeout','10','--rmi','local');
}
