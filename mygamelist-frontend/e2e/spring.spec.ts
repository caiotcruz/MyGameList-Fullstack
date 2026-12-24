import { test, expect, type Page } from '@playwright/test';
import { setTimeout as delay } from 'node:timers/promises';
import { api, ui, login, logout } from './support';

const inbox = 'http://127.0.0.1:18142/api/v1';
test.setTimeout(180000);

// All three registrations share one IP. Reserve room for CORS preflights
// under the real API's 80 requests / 10 s limit, without disabling it.
const starts:number[] = [];
async function pace() {
  for (;;) {
    const now=Date.now();
    while(starts.length && starts[0]<=now-10500) starts.shift();
    if(starts.length<34){starts.push(now);return;}
    await delay(starts[0]+10500-now);
  }
}
test.beforeEach(async ({page})=>{
  if (!/^mgl-e2e-[a-f0-9]{12}$/.test(process.env.MGL_E2E_STACK || ''))
    throw new Error('Execute npm run e2e:full para criar os serviços descartáveis.');
  // Only local origins. Nothing intercepts or fabricates Spring's responses.
  page.setDefaultTimeout(25000);
  await page.route('**/*', async route => {
    const origin=new URL(route.request().url()).origin;
    if(origin===ui) return route.continue();
    if(origin!==api) return route.abort();
    await pace();
    return route.continue();
  });
});

async function register(page:Page, name:string){
  const email=name.toLowerCase()+'@example.test';
  await page.goto('/register');
  await page.locator('#name').fill(name);
  await page.locator('#reg-email').fill(email);
  await page.locator('#reg-pass').fill('Example414!');
  await page.getByRole('checkbox').check();
  await page.locator('.btn-submit').click();
  await expect(page).toHaveURL(/\/verify\?email=/);
  let code='';
  await expect.poll(async()=>{
    const result=await page.request.get(inbox+'/messages');
    if(!result.ok()) return false;
    const {messages}=await result.json();
    const mail=messages.find((m:{To:{Address:string}[]})=>m.To.some(t=>t.Address===email));
    if(!mail) return false;
    const message=await (await page.request.get(inbox+'/message/'+mail.ID)).json();
    code=message.HTML.match(/>\s*(\d{6})\s*<\/span>/)?.[1] || '';
    return code.length===6;
  },{timeout:60000,intervals:[500,1000,2000],message:'Código não recebido no Mailpit'}).toBe(true);
  await page.locator('#code').fill(code);
  await page.locator('.btn-submit').click();
  await expect(page).toHaveURL('/login');
  await login(page,email);
}

test('cadastro, e-mail pela fila, login e publicação persistida',async({page})=>{
  await register(page,'Luna');
  const text='Minha primeira publicação 🎮';
  await page.getByLabel('Texto da publicação').fill(text);
  await page.getByRole('button',{name:'Publicar',exact:true}).click();
  await expect(page.getByText('Publicação enviada.')).toBeVisible();
  await page.reload();
  await page.getByRole('button',{name:'Só eu',exact:true}).click();
  await expect(page.locator('.post-body')).toHaveText([text]);
  await logout(page);
});

test('lista privada persiste e não pode ser lida por outra conta',async({page})=>{
  await register(page,'Alice');
  await page.locator('.user-avatar-link').click();
  await page.getByRole('button',{name:'+ Nova lista'}).click();
  const dialog=page.getByRole('dialog');
  const title='Biblioteca particular da Alice';
  await dialog.getByLabel('Nome da lista').fill(title);
  await expect(dialog.getByRole('checkbox')).not.toBeChecked();
  await dialog.getByRole('button',{name:'Criar lista'}).click();
  await expect(page).toHaveURL(/\/lists\/\d+$/);
  const path=new URL(page.url()).pathname;
  await page.reload();
  await expect(page.locator('h1')).toHaveText(title);
  await expect(page.locator('.kicker')).toContainText('LISTA PRIVADA');
  await logout(page);
  await register(page,'Bruno');
  const denied=page.waitForResponse(r=>r.url()===api+path && r.request().method()==='GET');
  await page.goto(path);
  const response=await denied;
  expect(response.status()).toBe(404);
  expect(await response.text()).not.toContain(title);
  await expect(page.locator('app-list-page [role=alert]')).toBeVisible();
  await expect(page.getByText(title)).toHaveCount(0);
});
