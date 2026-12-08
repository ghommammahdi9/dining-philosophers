#!/usr/bin/env python3
"""Scénario HTTP déterministe du superviseur naïf, puis libération contrôlée."""
import argparse,json,time
from urllib.request import Request,urlopen

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--supervisor',default='http://localhost:8180');p.add_argument('--count',type=int,default=3);p.add_argument('--hold',type=float,default=0);p.add_argument('--output',default='docs/evidence/deadlock-http.json');a=p.parse_args()
 def call(path,body=None):
  req=Request(a.supervisor+path,data=None if body is None else json.dumps(body).encode(),headers={'Content-Type':'application/json'})
  with urlopen(req,timeout=3) as r:
   data=r.read();return json.loads(data) if data else None
 before=call('/api/state')
 if any(x!=-1 for x in before['forks']):raise SystemExit('Fourchettes déjà utilisées : arrêter les boucles centralisées avant la démonstration')
 trace=[]
 try:
  for i in range(a.count):assert call('/api/forks/one',{'id':i,'fork':i})['granted']
  for i in range(a.count):assert not call('/api/forks/one',{'id':i,'fork':(i+1)%a.count})['granted']
  blocked=call('/api/state');assert blocked['deadlock'];trace.append(blocked);print('INTERBLOCAGE :',blocked,flush=True);time.sleep(a.hold)
 finally:
  for i in range(a.count):call('/api/forks/release',{'id':i,'fork':i})
 after=call('/api/state');assert not after['deadlock'] and all(x==-1 for x in after['forks']);trace.append(after);print('ANNULATION CONTRÔLÉE DES ATTENTES :',after)
 from pathlib import Path
 out=Path(a.output);out.parent.mkdir(parents=True,exist_ok=True);out.write_text(json.dumps(trace,indent=2)+'\n')
if __name__=='__main__':main()
