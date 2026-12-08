#!/usr/bin/env python3
"""Mesure une cohorte déjà démarrée ; ne change jamais d'algorithme à chaud."""
import argparse,json,time,statistics,socket
from pathlib import Path
from urllib.request import urlopen

def states(peers):
    return [json.load(urlopen(p+'/api/state',timeout=3)) for p in peers]

def zk_packets(host,port):
    try:
        with socket.create_connection((host,port),2) as s:
            s.sendall(b'mntr');data=b''
            while True:
                part=s.recv(8192)
                if not part:break
                data+=part
        fields=dict(line.split('\t',1) for line in data.decode().splitlines() if '\t' in line)
        return int(fields['zk_packets_received'])
    except (OSError,ValueError,KeyError):return None

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--peers',nargs='+',default=['http://localhost:8200','http://localhost:8201','http://localhost:8202']);p.add_argument('--seconds',type=float,default=12);p.add_argument('--output',type=Path,required=True);a=p.parse_args()
    if a.seconds<=0:p.error('durée positive requise')
    before=states(a.peers);modes={s['mode'] for s in before};epochs={s['epoch'] for s in before}
    if len(modes)!=1 or len(epochs)!=1 or not all(s['active'] for s in before):raise SystemExit('Cohorte active uniforme nécessaire')
    packets_before=zk_packets('localhost',2181);samples=[];start=time.monotonic()
    while time.monotonic()-start<a.seconds:
        current=states(a.peers)
        if any(s['error'] for s in current):raise SystemExit('Erreur philosophe : '+str(current))
        samples.extend(s['waitMillis'] for s in current);time.sleep(.2)
    elapsed=time.monotonic()-start;after=states(a.peers);packets_after=zk_packets('localhost',2181)
    meals=[b['meals']-a['meals'] for a,b in zip(before,after)]
    if not all(x>0 for x in meals):raise SystemExit('Progression non observée chez chaque philosophe')
    messages=(sum(s['httpRequests'] for s in after)-sum(s['httpRequests'] for s in before)) if all('httpRequests' in s for s in before+after) else None
    result=dict(mode=next(iter(modes)),epoch=next(iter(epochs)),date_utc=time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime()),seconds=elapsed,completed_meals=meals,throughput_per_second=sum(meals)/elapsed,sampled_wait_mean_ms=statistics.mean(samples),sampled_wait_max_ms=max(samples),outgoing_http_requests=messages,zk_packets_received_delta=None if packets_before is None or packets_after is None else packets_after-packets_before,before=before,after=after,limits='Échantillons des dernières attentes, pas distribution par repas ; lectures HTTP successives ; paquets ZooKeeper et requêtes HTTP ne sont pas unités comparables. Pas de preuve formelle ni benchmark JMH. Charge Kafka incluse.')
    a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n');print(json.dumps({k:v for k,v in result.items() if k not in ['before','after']},ensure_ascii=False,indent=2))
if __name__=='__main__':main()
