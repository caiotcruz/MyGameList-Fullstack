"""Integration exercise with two temporary PostgreSQL clusters and synthetic records only."""
import os
import subprocess as sp
import tempfile
from pathlib import Path
import time
import json
import contextlib

import backup as b

def exercise(root):
    b.HOST='127.0.0.1'
    b.PORT=55438
    b.KEYS=root/'keys'
    b.COPIES=root/'copies'
    b.KEYS.mkdir()
    b.COPIES.mkdir()
    b.init(b.KEYS)
    env=b.client_env('')
    env['MGL_READER_PASSWORD']=(b.KEYS/'reader').read_text()
    cli=['psql','-h',b.HOST,'-p',str(b.PORT),'-U','postgres','-X','-v','ON_ERROR_STOP=1']
    def sql(text,db='mygamelist'):
        return sp.check_output(cli+['-d',db,'-Atc',text],env=env,text=True).strip()
    sql('CREATE DATABASE mygamelist','postgres')
    sql("""CREATE TABLE tb_users(id bigserial PRIMARY KEY,legal_version text,legal_accepted_at timestamptz,
          token_version int, verification_code text,verification_expiry timestamp,reset_token_hash text,reset_token_expiry timestamp);
          INSERT INTO tb_users(token_version) VALUES(3);
          CREATE TABLE tb_games(id bigserial PRIMARY KEY,title text);
          INSERT INTO tb_games(title) VALUES ('Ação');
          CREATE TABLE tb_user_game_list(owner_id bigint REFERENCES tb_users, game_id bigint REFERENCES tb_games);
          INSERT INTO tb_user_game_list VALUES(1,1)""")
    for t in b.REQUIRED-{'tb_users','tb_games','tb_user_game_list'}:
        sql('CREATE TABLE '+t+'(id int PRIMARY KEY)')
    sql('INSERT INTO mail_outbox VALUES(1)')
    sp.run(cli+['-d','mygamelist','-f',Path(__file__).with_name('reader.sql')],env=env,check=True,stdout=sp.DEVNULL)
    b.run('due')
    folder=b.select('latest')
    b.run('health')
    b.run('due')
    assert len(b.archives())==1
    sql("INSERT INTO tb_games(title) VALUES ('Depois')")
    def rejected(action):
        try:
            b.run(action)
        except b.Failure:
            return
        raise AssertionError('Unexpected success: '+action)
    data=folder/'database.age'
    original=data.read_bytes()
    data.write_bytes(original[:-5])
    rejected('verify')
    data.write_bytes(original)
    key=b.KEYS/'identity.agekey'
    key.rename(root/'saved')
    sp.run(['age-keygen','-o',key],check=True,stderr=sp.DEVNULL)
    rejected('verify')
    key.unlink()
    (root/'saved').rename(key)
    sql('ALTER TABLE tb_users RENAME TO incomplete')
    rejected('now')
    rejected('health')
    assert b.archives()==[folder]
    sql('ALTER TABLE incomplete RENAME TO tb_users')
    os.environ['MGL_RECOVERY_PASSWORD']=''
    b.run('recover')
    recovered=sql("SELECT datname FROM pg_database WHERE datname LIKE 'mgl_recovered_%'",'postgres')
    assert sql('SELECT title FROM tb_games',recovered)=='Ação'
    assert sql('SELECT count(*) FROM tb_games')=='2'
    assert sql('SELECT token_version FROM tb_users',recovered)=='4'
    assert sql('SELECT count(*) FROM mail_outbox',recovered)=='0'
    assert sql('SELECT count(*) FROM mail_outbox')=='1'
    meta=b.read_manifest(folder)
    meta['created']=int(time.time())-16*b.DAY
    b.save_json(folder/'manifest.json',{**meta,'signature':b.mac(meta)})
    time.sleep(1)
    b.run('due')
    assert folder.exists()
    b.run('now')
    assert not folder.exists() and len(b.archives())==2
    b.run('health')
    print('PASS: snapshot, schedule, corruption, wrong key, incomplete schema, recovery, outbox, retention')

if __name__=='__main__':
    with tempfile.TemporaryDirectory() as temp:
        root=Path(temp)
        cluster=root/'source'
        sp.run(['initdb','-D',cluster,'-U','postgres','-E','UTF8','--locale=C.UTF-8','-A','trust'],check=True,stdout=sp.DEVNULL)
        ctl=['pg_ctl','-D',cluster,'-l',root/'pg.log','-w']
        sp.run(ctl+['-o','-h 127.0.0.1 -p 55438 -c unix_socket_directories= -c jit=off','start'],check=True)
        try:
            exercise(root)
        finally:
            sp.run(ctl+['-m','fast','stop'],check=True)
