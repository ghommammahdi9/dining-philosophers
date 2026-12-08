# Le dîner des philosophes en microservices

Le [guide pédagogique complet et préparation à la soutenance](GUIDE_COMPLET_PROJET.md) rassemble architecture, lecture du code, six scénarios, commandes, tests, questions et parcours de révision.

Projet pédagogique Java 17, Spring Boot et Maven, réalisé à partir des six pages du [sujet original](docs/source/projet.pdf). Les TP existants dans `tp2-spring`, `tp3-kafka` et `tp5-resilience` ont été conservés sans modification.

Quatre modules : `common`, `philosopher-service`, `supervisor-service`, `monitor-service`. Chaque philosophe est un processus autonome, héberge son jeton et peut servir de Master ou de Worker pour les graphes. Le protocole de jetons utilise HTTP ; Kafka transporte les événements d'observation.

Depuis `/home/cytech/IdeaProjects/dining-philosophers` :

```bash
mvn verify
./scripts/run-local.sh spoiled
curl -X POST 'http://localhost:8181/api/cohort/start?mode=spoiled'
# Ouvrir http://localhost:8181
./scripts/stop-local.sh
```

Modes : `spoiled`, `naive`, `unsafe`, `locked`, `token`, `zookeeper`. Le mode se choisit au lancement de la cohorte et reste fixe. Le lancement local utilise HTTP pour le monitoring et n'exige pas Kafka. `zookeeper` exige un serveur ZooKeeper joignable sur `localhost:2181`.

Avec Docker Compose, tous les services et dépendances sont fournis :

```bash
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
export MODE=token
docker compose up --build -d
curl -X POST 'http://localhost:8181/api/cohort/start?mode=token'
docker compose logs -f philosopher-0 monitor
# Arrêter et conserver les volumes :
docker compose down
```

Les marqueurs persistants empêchent le redémarrage individuel d'un détenteur de jeton dont l'état est volatil. Après un arrêt de la cohorte, une nouvelle démonstration exige une réinitialisation complète des volumes du laboratoire et un nouvel `EPOCH` ; suivre [le guide d'exécution](docs/15_GUIDE_EXECUTION.md). Ne jamais augmenter arbitrairement le nombre de philosophes.

URL configurées : tableau de bord `http://localhost:8181`, superviseur `http://localhost:8180`, philosophes `http://localhost:8200`, `8201`, `8202`. Chaque service expose `/actuator/health` et `/actuator/metrics`. Kafka écoute sur `localhost:9092`, ZooKeeper sur `localhost:2181`.

Les versions naïve et sans verrou contiennent des erreurs intentionnelles pour la démonstration. La version par jetons privilégie la sûreté sous partition réseau et sérialise les repas par une admission distribuée ; elle ne fournit pas de récupération automatique après crash. Les tests ne constituent pas une preuve formelle.

Lire [l'audit](docs/AUDIT.md), [les résultats réellement exécutés](docs/RESULTATS_TESTS.md), [le guide débutant](docs/15_GUIDE_EXECUTION.md), [le protocole](docs/05_PROTOCOLE_JETONS.md) et [la préparation à la soutenance](docs/18_PREPARATION_SOUTENANCE.md). La documentation complète est dans `docs/` ; commencer par le guide, puis les chapitres 01 à 20.

[Bilan complet de mission](docs/BILAN_MISSION.md) · [Index des cours](docs/INDEX.md) · [Arborescence](docs/ARBORESCENCE.md).

Pour la publication privée, le déclenchement manuel et la lecture des six jobs CI : [guide GitHub Actions](docs/GITHUB_ACTIONS.md), [audit de sécurité](docs/AUDIT_SECURITE_GITHUB.md) et [résultats distants](docs/RESULTATS_GITHUB_ACTIONS.md).
