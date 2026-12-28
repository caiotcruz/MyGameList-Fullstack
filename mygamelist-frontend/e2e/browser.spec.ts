import axe from 'axe-core';
import { test as base, expect, type Page } from '@playwright/test';
import { api, ui, login, logout } from './support';
import { LEGAL_VERSION } from '../src/app/pages/legal/edition';

declare global { interface Window { axe: typeof axe } }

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
        case 'PUT /notifications/read-all': this.read=true;return reply({});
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
  await expect(page.locator('.notification-count')).toHaveText('1');
  await page.getByRole('button',{name:'Notificações'}).click();
  await expect(page.locator('.notif-item')).toContainText('Bruno começou a te seguir');
  await expect.poll(()=>scenario.read).toBe(true);
  await expect(page.locator('.notification-count')).toHaveCount(0);
  expect(scenario.calls.filter(c=>c.path==='PUT /notifications/read-all').map(c=>c.params.get('through'))).toEqual(['8']);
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

test('teclado: atalho, foco de rota e notificações', async ({page}) => {
  await login(page);
  await page.goto('/search');
  await expect(page.locator('.open-filters')).toBeVisible();
  await page.keyboard.press('Tab');
  await expect(page.locator('.skip-link')).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('#content')).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(page.getByLabel('Pesquisar',{exact:true})).toBeFocused();
  const bell = page.getByRole('button',{name:'Notificações'});
  await bell.press('Space');
  const notice = page.locator('.notif-item');
  await expect(notice).toBeVisible();
  await page.keyboard.press('Tab');
  await expect(notice).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(bell).toBeFocused();
  await expect(bell).toHaveAttribute('aria-expanded','false');
  await page.locator('nav a[href="/home"].nav-item').press('Enter');
  await expect(page).toHaveURL('/home');
  await expect(page.locator('#content')).toBeFocused();
});

test('teclado: diálogos, campos e retorno ao botão de origem', async ({page}) => {
  await login(page);
  await page.goto('/search');
  const filters = page.locator('.open-filters');
  await filters.press('Enter');
  await expect(page.getByRole('dialog')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(filters).toBeFocused();
  await page.getByLabel('Pesquisar',{exact:true}).fill('Lunar');
  const add = page.locator('.btn-add-list');
  await add.press('Space');
  const modal = page.getByRole('dialog',{name:'Adicionar Jogo'});
  await expect(modal).toBeVisible();
  await expect(modal.getByLabel('Status',{exact:true})).toBeFocused();
  await page.keyboard.press('ArrowDown');
  await expect(modal.getByLabel('Nota',{exact:true})).toBeVisible();
  await page.keyboard.press('Tab');
  await expect(modal.getByLabel('Nota',{exact:true})).toBeFocused();
  await page.keyboard.press('Shift+Tab');
  await expect(modal.getByLabel('Status',{exact:true})).toBeFocused();
  await modal.getByLabel('Review',{exact:true}).fill('Minha experiência');
  await page.keyboard.press('Escape');
  await expect(add).toBeFocused();
  await add.press('Enter');
  await expect(modal.getByLabel('Review',{exact:true})).toHaveValue('Minha experiência');
});

test('acessibilidade: entrada, cadastro, início, busca e inclusão de jogo', async ({page}) => {
  async function scan(screen: string) {
    await test.step(screen, async () => {
      if (!await page.evaluate(() => 'axe' in window)) {
        await page.addScriptTag({content: axe.source});
      }
      const findings = await page.evaluate(async () => {
        const scanner = window.axe;
        const result = await scanner.run(document, {
          runOnly: ['wcag2a','wcag2aa','wcag21a','wcag21aa']
        });
        return result.violations.map(v => ({
          rule: v.id, help: v.helpUrl, elements: v.nodes.map(n => n.target)
        }));
      });
      expect.soft(findings, screen).toEqual([]);
    });
  }

  await page.emulateMedia({reducedMotion:'reduce'});
  await page.goto('/login');
  await expect(page.locator('#email')).toBeVisible();
  await scan('Login');
  await page.goto('/register');
  await expect(page.locator('#reg-email')).toBeVisible();
  await scan('Cadastro');
  await login(page);
  await expect(page.locator('.welcome-header')).toBeVisible();
  await scan('Início');
  await page.goto('/search');
  await expect(page.locator('.open-filters')).toBeVisible();
  await scan('Busca');
  await page.getByLabel('Pesquisar',{exact:true}).fill('Lunar');
  await page.locator('.btn-add-list').click();
  await expect(page.getByRole('dialog')).toBeVisible();
  await scan('Adicionar jogo');
});

test('Steam: vínculo não sincroniza sozinho e progresso só aparece nos detalhes',async({page})=>{
  let linked=false, syncs=0;
  await login(page);
  await page.route(api+'/steam**',async route=>{
    const url=new URL(route.request().url());
    const reply=(json:unknown)=>route.fulfill({json});
    if(url.pathname==='/steam/confirm'){
      linked=true;
      return reply({});
    }
    if(url.pathname==='/steam/sync'){
      syncs++;
      return reply({});
    }
    if(url.pathname==='/steam/games'){
      const detail=url.searchParams.get('app')==='42';
      return reply(syncs?[{app:42,title:'Lunar',rawg:70,synced:'2026-12-25T12:00:00Z',
        minutes:detail?125:null,badges:detail?[{name:'Explorador',unlocked:true}]:null}]:[]);
    }
    if(route.request().method()==='DELETE'){linked=false;return reply({});}
    return reply({enabled:true,steamId:linked?'76561198000000001':null,state:syncs?'DONE':'IDLE',
      processed:syncs,total:syncs,added:syncs,unmatched:0,unavailable:0});
  });
  await page.goto('/steam?state=sample&openid.mode=id_res');
  await expect(page.getByText('Conta vinculada')).toBeVisible();
  await expect(page).toHaveURL('/steam');
  expect(syncs).toBe(0);
  await page.getByRole('button',{name:'Sincronizar biblioteca'}).click();
  await expect(page.locator('.row')).toContainText('Lunar');
  await expect(page.getByText('2 h 5 min')).toHaveCount(0);
  await page.locator('.row').press('Enter');
  const modal=page.getByRole('dialog');
  await expect(modal).toContainText('2 h 5 min');
  await expect(modal).toContainText('Explorador');
  await page.keyboard.press('Escape');
  await page.reload();
  await expect(page.locator('.row')).toContainText('Lunar');
  expect(syncs).toBe(1);
  await page.getByRole('button',{name:'Desvincular'}).click();
  await page.getByRole('button',{name:'Confirmar desvinculação'}).click();
  await expect(page.getByRole('button',{name:'Vincular Steam'})).toBeVisible();
});

test('Steam: retomada parcial só acontece após confirmação manual',async({page})=>{
  let syncs=0;
  await login(page);
  await page.route(api+'/steam**',async route=>{
    const path=new URL(route.request().url()).pathname;
    if(path==='/steam/games')return route.fulfill({json:[]});
    if(path==='/steam/sync'){
      syncs++;
      return route.fulfill({json:{}});
    }
    return route.fulfill({json:{enabled:true,steamId:'76561198000000001',
      state:syncs?'RUNNING':'PARTIAL',processed:599,total:600,added:0,unmatched:0,unavailable:0}});
  });
  await page.goto('/steam');
  await expect(page.getByText('Salvos · 599 / 600')).toBeVisible();
  expect(syncs).toBe(0);
  await page.getByRole('button',{name:'Retomar sincronização'}).click();
  await expect(page.getByText('Sincronizando · 599 / 600')).toBeVisible();
  await page.reload();
  await expect(page.getByRole('button',{name:'Sincronizar biblioteca'})).toBeDisabled();
  expect(syncs).toBe(1);
});

test('Lista pública: publicação pelo teclado com spoiler e link no feed',async({page})=>{
  await login(page);
  let sent:any=null;
  await page.route(api+'/lists/7**',route=>{
    if(route.request().method()==='POST'){
      sent=route.request().postDataJSON();
      return route.fulfill({json:22});
    }
    return route.fulfill({json:{info:{id:7,ownerId:1,mine:true,published:true,revision:3,title:'Favoritos',description:''},items:[],comments:[],likes:0}});
  });
  await page.goto('/lists/7');
  const open=page.getByRole('button',{name:'Publicar no feed'});
  await open.press('Enter');
  const dialog=page.getByRole('dialog');
  await dialog.getByRole('textbox').fill('Para o fim de semana');
  await dialog.getByLabel('Contém spoilers').check();
  await dialog.getByRole('button',{name:'Publicar'}).press('Enter');
  await expect(dialog).not.toBeVisible();
  expect(sent).toMatchObject({text:'Para o fim de semana',spoiler:true,revision:3});
  await page.route(api+'/community/activities**',route=>route.fulfill({json:{items:[{
    id:22,customListId:7,customListTitle:'Favoritos',user:{id:1,name:'Alice'},types:['POST'],reviewText:sent.text,
    reviewSpoiler:true,likesCount:0,comments:[],timestamp:'2026-12-23T01:00:00'
  }],hasMore:false}}));
  await page.goto('/home');
  const box=page.locator('.composer textarea');
  await box.click();
  await expect(box).toHaveCSS('outline-style','none');
  await page.keyboard.press('Tab');
  await page.keyboard.press('Shift+Tab');
  await expect(box).toBeFocused();
  await expect(box).toHaveCSS('outline-style','solid');
  const link=page.getByRole('link',{name:'Abrir lista personalizada'});
  await expect(link).toHaveCount(0);
  await page.getByRole('button',{name:/Clique para ver/}).press('Enter');
  await expect(link).toHaveAttribute('href','/lists/7');
  await expect(link).toContainText('Favoritos');
});

test('Perfil: Steam é carregada sob demanda e Escape devolve o foco',async({page})=>{
  await login(page);
  let details=0;
  await page.route(api+'/community/users/1/**',route=>{
    const path=new URL(route.request().url()).pathname;
    return route.fulfill({json:path.endsWith('/list')?[{id:1,game:{rawgId:42,title:'Lunar'},status:'COMPLETED'}]:
      path.endsWith('/stats')?{followers:[],following:[]}:[]});
  });
  await page.route(api+'/lists**',route=>route.fulfill({json:[]}));
  await page.route(api+'/steam/profiles/1**',route=>{
    if(route.request().url().endsWith('/42')){
      details++;
      return route.fulfill({json:{minutes:125,badges:[{name:'Viajante',unlocked:true},{name:'Oculta',unlocked:false}]}});
    }
    return route.fulfill({json:[42]});
  });
  await page.goto('/profile/1');
  const button=page.getByRole('button',{name:'Progresso Steam · Lunar'});
  await expect(button).toBeVisible();
  expect(details).toBe(0);
  await button.press('Enter');
  const dialog=page.getByRole('dialog');
  await expect(dialog).toContainText('2 h 5 min');
  await expect(dialog).toContainText('Viajante');
  await expect(dialog).not.toContainText('Oculta');
  await page.keyboard.press('Escape');
  await expect(button).toBeFocused();
});
