"""Standalone loopback-only operations panel. Python 3.10+, standard library."""
import argparse
import json
import os
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import threading
import time
import sys
from collector import Collector, INTERVAL
from history import History

ROOT=Path(__file__).resolve().parent
ASSETS={'/':('index.html','text/html'),'/dashboard.js':('dashboard.js','text/javascript'),
        '/dashboard.css':('dashboard.css','text/css')}
LOCAL=Path(os.getenv('LOCALAPPDATA') or Path.home()/'.local'/'share')/'MyGameList'


class Handler(BaseHTTPRequestHandler):
    def setup(self):
        super().setup()
        self.connection.settimeout(4)

    def log_message(self,*args):
        pass

    def do_GET(self):
        port=self.server.server_port
        if self.headers.get('Host') not in ('127.0.0.1:'+str(port),'localhost:'+str(port)):
            self.send_error(403)
            return
        if self.path=='/status':
            data=self.server.summary
            mime='application/json'
        elif self.path in ASSETS:
            filename,mime=ASSETS[self.path]
            data=(ROOT/filename).read_bytes()
        else:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header('Content-Type',mime+'; charset=utf-8')
        self.send_header('Cache-Control','no-store')
        self.send_header('Content-Security-Policy',"default-src 'self'; object-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'")
        self.send_header('X-Content-Type-Options','nosniff')
        self.send_header('Cross-Origin-Resource-Policy','same-origin')
        self.send_header('Content-Length',str(len(data)))
        self.end_headers()
        self.wfile.write(data)


def serve(args):
    folder=LOCAL/'monitor'
    folder.mkdir(exist_ok=True,parents=True)
    probes=Collector(args.api,args.management,args.web,LOCAL/'backup')
    with ThreadingHTTPServer(('127.0.0.1',args.port),Handler) as server:
        server.summary=b'{"starting":true}'
        history=History(folder/'history.sqlite3')
        print('MyGameList | http://127.0.0.1:'+str(args.port)+' | Ctrl+C para sair',flush=True)
        threading.Thread(target=server.serve_forever,daemon=True).start()
        try:
            while True:
                start=time.monotonic()
                try:
                    result=history.record(*probes.sample())
                    server.summary=json.dumps(result,allow_nan=False).encode()
                except Exception as error:
                    print('Falha local de coleta:',type(error).__name__,file=sys.stderr,flush=True)
                    server.summary=b'{"failure":true}'
                time.sleep(max(1,INTERVAL-(time.monotonic()-start)))
        finally:
            history.db.close()
            server.shutdown()


if __name__=='__main__':
    parser=argparse.ArgumentParser()
    for name,port in [('api',8080),('management',9091),('web',4200),('port',9092)]:
        parser.add_argument('--'+name,type=int,default=port)
    try:
        serve(parser.parse_args())
    except KeyboardInterrupt:
        pass
