import json
import sqlite3
from collections import Counter
import time
from collector import GROUPS, INTERVAL

DAY=86400


class History:
    """One writer. HTTP clients read only the last published summary."""
    def __init__(self,path):
        self.db=sqlite3.connect(path)
        self.db.executescript("""
            CREATE TABLE IF NOT EXISTS sample(
              ts INTEGER PRIMARY KEY, ok INTEGER NOT NULL, latency INTEGER, detail TEXT NOT NULL);
            CREATE TABLE IF NOT EXISTS incident(
              id INTEGER PRIMARY KEY, source TEXT NOT NULL, started INTEGER, ended INTEGER, reason TEXT);
            CREATE INDEX IF NOT EXISTS recent ON incident(started);
        """)
        self.streak={}

    def transition(self,key,reason,ts,instant=False):
        prev,count,since=self.streak.get(key,(0,0,ts))
        if reason is None:
            self.streak.pop(key,None)
            return
        if not reason or ts-prev>2*INTERVAL:
            count,since=0,ts
        self.streak[key]=(ts,count+1 if reason else 0,since)
        active=self.db.execute('SELECT id FROM incident WHERE ended IS NULL AND source=?',(key,)).fetchone()
        if reason and (instant or count>=1) and not active:
            self.db.execute('INSERT INTO incident(source,started,reason) VALUES(?,?,?)',(key,since,reason))
            print(time.strftime('%H:%M:%S'),'ALERTA',key,reason,flush=True)
        if active and not reason:
            self.db.execute('UPDATE incident SET ended=? WHERE id=?',(ts,active[0]))
            print(time.strftime('%H:%M:%S'),'ENCERRADO',key,flush=True)

    def record(self,ts,states,latency,changes):
        with self.db:
            self.db.execute('INSERT OR REPLACE INTO sample VALUES(?,?,?,?)',
                            (ts,int(states['api']=='OK'),latency,json.dumps([states,changes])))
            self.db.execute('DELETE FROM sample WHERE ts<?',(ts-14*DAY,))
            self.db.execute('DELETE FROM incident WHERE ended<?',(ts-14*DAY,))
            for k,status in states.items():
                self.transition(GROUPS[k],'' if status in ('OK','Desativado') else status,ts,k=='backup')
            self.transition('Latência','Sonda acima de 1 s' if latency and latency>1000 else '',ts)
            totals=Counter()
            measured=False
            for row in self.db.execute('SELECT detail FROM sample WHERE ts>? AND ts<=?',(ts-300,ts)):
                chunk=json.loads(row[0])[1]
                if chunk is not None:
                    totals.update(chunk)
                    measured=True
            for key,label,message in [('errors','HTTP 5xx','Falha de servidor nos últimos 5 min'),
                                      ('mail','E-mail','Falha ou retentativa nos últimos 5 min'),
                                      ('cache','Cache RAWG','Erro de cache nos últimos 5 min')]:
                self.transition(label,(message if totals[key] else '') if changes is not None else None,ts,True)
            self.transition('Limites HTTP',('10 ou mais respostas 429 em 5 min' if totals['limited']>=10 else '')
                            if changes is not None else None,ts,True)
        events=[dict(source=k,start=s,end=e,reason=r) for k,s,e,r in self.db.execute(
            'SELECT source,started,ended,reason FROM incident ORDER BY ended IS NULL DESC,started DESC LIMIT 40')]
        buckets=[[0,0] for _ in range(48)]
        for index,n,success in self.db.execute("""
            SELECT (? - ts)/1800,count(*),sum(ok) FROM sample WHERE ts>? AND ts<=? GROUP BY 1
        """,(ts,ts-DAY,ts)):
            buckets[47-index]=[n,success]
        return dict(time=ts,states=states,latency=latency,events=events,history=buckets,
                    metrics=dict(totals) if measured and changes is not None else None)
