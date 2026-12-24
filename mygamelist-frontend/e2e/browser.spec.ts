import { test as base, expect, type Page } from '@playwright/test';
import { api, ui, login, logout } from './support';
import { LEGAL_VERSION } from '../src/app/pages/legal/edition';

class Scenario {
  calls: {path:string; data:any; params:URLSearchParams}[] = [];
  failures: string[] = [];
  expired = false;
  saved = false;
  read = false;
  policy = 'PEOPLE_I_FOLLOW';
  user = { id: 1, name:'Alice', level:1, experience:0, theme:'TEAL' };
  async install(page:Page) {
    page.on('pageerror', e => this.failures.push(e.message));
    await page.route('**/*', async route => {
      const request = route.request();
      const url = new URL(request.url());
      if (url.origin === ui) return route.continue();
      if (url.origin !== api) return route.abort();
      const path = request.method()+' '+url.pathname;
      const data = request.postData() ? request.postDataJSON() : null;
      this.calls.push({path,data,params:url.searchParams});
      const reply = (json:unknown,status=200) => route.fulfill({json,status});
      if (!url.pathname.startsWith('/auth/') && request.headers()['authorization'] !== 'Bearer demo') {
        this.failures.push('Sem token: '+path);
        return reply({},401);
      }
      switch (path) {
        case 'POST /auth/google/start': return reply({clientId:'',nonce:''});
        case 'POST /auth/register': return reply({message:'OK'});
        case 'POST /auth/verify': return data.codigo==='123456' ? reply({message:'OK'}) : reply({message:'Código inválido ou expirado.'},400);
        case 'POST /auth/login': return data.password==='Example414!'
          ? reply({data:{name:'Alice',userId:1,token:'demo'}})
          : reply({message:'E-mail ou senha inválidos.'},401);
        case 'GET /users/1': return reply(this.user);
        case 'GET /safety/me': return reply({moderator:false,role:'USER',messagePolicy:this.policy,showExplicit:false});
        case 'PUT /safety/preferences': this.policy=data.messagePolicy; return reply({});
        case 'GET /account/legal': return reply({version:LEGAL_VERSION,acceptedAt:'2026-12-22T14:00:00Z'});
        case 'GET /recap': return reply({current:2026,years:[],preview:false,released:false});
        case 'GET /messages/unread-count': return reply(0);
        case 'GET /notifications/unread-count': return reply(this.read?0:1);
        case 'GET /notifications': return reply([{id:8,actor:{id:2,name:'Bruno'},type:'FOLLOW',read:this.read,createdAt:'2026-12-22T14:00:00Z'}]);
        case 'PUT /notifications/8/read': this.read=true;return reply({});
        case 'GET /community/activities': return reply({items:[],hasMore:false,nextCursor:null});
        case 'GET /community/users/1/list': return reply(this.saved?[{game:{rawgId:42,title:'Lunar'}}]:[]);
        case 'GET /safety/blocks':
        case 'GET /games/trending': return reply([]);
        case 'GET /games/recommendations': return reply({genres:[],games:[]});
        case 'GET /games/search': return this.expired?reply({},401):reply({items:[{id:42,name:'Lunar',released:'2024-01-01'}],more:false});
        case 'GET /games/42/platform-options': return reply({known:true,platforms:['NINTENDO']});
        case 'POST /my-games':
          if (this.calls.filter(c=>c.path===path).length===1) return reply({},503);
          this.saved=true;return reply({});
        default: this.failures.push(path);return reply({},404);
      }
    });
  }
}

const test=base.extend<{scenario:Scenario}>({
  scenario:[async({page},use)=>{
    const scenario=new Scenario();
    await scenario.install(page);
    await use(scenario);
    expect(scenario.failures).toEqual([]);
  },{auto:true}]
});

test('cadastro exige aceite e permite corrigir o código', async({page,scenario})=>{
  await page.goto('/register');
  await page.locator('#name').fill('Alice');
  await page.locator('#reg-email').fill('alice@example.test');
  await page.locator('#reg-pass').fill('Example414!');
  const submit=page.locator('.btn-submit');
  await expect(submit).toBeDisabled();
  await page.getByRole('checkbox').check();
  await submit.click();
  await expect(page).toHaveURL(/\/verify\?email=/);
  expect(scenario.calls.find(c=>c.path==='POST /auth/register')?.data.acceptedVersion).toBe(LEGAL_VERSION);
  await page.locator('#code').fill('000000');
  await submit.click();
  await expect(page.getByText('Código inválido ou expirado.')).toBeVisible();
  await page.locator('#code').fill('123456');
  await submit.click();
  await expect(page).toHaveURL('/login');
});

test('rota protegida, senha inválida, troca de idioma e logout',async({page})=>{
  await page.goto('/home');
  await expect(page).toHaveURL('/login');
  await page.locator('#email').fill('alice@example.test');
  await page.locator('#password').fill('nao-valida');
  await page.locator('.btn-submit').click();
  await expect(page.getByText('E-mail ou senha inválidos.')).toBeVisible();
  await page.getByRole('button',{name:'English'}).click();
  await expect(page.locator('#email')).toHaveValue('alice@example.test');
  await expect(page.getByText('Invalid email or password.')).toBeVisible();
  await login(page);
  await page.goto('/admin');
  await expect(page).toHaveURL('/home');
  await logout(page);
  await page.goto('/privacy');
  await expect(page).toHaveURL('/login');
  await expect(page.locator('html')).toHaveAttribute('lang','en-US');
});

test('notificação visível na primeira abertura e marcada como lida',async({page,scenario})=>{
  await login(page);
  await page.getByRole('button',{name:'Notificações'}).click();
  await expect(page.locator('.notif-item')).toContainText('Bruno começou a te seguir');
  await expect.poll(()=>scenario.read).toBe(true);
  await expect(page.locator('.badge-dot')).toHaveCount(0);
});

test('preferência de mensagens persiste ao recarregar',async({page})=>{
  await login(page);
  await page.goto('/privacy');
  const select=page.locator('#message-policy');
  await select.selectOption('NOBODY');
  await page.getByRole('button',{name:'Salvar preferência'}).click();
  await expect(page.getByText('Preferência salva.')).toBeVisible();
  await page.reload();
  await expect(select).toBeEnabled();
  await expect(select).toHaveValue('NOBODY');
});

test('filtros chegam à busca e sessão expirada volta ao login',async({page,scenario})=>{
  await login(page);
  await page.goto('/search');
  await page.getByRole('button',{name:'Abrir filtros de jogos'}).click();
  const modal=page.getByRole('dialog');
  await modal.getByLabel('Console / sistema').selectOption('NINTENDO');
  await modal.getByLabel('Metacritic mínimo').selectOption({label:'80 / 100'});
  await modal.getByRole('button',{name:'Aplicar filtros'}).click();
  await expect(page.locator('.game-title')).toHaveText('Lunar');
  const params=scenario.calls.find(c=>c.path==='GET /games/search')!.params;
  expect(params.get('console')).toBe('NINTENDO');
  expect(params.get('minMetacritic')).toBe('80');
  scenario.expired=true;
  await page.getByLabel('Pesquisar',{exact:true}).fill('outro');
  await expect(page).toHaveURL('/login');
  expect(await page.evaluate(()=>localStorage.getItem('token'))).toBeNull();
});

test('review longa sobrevive a 503 e recarga; plataforma e privacidade preservadas',async({page,scenario})=>{
  await login(page);
  const review='Uma jornada 🌙 com acentos. '.repeat(260);
  const open=async()=>{
    await page.getByLabel('Pesquisar',{exact:true}).fill('Lunar');
    await page.locator('.btn-add-list').click();
  };
  await page.goto('/search');
  await open();
  const modal=page.locator('.modal-glass-card');
  await modal.locator('.select-container select').selectOption('COMPLETED');
  await modal.locator('textarea').fill(review);
  const platform=modal.locator('.platform-field select');
  await expect(platform.locator('option')).toHaveText(['Não informar','Nintendo']);
  await platform.selectOption({label:'Nintendo'});
  await modal.locator('.privacy-field input').check();
  await modal.locator('.btn-save-neon').click();
  await expect(modal.getByRole('alert')).toContainText('temporariamente indisponível');
  await page.reload();
  await open();
  await expect(modal.locator('textarea')).toHaveValue(review);
  await expect(modal.locator('.privacy-field input')).toBeChecked();
  await modal.locator('.btn-save-neon').click();
  await expect(page.locator('.btn-add-list')).toBeDisabled();
  const writes=scenario.calls.filter(c=>c.path==='POST /my-games');
  expect(writes).toHaveLength(2);
  expect(writes[1].data).toMatchObject({rawgId:42,platform:'NINTENDO',status:'COMPLETED',isHidden:true,review});
  expect(await page.evaluate(()=>sessionStorage.getItem('mgl:review-draft:1:42'))).toBeNull();
});
