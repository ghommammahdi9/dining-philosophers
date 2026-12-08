# Audit et conformité

Audit commencé le 8 décembre 2026, avant création du code. Référence principale : [sujet original, six pages](source/projet.pdf), intégralement lu et extrait dans [projet.txt](source/projet.txt). Les exemplaires `Downloads/projet.pdf` et `Downloads/projet (1).pdf` ont la même empreinte SHA256 : `9ff121793f354d34c8f914687796e3ec7cedf06df7e68d8c89343245c2bf9cd8`.

## État initial et recherches

Recherche `rg --files --hidden` dans `/home/cytech`, `find -L` dans Documents et Downloads (liens vers `/data/CYTECHDATA`), recherche des répertoires Git et des noms `philosoph*`, `supervisor-service`, `monitor-service`. Les premiers accès au disque de données ont été longs mais ont finalement réussi. Les répertoires `/home/cytech/Projects` et `/mnt/data` n'existent pas.

Trois travaux connexes existent :

| Emplacement conservé intégralement | Observation du code et des fichiers de construction |
|---|---|
| `/home/cytech/IdeaProjects/tp2-spring` | TP Spring : produits/clients, superviseur et cinq philosophes. `TP_STATUS.md`, POM, scripts, sources et tests examinés. Acquisition distribuée limitée aux voisins, nombre 5 fixé ; ce n'est pas le protocole du PDF. |
| `/home/cytech/IdeaProjects/tp3-kafka` | TP Kafka commandes/clients/statistiques + reprise des philosophes du TP2. README, POM, Compose, Dockerfile, documentation et sources examinés. `FourchetteLocale` accepte seulement deux voisins ; `PhilosopheCycle` n'a ni horloge Lamport ni diffusion générale. `Fourchettes` protège déjà une paire avec synchronized. Pas de Master–Worker ni de moniteur pour ce sujet. |
| `/home/cytech/IdeaProjects/tp5-resilience` | Sujet TP5 distinct, services client/commande et démonstration locale des philosophes. Pas de microservices à jetons correspondant au sujet. |

Aucun de ces trois dossiers n'est un dépôt Git local : pas d'historique, de branche ni de modifications Git comparables (`git -C ... status` retourne « not a git repository » pour tp3). Les rapports `target/surefire-reports` existants sont des preuves historiques de ces TP, jamais des résultats de la présente mission. Aucun fichier de ces TP n'a été changé. Aucun projet autonome portant l'architecture complète du PDF n'a été trouvé dans les emplacements inspectés. Le nouveau dépôt indépendant est `/home/cytech/IdeaProjects/dining-philosophers` ; il ne remplace aucun TP.

Outils observés : Java 21.0.10 exécutant la cible Java17, Maven3.8.7, Docker29.1.3 et démon accessible. `kubectl` absent initialement. Versions figées dans les POM pour reproductibilité ; Boot3.5.6 reprend une version stable déjà disponible localement, pas une promesse de dernier correctif.

## Matrice

État final après tests réels. « COMPLET ET VÉRIFIÉ » désigne la fonctionnalité livrée et les vérifications citées, sous les hypothèses documentées ; ce statut ne constitue pas une preuve formelle de tous les entrelacements. Détails et durées : [RESULTATS_TESTS.md](RESULTATS_TESTS.md).

| Exigence du PDF | Fichier correspondant | État | Test associé | Résultat observé | Travail restant |
|---|---|---|---|---|---|
| §1 N processus indépendants, durée aléatoire, boucle | philosopher-service/.../Philosopher.java ; compose.yaml | COMPLET ET VÉRIFIÉ | HttpCohortTest ; lancement local et Compose | Trois JVM/conteneurs distincts progressent, états HUNGRY/EATING/DONE | N fixé par configuration cohérente de cohorte |
| §1 événements et horloge locale | common/.../Event.java ; LamportClock.java ; EventPublisher.java | COMPLET ET VÉRIFIÉ | LamportClockTest ; KafkaMonitoringTest | Incréments concurrents, max+1, événement réel Kafka | Pas de garantie de livraison durable de tous les événements après crash |
| §1 historique et tableau de bord | monitor-service/.../EventJournal.java ; static/index.html | COMPLET ET VÉRIFIÉ | MonitorApiTest ; EventJournalTest ; HTTP200 | Historique trié et dédupliqué, états et ressources consultables | Rétention bornée ; rendu navigateur non inspecté visuellement |
| §2 demandes individuelles naïves | Forks.one/available ; Philosopher.centralized | COMPLET ET VÉRIFIÉ | ForksTest ; scripts/scenarios.py | Trois premières prises puis trois refus, attente circulaire et annulation | Défaut intentionnel, pas solution de production |
| §3.1 réservation de paire sans verrou | Forks.pairUnsafe | COMPLET ET VÉRIFIÉ | unsafePairDemonstratesCheckThenAct | Barrière force deux accords incompatibles | Défaut intentionnel clairement isolé par scénario |
| §3.2 section critique protégée | Forks.pairLocked | COMPLET ET VÉRIFIÉ | protectedPairNeverSharesAFork ; local-locked-states.json | 300 demandes concurrentes et 3 processus progressent | Aucun mélange avec mode unsafe pendant une exécution correcte |
| §3.3 HTTP sans superviseur central | TokenProtocol ; PhilosopherController | COMPLET ET VÉRIFIÉ | HttpCohortTest ; Compose token | Admission et transferts entre philosophes | Pas de tolérance byzantine ni authentification de laboratoire |
| §3.3 diffusion horodatée, réception et mémorisation | Admission ; LamportClock ; TokenProtocol.acquire | COMPLET ET VÉRIFIÉ | AdmissionTest ; HttpCohortTest | Demandes conservées, réponses différées, horloges et ordre(timestamp,id) | Membership fixe |
| §3.3 deux fourchettes quelconques | TokenProtocol.acquire | COMPLET ET VÉRIFIÉ | HttpCohortTest | Tous obtiennent automatiquement les jetons0,1 sans voisinage | Un seul repas simultané : compromis explicite |
| §3.3 transfert exclusif concurrent | TokenStore ; TokenProtocol.Delivery/Ack | COMPLET ET VÉRIFIÉ | TokenStoreTest ; ProtocolFaultTest | Source retirée avant livraison, versions monotones, ACK et doublons | État volatil ; aucune reprise individuelle |
| §3.3 délais retransmissions et idempotence | TokenProtocol.move/flush ; Admission.release | COMPLET ET VÉRIFIÉ | ProtocolFaultTest | Partition, réponse perdue, timeout et donneur inactif | Après abandon métier, arrêt global si état non confirmé |
| §3.3 prévention interblocage/famine, équité | Admission ; docs05/17 | COMPLET ET VÉRIFIÉ | AdmissionTest ; HTTP3 pairs ; benchmarks token | Ordre expliqué, tous progressent dans traces exécutées | Progression conditionnelle aux délais compatibles30s ; aucun théorème sous délais arbitraires |
| §3.3 panne ou possession incertaine | TokenBootGuard ; marqueurs Compose/PVC | COMPLET ET VÉRIFIÉ | TokenBootGuardTest ; restart Compose | Redémarrage isolé refusé avec sortie78 ; aucune recréation sur timeout | Récupération durable automatique non implémentée, hypothèse explicitée |
| §3.4 deuxième solution distribuée | ZooKeeperDining.java | COMPLET ET VÉRIFIÉ | ZooKeeperDiningTest ; Compose zookeeper | Deux locks ordonnés, suspension et expiration réelle LOST testées | Effets externes exigeraient fencing ; laboratoire mono-serveur |
| §3.4 comparaison expérimentale | docs06 ; scripts/benchmark-coordination.py | COMPLET ET VÉRIFIÉ | benchmark-token.json ; benchmark-zookeeper.json | Fenêtres réelles12s, progression3 pairs, compteurs réseau | Échantillons courts, unités réseau différentes, pas étude statistique exhaustive |
| §4 JUnit5 Mockito intégration concurrence | **/src/test | COMPLET ET VÉRIFIÉ | RUN_KAFKA_TESTS=true mvn -B clean verify | 45 tests,0 échec,0 erreur,0 ignoré | Vérification formelle exhaustive hors périmètre réalisé |
| §4 délais pannes interruptions | ProtocolFaultTest ; GraphHttpIntegrationTest ; ZooKeeperDiningTest | COMPLET ET VÉRIFIÉ | suites citées | Transport simulé défaillant, HTTP retardé, serveur ZK perdu | Pas de campagne réseau chaos exhaustive |
| §4 distinguer tests et preuves | docs05/13 ; RESULTATS_TESTS | COMPLET ET VÉRIFIÉ | revue documentaire ; logs bruts | Hypothèses, preuves conditionnelles et observations séparées | L'étudiant doit reproduire et expliquer |
| §5 Master porté par un philosophe | philosopher-service/.../graph/GraphController.java | COMPLET ET VÉRIFIÉ | GraphHttpIntegrationTest ; benchmarks HTTP | Master dans le même service que le philosophe, Workers autres instances | Pas de reprise du Master après crash |
| §5 charger/générer et partitionner graphe | GraphController ; GraphMaster ; scripts/benchmark.py | COMPLET ET VÉRIFIÉ | GraphAlgorithmsTest ; GraphMasterTest | Graphe JSON chargé, graphes reproductibles générés, partitions par sommet | Graphe complet tient en mémoire Master |
| §5 degrés et arêtes inter-partitions | GraphAlgorithms ; GraphMaster.partitions | COMPLET ET VÉRIFIÉ | GraphAlgorithmsTest ; GraphMasterTest | Incidences comptées seulement chez propriétaire du sommet, boucles et multiarêtes | Benchmark limité à10000 sommets |
| §5 résultats retardés dupliqués et relances | GraphMaster ; GraphWorker ; ResultCollector | COMPLET ET VÉRIFIÉ | GraphMasterTest ; GraphHttpIntegrationTest | ID unique, tentative alternative, une agrégation | Cache Worker borné, recalcul sans effet de bord après éviction |
| §5 accessibilité parallèle | GraphMaster.reachable ; GraphAlgorithms | COMPLET ET VÉRIFIÉ | GraphMasterTest ; GraphHttpIntegrationTest | BFS niveaux, cycles, sommets visités et référence vérifiés | Coût barrières et communications documenté |
| §5 performances variables | scripts/benchmark.py ; docs07/08 | COMPLET ET VÉRIFIÉ | benchmark-graph.csv | 36 mesures,3 tailles,1/2 Workers,2 opérations,3 répétitions | Pas de gain universel revendiqué |
| §6 Docker Compose | Dockerfile ; docker/healthcheck.sh ; compose.yaml | COMPLET ET VÉRIFIÉ | builds3 images ; Compose | Sept conteneurs healthy, ports et réseaux fonctionnels | Images pour laboratoire, pas durcissement production |
| §6 Kafka asynchrone | EventPublisher ; monitor KafkaEvents | COMPLET ET VÉRIFIÉ | KafkaMonitoringTest ; Compose | Vrai broker Testcontainers et événement de bout en bout | Broker unique, déduplication bornée, pas promesse exactly-once |
| §6 Kubernetes | k8s/all.yaml ; scripts/validate-configs.py | PARTIEL | validation stricte12 ressources | Schémas1.31 valides ; identité et marqueurs configurés | Kubectl et cluster Kind/Minikube absents : déploiement non exécuté |
| §6 CI/CD | .github/workflows/ci.yml | NON TESTÉ | commandes locales équivalentes | Tests, images et validation exécutés localement | Publier volontairement un dépôt GitHub puis vérifier run distant ; aucun déploiement public |
| §6 supervision santé logs pannes | Actuator ; dashboard ; scripts | COMPLET ET VÉRIFIÉ | health Compose ; MonitorApiTest ; snapshots | UP, compteurs, erreurs et observabilité affichés | Pas Prometheus/Grafana, non nécessaires au laboratoire |
| §7 code Git et instructions | dépôt local ; README ; docs15 | COMPLET ET VÉRIFIÉ | git status ; lancements locaux et Docker | Projet indépendant et démarrage reproduit | Dépôt distant non créé |
| §7 rapport et résultats | docs19 ; RESULTATS_TESTS ; docs/evidence | COMPLET ET VÉRIFIÉ | revue ; preuves brutes | Rapport et résultats mesurés fournis | Soutenance réelle de l'étudiant à préparer |
| §8 ressources et appropriation | docs01 à20 ; docs18 | COMPLET ET VÉRIFIÉ | contrôle liens locaux et chapitres | Sources officielles,60 Q/R, scénario15min, concepts reliés au code | Exercices à refaire personnellement |

## Exigences supplémentaires du prompt

Tous les fichiers documentaires nommés dans le prompt sont présents. Les20 chapitres, l'audit, les résultats et le README sont complétés par l'arborescence et le bilan de mission. Les outils Java, Maven, Spring Boot, REST/HTTP/JSON, Git/GitHub, Docker, Kafka, ZooKeeper/Curator, Kubernetes, JUnit/Mockito/Testcontainers et GitHub Actions sont expliqués selon les12 questions demandées dans leurs chapitres respectifs. Le changement de mode se fait par nouvelle cohorte et nouvelle époque. Aucun secret ni déploiement public n'a été publié.
