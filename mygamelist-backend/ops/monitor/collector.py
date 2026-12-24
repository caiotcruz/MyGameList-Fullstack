"""Bounded local probes and allowlisted Micrometer counters. No raw HTTP data is stored."""
import concurrent.futures
import http.client
import json
import math
import re
import time
from collections import Counter

INTERVAL = 20
GROUPS = {'api':'API', 'web':'Site', 'db':'PostgreSQL', 'redis':'Redis',
          'rabbit':'RabbitMQ', 'metrics':'Métricas', 'backup':'Backups'}
AREAS = {'auth':'Acesso','community':'Comunidade','games':'Catálogo','users':'Perfis',
         'my-games':'Biblioteca','messages':'Mensagens','lists':'Listas','admin':'Administração',
         'safety':'Segurança','account':'Conta','notifications':'Notificações'}
METRICS = {'mgl_mail_publish_errors_total':'mail', 'mgl_mail_relay_errors_total':'mail',
           'mgl_mail_delivery_total':'delivery','mgl_rawg_cache_total':'cache'}
LABEL = re.compile(r'([a-zA-Z_]\w*)="((?:\\.|[^"\\])*)"')


def request(port, path, limit=262144):
    c = http.client.HTTPConnection('127.0.0.1',port,timeout=6)
    try:
        c.request('GET',path,headers={'Connection':'close','Accept':'text/plain' if path.endswith('prometheus') else '*/*'})
        r=c.getresponse()
        body=r.read(limit+1)
        if len(body)>limit:
            raise ValueError('too large')
        return r.status,body
    finally:
        c.close()


def check(port,path):
    start=time.monotonic()
    try:
        status,body=request(port,path)
        if status!=200:
            return 'HTTP '+str(status),None
        ok=(b'<app-root' in body if path=='/' else json.loads(body).get('status')=='UP')
        return ('OK' if ok else 'Resposta inesperada'), round((time.monotonic()-start)*1000)
    except TimeoutError:
        return 'Tempo esgotado',None
    except (ValueError,AttributeError):
        return 'Resposta inválida',None
    except (OSError,http.client.HTTPException):
        return 'Sem conexão',None


def parse(text):
    series={}
    start=None
    for line in text.splitlines():
        if not line.startswith(('http_server_requests_seconds_', 'mgl_', 'process_start_time_seconds')):
            continue
        name=re.split(r'[{ ]',line,1)[0]
        if name not in METRICS and name not in ('process_start_time_seconds','http_server_requests_seconds_count','http_server_requests_seconds_sum'):
            continue
        value=float(line.rsplit(' ',1)[1])
        if not math.isfinite(value) or value<0:
            raise ValueError('bad counter')
        if name=='process_start_time_seconds':
            start=value
            continue
        tags=dict(LABEL.findall(line))
        if name in METRICS:
            kind=METRICS[name]
            if kind=='delivery':
                if tags.get('result') not in ('failed','retry'):
                    continue
                kind='mail'
            if kind=='cache' and tags.get('result')!='error':
                continue
            key=(kind,'','')
        else:
            uri=tags.get('uri','')
            if uri.startswith(('/actuator','/readyz')):
                continue
            status=tags.get('status','')
            if not re.fullmatch('[1-5][0-9]{2}',status):
                continue
            area=AREAS.get(uri.strip('/').split('/')[0],'Outros')
            key=('duration' if name.endswith('_sum') else 'requests',status,area)
        # Identity stays in memory only. Persist neither labels nor individual series.
        series[(key,line.rsplit(' ',1)[0])]=value
    if start is None:
        raise ValueError('missing JVM start time')
    return start,series


def difference(old,new):
    if not old or new[0]!=old[0]:
        return None
    totals=Counter()
    for identity,current in new[1].items():
        kind,status,area=identity[0]
        change=max(0,current-old[1].get(identity,0))
        totals[kind]+=change
        if kind=='requests' and change:
            if status.startswith('5'):
                totals['errors']+=change
                totals['error:'+status+' · '+area]+=change
            if status.startswith('4'):
                totals['client']+=change
            if status=='429':
                totals['limited']+=change
    return dict(totals)


def backup_status(root,now):
    if not (root/'enabled').exists():
        return 'Desativado'
    try:
        data=json.loads((root/'copies/status.json').read_text(encoding='utf8'))
        if data['ok'] is not True:
            return 'Última tentativa falhou'
        return 'OK' if 0<=now-int(data['at'])<=26*3600 else 'Atrasado'
    except (OSError,ValueError,TypeError,KeyError):
        return 'Sem registro'


class Collector:
    def __init__(self,api,management,web,backup):
        self.probes={'api':(api,'/readyz'), 'web':(web,'/'),
                     'db':(management,'/actuator/health/storage'),
                     'redis':(management,'/actuator/health/cache'),
                     'rabbit':(management,'/actuator/health/broker')}
        self.management=management
        self.backup=backup
        self.last=None
        self.previous=None

    def sample(self):
        now=int(time.time())
        states={}
        with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
            futures={k:pool.submit(check,*v) for k,v in self.probes.items()}
            metrics=pool.submit(request,self.management,'/actuator/prometheus',4194304)
            for k,f in futures.items():
                states[k],ms=f.result()
                if k=='api':
                    latency=ms
            try:
                code,body=metrics.result()
                if code!=200:
                    raise ValueError()
                current=parse(body.decode())
                states['metrics']='OK'
            except (OSError,http.client.HTTPException,ValueError):
                current=None
                states['metrics']='Sem leitura'
        changes=None
        if current and self.previous and 0<now-self.previous<=2*INTERVAL:
            changes=difference(self.last,current)
        self.last,self.previous=current,now
        states['backup']=backup_status(self.backup,now)
        return now,states,latency,changes
