# Bilan de mission

## Projet et état initial

Projet livré : **`/home/cytech/IdeaProjects/dining-philosophers`**. Dépôt Git local indépendant, sans publication distante. Le PDF recherché a finalement été retrouvé sous `/home/cytech/Downloads/projet.pdf` et `projet (1).pdf` ; les deux copies étaient identiques. Les six pages ont été lues avant création du code. Une copie est conservée dans `docs/source/projet.pdf`, avec extraction textuelle et empreinte dans l'audit.

Les travaux existants `tp2-spring`, `tp3-kafka` et `tp5-resilience` ont été inspectés puis **conservés intégralement, sans modification ni suppression**. Ils abordaient des philosophes voisins ou une démonstration locale, intégrés à d'autres TP ; aucun n'implémentait le projet complet de ce PDF. Leurs POM, sources, tests, scripts, historiques de preuves et fichiers de configuration restent à leur emplacement initial. Ils n'avaient pas de dépôt Git local permettant une revue de branches/historique. Aucun résultat de leurs anciennes sessions n'est présenté comme un nouveau test.

## Réalisation

- Quatre modules Maven Java17/Spring Boot : communication commune, philosophe, superviseur et moniteur.
- Six modes : philosophes gâtés ; prises individuelles naïves ; paire sans verrou ; paire protégée ; jetons HTTP avec admission distribuée ; locks ZooKeeper/Curator.
- Horloges de Lamport, demandes ordonnées, transferts versionnés idempotents, retries, délais et arrêts sûrs. Aucun service dédié aux fourchettes dans le protocole token ; aucune attribution centralisée. Les deux jetons0,1 sont choisis automatiquement, sans voisinage.
- Master–Worker embarqué dans les philosophes : degrés orientés/non orientés avec boucles et multiarêtes, BFS distribué, retries Workers, résultats identifiés et agrégation unique.
- Événements HTTP locaux ou Kafka, déduplication et historique borné, dashboard HTML et Actuator. Docker/Compose avec healthchecks ; Kubernetes à identités stables et garde-fous persistants ; CI GitHub Actions sans publication publique.
- Tests JUnit5/Mockito/Spring Boot, Kafka Testcontainers réel et ZooKeeper de test réel. Documentation pédagogique française,20 chapitres,60 questions/réponses et démo15min.

Le protocole assume un membership fixe, des pairs coopératifs et aucune reprise avec perte d'état. Le délai métier30s peut annuler une demande ; la progression/équité dépend donc de délais compatibles et de demandes non annulées. L'admission globale limite le parallélisme à un repas ; ce compromis est expliqué plutôt que caché. Un timeout ne recrée jamais un jeton. Les marqueurs bloquent les redémarrages dangereux, ils ne récupèrent pas l'état.

## Arborescence utile

```text
dining-philosophers/
├── pom.xml
├── common/                 # horloge, événement
├── philosopher-service/    # boucle, protocole, ZooKeeper, graphes Master–Worker
├── supervisor-service/     # trois expériences d'attribution
├── monitor-service/        # API, Kafka, dashboard
├── Dockerfile, compose.yaml, docker/healthcheck.sh
├── k8s/all.yaml
├── .github/workflows/ci.yml
├── scripts/                # lancement/arrêt, scénarios, benchmarks, schémas
├── README.md
└── docs/                   # cours, source PDF, résultats et preuves
```

La [liste des sources](ARBORESCENCE.md) donne les classes réelles et tous les fichiers utiles.

## Démarrage exact

Depuis un terminal Linux :

```bash
cd /home/cytech/IdeaProjects/dining-philosophers
RUN_KAFKA_TESTS=true mvn -B clean verify
./scripts/run-local.sh spoiled
curl -X POST 'http://localhost:8181/api/cohort/start?mode=spoiled'
# Navigateur : http://localhost:8181
./scripts/stop-local.sh
```

Le test Kafka exige Docker. `mvn verify` sans variable lance les tests ordinaires et signale le test Kafka ignoré. Le lancement local utilise des événements HTTP et ne requiert pas de broker. Pour une nouvelle démonstration, utiliser `locked`, `token` ou les autres modes au lancement du script, puis le même mode dans l'appel start. Le mode reste fixe pendant la vie des processus. `zookeeper` exige un serveur à localhost2181 ; la version Compose l'inclut.

Compose, depuis cette même racine, **avec un nom de projet de laboratoire neuf** pour ne pas réutiliser les anciens marqueurs :

```bash
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
export MODE=token
export COMPOSE_PROJECT_NAME="dining-${EPOCH}"
docker compose up --build -d
curl -X POST 'http://localhost:8181/api/cohort/start?mode=token'
docker compose logs -f philosopher-0 monitor
# Ctrl+C arrête seulement le suivi des journaux.
curl -X POST http://localhost:8181/api/cohort/stop
docker compose down
```

Conserver ces variables jusqu'au `down` pour viser la bonne cohorte. Toutes les cohortes précédentes doivent être arrêtées avant d'occuper à nouveau les mêmes ports. Les marqueurs des volumes empêchent un simple redémarrage avec réinitialisation de jetons. Les volumes expérimentaux existants ont été conservés ; ne pas effacer un marqueur isolé pour contourner cette protection. Voir le guide15 pour une réinitialisation complète volontaire et ses conséquences.

## Adresses réellement configurées

| Composant | Adresse locale |
|---|---|
| Tableau de bord et API moniteur | http://localhost:8181 |
| Superviseur | http://localhost:8180/api/state |
| Philosophes | http://localhost:8200/api/state ; ports8201 et8202 identiques |
| Jetons de P0 | http://localhost:8200/api/tokens |
| Santé, chaque application | `/actuator/health` sur son port |
| Métriques, chaque application | `/actuator/metrics` sur son port |
| Master–Worker de P0 | POST http://localhost:8200/api/graph/degrees et `/api/graph/reachable` |
| Kafka, avec Compose | localhost:9092 |
| ZooKeeper, avec Compose | localhost:2181 |

Ces URL sont configurées et ont été utilisées pendant les vérifications. **Les services expérimentaux sont arrêtés à la fin de la mission** ; les URL répondent après lancement.

## Résultats et points encore non vérifiés

Validation finale : **45 tests,0 échec,0 erreur,0 ignoré** avec `RUN_KAFKA_TESTS=true mvn -B clean verify`. Trois images construites ; sept conteneurs observés healthy ; scénario de deadlock et annulation contrôlée ; redémarrage dangereux refusé avec code78.36 mesures de graphes vérifiées et deux fenêtres réelles de comparaison token/ZooKeeper. Les chiffres, limites et logs figurent dans [RESULTATS_TESTS.md](RESULTATS_TESTS.md), les exigences ligne par ligne dans [AUDIT.md](AUDIT.md).

Restent non exécutés : **déploiement sur cluster Kubernetes** (kubectl/Kind/Minikube absents) et **workflow GitHub distant** (aucun dépôt distant publié). Les12 ressources Kubernetes ont cependant été validées avec un schéma strict et les commandes de CI exécutées localement. Le téléchargement initial de kubeconform a échoué ; le validateur Python de remplacement fonctionne et est utilisé dans le workflow final.

Limites assumées : pas de récupération durable automatique des jetons, pas de reconfiguration en ligne, pas de protection contre participants malveillants, pas de fencing d'effets externes, broker Kafka et serveur ZooKeeper uniques dans le laboratoire, Master en mémoire. Les tests ne prouvent pas tous les entrelacements possibles. Les mesures de performance sont exploratoires sur une seule machine ; le test de dashboard est HTTP et syntaxique, sans capture ni inspection visuelle navigateur revendiquée.

## Documentation et soutenance

[INDEX.md](INDEX.md) relie les20 chapitres. Le [guide débutant](15_GUIDE_EXECUTION.md) détaille les commandes et répertoires ; le [guide du code](16_GUIDE_CODE.md) explique classes et méthodes ; la [préparation orale](18_PREPARATION_SOUTENANCE.md) contient60 questions avec réponses et un scénario de15minutes ; le [rapport technique](19_RAPPORT_TECHNIQUE.md) expose conception, justifications et limites.
