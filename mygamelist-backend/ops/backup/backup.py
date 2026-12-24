"""Local PostgreSQL 15 backups. All identifiers other than the archive selector are internal."""
import contextlib
import datetime as dt
import fcntl
import hashlib
import hmac
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import subprocess as sp
import sys
import tempfile
import time

import psycopg2 as pg
from psycopg2 import sql

COPIES = Path('/copies')
KEYS = Path('/keys')
HOST = 'postgres'
PORT = 5432
DAY = 86400
KEEP = 14
ID = re.compile(r'mgl-[0-9]{8}T[0-9]{6}Z-[a-f0-9]{8}')
REQUIRED = set(('tb_users tb_games tb_user_game_list tb_activities tb_comments tb_likes '
                'tb_notifications tb_follows tb_messages tb_conversations tb_content_reports '
                'tb_staff tb_custom_lists tb_sanctions tb_account_deletion mail_outbox').split())
os.umask(0o077)


class Failure(Exception):
    pass


def require(value, message):
    if not value:
        raise Failure(message)


def init(directory):
    identity = directory/'identity.agekey'
    if not identity.exists():
        require(not archives() and not (directory/'signing').exists(),
                'Chave ausente. Recupere a pasta keys original.')
        sp.run(['age-keygen', '-o', identity], stderr=sp.DEVNULL, check=True)
        (directory/'signing').write_bytes(secrets.token_bytes(32))
    require((directory/'signing').stat().st_size == 32, 'Chave de integridade ausente.')
    if not (directory/'reader').exists():
        (directory/'reader').write_text(secrets.token_hex(32))


def archives():
    return sorted(p for p in COPIES.iterdir() if ID.fullmatch(p.name) and p.is_dir() and not p.is_symlink())


def select(name):
    if name == 'latest':
        items = archives()
        require(items, 'Nenhuma copia publicada.')
        return items[-1]
    require(ID.fullmatch(name) and COPIES/name in archives(), 'Identificador de backup invalido.')
    return COPIES/name


def save_json(path, data):
    temp = path.with_suffix('.new')
    with temp.open('w') as f:
        json.dump(data, f, sort_keys=True)
        f.flush()
        os.fsync(f.fileno())
    temp.replace(path)


def mac(data):
    return hmac.new((KEYS/'signing').read_bytes(), json.dumps(data, sort_keys=True).encode(), 'sha256').hexdigest()


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda: f.read(1024*1024), b''):
            h.update(chunk)
    return h.hexdigest()


def read_manifest(folder, check=True):
    m = json.loads((folder/'manifest.json').read_text())
    tag = m.pop('signature')
    require(hmac.compare_digest(mac(m), tag) and m['id']==folder.name,
            'Manifesto invalido ou chaves incorretas.')
    if check:
        require(digest(folder/'database.age') == m['sha256'], 'Arquivo alterado ou incompleto.')
    return m


def inventory(cur):
    cur.execute("""SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename""")
    tables = [r[0] for r in cur.fetchall()]
    require(REQUIRED.issubset(tables), 'Schema incompleto. Execute Start-Local.ps1 na versao 4.5 ou posterior.')
    counts = {}
    for table in tables:
        cur.execute(sql.SQL('SELECT count(*) FROM public.{}').format(sql.Identifier(table)))
        counts[table] = cur.fetchone()[0]
    cur.execute('SELECT legal_version,legal_accepted_at,token_version FROM public.tb_users LIMIT 0')
    return mac(counts)


def client_env(password):
    return {'PATH': os.environ['PATH'], 'PGPASSWORD': password, 'PGCONNECT_TIMEOUT': '10',
            'LANG': 'C.UTF-8', **{k:os.environ[k] for k in ('LD_LIBRARY_PATH',) if k in os.environ}}


def pipe(first, second, first_env=None, second_env=None, output=sp.DEVNULL):
    # Do not log pg_restore errors verbatim: failed COPY lines may contain personal data.
    with sp.Popen(first, stdout=sp.PIPE, stderr=sp.DEVNULL, env=first_env) as producer:
        try:
            result = sp.run(second, stdin=producer.stdout, stdout=output, stderr=sp.DEVNULL,
                            env=second_env, timeout=3600)
        finally:
            producer.stdout.close()
            if producer.poll() is None:
                try:
                    producer.wait(timeout=15)
                except sp.TimeoutExpired:
                    producer.kill()
                    producer.wait()
        require(result.returncode==0 and producer.returncode==0,
                f'Falha em {first[0]} ({producer.returncode}) / {second[0]} ({result.returncode}).')


def dump(folder):
    password = (KEYS/'reader').read_text().strip()
    recipient = sp.check_output(['age-keygen','-y',KEYS/'identity.agekey'], text=True).strip()
    dest = folder/'database.age'
    with contextlib.closing(pg.connect(host=HOST,port=PORT,dbname='mygamelist',user='mgl_backup',
                                      password=password,connect_timeout=10)) as conn:
        conn.set_session(readonly=True, isolation_level='REPEATABLE READ')
        with conn.cursor() as cur:
            cur.execute("SET LOCAL lock_timeout='10s'")
            cur.execute("SET LOCAL statement_timeout='10min'")
            cur.execute('SELECT pg_export_snapshot()')
            snapshot = cur.fetchone()[0]
            fingerprint = inventory(cur)
            with dest.open('xb') as out:
                pipe(['pg_dump','-h',HOST,'-p',str(PORT),'-U','mgl_backup','-w','-Fc',
                      '--no-acl','--lock-wait-timeout=10s','--snapshot',snapshot,'mygamelist'],
                     ['age','-r',recipient],first_env=client_env(password),output=out)
                out.flush()
                os.fsync(out.fileno())
    data = dict(id=folder.name,created=int(time.time()),counts=fingerprint,sha256=digest(dest))
    save_json(folder/'manifest.json',{**data,'signature':mac(data)})


def restore(folder, host, port, database, password):
    meta = read_manifest(folder)
    pipe(['age','-d','-i',KEYS/'identity.agekey',folder/'database.age'],
         ['pg_restore','-h',host,'-p',str(port),'-U','postgres','-w','-d',database,
          '--no-owner','--no-acl','--exit-on-error','--single-transaction'],
         second_env=client_env(password))
    with contextlib.closing(pg.connect(host=host,port=port,user='postgres',password=password,
                                      dbname=database,connect_timeout=10)) as conn:
        with conn.cursor() as cur:
            require(inventory(cur)==meta['counts'], 'Contagens diferentes do snapshot original.')
            cur.execute("""SELECT EXISTS(SELECT 1 FROM pg_index WHERE NOT indisvalid)""")
            require(not cur.fetchone()[0], 'Indice invalido apos restauracao.')


def verify(folder):
    # Disposable second cluster. Never attach to the source if startup fails.
    with tempfile.TemporaryDirectory(prefix='mgl-check-') as work:
        base = Path(work)
        pw = secrets.token_hex(32)
        (base/'pass').write_text(pw)
        cluster = base/'pg'
        sp.run(['initdb','-D',cluster,'-U','postgres','-E','UTF8','--locale=C.UTF-8',
                '--auth=scram-sha-256','--pwfile',base/'pass'],check=True,stdout=sp.DEVNULL,timeout=90)
        ctl = ['pg_ctl','-D',cluster,'-l',base/'server.log','-w']
        sp.run(ctl+['-o',"-h 127.0.0.1 -p 55439 -c unix_socket_directories= -c shared_buffers=32MB -c jit=off",
                    'start'],check=True,stdout=sp.DEVNULL,timeout=90)
        try:
            restore(folder,'127.0.0.1',55439,'postgres',pw)
        finally:
            sp.run(ctl+['-m','fast','stop'],check=True,stdout=sp.DEVNULL,timeout=90)
    print('Restauracao isolada OK:',folder.name,flush=True)


def prune():
    items=archives()
    for folder in items[:-2]:
        meta=read_manifest(folder,check=False)
        if meta['created'] < time.time()-KEEP*DAY:
            # Never recursively remove a directory containing other files.
            if {p.name for p in folder.iterdir()}=={'database.age','manifest.json'}:
                (folder/'database.age').unlink()
                (folder/'manifest.json').unlink()
                folder.rmdir()


def create():
    stamp=dt.datetime.now(dt.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    name='mgl-'+stamp+'-'+secrets.token_hex(4)
    with tempfile.TemporaryDirectory(dir=COPIES,prefix='.pending-') as work:
        folder=Path(work)/name
        folder.mkdir()
        dump(folder)
        verify(folder)
        folder.rename(COPIES/name)
    prune()
    print('Backup publicado:',name,flush=True)


def recover(folder):
    # The administrator password is provided only for this explicit one-shot command.
    password=os.environ.pop('MGL_RECOVERY_PASSWORD')
    verify(folder)
    name='mgl_recovered_'+secrets.token_hex(8)
    with contextlib.closing(pg.connect(host=HOST,port=PORT,user='postgres',password=password,
                                      dbname='postgres',connect_timeout=10)) as conn:
        conn.autocommit=True
        with conn.cursor() as cur:
            cur.execute(sql.SQL('CREATE DATABASE {} TEMPLATE template0').format(sql.Identifier(name)))
            cur.execute(sql.SQL('REVOKE CONNECT ON DATABASE {} FROM PUBLIC').format(sql.Identifier(name)))
    print('Banco isolado criado:',name,flush=True)
    restore(folder,HOST,PORT,name,password)
    with contextlib.closing(pg.connect(host=HOST,port=PORT,user='postgres',password=password,dbname=name)) as conn:
        with conn, conn.cursor() as cur:
            cur.execute('DELETE FROM mail_outbox')
            cur.execute('DELETE FROM tb_account_deletion')
            cur.execute("""UPDATE tb_users SET token_version=token_version+1, verification_code=NULL,
                        verification_expiry=NULL,reset_token_hash=NULL,reset_token_expiry=NULL""")
    print('Recuperacao concluida. Banco para revisao:',name,flush=True)


def run(action, name='latest'):
    if action=='init':
        init(Path('/init'))
        return
    if action=='health':
        status=json.loads((COPIES/'status.json').read_text())
        require(status['ok'] and time.time()-read_manifest(select('latest'),False)['created'] < 26*3600,
                'Ultimo backup falhou ou esta atrasado.')
        return
    with (COPIES/'.lock').open('a') as lock:
        fcntl.flock(lock,fcntl.LOCK_EX|fcntl.LOCK_NB)
        if action=='verify':
            verify(select(name))
        elif action=='recover':
            recover(select(name))
        elif action in ('now','due'):
            try:
                if action=='due' and archives():
                    last=read_manifest(select('latest'),False)
                    if 0<=time.time()-last['created']<DAY:
                        return
                create()
            except Exception:
                save_json(COPIES/'status.json',dict(ok=False,at=int(time.time())))
                raise
            save_json(COPIES/'status.json',dict(ok=True,at=int(time.time())))
        else:
            raise Failure('Acao desconhecida.')


def main(action, name='latest'):
    while True:
        try:
            run('due' if action=='schedule' else action,name)
            if action!='schedule':
                return 0
        except Exception as exc:
            detail=str(exc) if isinstance(exc,Failure) else type(exc).__name__
            print('Falha:',detail,file=sys.stderr,flush=True)
            if action!='schedule':
                return 1
        time.sleep(300)


if __name__=='__main__':
    sys.exit(main(*sys.argv[1:]))
