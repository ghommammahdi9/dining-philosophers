# Résultats réellement obtenus — 8 décembre 2026

## Compilation et tests automatisés

Commande **effectivement exécutée depuis la racine** :

```bash
RUN_KAFKA_TESTS=true mvn -B clean verify
```

Résultat final : **BUILD SUCCESS, 45 tests, 0 échec, 0 erreur, 0 ignoré**. Durée Maven : **40,426 s**, fin le 08/12/2026 à 11:24:38 Europe/Paris. Preuve brute : [maven-final-verify.log](evidence/maven-final-verify.log). [Résumé extrait des XML Surefire](evidence/test-summary.json). Le test Kafka n'a pas été sauté : son activation explicite est indispensable pour le reproduire.

Environnement : Linux6.8 x86_64, Java21.0.10 hôte avec cible Maven Java17, Maven3.8.7, Docker29.1.3. Les conteneurs applicatifs exécutent Java17. Kafka3.9.1, ZooKeeper3.9.3 et Curator5.7.1 sont épinglés. Tous les exemples pédagogiques de traces dans les chapitres sont distincts des fichiers de preuves ci-dessous.

| Suite | Tests | Échecs | Erreurs | Ignorés |
|---|---:|---:|---:|---:|
| `fr.cytech.common.LamportClockTest` | 2 | 0 | 0 | 0 |
| `fr.cytech.monitor.EventJournalTest` | 3 | 0 | 0 | 0 |
| `fr.cytech.monitor.KafkaMonitoringTest` | 1 | 0 | 0 | 0 |
| `fr.cytech.monitor.MonitorApiTest` | 3 | 0 | 0 | 0 |
| `fr.cytech.philosopher.AdmissionTest` | 3 | 0 | 0 | 0 |
| `fr.cytech.philosopher.HttpCohortTest` | 1 | 0 | 0 | 0 |
| `fr.cytech.philosopher.PhilosopherLifecycleTest` | 3 | 0 | 0 | 0 |
| `fr.cytech.philosopher.ProtocolFaultTest` | 4 | 0 | 0 | 0 |
| `fr.cytech.philosopher.TokenBootGuardTest` | 1 | 0 | 0 | 0 |
| `fr.cytech.philosopher.TokenStoreTest` | 2 | 0 | 0 | 0 |
| `fr.cytech.philosopher.ZooKeeperDiningTest` | 3 | 0 | 0 | 0 |
| `fr.cytech.philosopher.graph.GraphAlgorithmsTest` | 4 | 0 | 0 | 0 |
| `fr.cytech.philosopher.graph.GraphHttpIntegrationTest` | 3 | 0 | 0 | 0 |
| `fr.cytech.philosopher.graph.GraphMasterTest` | 9 | 0 | 0 | 0 |
| `fr.cytech.supervisor.ForksTest` | 3 | 0 | 0 | 0 |

## Ce qui a été exercé

- Lamport : incréments, max+1, valeur distante invalide, mille incréments concurrents.
- Superviseur : attente circulaire canonique, course forcée par barrière et 300 demandes concurrentes de paires protégées. La réussite du test de course signifie que le défaut intentionnel a été reproduit.
- Admission : demandes simultanées, départage, retransmission, ancienne libération et mauvaise époque.
- Jetons : retrait avant envoi, livraison répétée, retransfert, ancien message, perte de réponse simulée, partition, délai métier et aucun jeton recréé.
- Régression outbox : un donneur dont la boucle de dîner est inactive retente un ancien transfert lors d'une nouvelle demande de déplacement. Le test a échoué avant le correctif : [outbox-regression-red.log](evidence/outbox-regression-red.log).
- Cycle de vie : cent démarrages/arrêts immédiats, refus de changer de mode et mesure de l'attente centralisée. Ce dernier contrôle a trouvé un compteur resté à zéro ; preuve rouge [central-wait-red.log](evidence/central-wait-red.log), puis suite finale verte.
- HTTP réel : trois applications Spring Boot à ports distincts demandent simultanément, les trois progressent ; le récepteur d'événements vérifie l'absence de repas simultanés dans le scénario token. Ces contextes partagent une JVM de test ; l'exécution Compose ci-dessous fournit également trois processus isolés.
- ZooKeeper : serveur de test Curator réel, clients distincts, exclusion, arrêt du serveur/SUSPENDED et expiration réelle injectée par `KillSession`/LOST, interruption de l'ancien repas et acquisition avec nouvelle session. Cela ne démontre aucun fencing d'une ressource externe.
- Graphes : degrés orientés/non orientés, boucles, multiarêtes, frontières de partition, BFS avec cycles et références séquentielles, résultats dupliqués, Worker indisponible, réponse HTTP retardée après timeout et relance alternative.
- Moniteur : validation, tri, rétention, déduplication et API Spring Boot. Testcontainers lance un vrai broker Kafka, envoie deux fois le même événement et vérifie une seule entrée.

## Exécution locale et Compose

| Vérification réelle | Observation | Preuve |
|---|---|---|
| `scripts/run-local.sh spoiled`, démarrage via API, puis stop | Trois JVM philosophes : au moins 2 repas chacune ; dashboard HTTP200 ; arrêt des cinq services | [états](evidence/local-spoiled-states.json), [lancement](evidence/local-spoiled-launch.log), [arrêt](evidence/local-spoiled-stop.log) |
| Même séquence en `locked` | Trois philosophes : 2 repas chacun | [états](evidence/local-locked-states.json), [lancement](evidence/local-locked-launch.log) |
| Images applicatives | Builds supervisor, monitor et philosopher réussis | [supervisor](evidence/docker-supervisor-build.log), [monitor](evidence/docker-monitor-build.log), [philosopher final](evidence/docker-philosopher-final-build.log) |
| Compose, projet isolé `dining-audit` | Kafka/ZK disponibles, API santé UP ; 3 conteneurs philosophes progressent via HTTP et événements Kafka collectés | [santé](evidence/compose-health.json), [trace](evidence/compose-token-trace.json) |
| Arrêt de la cohorte token | Repas cumulés [99,101,103], états finaux inactifs sans erreur, 1218 événements dans le snapshot | [snapshot complet](evidence/compose-token-final.json) |
| Recréation isolée après down sans suppression des volumes | Sortie78 et message de refus ; pas de réinitialisation d'un jeton | [résultat](evidence/compose-guard-result.txt), [journal](evidence/compose-guard-restart.log) |
| Healthchecks de l'image finale | 7 conteneurs de mesure observés healthy | [conteneurs](evidence/measure-zookeeper-containers.json) |
| `python3 scripts/scenarios.py` | Chacun garde une fourchette, secondes prises refusées, deadlock=true ; annulation contrôlée puis toutes libres | [JSON](evidence/deadlock-http.json), [sortie](evidence/deadlock-http.log) |

Le contrôle des ports du script local a été corrigé : `SO_REUSEADDR` distingue un port libre ayant des connexions TCP TIME_WAIT d'un vrai serveur en écoute. Le relancement immédiat a ensuite fonctionné. Les commandes de fin de mission ont arrêté les cohortes créées ; aucune exposition publique n'a été effectuée. Les volumes des trois projets Compose expérimentaux sont conservés.

## Benchmarks de graphes : mesures réelles

Commande depuis la racine, avec Master accessible sur l'hôte et Workers nommés sur le réseau    Compose :

```bash
python3 scripts/benchmark.py \
  --workers http://philosopher-1:8080 http://philosopher-2:8080 \
  --sizes 100 1000 10000 --repeats 3
```

36 mesures vérifiées : 3 tailles × 2 opérations × 2 nombres de Workers × 3 répétitions, après un échauffement par configuration. Chaque graphe a 4 fois plus d'arcs que de sommets, générés avec graine20261208+n. [CSV brut](evidence/benchmark-graph.csv), [métadonnées](evidence/benchmark-graph.metadata.json), [console](evidence/benchmark-graph-console.log).

Moyennes des durées distribuées Java côté serveur en millisecondes, hors calcul de référence ; le temps client inclut HTTP et vérification séquentielle. Speedup ici = temps avec un Worker / temps avec deux Workers, donc ce n'est pas le speedup par rapport à la référence séquentielle (fourni séparément dans le CSV).

| Sommets | Opération | 1 Worker (ms) | 2 Workers (ms) | Speedup1→2 |
|---:|---|---:|---:|---:|
| 100 | degrees | 6.892 | 5.533 | 1.246 |
| 100 | reachable | 19.899 | 20.664 | 0.963 |
| 1000 | degrees | 12.818 | 12.437 | 1.031 |
| 1000 | reachable | 17.661 | 20.358 | 0.868 |
| 10000 | degrees | 51.891 | 35.374 | 1.467 |
| 10000 | reachable | 16.051 | 23.188 | 0.692 |

Les degrés à 10000 sommets profitent ici du deuxième Worker ; le BFS mesuré ne s'accélère pas. Les barrières par niveau, la sérialisation JSON, le réseau et la faible quantité de travail limitent le gain. Le générateur produit un graphe spécifique : ne pas extrapoler à toutes les topologies. Les boucles token étaient actives pendant cette première matrice : cette charge de fond est une limite de l'expérience. Aucun intervalle de confiance ni résultat JMH n'est prétendu.

## Comparaison expérimentale jetons/ZooKeeper

Deux cohortes distinctes, nouvelles époques, même machine et mêmes plages par défaut de pensée/repas ; fenêtre d'environ12 secondes après démarrage. L'observation s'effectue toutes les200ms via HTTP.

| Mesure | Jetons HTTP | ZooKeeper |
|---|---:|---:|
| Durée effective (s) | 12,056 | 12,132 |
| Repas achevés par philosophe | 10 / 11 / 10 | 13 / 12 / 12 |
| Débit total (repas/s) | 2,571 | 3,050 |
| Moyenne des dernières attentes échantillonnées (ms) | 280,60 | 97,09 |
| Maximum échantillonné (ms) | 994 | 397 |
| Requêtes HTTP sortantes des philosophes | 578 | 0 |
| Paquets reçus par ZooKeeper, différence `mntr` | 2 | 286 |

Preuves : [jetons](evidence/benchmark-token.json), [ZooKeeper](evidence/benchmark-zookeeper.json). Script de reproduction :

```bash
python3 scripts/benchmark-coordination.py --seconds 12 --output docs/evidence/ma-mesure.json
```

La cohorte doit déjà être active et uniforme. Changer d'algorithme exige une nouvelle cohorte, pas un simple deuxième appel start. **Un paquet ZooKeeper n'est pas une requête HTTP** ; les deux lignes de comptage ne permettent pas un ratio direct de coût réseau. Les2 paquets observés pendant la phase token proviennent notamment de l'administration/healthchecks et ne signifient pas que le protocole token utilise ZooKeeper. Les attentes sont des échantillons de la dernière attente connue, pas la moyenne exacte de chaque repas. Durées aléatoires sans graine et fenêtre courte : comparaison exploratoire, sans démonstration de supériorité générale ni d'équité universelle. Tous les philosophes ont progressé dans les deux fenêtres.

## Déploiement, CI et blocages réels

- `EPOCH=validation docker compose config --quiet` : succès.
- Syntaxe Bash des lanceurs/healthcheck, compilation Python des scripts et `node --check` sur le JavaScript du tableau de bord : succès. Le dashboard a été servi via HTTP ; aucune validation visuelle dans un navigateur ni capture d'écran n'est revendiquée.
- `PYTHONPATH=/tmp/dining-validation python3 scripts/validate-configs.py` : **12 ressources Kubernetes valides en schéma1.31 strict**, [preuve](evidence/kubernetes-schema-final.log). Dépendances épinglées dans `scripts/requirements-validation.txt` ; installation reproductible en environnement virtuel au chapitre12.
- Le téléchargement initial de kubeconform a rencontré des timeouts GitHub/GHCR : [preuve](evidence/kubeconform-download.log). La solution de remplacement a réellement validé les schémas. Le workflow final utilise ce même validateur Python.
- `kubectl` et Kind/Minikube ne sont pas installés : **aucun déploiement sur cluster Kubernetes n'est vérifié**. Installer ces outils puis suivre `docs/15_GUIDE_EXECUTION.md` et `kubectl apply -f k8s/all.yaml`.
- **Aucun run GitHub Actions distant n'a été exécuté**. La compilation, les tests, les images et les validations équivalentes ont été exécutés localement. Un dépôt distant doit être choisi et publié volontairement par l'étudiant avant d'observer les checks.
- Une erreur initiale Testcontainers avec l'API Docker29 a été corrigée en épinglant `api.version=1.44` dans `monitor-service/src/test/resources/docker-java.properties` ; [trace initiale](evidence/monitor-kafka-api-error.log). Le test réel final est vert.

Les fichiers `*red.log`, `*-error.log` et les premières étapes de compilation gardent les échecs de construction et régressions détectées ; leur présence n'est pas le résultat final. La commande finale et ses XML font référence. Les tests explorent des exécutions finies ; ils ne prouvent pas tous les entrelacements, toutes les pannes ni une disponibilité permanente. La progression du protocole token suppose des délais compatibles avec le budget métier30s, des processus coopératifs et aucune incarnation restaurée avec état perdu.
