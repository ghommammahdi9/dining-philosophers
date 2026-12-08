# 15 — Guide Linux, du premier build aux expériences

Ce guide utilise le chemin réel `/home/cytech/IdeaProjects/dining-philosophers`. Sur une autre machine, remplacer uniquement ce chemin par celui du dépôt. Les « résultats attendus » décrivent le comportement à vérifier ; les résultats exécutés durant la réalisation sont exclusivement dans [RESULTATS_TESTS.md](RESULTATS_TESTS.md).

## 1. Comprendre les prérequis

- JDK **17 ou compatible avec la cible Java 17** : compiler et exécuter Java. La réalisation a détecté une JVM 21 sur le poste ; `mvn -version` permet de connaître celle utilisée réellement.
- Maven : construire les modules.
- Bash, curl, Python 3, Git et ripgrep (`rg`) : scripts, requêtes, mise en forme et inspection.
- Docker Engine et plugin Compose : Kafka, ZooKeeper et laboratoire conteneurisé.
- Facultatif pour le déploiement : `kubectl` et Kind **ou** Minikube. Leur absence n'empêche pas les tests unitaires ni le lancement local Java.
- IntelliJ IDEA : lire, naviguer et déboguer les sources ; pas requis pour les commandes.

Sous Ubuntu/Debian, depuis n'importe quel répertoire, installer les outils Java/CLI si absents :

```bash
sudo apt update
sudo apt install openjdk-17-jdk maven git curl python3 ripgrep
```

Ces commandes modifient le système et peuvent demander le mot de passe administrateur. Elles ne sont pas à relancer si les outils existent. Docker s'installe en suivant les [instructions officielles pour la distribution](https://docs.docker.com/engine/install/) ; éviter de mélanger plusieurs méthodes de packaging. Le droit d'accéder au socket Docker est un privilège important ; ne pas appliquer un `chmod 666` pour contourner une erreur.

Depuis n'importe quel répertoire :

```bash
java -version
javac -version
mvn -version
git --version
python3 --version
curl --version
rg --version
docker version
docker compose version
docker info
```

Chaque commande doit afficher une version ; `docker info` doit contacter le moteur. Une erreur de permission sur le socket ou l'absence de daemon est un problème Docker à résoudre avant Testcontainers ou Compose.

## 2. Ouvrir le bon projet dans IntelliJ

1. Ouvrir IntelliJ, choisir **Open**, sélectionner le dossier du dépôt ou son `pom.xml` racine, puis l'importer comme projet Maven.
2. Choisir un Project SDK compatible avec Java 17 et la même JVM dans Maven Runner. Laisser Maven télécharger les dépendances.
3. Dans la fenêtre Maven, vérifier les modules `common`, `philosopher-service`, `supervisor-service`, `monitor-service`.
4. Ouvrir `PhilosopherApplication` dans `philosopher-service`, puis suivre ses classes avec Ctrl+clic. Ne pas importer à la place le dossier d'un ancien TP.
5. Pour plusieurs instances, créer trois configurations Application avec la même classe principale mais des `--server.port`, `--app.id`, `--app.peers` et `--app.epoch` distincts/communs selon les instructions ci-dessous.

Les modifications et les commandes du terminal IntelliJ concernent le même disque que le terminal Linux. Ne pas démarrer une seconde fois les mêmes ports dans IntelliJ si les scripts tournent déjà.

## 3. Compiler et tester avant d'exécuter

Depuis n'importe quel répertoire, entrer dans le projet :

```bash
cd /home/cytech/IdeaProjects/dining-philosophers
```

Toutes les commandes suivantes, sauf indication, partent de cette racine.

```bash
mvn -B verify
```

Rôle : compiler les quatre modules et exécuter leurs vérifications liées au cycle Maven. Résultat attendu : `BUILD SUCCESS` et aucun échec ; lire les compteurs de tests pour détecter les tests ignorés. Si le réseau est indisponible au premier build, Maven peut ne pas trouver une dépendance ; conserver l'erreur exacte.

```bash
mvn -B package -DskipTests
```

Rôle : reconstruire rapidement les JAR exécutables. Cette commande **n'exécute pas les tests**. Les trois JAR runtime sont dans `philosopher-service/target`, `supervisor-service/target` et `monitor-service/target` et portent le nom `<module>-1.0.0.jar`.

Pour le test Kafka réel optionnel si Docker fonctionne :

```bash
RUN_KAFKA_TESTS=true mvn -B -pl monitor-service -am test
```

Rôle : autoriser le test qui démarre le broker temporaire. Vérifier son résultat spécifique dans Surefire ; un test ignoré ne constitue pas une preuve de consommation.

## 4. Lancement local simple sans Kafka

```bash
./scripts/run-local.sh spoiled
```

Rôle : construire, créer une époque commune, lancer superviseur, moniteur et trois philosophes puis attendre leurs endpoints de santé. Le script ne lance pas les boucles de repas. Les logs et PID sont sous `.run/` et ne sont pas des sources à rendre.

```bash
curl -i -X POST 'http://localhost:8181/api/cohort/start?mode=spoiled'
curl -s http://localhost:8181/api/dashboard | python3 -m json.tool
```

Rôle : démarrer les boucles de la cohorte configurée, puis inspecter la photographie agrégée. Ouvrir **http://localhost:8181** dans le navigateur. Les cartes montrent les états, horloges, repas et jetons. En mode gâté, plusieurs EATING simultanés sont autorisés.

```bash
curl -i http://localhost:8200/actuator/health
curl -s http://localhost:8200/api/state | python3 -m json.tool
curl -s http://localhost:8181/api/events | python3 -m json.tool
tail -f .run/philosopher-0.log
```

Rôles : santé, état métier, historique, logs. `Ctrl+C` termine seulement `tail`. Le script local transmet les événements au moniteur par HTTP et désactive Kafka pour simplifier la première expérience.

Pour arrêter :

```bash
curl -s -X POST http://localhost:8181/api/cohort/stop
./scripts/stop-local.sh
```

Le premier appel interrompt les boucles ; le script termine les JVM qu'il a lancées et conserve les journaux. Vérifier ensuite les processus/ports avant de relancer. Une libération non confirmée est une erreur qui impose l'arrêt de la cohorte, pas une invitation à réattribuer les jetons.

## 5. Démarrage de chaque microservice à la main

Cette méthode aide à comprendre les paramètres. Elle est alternative au script ; vérifier que les ports sont libres. Dans un premier terminal à la racine, générer une époque et la noter :

```bash
cat /proc/sys/kernel/random/uuid
```

Recopier exactement la même valeur à la place de `EPOQUE-COMMUNE` dans les trois commandes philosophes. Ne pas générer trois UUID différents.

Dans cinq terminaux, tous à la racine :

```bash
# Terminal 1 : superviseur centralisé, trois fourchettes.
java -jar supervisor-service/target/supervisor-service-1.0.0.jar --server.port=8180 --app.count=3
# Terminal 2 : moniteur, événements HTTP pour cette expérience.
java -jar monitor-service/target/monitor-service-1.0.0.jar --server.port=8181 --app.kafka-enabled=false
# Terminal 3 : philosophe 0.
java -jar philosopher-service/target/philosopher-service-1.0.0.jar --server.port=8200 --app.id=0 --app.epoch=EPOQUE-COMMUNE --app.mode=spoiled
# Terminal 4 : philosophe 1.
java -jar philosopher-service/target/philosopher-service-1.0.0.jar --server.port=8201 --app.id=1 --app.epoch=EPOQUE-COMMUNE --app.mode=spoiled
# Terminal 5 : philosophe 2.
java -jar philosopher-service/target/philosopher-service-1.0.0.jar --server.port=8202 --app.id=2 --app.epoch=EPOQUE-COMMUNE --app.mode=spoiled
```

La liste des pairs par défaut correspond aux trois ports locaux. Démarrer les boucles avec l'appel de cohorte. Pour changer les durées, ajouter par exemple `--app.think-min=100 --app.think-max=300 --app.eat-min=200 --app.eat-max=400` à **chaque** commande concernée ; les unités sont des millisecondes et le minimum doit être inférieur ou égal au maximum.

Pour déboguer avec IntelliJ, utiliser ces mêmes arguments dans chaque configuration. Pour arrêter des instances manuelles, demander `/api/stop`, attendre la fin d'activité puis `Ctrl+C` dans chacun des cinq terminaux. Le script d'arrêt ne gère que les PID créés par son script de lancement.

## 6. Reproduire un interblocage sans compter sur la chance

Sur une cohorte locale neuve en mode `naive`, **sans lancer les boucles**, demander d'abord une première fourchette à chaque philosophe :

```bash
./scripts/run-local.sh naive
for id in 0 1 2; do
  curl -s -H 'Content-Type: application/json' -d "{\"id\":$id,\"fork\":$id}" http://localhost:8180/api/forks/one
 done
for id in 0 1 2; do
  right=$(( (id+1)%3 ))
  curl -s -H 'Content-Type: application/json' -d "{\"id\":$id,\"fork\":$right}" http://localhost:8180/api/forks/one
 done
curl -s http://localhost:8180/api/state | python3 -m json.tool
```

Résultat attendu : les premières demandes sont accordées, les secondes refusées ; propriétaires `[0,1,2]`, détecteur `deadlock=true`. L'expérience orchestre le même entrelacement que les threads pourraient produire. Aucun philosophe ne peut progresser en gardant sa gauche et en attendant sa droite.

Pour montrer une récupération **manuelle** de cette variante :

```bash
for id in 0 1 2; do
  curl -s -H 'Content-Type: application/json' -d "{\"id\":$id,\"fork\":0}" http://localhost:8180/api/forks/release
 done
curl -s http://localhost:8180/api/state | python3 -m json.tool
./scripts/stop-local.sh
```

Le retour à `[-1,-1,-1]` signifie que les ressources sont libérées. Ce n'est pas une résolution automatique du naïf. Ensuite, lancer une **nouvelle cohorte** verrouillée :

```bash
./scripts/run-local.sh locked
curl -s -X POST 'http://localhost:8181/api/cohort/start?mode=locked'
```

Observer les repas qui progressent puis arrêter toute la cohorte. Le script équivalent conserve une trace JSON et montre le blocage pendant dix secondes, puis libère dans un `finally` :

```bash
# Sur un superviseur neuf et sans boucles actives.
python3 scripts/scenarios.py --hold 10 --output docs/evidence/deadlock-http.json
```

Ne pas l'exécuter pendant qu'une cohorte centralisée utilise réellement les fourchettes : le script refuse un état déjà occupé. Pour reproduire la course « paire unsafe » de façon déterministe, exécuter les tests `ForksTest` : la barrière entre lecture et écriture est plus fiable qu'une série de clics simultanés.

## 7. Observer le protocole par jetons

Après arrêt complet du scénario précédent :

```bash
./scripts/run-local.sh token
curl -s -X POST 'http://localhost:8181/api/cohort/start?mode=token'
for port in 8200 8201 8202; do curl -s "http://localhost:$port/api/tokens"; done
curl -s http://localhost:8181/api/events | python3 -m json.tool
```

Comparer les propriétaires de F0 et F1 au fil des repas ; les versions augmentent lors des transferts. Un jeton `outgoing` est en transit/incertain et n'est plus dans les droits utilisables de sa source. Un écran interrogé successivement n'est pas un instantané atomique distribué : ne pas déduire une violation à partir de deux photographies prises de part et d'autre d'un transfert.

Ne pas redémarrer isolément une JVM. Pour une nouvelle expérience, arrêter toute la cohorte et relancer le script avec une nouvelle époque.

## 8. Démarrer le laboratoire complet avec Kafka et ZooKeeper

```bash
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
export MODE=spoiled
docker compose config --quiet
docker compose up --build -d
docker compose ps
curl -s -X POST 'http://localhost:8181/api/cohort/start?mode=spoiled'
```

Les ports sont les mêmes que le lancement Java : arrêter les JVM locales auparavant. Les marqueurs persistants de sécurité interdisent la réutilisation d'un conteneur philosophe après un premier démarrage avec état volatil. Voir plus bas la réinitialisation de laboratoire, qui efface volontairement ses données.

Observer Kafka :

```bash
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe --topic philosopher-events
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic philosopher-events --from-beginning --max-messages 10 --property print.key=true
docker compose logs --tail=100 monitor
```

Observer ZooKeeper :

```bash
docker compose exec zookeeper zkCli.sh -server localhost:2181
```

Dans le shell ZooKeeper, `ls /` montre l'arbre ; pendant un repas du mode ZooKeeper, `ls /dining` montre les époques utilisées. `quit` quitte le client.

Pour tester le mode ZooKeeper, repartir d'une cohorte neuve avec `MODE=zookeeper`, puis appeler `/api/cohort/start?mode=zookeeper`. Le lancement local Java nécessite simplement un ZooKeeper joignable sur 2181 ; il n'a pas besoin de Kafka quand `app.kafka-enabled=false`.

## 9. Arrêter et réinitialiser Compose

```bash
curl -s -X POST http://localhost:8181/api/cohort/stop
docker compose down
```

Rôle : arrêter les activités puis tous les conteneurs. Les volumes, dont les marqueurs `/state/started`, sont conservés. Une relance avec ces marqueurs est bloquée : c'est une protection contre la recréation de jetons, pas un bug de santé.

Pour **une réinitialisation volontaire du seul laboratoire**, après avoir vérifié que toute l'ancienne cohorte est arrêtée :

```bash
# Destructif pour les historiques Kafka/ZooKeeper et marqueurs de CE laboratoire.
docker compose down -v
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
export MODE=token
docker compose up -d
```

La suppression des volumes est justifiée ici par une nouvelle expérience vierge ; sauvegarder d'abord les traces utiles. Elle ne constitue pas une reprise après panne avec conservation de droits.

## 10. Calculs de graphes et benchmarks

Lancer les trois philosophes sans obligation de démarrer leurs boucles. Depuis la racine, pour des processus Java locaux :

```bash
curl -s -H 'Content-Type: application/json' \
 -d '{"graph":{"vertices":[0,1,2,3],"edges":[{"from":0,"to":1},{"from":1,"to":2},{"from":2,"to":0}],"directed":true},"workers":["http://localhost:8201","http://localhost:8202"]}' \
 http://localhost:8200/api/graph/degrees | python3 -m json.tool
curl -s -H 'Content-Type: application/json' \
 -d '{"graph":{"vertices":[0,1,2,3],"edges":[{"from":0,"to":1},{"from":1,"to":2},{"from":2,"to":0}],"directed":true},"workers":["http://localhost:8201","http://localhost:8202"],"source":0,"target":3}' \
 http://localhost:8200/api/graph/reachable | python3 -m json.tool
```

Le sommet 3 est isolé ; l'accessibilité attendue est false malgré le cycle 0→1→2→0. Pour Compose, remplacer les URL Workers du JSON par leurs noms de conteneurs. Le champ `referenceMatches` doit être vrai ; une erreur Worker ne doit jamais être convertie en résultat incomplet réussi.

```bash
python3 scripts/benchmark.py --help
```

Exécuter une matrice de trois tailles, un puis deux Workers, deux opérations et trois répétitions, avec un échauffement exclu par configuration :

```bash
python3 scripts/benchmark.py --sizes 100 1000 10000 --workers http://localhost:8201 http://localhost:8202 --repeats 3 --output docs/evidence/benchmark-graph.csv
```

Avec Compose, conserver le Master accessible sur localhost:8200, mais remplacer les deux arguments Workers par `http://philosopher-1:8080 http://philosopher-2:8080` : ces URL seront appelées depuis le Master conteneurisé.

Sur une cohorte **déjà active et uniforme** en mode token ou zookeeper, mesurer la coordination :

```bash
python3 scripts/benchmark-coordination.py --seconds 12 --output docs/evidence/benchmark-coordination-local.json
```

Ce script ne change pas de mode et échoue s'il n'observe pas de progression chez chaque philosophe. Il échantillonne les dernières attentes, et ne produit donc pas une distribution exacte par repas. Les nombres de requêtes HTTP et de paquets ZooKeeper ne sont pas directement comparables.

Lire aussi les conventions de mesure du chapitre 07. Les mesures dépendent de la machine ; le script doit comparer les résultats à la référence et écrire ses observations réelles. Un speedup inférieur à 1 est plausible pour des graphes petits, où HTTP coûte plus que les opérations de comptage.

## 11. Déploiement Kubernetes local

Ces étapes nécessitent `kubectl` et Kind ou Minikube installés selon leurs documentations officielles. Elles ne sont pas présentées comme déjà exécutées si ces outils manquent dans [RESULTATS_TESTS.md](RESULTATS_TESTS.md).

Avec Kind, depuis la racine :

```bash
kind create cluster --name dining
# Construire les trois images locales avant chargement.
docker build --build-arg MODULE=philosopher-service -t dining-philosopher:local .
docker build --build-arg MODULE=supervisor-service -t dining-supervisor:local .
docker build --build-arg MODULE=monitor-service -t dining-monitor:local .
kind load docker-image --name dining dining-philosopher:local dining-supervisor:local dining-monitor:local
```

Modifier `APP_EPOCH` dans `k8s/all.yaml` en une nouvelle valeur UUID commune **avant le premier déploiement**. Adapter le mode configuré dans le StatefulSet si nécessaire ; ne pas changer les identités ou replicas au milieu d'une exécution.

```bash
kubectl apply -f k8s/all.yaml
kubectl -n dining get pods,services,statefulsets,deployments,pvc
kubectl -n dining rollout status statefulset/philosopher --timeout=180s
kubectl -n dining logs philosopher-0
kubectl -n dining describe pod philosopher-0
kubectl -n dining port-forward service/monitor 8181:8080
```

Le dernier terminal reste ouvert et rend le dashboard accessible sur `http://localhost:8181`. Un autre terminal peut transmettre `/api/cohort/start?mode=spoiled`. `Ctrl+C` arrête seulement le tunnel, pas les Pods.

Avec Minikube, utiliser `minikube start`, puis `minikube image load <image>` pour chacune des trois images à la place des commandes Kind. Le reste des commandes kubectl est identique si le contexte pointe vers ce cluster.

Les Pods philosophes ont chacun un PVC de sécurité. Le marqueur empêche un redémarrage avec réinitialisation silencieuse des jetons. Après panne, un CrashLoopBackOff lié au marqueur exige un arrêt et une réinitialisation **de toute la cohorte**, pas la suppression isolée du marqueur de P0. Voir chapitre 11.

Pour arrêter le laboratoire Kubernetes : demander d'abord l'arrêt des boucles, puis `kubectl delete -f k8s/all.yaml`. Cette commande retire les objets décrits, dont le namespace ; elle peut entraîner la suppression de données du laboratoire. Pour conserver des traces, les exporter avant. `kind delete cluster --name dining` détruit le cluster local dédié ; ne pas l'utiliser contre un cluster partagé.

## 12. Diagnostic rapide

| Symptôme | Vérification | Interprétation |
|---|---|---|
| Port déjà occupé | `ss -ltnp` | Ancienne cohorte ou autre projet ; ne pas tuer sans identifier |
| Maven échoue | `.run/build.log` ou sortie Maven | Première cause de compilation/téléchargement |
| 409 au démarrage | `/api/state` sur tous les pairs | Boucle active, mode différent ou cohorte incomplète |
| Jeton en transit | `/api/tokens`, logs de source/cible | ACK incertain ; aucune recréation |
| Mode ZK bloqué | Connexion 2181, état session | Serveur absent, verrou occupé ou session suspendue |
| Événements absents | `monitorFailures`, topic, logs consumer | Monitoring dégradé ; pas une preuve de non-exécution |
| Pod redémarre mais ne repart pas | Logs sur `/state/started` | Protection anti-duplication volontaire |

Ne pas modifier plusieurs paramètres à la fois pour « faire passer » une démonstration. Conserver la commande, la sortie, le scénario et la limitation observée.
