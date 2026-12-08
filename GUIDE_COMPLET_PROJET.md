# Comprendre, exécuter et défendre le dîner des philosophes en microservices

Un cours personnalisé à partir du dépôt `dining-philosophers`, relu le 8 décembre 2026.

Ce guide s'adresse à une personne qui sait programmer en Java mais découvre les applications réparties. L'objectif est de pouvoir retrouver une explication dans le code, reproduire une expérience et discuter ses limites. Il faut commencer avec une question : **qui a réellement le droit d'utiliser une ressource lorsque plusieurs programmes la demandent ?**

## Table des matières

1. [Le problème et les exigences du sujet](#ch1)
2. [Comprendre les microservices avant les outils](#ch2)
3. [Architecture et carte du dépôt](#ch3)
4. [Le service philosophe : identité, cycle, classes, API, concurrence et tests](#ch4)
5. [Le superviseur : état partagé et trois expériences](#ch5)
6. [Le moniteur : observer sans attribuer](#ch6)
7. [Master et Worker dans les philosophes](#ch7)
8. [Java et Spring Boot, du démarrage à la réponse HTTP](#ch8)
9. [Scénario 1 — Philosophes gâtés](#ch9)
10. [Scénario 2 — Superviseur naïf](#ch10)
11. [Scénario 3 — Réservation sans verrou](#ch11)
12. [Scénario 4 — Réservation avec verrou](#ch12)
13. [Scénario 5 — Protocole HTTP par jetons](#ch13)
14. [Scénario 6 — ZooKeeper et comparaison des six solutions](#ch14)
15. [Cours de concurrence et de systèmes distribués](#ch15)
16. [HTTP, REST, JSON et Kafka](#ch16)
17. [Graphes, degrés, BFS et performances](#ch17)
18. [Comprendre chaque outil et leurs différences](#ch18)
19. [Docker, Compose et Kubernetes en détail](#ch19)
20. [Git, GitHub Actions et CI/CD](#ch20)
21. [Installation, exécution et dépannage sur Linux](#ch21)
22. [Suivre plusieurs exécutions dans le code](#ch22)
23. [Tests, preuves et résultats expérimentaux](#ch23)
24. [Questions et réponses pour la soutenance](#ch24)
25. [Démonstration progressive de 18 minutes](#ch25)
26. [Parcours d'apprentissage et révision sur trois jours](#ch26)
27. [Fiche finale : concepts, commandes, questions et glossaire](#ch27)
28. [Références, limites et périmètre de vérification](#ch28)

### Lire ce guide avec trois niveaux de certitude

**Implémenté** signifie visible dans une source ou une configuration. **Observé** signifie accompagné d'une trace de test ou de mesure. **Argument de correction** signifie raisonnement général sous des hypothèses explicites ; aucun modèle formel exhaustif n'a été vérifié ici. Un exemple pédagogique est annoncé comme tel : ses nombres ne sont pas un résultat expérimental.

Le sujet original comporte six pages : [PDF archivé](docs/source/projet.pdf), [transcription intégrale](docs/source/projet.txt). La copie `/home/cytech/Downloads/projet (1).pdf` et le PDF archivé ont l'empreinte `9ff121793f354d34c8f914687796e3ec7cedf06df7e68d8c89343245c2bf9cd8`. Une nouvelle extraction avec `pdftotext -layout` a été comparée à la transcription sans différence. Les sources Java de production et de test, les POM, les configurations, les scripts et la documentation `docs` ont été examinés avant rédaction.

<a id="ch1"></a>
## 1. Le problème et les exigences du sujet

### 1.1. Une histoire de ressources, pas de repas

Imaginez trois personnes autour d'une table. Entre deux assiettes se trouve une fourchette. Pour manger, une personne doit tenir deux fourchettes. Penser ne demande aucune fourchette ; avoir faim ne donne pas encore le droit de manger. Si chacune prend celle de gauche et garde cette fourchette en attendant celle de droite, plus personne ne peut avancer.

Les **philosophes** représentent des activités indépendantes : traitements, transactions, clients ou processus. Les **fourchettes** représentent des ressources dont l'usage doit être exclusif : ligne de stock, siège à réserver, fichier, équipement ou droit d'écriture. Les deux fourchettes modélisent une opération qui exige **plusieurs ressources en même temps**. Le nombre deux simplifie l'histoire ; le raisonnement s'étend à davantage de dépendances.

Pourquoi étudier ce problème ? Une opération individuelle peut être correcte et l'ensemble incorrect. Attribuer une fourchette à un seul philosophe n'empêche pas un cycle d'attente. Lire une disponibilité correcte n'empêche pas qu'elle change avant la réservation. Déployer des programmes séparés ne leur donne pas une mémoire commune pour résoudre cela.

Dans une banque, un transfert peut toucher deux comptes ; dans une réservation, un panier exige deux places ; en entreprise, une tâche peut garder une connexion et attendre un fichier ; dans une base de données, deux transactions peuvent verrouiller les lignes dans des ordres opposés. Ces analogies expliquent le problème, mais **notre projet ne réalise aucune transaction bancaire ni transaction SQL**. Ses repas sont des attentes Java interrompables. Un système réel doit aussi traiter durabilité, annulation et effets externes.

```mermaid
flowchart LR
  P0["P0 garde F0"] -->|attend F1| P1["P1 garde F1"]
  P1 -->|attend F2| P2["P2 garde F2"]
  P2 -->|attend F0| P0
```

Ce schéma est un graphe d'attente. Le cycle est le problème structurel ; le constater ne dépend pas d'attendre dix secondes. La progression du sujet consiste à introduire les difficultés une par une : activité autonome, ressources partagées, concurrence locale, coordination entre processus, outil de coordination, calcul réparti, puis exploitation reproductible.

### 1.2. Cahier des charges, section par section

Les liens ci-dessous conduisent à des fichiers présents. Les noms de méthodes sont ceux du code, même lorsqu'ils diffèrent d'un exemple ancien dans `docs`.

| Partie du PDF | Ce qui est demandé | Réponse réelle du projet et limites |
|---|---|---|
| Principe général | N philosophes réactifs, boucle penser/faim/manger | [Philosopher.java](philosopher-service/src/main/java/fr/cytech/philosopher/Philosopher.java) : `loop`, `sleep`, `meal`, `transition`. Boucle jusqu'à interruption, six modes. Les lanceurs fournis configurent N=3 ; N n'est pas codé à 3 dans le cœur du protocole. |
| §1, indépendance | N instances, durées aléatoires, aucune ressource commune | Mode `spoiled` dans `loop`. Une JVM par instance avec le script local ou Compose. Durées inclusives, pensée 200–800 ms et repas 100–400 ms par défaut. |
| §1, observation | HUNGRY, EATING, DONE, horloge locale, dashboard | [Event.java](common/src/main/java/fr/cytech/common/Event.java), [LamportClock.java](common/src/main/java/fr/cytech/common/LamportClock.java), `EventPublisher`, `EventJournal`, `static/index.html`. THINKING et ERROR sont aussi émis ; DONE signifie fin d'un repas. |
| §2 | Vérifier puis demander une fourchette, ensuite l'autre ; superviseur sans décision globale | `Philosopher.centralized`, `Forks.available`, `Forks.one`. Chaque attribution individuelle est protégée mais l'ordre global peut se bloquer. Test `naiveCircularWaitReproducible` et [scenarios.py](scripts/scenarios.py). |
| §3.1 | Demander la paire sans protection ; examiner les requêtes simultanées | `Forks.pairUnsafe(id,afterCheck)` ; test à barrière dans [ForksTest.java](supervisor-service/src/test/java/fr/cytech/supervisor/ForksTest.java). Défaut intentionnel. |
| §3.2 | Protéger test et réservation | `Forks.pairLocked`, méthode `synchronized`. Réservation de `(id,(id+1)%N)` atomique dans **une** instance de superviseur. Pas de garantie FIFO. |
| §3.3, structure | Philosophes Spring Boot, HTTP, aucun service fourchette ni superviseur d'attribution | [TokenProtocol.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenProtocol.java), [PhilosopherController.java](philosopher-service/src/main/java/fr/cytech/philosopher/PhilosopherController.java). Les pairs décident l'admission. |
| §3.3, demandes | Diffuser, horodater, mémoriser, gérer simultanéité/retransmissions | [Admission.java](philosopher-service/src/main/java/fr/cytech/philosopher/Admission.java) : `begin`, `request`, `release`, ordre `(timestamp,id)`. Polling des accords différés. |
| §3.3, ressources | Jeton unique par Fi, deux fourchettes quelconques attribuées automatiquement | [TokenStore.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenStore.java) crée Fi chez Pi ; `acquire` choisit toujours F0,F1, sans voisinage. Les autres jetons existent mais ne sont pas utilisés par cette politique. |
| §3.3, correction | Exclusion, équité, éviter interblocage/famine, analyser traces | Admission globale puis collecte ; transferts versionnés ; tests `AdmissionTest`, `TokenStoreTest`, `ProtocolFaultTest`, `HttpCohortTest`. Sûreté conditionnelle ; absence de famine non prouvée sous délais arbitraires avec abandon après 30 s. Un seul repas à la fois. |
| §3.4 | Autre coordination distribuée et comparaison | [ZooKeeperDining.java](philosopher-service/src/main/java/fr/cytech/philosopher/ZooKeeperDining.java), Curator `InterProcessMutex`, ordre F0 puis F1, tests de session et deux fenêtres de mesure. Un serveur ZooKeeper, pas d'ensemble hautement disponible. |
| §4.1 | JUnit 5 et Mockito | `src/test/java` de chaque module ; starter test dans le POM parent. Vraie logique métier avec dépendances contrôlées. |
| §4.2 | Intégration de plusieurs philosophes | `HttpCohortTest`, trois contextes Spring et ports HTTP ; tests graphes HTTP. Contextes dans une JVM de test ; Compose fournit aussi des processus distincts. |
| §4.3–4.5 | Concurrence, résilience, limites et résultats | Barrières, ACK perdus simulés, pair absent, réponse tardive, session expirée ; [résultats](docs/RESULTATS_TESTS.md). Aucun test fini n'est une preuve générale. |
| §5.1–5.3 | Master philosophe, partitionnement, degrés chez Workers | [GraphMaster.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphMaster.java) : `partitions`, `execute`, `degrees` ; [GraphWorker.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphWorker.java). Rôles dans le même JAR. |
| §5.4–5.6 | Collecte, arêtes de frontière, HTTP, relance et résultat tardif | Un propriétaire par sommet, arêtes incidentes, `ResultCollector`, `HttpWorkerTransport`. Tâche pure retentée avec même ID, aucune somme répétée. Pas de reprise du Master. |
| §5.7 et accessibilité | Mesurer tailles/Workers ; paralléliser chemin s→t | `GraphMaster.reachable`, référence `GraphAlgorithms.reachable` ; [benchmark.py](scripts/benchmark.py), 36 mesures archivées. BFS par niveaux, Master conserve le graphe complet. |
| §6, Docker/Kafka | Conteneurisation et échanges asynchrones | [Dockerfile](Dockerfile), [compose.yaml](compose.yaml), `EventPublisher`, `KafkaEvents`. Kafka transporte l'observation ; HTTP reste le protocole des jetons. |
| §6, Kubernetes | Orchestration et exploitation | [k8s/all.yaml](k8s/all.yaml), 12 objets validés en schéma strict 1.31 ; **déploiement cluster non réalisé** dans les preuves disponibles. Marqueurs persistants bloquent la reprise dangereuse. |
| §6, CI/CD | Automatiser construction, tests, déploiement | [.github/workflows/ci.yml](.github/workflows/ci.yml) : audit, tests, images, schémas. **CI distante non exécutée, publication d'images et CD non implémentés.** Un YAML seul ne satisfait pas une démonstration de déploiement automatique. |
| §7 | Sources Git, instructions, rapport technique et tests | Dépôt local, README, ce guide, [rapport](docs/19_RAPPORT_TECHNIQUE.md), tests et preuves. Aucun dépôt distant vérifié par cette mission. |
| §8 et §8.1 | Ressources techniques et supports à étudier | Documentation existante, ce cours, liens officiels. Resilience4j figure comme suggestion dans le PDF, **pas comme dépendance du projet**. |
| §8.2 | Comprendre et valider l'aide d'une IA | Exercices sans assistant, prédictions avant lancement et réponses raisonnées. Ne pas apprendre les formulations : savoir suivre une transition et proposer un contre-exemple. |

L'exigence DevOps est donc réalisée à plusieurs niveaux, sans être complètement validée en production. La [matrice historique d'audit](docs/AUDIT.md) conserve les preuves par exigence ; ses mentions « complet et vérifié » doivent toujours être lues avec leurs hypothèses.

<a id="ch2"></a>
## 2. Comprendre les microservices avant les outils

### 2.1. Du monolithe à des programmes qui se parlent

Une application **monolithique** rassemble ses fonctions dans une unité principale de déploiement. On pourrait écrire un programme Java contenant trois objets Philosophe, un tableau de fourchettes et un écran. Tous les threads accéderaient au même tableau. Une invocation `forks.pairLocked(0)` serait un appel dans la même mémoire.

Un **microservice** est une unité applicative avec une responsabilité et une interface, que l'on peut construire et déployer indépendamment. Il communique avec les autres par un contrat réseau plutôt que par une référence d'objet partagée. « Micro » ne fixe pas un nombre de lignes ; une séparation minuscule mais inutile peut compliquer l'application.

Dans notre projet, lancer le même JAR trois fois donne P0, P1 et P2. Le code est commun, mais chaque JVM possède son horloge, ses objets, son état et ses threads. `p0.protocol.tokens` n'est pas une référence accessible depuis P1. P1 doit envoyer une représentation JSON. Après désérialisation, P0 manipule un **nouvel objet local**, pas l'objet original de P1.

```mermaid
flowchart TB
  subgraph Mono["Exemple monolithique hypothétique : une JVM"]
    A[P0 thread] --> F[Tableau commun des fourchettes]
    B[P1 thread] --> F
    F --> V[Vue locale]
  end
  subgraph Micro["Notre déploiement : plusieurs JVM"]
    X["P0 : mémoire propre"] <-->|HTTP et JSON| Y["P1 : mémoire propre"]
    X -->|événement| M["Moniteur : mémoire propre"]
    Y -->|événement| M
  end
```

### 2.2. Les mots qu'il faut séparer

| Mot | Sens précis | Exemple dans notre projet |
|---|---|---|
| Module | Unité de compilation Maven | `common` est un module bibliothèque, sans serveur. |
| Microservice | Responsabilité applicative autonome et interface réseau | Philosophe, superviseur, moniteur : trois types. |
| Instance | Une exécution particulière d'un service | P0 et P1 utilisent le même JAR avec des `app.id` différents. |
| API | Contrat d'accès, pas un processus supplémentaire | `/api/state` et `/api/start` appartiennent à l'API du philosophe. |
| Serveur | Rôle qui reçoit des requêtes ; parfois machine qui l'héberge | Tomcat reçoit les POST ; le même philosophe est client quand il contacte un pair. |
| Processus | Programme en exécution avec son espace mémoire | Une commande `java -jar` crée une JVM processus. |
| Thread | Fil d'exécution dans un processus | Thread du repas, threads Tomcat et threads Kafka. |
| Conteneur | Isolation d'un ou plusieurs processus et leur environnement | `philosopher-0` exécute la JVM de P0 dans Compose. |
| Machine/Node | Ordinateur physique ou virtuel qui exécute des processus | La machine Linux héberge ici plusieurs conteneurs. |

Une instance peut démarrer sans que les autres aient déjà démarré : elle construit ses beans et expose HTTP. Cela ne veut pas dire que **toutes ses opérations** fonctionnent seule. Le repas token exige tous les accords ; le repas ZooKeeper exige ZooKeeper ; un calcul distribué exige au moins un Worker joignable. Indépendance de déploiement et absence de dépendances métier sont deux choses différentes.

Plusieurs services constituent une seule application parce que leurs contrats se composent : le philosophe produit une activité, le moniteur l'affiche, le superviseur arbitre certains scénarios. Ils n'ont besoin ni d'une JVM commune ni d'un numéro de port commun. Une adresse identifie une destination réseau ; le port choisit le programme qui écoute sur cette machine. Deux processus sur le même espace réseau ne peuvent pas tous deux écouter librement sur `localhost:8200`. Dans deux conteneurs, chacun peut écouter sur son propre `8080`.

### 2.3. Plusieurs instances ou plusieurs responsabilités ?

Le laboratoire contient **3 services applicatifs, 4 modules Maven, 5 processus applicatifs par défaut et 7 conteneurs avec l'infrastructure** : trois philosophes, un superviseur, un moniteur, puis Kafka et ZooKeeper. Le navigateur constitue le client du dashboard, pas un huitième conteneur. Master et Worker sont deux composants du service philosophe. Une classe Java n'est pas automatiquement un microservice.

Ajouter P3 serait une instance supplémentaire du service philosophe. Ajouter un service de facturation serait une nouvelle responsabilité. Le premier changement exige ici une nouvelle cohorte cohérente, car les identités et la liste des pairs sont fixes. Le second exigerait un nouveau contrat et un vrai besoin de séparation.

### 2.4. Pourquoi distribuer rend les choses difficiles

Dans une invocation Java locale, une exception ne signifie pas la même chose qu'une réponse HTTP perdue. Après un timeout, on ignore si le pair a reçu, exécuté ou seulement tardé. Une panne peut ne toucher qu'une partie du système. Les images du dashboard sont prises successivement, donc ne forment pas un instantané global. L'horloge physique des machines peut différer. Le réseau ajoute latence et sérialisation.

Les avantages sont l'isolation des responsabilités, le déploiement séparé, la diversité des environnements et parfois la mise à l'échelle ciblée. Le moniteur peut être indisponible sans constituer l'autorité qui interdit le repas. Les coûts sont les contrats, les versions compatibles, l'observation des pannes, la configuration, les tests distribués et l'exploitation de plusieurs programmes.

Pour une petite application à équipe unique, un monolithe modulaire peut être préférable : débogage plus direct, transactions locales et moins de réseau. Le projet utilise les microservices parce que le **sujet veut enseigner la coordination entre processus**. Il ne démontre pas qu'ils accélèrent tous les logiciels. Même ici, la coordination token attend tous les membres et le graphe réparti peut être bien plus lent que sa référence locale.

Question à se poser : « si je remplace un appel HTTP par une référence d'objet, quelle frontière de panne est-ce que je supprime ? » C'est une meilleure manière de comprendre l'architecture que de mémoriser des définitions.

<a id="ch3"></a>
## 3. Architecture et carte du dépôt

### 3.1. Diagramme global réel

Les ports indiqués avant la barre sont ceux de l'hôte local ; `8080` est le port HTTP dans les conteneurs. Les flèches alternatives ne sont pas toutes utilisées pour le même repas.

```mermaid
flowchart TB
  U["Navigateur / curl"] -->|"HTTP 8181 : page et JSON"| M["monitor-service\n8181 / 8080\nDashboard + journal"]
  subgraph Cohorte["Même JAR philosopher-service ; trois mémoires séparées"]
    P0["P0 : 8200 / 8080\nPhilosopher + GraphMaster + GraphWorker"]
    P1["P1 : 8201 / 8080\nPhilosopher + GraphMaster + GraphWorker"]
    P2["P2 : 8202 / 8080\nPhilosopher + GraphMaster + GraphWorker"]
    P0 <-->|"HTTP JSON : admission, jetons"| P1
    P1 <-->|"HTTP JSON : admission, jetons"| P2
    P2 <-->|"HTTP JSON : admission, jetons"| P0
    P0 -->|"HTTP JSON : tâches Master vers Worker"| P1
    P0 -->|"HTTP JSON : tâches Master vers Worker"| P2
  end
  U -->|"HTTP 8200 : graphe + workers"| P0
  M -->|"HTTP : état, jetons, contrôle, métriques"| P0 & P1 & P2
  M -->|"HTTP GET état"| S["supervisor-service\n8180 / 8080"]
  P0 & P1 & P2 -.->|"HTTP : variantes naïve, unsafe, locked"| S
  P0 & P1 & P2 -->|"Local : POST HTTP Event"| M
  P0 & P1 & P2 -->|"Compose : producer asynchrone\nJSON en chaîne"| K["Kafka KRaft\ninterne 9092, contrôleur 9093\nhôte 9092 vers 29092"]
  K -->|"Kafka consumer\nphilosopher-events, 3 partitions"| M
  P0 & P1 & P2 -.->|"mode zookeeper : protocole ZooKeeper TCP"| Z["ZooKeeper : 2181\nCurator côté philosophe"]
```

### 3.2. Lire chaque flèche

| Émetteur → récepteur | Protocole et format | Pourquoi et moment | Synchronisme |
|---|---|---|---|
| Navigateur → moniteur | HTTP GET `/`, puis `/api/dashboard`, JSON | Charger la page puis actualiser toutes les 2 s | Chaque fetch attend sa réponse ; l'interface JavaScript utilise des promesses. |
| Moniteur → pairs | GET `/api/state`, `/api/tokens`, métriques du premier pair | Construire les cartes ; appels successifs | Synchrone dans le thread du contrôleur ; timeout connexion 300 ms, lecture 500 ms par appel. |
| Moniteur → pairs | POST `/api/start`, `/api/stop` | Exploitation de la cohorte après précontrôle | Succession d'appels, sans transaction globale ni garantie de démarrage simultané. |
| Moniteur → superviseur | GET `/api/state` | Montrer propriétaires et détecteur canonique | Échec représenté par `unavailable`, sans réattribution. |
| Philosophe → superviseur | HTTP GET disponibilité, POST `Ask` JSON | Modes centralisés seulement ; obtenir/libérer les ressources | Le thread métier attend l'accord ou une erreur. |
| Philosophe → pair | POST `Admission.Request` et réponse `Reply` | Obtenir tous les accords, annoncer la fin | HTTP synchrone avec retries métier ; pas Kafka. |
| Pair donneur → demandeur | POST `Delivery`, réponse `Ack` | Déplacer un droit versionné | Le droit sort localement avant envoi ; réponse perdue = outbox incertaine. |
| Philosophe → moniteur | POST `Event` JSON | Monitoring local lorsque Kafka est désactivé | Publication synchrone, erreur comptée puis absorbée. |
| Philosophe → Kafka → moniteur | Protocole Kafka sur TCP ; valeur JSON encodée en chaîne, clé id | Monitoring asynchrone lorsque activé | `send` renvoie un futur ; son appel peut néanmoins bloquer brièvement sur métadonnées/buffer. |
| Philosophe → ZooKeeper | Client Curator, opérations sur znodes | Acquérir les chemins `/dining/<epoch>/fork-0` puis `fork-1` | Acquisitions bloquantes avec délais ; notifications de connexion sur threads internes. |
| Client → philosophe Master | POST graphe JSON et URL Workers | Déclencher degrés ou accessibilité | La réponse attend le calcul et contient les résultats. |
| Master → Workers | POST `GraphTask`, réponse `GraphResult` JSON | Calculer partitions ou expansion BFS | Appels synchrones parallélisés par un pool de 16 threads côté Master. |

Il n'y a **aucune flèche Kafka → ZooKeeper** : Kafka est configuré en KRaft, avec ses rôles broker/controller. Le ZooKeeper du laboratoire sert aux verrous du sixième scénario.

### 3.3. Les architectures selon le scénario

`spoiled` utilise le cycle et l'observation. `naive`, `unsafe` et `locked` ajoutent l'autorité mémoire du superviseur. `token` utilise les pairs comme coordinateurs d'admission et détenteurs mobiles des droits ; le superviseur peut tourner pour l'écran sans décider. `zookeeper` remplace cette coordination métier par les mutex Curator. Les graphes peuvent être calculés sans démarrer les boucles de repas, dans n'importe quelle cohorte correctement démarrée.

Le lancement local choisit HTTP pour les événements et n'a besoin de Kafka dans aucun mode. Compose lance Kafka et ZooKeeper même si le mode choisi ne les utilise pas tous deux : il privilégie un laboratoire complet, avec davantage de dépendances de démarrage qu'il n'en faut pour `spoiled`.

### 3.4. Arborescence utile

```text
dining-philosophers/
├── pom.xml                         réacteur Maven, cible Java 17
├── common/                         Event, LamportClock, test horloge
├── philosopher-service/
│   ├── pom.xml
│   └── src/
│       ├── main/java/fr/cytech/philosopher/
│       │   ├── PhilosopherApplication.java, PhilosopherController.java
│       │   ├── Philosopher.java, EventPublisher.java, PeerHttp.java
│       │   ├── Admission.java, TokenProtocol.java, TokenStore.java
│       │   ├── TokenBootGuard.java, ZooKeeperDining.java
│       │   └── graph/              Master, Worker, messages, algorithmes
│       ├── main/resources/application.properties
│       └── test/java/              protocoles, cycle, HTTP, ZK, graphes
├── supervisor-service/src/          Forks, contrôleur, application, tests
├── monitor-service/src/             journal, API, listener Kafka, tests
│   └── main/resources/static/index.html
├── Dockerfile                      commun aux trois images applicatives
├── docker/healthcheck.sh            contrôle HTTP sans curl dans l'image
├── compose.yaml                    sept conteneurs et leurs volumes
├── k8s/all.yaml                     douze ressources Kubernetes
├── .github/workflows/ci.yml         CI préparée
├── scripts/                        launch/stop, scénarios, benchmarks, schémas
├── docs/                           cours antérieurs, audits, rapport
│   ├── source/                     PDF original et transcription
│   └── evidence/                   logs et résultats sélectionnés
├── .run/                           PID et journaux locaux, ignorés par Git
└── GUIDE_COMPLET_PROJET.md          présent cours
```

Chaque module possède son `pom.xml`. `target/`, généré par Maven, n'est pas une source ; `.git/` est l'historique ; `.idea/` est une configuration IDE. La [liste détaillée des sources](docs/ARBORESCENCE.md) complète cette carte. Pour chercher une méthode : `rg -n 'prepare|receive' philosopher-service/src/main/java` ; pour naviguer, commencer par le contrôleur, puis suivre l'appel vers le métier et le transport.

<a id="ch4"></a>
## 4. Le service philosophe : comprendre un participant complet

### A. Identité et responsabilité

`philosopher-service` représente un participant autonome. Son rôle est de penser, demander une autorisation adaptée au scénario, manger, libérer et publier les transitions. C'est aussi l'hôte des composants de graphes. Par défaut, le JAR écoute sur 8200 ; les lanceurs créent les instances 0, 1, 2 sur 8200, 8201, 8202. Dans Compose, chaque instance écoute sur son propre 8080 et le port est publié sur l'hôte.

Cette séparation est essentielle à l'expérience : les participants doivent coordonner leurs droits **par messages**, sans lire directement la mémoire des autres. Une seule classe Philosopher avec plusieurs threads n'aurait pas la même frontière de panne. Le service intervient dans les six scénarios ; la stratégie d'acquisition change, le cycle reste commun.

### B. Démarrage, mémoire, threads et cycle de vie

`PhilosopherApplication.main` appelle `SpringApplication.run`. Spring découvre `Philosopher`, `PeerHttp`, `EventPublisher`, `GraphMaster`, `GraphWorker`, `HttpWorkerTransport` et les deux contrôleurs. Les dépendances de constructeur sont résolues ; les propriétés deviennent des valeurs Java. Boot fournit notamment Tomcat, Jackson et le `KafkaTemplate`. La présence du template ne signifie pas que les repas utilisent Kafka.

Le constructeur de `Philosopher` vérifie : N≥2, id dans la liste, URL distinctes, époque alphanumérique/tirets et durées cohérentes. Il ne prouve pas que toutes les URL désignent des processus différents et correctement configurés ; cette cohérence reste une hypothèse de cohorte. En mode `token`, `TokenBootGuard.claim` crée un marqueur avant l'initialisation des jetons. Le service construit son protocole même dans les autres modes, mais ce protocole n'est pas utilisé pour les repas de ces modes.

**Le démarrage du serveur ne démarre pas la boucle.** Le POST `/api/start` appelle `start`, qui marque `active=true`, remet la demande d'arrêt à faux et soumet `loop` à un exécuteur à un seul thread. Les requêtes HTTP continuent sur les threads Tomcat. Un philosophe mangeant peut donc recevoir un message de pair ; « un thread métier » ne signifie pas « un seul thread dans la JVM ».

La mémoire contient mode, état, compteurs de repas/événements, dernière attente, horloge, erreurs, admission, jetons et outbox. Aucun de ces états métier n'est restauré depuis une base de données. Le garde persistant bloque un démarrage dangereux ; il ne sauvegarde pas cette mémoire.

`stop()` positionne `stopRequested` et interrompt le worker si déjà attaché. Le drapeau couvre aussi le cas où l'arrêt arrive avant que le thread soit exécuté. `close()` annotée `@PreDestroy` arrête l'exécuteur, attend au plus six secondes et ferme Curator. Un arrêt brutal du processus ne garantit pas l'exécution de ce nettoyage.

### C. Carte des classes et des invariants

Dans les tableaux de ce chapitre, le préfixe **P/** signifie le chemin réel `philosopher-service/src/main/java/fr/cytech/philosopher/`. Les classes de graphe sont détaillées au chapitre 7 ; `Event` et `LamportClock` sont dans `common/src/main/java/fr/cytech/common/`.

| Fichier et classe | Responsabilité | Attributs et méthodes essentiels | Dépendances et concepts |
|---|---|---|---|
| `P/PhilosopherApplication.java` — `PhilosopherApplication` | Amorçage Boot | `main` | Contexte Spring, serveur embarqué |
| `P/Philosopher.java` — `Philosopher` | Une boucle et son état observable | `id`, `peers`, `epoch`, `mode`, `worker`, `executor`, `clock`, `protocol`, compteurs ; `start`, `loop`, `centralized`, `meal`, `transition`, `stop`, `snapshot`, `close` | Transport et publication injectés ; interruption, visibilité, invariant de cycle |
| `P/PhilosopherController.java` — `PhilosopherController` | Adaptation HTTP | champ `p` ; `state`, `start`, `stop`, `request`, `release`, `tokens`, `move`, `receive`, `bad`, `conflict` | MVC, binding JSON, exceptions métier |
| `P/Admission.java` — `Admission` | Accords ordonnés entre pairs | `own`, `entered`, `requests`, `grants`, `completed`, `sequence` ; `begin`, `request`, `enter`, `finish`, `release`, `hasGranted`, `snapshot`, validation `valid` | `LamportClock`, priorité totale et tombstones |
| `P/TokenStore.java` — `TokenStore` | Détention et transitions de jetons | `owned`, `versions`, `outbox` ; `prepare`, `receive`, `acknowledged`, `owned`, `pending`, `snapshot` | État synchronisé, transfert et déduplication versionnée |
| `P/TokenProtocol.java` — `TokenProtocol` | Réseau de l'algorithme | `id`, `peers`, `timeoutNanos`, `admission`, `tokens` ; `acquire`, `move`, `deliver`, `receive`, `flush`, `release`, `interrupted` | `PeerHttp`, horloge, retries et incertitude |
| `P/PeerHttp.java` — `PeerHttp` | Client HTTP commun | `client`, `requests` ; `post`, `get`, `requests` | `RestClient`, client JDK, compteur atomique, délais |
| `P/EventPublisher.java` — `EventPublisher` | Choix du canal d'observation | `http`, `kafka`, `json`, `enabled`, `monitor`, `failures` ; `publish`, `failures` | KafkaTemplate, Jackson ; erreur d'observation absorbée et comptée |
| `P/TokenBootGuard.java` — `TokenBootGuard` | Refuser une seconde initialisation | `claim(directory,epoch,id)` statique | `Files.writeString` avec `CREATE_NEW`, marqueur durable minimal |
| `P/ZooKeeperDining.java` — `ZooKeeperDining` | Simulation sous deux mutex distribués | `client`, `valid`, `holder`, `path` ; constructeur, `eat`, `valid`, `close`, interface `Interruptible` | Curator, sessions, interruption coopérative |
| `common/.../Event.java` — `Event` | Message d'observation | record `eventId, philosopherId, state, clock, physicalTime` | DTO partagé à la compilation, objets distincts au runtime |
| `common/.../LamportClock.java` — `LamportClock` | Compteur commun aux threads du participant | `value` ; `tick`, `receive`, `value` | `synchronized`, incrément exact, ordre logique |

**`start` préserve une seule boucle métier active.** Sans son contrôle `active`, deux POST pourraient créer deux demandeurs locaux utilisant le même id et des états concurrents. Le choix de mode est fixé par la configuration : demander un autre mode donne un conflit, même avant le premier repas.

**`transition` sépare l'état local de la publication.** Sous le verrou de `Philosopher`, elle modifie `state`, incrémente `eventSequence` et Lamport, puis construit un `Event`. La publication se fait après la sortie de ce bloc : un réseau lent ne monopolise pas ce moniteur. Deux événements d'une même incarnation ne doivent pas avoir le même identifiant `epoch:id:sequence`. Réutiliser la séquence après un redémarrage sans nouvelle époque rendrait l'observation ambiguë.

**`meal` ne prend pas les ressources.** Elle suppose que son appelant a déjà satisfait le mode : elle vérifie l'interruption, émet EATING, dort, incrémente `meals`, puis émet DONE. Retirer le `finally` autour de cette méthode dans `loop` pourrait conserver une admission ou des verrous après une exception. DONE est produit **avant** la libération de l'acquisition ; ce n'est pas un accusé de libération des ressources.

**`centralized` compose des appels qui ne sont pas une transaction réseau.** En naïf : disponibilité, acquisition gauche, disponibilité/acquisition droite. En paire : POST jusqu'à accord. Dans les deux cas, un `finally` tente la libération par id. Une panne HTTP pendant une acquisition peut interrompre la boucle et conduire à ERROR ; ces modes ne possèdent ni outbox de libération ni récupération durable. Une réponse de libération perdue laisse l'état incertain.

**`snapshot` expose des copies d'observation.** `synchronized` stabilise les champs locaux lors de sa construction. Cela ne fige ni les pairs ni tous les composants de la JVM en une transaction globale. Le champ `waitMillis` est la dernière attente mesurée avant un repas ; ce n'est ni une moyenne historique ni l'attente courante qui augmente pendant HUNGRY.

### D. API HTTP complète du philosophe

Bases : P0=`http://localhost:8200`, P1=`http://localhost:8201`, P2=`http://localhost:8202`. Les endpoints graphes du même service figurent au chapitre 7. Le tableau donne les statuts **codés pour le métier** ; un serveur HTTP peut aussi renvoyer 404 (route), 405 (méthode), 415 (type de corps), 400 (JSON illisible) ou 500 (exception non traitée).

| Méthode et URL P0 | Entrée | Réponse / statuts | Classe.méthode ; appelant |
|---|---|---|---|
| GET `http://localhost:8200/api/state` | Aucune | 200 : `id,epoch,mode,state,active,clock,meals,waitMillis,error,monitorFailures,httpRequests,admission` | `PhilosopherController.state` ; moniteur, étudiant |
| POST `http://localhost:8200/api/start?mode=token` | Paramètre facultatif `mode`, aucun corps requis | 202 vide ; 409 déjà actif ou mode différent ; 400 mode inconnu si non déjà actif | `PhilosopherController.start` ; moniteur, étudiant |
| POST `http://localhost:8200/api/stop` | Aucune | 200 vide ; demande coopérative, pas attente de fin | `PhilosopherController.stop` ; moniteur, script |
| POST `http://localhost:8200/api/protocol/request` | `Request` | 200 `{"granted":true/false,"clock":...}` ; 400 validation | `PhilosopherController.request` → `Admission.request` ; pairs |
| POST `http://localhost:8200/api/protocol/release` | Même `Request` | 200 vide ; 400 validation | `PhilosopherController.release` → `Admission.release` ; pairs |
| GET `http://localhost:8200/api/tokens` | Aucune | 200 `{"owner":0,"owned":{"0":0},"outgoing":[]}` à l'initialisation | `PhilosopherController.tokens` ; moniteur, étudiant |
| POST `http://localhost:8200/api/tokens/move` | `{"token":0,"request":Request}` | 200 vide si livraison ; 400 transfert invalide ; 409 admission non accordée ou jeton absent ; échec réseau non traduit spécialement | `PhilosopherController.move` → `TokenProtocol.move` ; demandeur admis |
| POST `http://localhost:8200/api/tokens/receive` | `Delivery` | 200 `{"clock":...}` ; 400 mauvais transfert/horloge ; 409 possession incohérente | `PhilosopherController.receive` → `TokenProtocol.receive` ; donneur |

Exemples d'inspection/exploitation, adaptés au mode réellement configuré :

```bash
curl -i http://localhost:8200/api/state
curl -i http://localhost:8200/api/tokens
curl -i -X POST 'http://localhost:8200/api/start?mode=token'
curl -i -X POST http://localhost:8200/api/stop
```

Les exemples suivants sont des **messages de laboratoire isolé**, à ne pas injecter pendant une cohorte active. Ils montrent le contrat exact ; ils ne constituent pas une procédure alternative d'acquisition. L'époque doit correspondre à la cohorte, les séquences et versions à son état.

```bash
curl -i -H 'Content-Type: application/json' -d '{"epoch":"demo","id":1,"sequence":1,"timestamp":3}' http://localhost:8200/api/protocol/request
curl -i -H 'Content-Type: application/json' -d '{"epoch":"demo","id":1,"sequence":1,"timestamp":3}' http://localhost:8200/api/protocol/release
curl -i -H 'Content-Type: application/json' -d '{"token":0,"request":{"epoch":"demo","id":1,"sequence":1,"timestamp":3}}' http://localhost:8200/api/tokens/move
curl -i -H 'Content-Type: application/json' -d '{"transfer":{"epoch":"demo","token":1,"version":1,"from":1,"to":0,"transferId":"demo:1:1:1:0"},"clock":12}' http://localhost:8200/api/tokens/receive
```

Un refus d'admission `granted=false` est une réponse 200 normale : HTTP a fonctionné, l'autorisation métier est différée. Les routes de jetons n'ont pas d'authentification ; leur sûreté repose sur les pairs coopératifs utilisant le protocole. `TokenStore.receive` valide les champs mais ne constitue pas un certificat cryptographique de propriété.

### E. Communications et localisation

`app.peers` est une liste **ordonnée** : l'index correspond à l'id. `TokenProtocol` utilise `peers.get(i)` ; il n'interroge aucun annuaire dynamique. Sur l'hôte : `http://localhost:8201`. Dans Compose : `http://philosopher-1:8080`. Dans Kubernetes : `http://philosopher-1.philosopher:8080`. Jackson convertit les records en JSON puis l'inverse. Les timeouts de `PeerHttp` valent 700 ms pour la connexion et 1500 ms pour la lecture ; le compteur `requests` compte les tentatives de POST et GET effectuées par ce client.

```mermaid
sequenceDiagram
  participant P as Thread du philosophe
  participant H as PeerHttp
  participant R as Contrôleur du pair
  participant A as Admission du pair
  P->>H: post(URL + /api/protocol/request, r)
  H->>R: HTTP POST, JSON de r
  R->>A: request(r), sous moniteur Java
  A-->>R: Reply(granted, clock)
  R-->>H: HTTP 200 et JSON
  H-->>P: Reply désérialisé
  Note over P: clock.receive(reply.clock)
```

L'appelant attend ; les autres threads de sa JVM restent actifs. En cas de retard, le client finit par lever une exception. `TokenProtocol.acquire` retente les pairs manquants avec la même demande, tandis qu'une erreur non absorbée de `centralized` mène à ERROR. `EventPublisher` compte l'erreur sans arrêter la boucle. Un même transport ne signifie donc pas une même politique de panne.

### F. Concurrence et résilience

Les threads HTTP peuvent appeler simultanément `request`, `move`, `receive`, `snapshot` pendant le repas. `Admission`, `TokenStore` et `LamportClock` synchronisent leurs opérations. `TokenProtocol.move` prend le moniteur d'Admission pendant contrôle d'accord et préparation du transfert, puis envoie hors de ce bloc. Ce couplage empêche qu'une libération retire l'accord entre le contrôle et la préparation.

Les appels réseau sont hors des sections critiques de ces états. `TokenProtocol` orchestre plusieurs opérations locales et distantes : il n'existe pas de verrou global Java qui couvre le réseau. `volatile worker`, `stopRequested` et `zoo` gèrent la visibilité entre threads ; les compteurs d'état sont lus/écrits sous les moniteurs prévus. La sécurité ne s'étend pas à l'injection volontaire de messages forgés.

Les retries de jetons ne sont pas un ordonnanceur permanent : `flush` est appelé dans les chemins d'acquisition, de déplacement et de libération. Un transfert peut donc rester incertain sans activité ultérieure. Le délai de 30 s est vérifié entre des appels ; il n'est pas une échéance stricte interrompant instantanément un POST déjà en cours. `release` tente au plus trois POST par pair, signale une libération non confirmée et peut sortir avant de contacter les pairs suivants. Après cette erreur, arrêter toute la cohorte ; ne pas prétendre qu'elle a automatiquement convergé.

### G. Tests et ce qu'ils signifient

`PhilosopherLifecycleTest` teste 100 démarrages/arrêts immédiats, le refus de changement de mode et la mesure d'une attente centralisée simulée. `AdmissionTest` vérifie priorité, répétition, anciennes fins et mauvaise époque. `TokenStoreTest` vérifie le retrait avant livraison, réception répétée et copie ancienne après retransfert. `ProtocolFaultTest` examine ACK incertain, partition, donneur inactif qui vide son ancienne outbox, et abandon sans création de jeton. `TokenBootGuardTest` vérifie le refus de même `(epoch,id)` dans un répertoire temporaire.

`HttpCohortTest` lance trois applications Spring sur des ports distincts et vérifie au moins deux repas chacune, pas d'erreur, et pas de recouvrement EATING/DONE dans l'observation HTTP contrôlée. Les trois contextes restent dans une JVM de test : ce test exerce les sockets, pas toutes les pannes de trois OS différents. `ZooKeeperDiningTest` est détaillé au chapitre 14. Aucun de ces tests ne démontre la récupération après un crash à n'importe quelle instruction.

### H. Questions spécifiques

**Pourquoi séparer `Admission` et `TokenStore` ?** L'une détermine qui peut collecter, l'autre où se trouve chaque droit. Un accord n'est pas un jeton. Cette séparation rend testables les deux invariants ; `TokenProtocol` doit néanmoins les composer correctement.

**Pourquoi un seul exécuteur métier ?** Une identité ne doit avoir qu'une demande locale active. Cela n'empêche pas les requêtes entrantes, indispensables à la coordination pendant l'attente.

**Que montrer dans `snapshot` ?** L'état, l'erreur, la dernière attente et l'admission expliquent la progression ; `owned` et `outgoing` viennent d'un autre endpoint. Aucun de ces champs n'est un journal durable ni une preuve globale. Voir aussi les questions 9 à 18, 45 à 64 du chapitre 24.

<a id="ch5"></a>
## 5. Le superviseur : état partagé et trois expériences

### A. Identité et responsabilité

`supervisor-service` est une autorité centrale pour les modes `naive`, `unsafe` et `locked`. Il écoute sur 8180 en local, 8080 en conteneur. Un seul processus détient le tableau des propriétaires. Il ne pilote pas les cycles et n'intervient dans aucune décision du protocole token. L'isoler permet de montrer qu'un serveur web multi-thread doit protéger sa propre mémoire.

### B. Démarrage et fonctionnement interne

`SupervisorApplication.main` ouvre le contexte Boot et Tomcat. `ForksController` reçoit `app.count` (3 par défaut) et crée **lui-même** `new Forks(n)` : `Forks` n'est pas un bean annoté `@Service`. Au démarrage, `owner` contient N fois −1 (libre), `waiting` N fois false. Il n'y a pas de boucle automatique, d'exécuteur métier ni de base de données. Chaque opération arrive par un thread HTTP ; tous ces threads partagent l'instance `forks` du contrôleur singleton.

### C. Classes, méthodes et invariants

Préfixe **S/** : `supervisor-service/src/main/java/fr/cytech/supervisor/`.

| Fichier / classe | Rôle | Attributs et méthodes | Dépendances / notions |
|---|---|---|---|
| `S/SupervisorApplication.java` | Point d'entrée | `main` | Boot |
| `S/ForksController.java` | Contrat HTTP | `forks`, record `Ask(id,fork)` ; `available`, `one`, `pair`, `release`, `state`, `invalid` | Propriété `app.count`, MVC |
| `S/Forks.java` | Propriétés de partage | `owner:int[]`, `waiting:boolean[]` ; `check`, `available`, `one`, `pairUnsafe`, `pairLocked`, `release`, `owners`, `deadlock` | Mémoire partagée, section critique, cycle d'attente |

`available(fork)` observe sous verrou mais **ne réserve rien**. Dès la sortie, l'information peut devenir périmée. `one(id,fork)` est atomique : une fourchette libre devient possédée, une déjà possédée par le même id donne true, une possédée par un autre met `waiting[id]=true` et refuse. Cela garantit chaque attribution individuelle mais n'ordonne pas deux acquisitions.

`pairUnsafe` lit deux cases, exécute `afterCheck` puis affecte deux cases sans verrou. Le callback est `Thread::yield` en HTTP et une barrière dans le test. Il sert à ouvrir/imposer la fenêtre de course, pas à coordonner correctement. Même si la photo finale montre un seul id dans chaque case, les **deux réponses** peuvent avoir été positives.

`pairLocked` réalise le même test et les deux affectations sous le moniteur de `Forks`. L'invariant est : une réponse vraie attribue la paire entière, aucun autre appel respectant ce moniteur ne peut intercaler sa réservation entre le test et les écritures. En cas de refus, elle ne prend rien. Il ne faut pas utiliser simultanément `unsafe` et `locked` : la méthode non protégée peut toujours modifier le tableau hors du verrou.

`release(id)` parcourt toutes les cases et libère seulement celles détenues par cet id. Le champ `fork` du DTO n'est donc pas utilisé pour cette opération, ni pour sélectionner la paire. La répétition d'une libération sans nouvelle réservation n'a pas d'effet supplémentaire. L'API ne distingue pas deux incarnations ni deux repas du même id : un ancien appel de libération ne porte pas de génération métier.

`deadlock()` reconnaît uniquement `owner[i]==i && waiting[i]` pour tous les i. **Nuance du code réel :** le cycle naïf consulte d'abord `available`; si cette lecture est false, il n'appelle pas `one`. Dans ce cas, `waiting[id]` n'est pas mis à true. Le cycle peut être bloqué alors que `deadlock=false`. Le script de démonstration appelle explicitement les secondes prises pour positionner ces indicateurs. Il ne faut donc pas présenter `deadlock` comme un détecteur général ou complet du comportement de la boucle naïve.

### D. API complète et commandes

| Méthode et URL | Paramètres/corps | Réponse métier / statuts | Méthode Java et appelant |
|---|---|---|---|
| GET `http://localhost:8180/api/forks/0` | Path `fork` entier | 200 `{"available":true/false}` ; 400 hors bornes | `ForksController.available` ; philosophe naïf |
| POST `http://localhost:8180/api/forks/one` | `Ask` : `{"id":0,"fork":0}` | 200 `{"granted":true/false}` ; 400 id/fork invalides | `ForksController.one` ; philosophe naïf, scénarios |
| POST `http://localhost:8180/api/forks/pair?mode=locked` | `Ask`, mode `locked` par défaut ou `unsafe` | 200 accord/refus ; 400 mode/id invalide | `ForksController.pair` ; philosophes paire |
| POST `http://localhost:8180/api/forks/release` | `Ask` ; seul `id` compte | 200 vide ; 400 id invalide | `ForksController.release` ; philosophe en `finally` |
| GET `http://localhost:8180/api/state` | Aucune | 200 `{"forks":[-1,-1,-1],"deadlock":false}` à vide | `ForksController.state` ; moniteur, étudiant |

```bash
curl -i http://localhost:8180/api/forks/0
curl -i -H 'Content-Type: application/json' -d '{"id":0,"fork":0}' http://localhost:8180/api/forks/one
curl -i -H 'Content-Type: application/json' -d '{"id":0,"fork":0}' http://localhost:8180/api/forks/release
curl -i -H 'Content-Type: application/json' -d '{"id":0,"fork":0}' 'http://localhost:8180/api/forks/pair?mode=locked'
curl -i -H 'Content-Type: application/json' -d '{"id":0,"fork":0}' http://localhost:8180/api/forks/release
curl -i http://localhost:8180/api/state
```

À exécuter sans boucles actives pour ne pas interférer avec leur état. Pour tester la route unsafe, remplacer le paramètre par `mode=unsafe` sur un état neuf. Un refus est HTTP 200, pas 409 : le contrat utilise le booléen `granted`.

### E. Communications

Le superviseur ne contacte aucun service ; il répond aux philosophes et au moniteur. Il n'a pas besoin de connaître les URL des participants. Ses réponses JSON ne sont pas des événements Kafka.

```mermaid
sequenceDiagram
  participant P as Philosophe
  participant C as ForksController
  participant F as Forks singleton
  P->>C: POST /api/forks/pair?mode=locked, Ask
  C->>F: pairLocked(id), acquisition du moniteur
  F->>F: tester puis réserver les deux cases
  F-->>C: true ou false, moniteur libéré
  C-->>P: HTTP 200, granted
  Note over P: repas si accord
  P->>C: POST /api/forks/release
  C->>F: release(id)
```

### F. Concurrence, panne et limites

Les sections synchronisées utilisent toutes le **même objet Forks**. Elles sont courtes et ne font pas de réseau. Un redémarrage remet toutes les cases à libre sans savoir si un ancien philosophe est encore dans son repas ; il ne constitue donc pas une reprise sûre du scénario centralisé actif. Deux répliques du superviseur créeraient deux tableaux indépendants et pourraient donner des droits incompatibles.

En mode naïf, une ressource peut rester détenue durant une attente indéfinie. En paire verrouillée, le refus ne garde pas de ressource : on supprime cette cause de cycle, sans assurer l'équité des retries toutes les 25 ms. Aucune file d'attente FIFO des demandeurs n'existe.

### G. Tests

`ForksTest.naiveCircularWaitReproducible` prend F0,F1,F2 puis refuse les secondes prises et vérifie le cycle canonique. `unsafePairDemonstratesCheckThenAct` place deux threads derrière une barrière après les lectures : les deux accords doivent être vrais, ce qui **démontre le défaut voulu**. `protectedPairNeverSharesAFork` soumet 300 demandes avec 12 threads ; pour trois philosophes, toutes les paires se chevauchent et le compteur de repas actifs doit valoir 1 lors de chaque accord. Il vérifie ensuite toutes les ressources libres. Ce test ne couvre pas tous les N ni tous les ordonnancements possibles, ni plusieurs serveurs superviseurs.

### H. Questions spécifiques

**Le superviseur naïf est-il dépourvu de tout verrou ?** Non : `one` protège chaque attribution. Son défaut est le cycle entre acquisitions successives. C'est différent de la course de `pairUnsafe`.

**Pourquoi protéger aussi les lectures ?** Pour rendre visible un état cohérent aux accès qui suivent cette discipline. Cela ne rend pas une lecture réseau suivie plus tard d'une réservation atomique.

**Le booléen deadlock suffit-il pour conclure ?** Non : connaître le prédicat exact et les chemins qui mettent `waiting` à jour est indispensable. Voir les questions de concurrence au chapitre 24.

<a id="ch6"></a>
## 6. Le moniteur : observer sans attribuer

### A. Identité et responsabilité

`monitor-service`, port local 8181, reçoit les événements et fournit le dashboard. Il sert aussi de façade pratique pour démarrer/arrêter les boucles. Il n'est pas l'arbitre des fourchettes : le mot « contrôle » de cohorte concerne l'exploitation, pas l'exclusion mutuelle. Un seul moniteur est configuré, car son journal est local et volatil.

### B. Fonctionnement interne

`MonitorApplication.main` initialise Spring, Tomcat et Jackson. Le journal est créé avec une limite de 10 000 événements par défaut. Si `app.kafka-enabled=true`, `KafkaEvents` est créé, déclare le topic et ouvre son listener ; sinon ce composant est absent. Le navigateur charge `static/index.html`, appelle `refresh()` immédiatement, puis toutes les 2 secondes. L'état courant affiché provient d'appels HTTP aux pairs, **pas d'une machine à états reconstruite à partir du dernier événement Kafka**.

Les threads Tomcat et le thread du listener Kafka peuvent appeler le même journal. La synchronisation de `EventJournal` protège ses entrées et compteurs. Il n'existe ni table SQL ni fichier d'historique restauré au démarrage.

### C. Classes et méthodes essentielles

Préfixe **M/** : `monitor-service/src/main/java/fr/cytech/monitor/`.

| Fichier / classe | Responsabilité | Attributs et méthodes | Dépendances et notions |
|---|---|---|---|
| `M/MonitorApplication.java` | Démarrage | `main` | Boot |
| `M/EventJournal.java` | Historique borné | `limit`, `events:LinkedHashMap`, `duplicates`, `evictions` ; `append`, `events`, getters compteurs | Validation, déduplication et rétention |
| `M/EventController.java` | API événements | `journal` ; `receive`, `events`, `invalid` | DTO Event, HTTP |
| `M/KafkaEvents.java` | Consommation conditionnelle | `journal`, `json`, logger ; `eventTopic`, `receive` | NewTopic, KafkaListener, Jackson |
| `M/DashboardController.java` | Agrégation et commandes de cohorte | `peers`, `supervisor`, `journal`, `http` ; `dashboard`, `start`, `stop`, `control`, `fetch` | HTTP avec timeouts, observation partielle |
| `monitor-service/src/main/resources/static/index.html` | Interface navigateur | `refresh`, `control`, `setInterval` ; cartes et 120 derniers événements affichés | Fetch HTTP, DOM via `textContent` |

`append` valide id d'événement non vide, philosophe non négatif, horloge non négative et état dans THINKING/HUNGRY/EATING/DONE/ERROR. Il ne vérifie pas une séquence complète de transitions et ne valide pas l'époque contre une cohorte courante. Deux événements de même `eventId` donnent une seule entrée et incrémentent le compteur de doublons. Au-delà de la limite, l'entrée **la plus ancienne dans l'ordre d'insertion** sort, pas nécessairement celle de plus petite horloge. Après éviction, sa copie peut être acceptée à nouveau : la déduplication n'est pas infinie.

`events()` retourne une liste triée par `(clock, philosopherId, eventId)`. Ce tri stabilise l'écran, sans fournir les arêtes causales qui manquent. `dashboard()` lit les états et jetons successivement, puis superviseur, métriques graphes du premier pair et historique. La durée peut additionner plusieurs timeouts ; ce n'est pas une lecture parallèle ni atomique.

`start(mode)` précontrôle que tous les pairs sont joignables, configurés dans le même mode demandé et inactifs, puis transmet les POST. Une panne entre précontrôle et envoi peut produire un démarrage partiel ; `control` expose les erreurs par URL au lieu de réaliser un rollback distribué. Le précontrôle ne compare pas explicitement toutes les époques ou listes de pairs. L'opérateur doit assurer cette cohérence.

### D. API complète

| Méthode et URL | Entrée | Réponse / statuts | Java et appelant |
|---|---|---|---|
| GET `http://localhost:8181/` | Aucune | 200 HTML | Ressource statique Boot ; navigateur |
| GET `http://localhost:8181/api/dashboard` | Aucune | 200 : `philosophers,supervisor,graph,events,duplicates,evictions` ; pairs en erreur représentés localement | `DashboardController.dashboard` ; JavaScript `refresh` |
| GET `http://localhost:8181/api/events` | Aucune | 200 tableau d'Event trié | `EventController.events` ; étudiant |
| POST `http://localhost:8181/api/events` | Event JSON | 200 `{"accepted":true/false}` ; 400 invalide | `EventController.receive` ; EventPublisher local |
| POST `http://localhost:8181/api/cohort/start?mode=spoiled` | `mode`, défaut spoiled | 200 map des résultats par pair ; 400 mode inconnu ; 409 pair absent/mode incompatible/actif | `DashboardController.start` ; interface, curl |
| POST `http://localhost:8181/api/cohort/stop` | Aucune | 200 map des envois/erreurs | `DashboardController.stop` ; interface, curl |

```bash
curl -i http://localhost:8181/
curl -sS http://localhost:8181/api/dashboard | python3 -m json.tool
curl -sS http://localhost:8181/api/events | python3 -m json.tool
curl -i -H 'Content-Type: application/json' -d '{"eventId":"cours:0:1","philosopherId":0,"state":"HUNGRY","clock":2,"physicalTime":1000}' http://localhost:8181/api/events
curl -i -X POST 'http://localhost:8181/api/cohort/start?mode=spoiled'
curl -i -X POST http://localhost:8181/api/cohort/stop
```

Le POST Event est un exemple de test d'ingestion, pas une preuve qu'un philosophe a eu faim. Utiliser un moniteur d'expérience isolé pour ne pas polluer une trace de soutenance.

### E. Communications et séquence

```mermaid
sequenceDiagram
  participant P as Philosopher.transition
  participant E as EventPublisher
  participant K as Kafka
  participant L as KafkaEvents
  participant J as EventJournal
  participant D as DashboardController
  participant B as Navigateur
  P->>E: Event(HUNGRY)
  E->>K: send(topic, clé id, JSON)
  K-->>L: record de la partition
  L->>J: append(Event désérialisé)
  B->>D: GET /api/dashboard
  D->>P: GET /api/state via HTTP
  D->>J: events()
  D-->>B: état courant et historique JSON
```

En local, la branche Kafka est remplacée par POST `/api/events` vers `EventController.receive`, qui appelle le même journal. Le moniteur localise les pairs par `app.peers` et le superviseur par `app.supervisor`. Il ne découvre pas automatiquement une nouvelle instance.

### F. Concurrence et pannes

La map et les compteurs du journal sont protégés par le même moniteur Java. Le dashboard peut lire pendant une ingestion ; il reçoit des copies, sans garder le verrou pendant les appels réseau. Les consultations des pairs sont tolérantes à l'erreur : `fetch` renvoie un objet `unavailable`. Le navigateur affiche une erreur si le moniteur lui-même devient inaccessible.

En Kafka, le listener intercepte les erreurs de désérialisation/validation, les journalise et retourne ; il n'existe pas de dead-letter topic applicatif. Après retour normal, le conteneur de consommation peut valider l'offset selon sa configuration. Un événement invalide n'est donc pas indéfiniment retraité par ce code. Redémarrer le moniteur perd sa projection ; les offsets déjà validés ne sont pas automatiquement remis à zéro. Déployer deux moniteurs dans le même consumer group répartirait les partitions entre eux alors que leurs journaux ne sont pas partagés : chacun pourrait afficher un historique incomplet.

### G. Tests

`EventJournalTest` : doublon, tri à horloge égale, limite 2 avec éviction et entrées invalides. `MonitorApiTest` : vrai serveur Spring à port aléatoire, POST répété, HTTP 400, dashboard et page servis. Il ne vérifie pas visuellement le rendu dans un navigateur. `KafkaMonitoringTest`, opt-in avec `RUN_KAFKA_TESTS=true`, lance Kafka Testcontainers, envoie deux fois le même Event et attend une seule entrée avec `duplicates=1`. Ce test vérifie broker + listener + journal, pas la haute disponibilité Kafka ni la publication par un vrai philosophe de bout en bout ; les traces Compose complètent cette frontière.

### H. Questions spécifiques

**Le moniteur doit-il tomber pour que les philosophes s'arrêtent ?** Non, il n'est pas une autorité d'allocation. La publication HTTP peut ajouter son délai avant de compter l'échec ; le mode token peut continuer si ses pairs restent disponibles.

**L'écran prouve-t-il l'unicité d'un jeton ?** Non : deux lectures successives peuvent montrer des moments différents. Il faut relier les transitions du protocole, les versions et les observations synchronisées des tests.

**Pourquoi distinguer état courant et historique ?** Les événements peuvent être retardés ou perdus. L'API d'état expose la mémoire du pair ; l'historique explique des transitions reçues. Les confondre donnerait une illusion de cohérence globale.

<a id="ch7"></a>
## 7. Master et Worker dans les philosophes

### A. Identité et responsabilité des deux composants

Le **Master** organise un calcul : il connaît le graphe complet, crée des tâches, les distribue et assemble les réponses. Le **Worker** calcule une tâche autonome. Ces deux rôles sont chargés dans chaque `philosopher-service`, sur le même port que son API de dîner. Appeler P0 `/api/graph/degrees` en fait le Master de cette requête ; les URL du champ `workers` désignent ses exécutants. Ce ne sont ni deux JAR ni deux microservices supplémentaires.

Le problème résolu est différent de l'exclusion des repas : répartir un calcul et absorber des tentatives répétées. Les calculs peuvent fonctionner lorsque les boucles du dîner sont inactives. Pour des benchmarks propres, les laisser inactives.

### B. Démarrage, mémoire, exécution automatique et durée de vie

Spring injecte `HttpWorkerTransport` (implémentation de `WorkerTransport`) dans `GraphMaster`, puis Master et Worker dans `GraphController`. Le Master possède un exécuteur fixe de **16 threads**, des compteurs atomiques et `last` volatile. Il n'effectue aucun calcul avant une requête. Chaque calcul conserve ses tâches, son collecteur et ses ensembles de travail localement pendant la requête ; ils ne sont pas persistés.

Le Worker conserve un cache d'au plus 64 tâches et 200 000 unités cumulées `sommets+arêtes+frontière`. `execute` est synchronisée sur toute la méthode, **calcul compris** : plusieurs requêtes d'un même Worker ne calculent donc pas simultanément dans cette implémentation. Plusieurs processus Workers peuvent en revanche calculer en parallèle. Le cache est local et disparaît au redémarrage. `GraphMaster.close`, `@PreDestroy`, arrête son pool.

### C. Toutes les classes importantes

Préfixe **G/** : `philosopher-service/src/main/java/fr/cytech/philosopher/graph/`.

| Fichier / classe | Responsabilité | Attributs / méthodes essentiels | Dépendances et concept |
|---|---|---|---|
| `G/Graph.java` — `Graph` et `Edge` | Modèle immuable de l'entrée | `vertices,edges,directed` ; constructeur compact, `requireVertex` | Validation sommets/extrémités ; multigraphe |
| `G/GraphAlgorithms.java` | Référence et calculs purs | record `Degree(in,out,total)` ; `degrees`, `reachable`, `neighbors` | Maps, compteurs, file BFS |
| `G/GraphTask.java` | Message autonome | `taskId,operation,vertices,edges,directed,frontier` ; enum DEGREES/FRONTIER et validation | Immutabilité, contrat de partition |
| `G/GraphResult.java` | Résultat indépendant | `taskId,degrees,neighbors` et copies défensives | Corrélation et sérialisation |
| `G/WorkerTransport.java` | Frontière abstraite du réseau | `execute(workerUrl,task)` | Injection ; faux transport en test |
| `G/HttpWorkerTransport.java` | Implémentation HTTP | `http` ; constructeur, `execute` | Connexion 1200 ms, lecture 1800 ms |
| `G/GraphWorker.java` | Calcul local et cache | `recent`, `cachedUnits`, record `Cached` ; `execute`, `units` | Idempotence, cache borné en ordre d'insertion |
| `G/ResultCollector.java` | Acceptation par tâche | `expected`, `results` ; `accept`, `results` | `putIfAbsent`, synchronisation |
| `G/GraphMaster.java` | Découper, exécuter, vérifier, mesurer | `transport`, `executor`, compteurs, `last` ; `degrees`, `reachable`, `partitions`, `execute`, `validateResult`, `validateWorkers`, `record`, `metrics`, `close` | Parallélisme, retries, barrière et référence |
| `G/GraphController.java` | Routes publiques et internes | `master`, `worker` ; records d'entrée ; `degrees`, `reachable`, `task`, `metrics`, handlers `invalid`, `unavailable` | MVC, codes 400/503 |

`Graph` conserve les arêtes parallèles et les boucles ; transformer `edges` en ensemble changerait le problème. `GraphAlgorithms.degrees` crée les compteurs seulement pour les sommets propriétaires d'une tâche, puis compte chaque incidence reçue sur ces sommets. Une arête de frontière peut être présente chez deux Workers sans compter deux fois le degré d'un même sommet.

`partitions` affecte le sommet à la partition `positionDansVertices % nombreWorkers`, **pas `identifiantSommet % nombreWorkers`**. Pour DEGREES, elle inclut les arêtes incidentes à au moins un sommet propriétaire. Pour FRONTIER orientée, elle inclut les arcs dont la source appartient à la frontière de cette partition. Les partitions vides ne génèrent pas de tâche. Après omission des vides, `execute` affecte les tâches par leur index dans la liste ; une partition logique n'est pas définitivement attachée à un Worker physique.

`GraphWorker.execute` retrouve la tâche par id : charge identique, résultat réutilisé ; charge différente avec même id encore en cache, erreur. Après éviction, la tâche peut être recalculée car elle est pure ; le cache n'est pas la seule protection contre un double comptage. Le collecteur de la requête accepte une seule fois chaque id attendu.

`GraphMaster.execute` crée une future par tâche, choisit un premier Worker puis essaie les suivants en rotation. Le nombre maximal de tentatives par tâche est `max(3,nombreURL)`. Ce nombre ne signifie pas forcément trois machines différentes. L'échec de toutes les tentatives lève `WorkersUnavailable`. `allOf(...).join()` constitue la barrière ; annuler les futures localement n'arrête pas nécessairement un calcul déjà reçu à distance.

`validateResult` contrôle id, ensemble exact des sommets et cohérence des degrés, ou voisins connus pour BFS. Ce n'est pas une preuve indépendante de chaque entier. `degrees` et `reachable` comparent aussi le résultat final à la référence séquentielle calculée juste avant. Une divergence finale lève une exception interne, elle n'est pas présentée comme un résultat réussi. Cette référence coûte du temps au client, même si sa durée est exclue de `elapsedNanos` distribué.

### D. API, schémas et curl

| Méthode et URL locale de P0 | Entrée | Réponse et statuts | Méthode / appelant |
|---|---|---|---|
| POST `http://localhost:8200/api/graph/degrees` | `{graph,workers}` | 200 `{degrees,elapsedNanos,sequentialNanos,tasks,attempts,referenceMatches}` ; 400 entrée ; 503 tentatives épuisées ; 500 incohérence finale | `GraphController.degrees` ; étudiant/benchmark |
| POST `http://localhost:8200/api/graph/reachable` | `{graph,workers,source,target}` | 200 `{reachable,elapsedNanos,sequentialNanos,tasks,attempts,levels,visited,referenceMatches}` ; mêmes grandes catégories | `GraphController.reachable` ; étudiant/benchmark |
| GET `http://localhost:8200/api/graph/metrics` | Aucune | 200 compteurs completed/failed/tasks/attempts/elapsedNanos/last | `GraphController.metrics` ; dashboard sur premier pair |
| POST `http://localhost:8201/internal/graph/task` | `GraphTask` | 200 `GraphResult` ; 400 tâche invalide ; erreur non gérée possible | `GraphController.task` ; Master |

```bash
curl -sS -H 'Content-Type: application/json' -d '{"graph":{"vertices":[0,1,2,3],"edges":[{"from":0,"to":1},{"from":1,"to":2},{"from":2,"to":0}],"directed":true},"workers":["http://localhost:8201","http://localhost:8202"]}' http://localhost:8200/api/graph/degrees | python3 -m json.tool
curl -sS -H 'Content-Type: application/json' -d '{"graph":{"vertices":[0,1,2,3],"edges":[{"from":0,"to":1},{"from":1,"to":2},{"from":2,"to":0}],"directed":true},"workers":["http://localhost:8201","http://localhost:8202"],"source":0,"target":3}' http://localhost:8200/api/graph/reachable | python3 -m json.tool
curl -i http://localhost:8200/api/graph/metrics
curl -i -H 'Content-Type: application/json' -d '{"taskId":"cours-partition-0","operation":"DEGREES","vertices":[0],"edges":[{"from":0,"to":1}],"directed":true,"frontier":[]}' http://localhost:8201/internal/graph/task
```

La dernière commande montre que le Worker peut recevoir une extrémité extérieure à sa liste de propriétaires ; il compte ici seulement `out(0)=1,total(0)=1`. Pour Compose, les URL **dans le corps JSON** doivent être `http://philosopher-1:8080` et `http://philosopher-2:8080` : c'est le Master qui les appelle depuis son conteneur.

### E. Séquence de communication

```mermaid
sequenceDiagram
  participant C as Client
  participant M as P0 / GraphMaster
  participant W1 as P1 / GraphWorker
  participant W2 as P2 / GraphWorker
  C->>M: POST graphe et URL Workers
  M->>M: Référence locale puis partitions et taskId
  par Tâche A
    M->>W1: POST /internal/graph/task, JSON A
    W1-->>M: GraphResult A
  and Tâche B
    M->>W2: POST /internal/graph/task, JSON B
    W2-->>M: GraphResult B
  end
  M->>M: valider, accept unique, assembler, comparer
  M-->>C: résultat et mesures
```

### F. Concurrence et résilience

Le Master peut recevoir plusieurs calculs HTTP en même temps ; les tâches partagent son pool de 16 threads, mais chaque collecteur et frontière BFS est propre à une requête. Les compteurs sont atomiques. `last` peut refléter le calcul terminé le plus récemment, sans transaction regroupant tous les compteurs.

Un Worker indisponible ne possède aucun droit exclusif nécessaire au résultat : il est sûr de refaire son calcul pur ailleurs. Un Worker lent peut continuer après expiration du client ; sa réponse tardive n'a aucun callback autonome qui l'insère dans le collecteur. Le Master ne réattribue pas un jeton : il réexécute une fonction sans effet externe. Cette différence est fondamentale.

Le Master est un point de panne : sa disparition perd le calcul. La liste de Workers est fournie à chaque requête, 1 à 32 URL HTTP(S) distinctes après normalisation, sans reconfiguration dynamique. Le graphe entier et la référence restent dans sa mémoire. Aucun stockage Big Data distribué n'est implémenté.

### G. Tests

`GraphAlgorithmsTest` vérifie degrés dirigés/non dirigés, boucle, multiarêtes, sommet isolé, BFS cyclique, chemin nul et entrées invalides. `GraphMasterTest` vérifie frontière, retries mêmes IDs, tous Workers absents, BFS, collecteur dupliqué, cache conflictuel, tâches parallèles par barrière, réponse mal formée puis relance, graphe vide et URL invalides. `GraphHttpIntegrationTest` ajoute trois serveurs Spring réels, une réponse retardée 2400 ms au-delà du timeout lecture de 1800 ms et les codes 400. La validation d'un résultat contre une référence utilisant une partie du même code n'est pas une indépendance mathématique totale ; le script Python apporte un autre contrôle.

### H. Questions spécifiques

**Pourquoi plusieurs Workers plutôt que plusieurs threads ?** Pour étudier calcul entre processus et pannes partielles ; pour ces petites tâches locales, des threads partagés pourraient être plus efficaces. Le projet ne démontre pas une supériorité générale de la distribution.

**Comment éviter les doubles comptes ?** Un propriétaire par sommet, calculs purs et une acceptation par tâche. Dédupliquer les arêtes elles-mêmes serait faux pour les multiarêtes.

**Pourquoi ne pas relancer un transfert de jeton comme une tâche ?** La tâche peut être refaite partout car elle n'accorde pas un droit exclusif. Le transfert doit préserver une possession unique et garder sa destination/version en cas d'incertitude.

<a id="ch8"></a>
## 8. Java et Spring Boot, du démarrage à la réponse HTTP

### 8.1. Ce qui exécute vraiment le programme

Java est le langage ; `javac` produit du bytecode dans des `.class`. Le **JDK** contient compilateur, outils et environnement d'exécution. La **JVM** charge ce bytecode, gère les objets du heap, les piles des threads et le ramasse-miettes ; son compilateur JIT peut transformer du code fréquemment exécuté en instructions machine. Le JRE de l'image finale suffit à lancer un JAR déjà compilé. Le POM cible Java 17 ; une JVM compatible plus récente peut exécuter ce bytecode, ce qui ne remplace pas un test sur la JVM 17 du conteneur.

Sans serveur embarqué, on pourrait déployer un fichier WAR dans un Tomcat installé séparément. Ici, le JAR Boot contient ses dépendances et démarre son serveur lui-même. `java -jar ...` démarre une JVM, Boot construit les objets et Tomcat ouvre le port. Le programme peut donc servir HTTP sans installer un serveur d'applications séparé.

### 8.2. Spring, Boot et inversion de contrôle

Le problème initial est l'assemblage : qui construit le contrôleur, le philosophe, le client HTTP et leurs configurations ? Le faire à la main exigerait un point d'entrée qui connaît tout. **Spring Framework** gère un contexte d'objets, appelé conteneur Spring. Un objet géré est un **bean**. L'**inversion de contrôle** signifie que le framework appelle et assemble nos objets selon ses règles. L'**injection de dépendances** est la fourniture des objets nécessaires, par exemple `PhilosopherController(Philosopher p)`.

Spring Boot ajoute auto-configuration, choix cohérents et lancement autonome. La présence du starter web conduit à configurer MVC, Tomcat et Jackson si leurs conditions sont réunies. Ce n'est pas une génération de l'algorithme : Boot ne connaît ni l'unicité d'un jeton ni l'ordre de priorité métier.

Un bean singleton est unique **par contexte Spring**, pas unique dans le réseau et pas réservé à un seul thread. Trois instances du JAR ont trois beans Philosopher. Plusieurs threads Tomcat peuvent appeler le même bean, d'où les verrous explicites.

Extrait réel simplifié par omission des autres méthodes, sans changer le nom de la route :

```java
@RestController
@RequestMapping("/api")
public class PhilosopherController {
  private final Philosopher p;
  public PhilosopherController(Philosopher p) { this.p = p; }
  @GetMapping("/state")
  public Map<String,Object> state() { return p.snapshot(); }
}
```

Le constructeur unique suffit à l'injection ; `@Autowired` n'est pas requis ici. Un contrôleur adapte HTTP ; un service métier protège les invariants ; un DTO transporte des valeurs. `Admission.Request` est un record DTO, pas un service Spring. `Admission` et `TokenStore` sont construits explicitement par le protocole ; toutes les classes ne sont pas des beans.

### 8.3. Ce que fait le démarrage, dans l'ordre utile à comprendre

1. La JVM exécute `main` de la classe `*Application`.
2. `SpringApplication.run` prépare l'environnement : fichier properties, variables d'environnement et arguments `--...`.
3. Spring crée le contexte, découvre les composants dans le package de l'application et ses sous-packages. Le package `graph` est donc découvert par `PhilosopherApplication`.
4. Les auto-configurations conditionnelles créent l'infrastructure nécessaire. Les constructeurs injectent les dépendances ; `@Value` convertit les propriétés en int/long/String/boolean.
5. Les validations des constructeurs s'exécutent. Une mauvaise plage de durée ou un garde refusé peut empêcher le démarrage.
6. MVC enregistre les routes et Tomcat écoute sur le port configuré. Le processus reste vivant avec ses threads.
7. Les beans conditionnels Kafka ouvrent leurs clients si activés. La boucle du philosophe attend encore `/api/start`.
8. Lors d'un arrêt gracieux, le contexte appelle les méthodes `@PreDestroy` ; un `kill -9` ne passe pas par cette séquence.

### 8.4. Annotations : mécanisme, exemple et présence réelle

| Annotation | Pourquoi / fonctionnement et petit exemple | Usage réel |
|---|---|---|
| `@SpringBootApplication` | Assemble configuration, scan et auto-configuration ; `@SpringBootApplication class App` | Les trois classes `*Application` de production. |
| `@RestController` | Bean MVC dont les valeurs sont écrites dans le corps HTTP ; une Map devient JSON | Les cinq contrôleurs de production : philosophe, graphe, fourchettes, événements, dashboard. |
| `@RequestMapping` | Préfixe ou contrainte de routage ; `@RequestMapping("/api")` + `@GetMapping("/state")` | Préfixe dans `PhilosopherController`, `ForksController`. |
| `@GetMapping` | Route GET d'observation ; `@GetMapping("/api/events")` | États, événements, dashboard et métriques. |
| `@PostMapping` | Route POST de commande ou calcul avec corps ; `@PostMapping("/api/start")` | Démarrages, réservations, protocole, graphes. |
| `@Service` | Stéréotype de composant métier découvert ; n'ajoute pas un verrou automatique | `Philosopher`, `GraphMaster`, `GraphWorker`. |
| `@Component` | Objet générique géré par scan ; `@Component class PeerHttp` | `PeerHttp`, `EventPublisher`, `HttpWorkerTransport`, `EventJournal`, `KafkaEvents`. |
| `@Configuration` | Déclare une classe de configuration à méthodes Bean | Présente explicitement dans `GraphHttpIntegrationTest.TestApp`, pas comme classe de configuration autonome en production ; les applications Boot sont déjà des configurations. |
| `@Bean` | Enregistre le résultat d'une méthode comme bean ; `NewTopic eventTopic(...)` | `KafkaEvents.eventTopic` déclare 3 partitions et réplication 1. |
| `@Value` | Résout une propriété et une valeur de repli ; `@Value("${app.count:3}") int n` | Constructeurs métier, limites journal et configuration topic. |
| `@RequestBody` | Convertit le JSON du corps en paramètre Java avec Jackson | `request(@RequestBody Admission.Request r)` et autres POST JSON. |
| `@PathVariable` | Prend une partie du chemin ; `available(@PathVariable int fork)` | `/api/forks/{fork}` du superviseur. |
| `@RequestParam` | Lit la query string ; `?mode=locked` | Mode des démarrages et de la réservation paire. |
| `@Autowired` | Marque un point d'injection ; utile notamment si injection explicite de test | Présente dans `MonitorApiTest` et `GraphHttpIntegrationTest`. Les constructeurs de production n'en ont pas besoin. |
| `@Scheduled` | Théoriquement planifie une méthode via ordonnanceur Spring activé | **Absente du projet** : la boucle est soumise à un ExecutorService ; le refresh est un timer JavaScript. |
| `@Async` | Théoriquement délègue un appel intercepté par proxy à un exécuteur Spring activé | **Absente du projet** : futures et pool sont créés explicitement dans `GraphMaster`. |
| `@ExceptionHandler` | Associe un type d'exception à une réponse du contrôleur | 400 pour entrées invalides ; 409 côté philosophe ; 503 pour WorkersUnavailable. |
| `@ResponseStatus` | Fixe le statut d'une réponse, par exemple BAD_REQUEST | Handlers de validation et de conflits. |
| `@PreDestroy` | Callback de fermeture du bean géré | `Philosopher.close`, `GraphMaster.close`. |
| `@ConditionalOnProperty` | Active un composant seulement sous une configuration | `KafkaEvents` si `app.kafka-enabled=true`. |
| `@KafkaListener` | Inscrit une méthode comme traitement de records Kafka | `KafkaEvents.receive`. |

Un exemple pour `@Scheduled` ou `@Async` serait une illustration Spring externe, pas une explication de notre implémentation. L'activation et les proxies comptent : écrire seulement le nom d'une annotation dans un cours ne crée pas un thread.

### 8.5. Propriétés et profils

Les fichiers `application.properties` donnent les valeurs par défaut. `APP_MODE=token` est relié à `app.mode` par le binding de configuration Spring. `--server.port=8201` en argument de lancement surcharge la valeur du fichier. Ne confondez pas `MODE` de Compose, interpolée par Compose dans `APP_MODE`, et une propriété Java directement appelée MODE.

Un profil Spring permettrait d'activer des fichiers `application-dev.properties` ou des beans conditionnés par profil. **Aucun fichier de profil ni `@Profile` n'organise ici les six scénarios.** C'est `app.mode` et le switch de `loop` qui le font. `--spring.profiles.active=token` ne remplace donc pas `--app.mode=token`.

### 8.6. Une requête HTTP du clavier au JSON de réponse

Prenons POST `/api/forks/pair?mode=locked` : curl ouvre TCP vers 8180, envoie méthode, chemin, en-têtes et corps. Tomcat attribue le traitement à un thread ; MVC trouve `ForksController.pair`. La query string devient le String `mode`, Jackson construit `Ask`. Le contrôleur valide le mode puis appelle `pairLocked` ; le thread entre dans le moniteur de Forks, teste et affecte, sort. La Map `granted` devient un objet JSON avec Content-Type adapté. Tomcat écrit statut et octets de réponse ; curl les reçoit. Une exception de validation suit le handler et donne 400.

Le client et le serveur ne partagent pas `Ask`. Les champs sont copiés sous forme de texte. Une erreur de syntaxe JSON peut être rejetée avant d'entrer dans la méthode métier. Une erreur de port empêche même d'atteindre Tomcat. Savoir situer l'échec dans ce trajet évite de modifier l'algorithme pour résoudre un problème de réseau.

<a id="ch9"></a>
## 9. Scénario 1 — Philosophes gâtés (`spoiled`)

### Problème, intuition et solution

Avant d'arbitrer des ressources, vérifions qu'un participant autonome vit et produit des observations. Chacun possède fictivement tout ce qu'il lui faut : aucune fourchette partagée n'est acquise. Plusieurs EATING en même temps sont **corrects dans ce scénario**, contrairement aux modes qui partagent les mêmes deux ressources.

Classes : `Philosopher.start/loop/transition/meal/sleep`, `EventPublisher.publish`, `EventJournal.append`, `LamportClock.tick`. États : ce sont des **String**, pas une enum. THINKING est état et événement de début de cycle, HUNGRY marque une demande de repas, EATING l'activité simulée, DONE la fin d'un repas. DONE ne termine pas le philosophe ; le cycle recommence. ERROR peut être émis en cas d'exception non absorbée. À la fin d'un arrêt propre, `finally` remet localement l'état à THINKING sans émettre une transition supplémentaire.

Les durées sont tirées avec `ThreadLocalRandom.nextLong(min,max+1)` pour inclure le maximum ; si min=max, la valeur est fixe. Le sommeil rend le CPU à l'ordonnanceur, il ne simule pas un gros calcul CPU.

```text
start → soumettre loop
jusqu'à arrêt/interruption :
  transition THINKING ; dormir aléatoirement
  transition HUNGRY ; démarrer mesure d'attente
  enregistrer attente quasi nulle ; meal
meal : transition EATING ; dormir ; meals++ ; transition DONE
```

```mermaid
sequenceDiagram
  participant P as Philosophe
  participant E as Publication
  participant M as Moniteur
  P->>E: THINKING, tick
  Note over P: pensée aléatoire
  P->>E: HUNGRY, tick
  P->>E: EATING, tick
  E->>M: Event HTTP ou Kafka selon configuration
  Note over P: repas aléatoire
  P->>E: DONE, tick et meals incrémenté
```

### Lancer, observer, tester et arrêter

Depuis la racine, sur ports libres :

```bash
./scripts/run-local.sh spoiled
curl -i -X POST 'http://localhost:8181/api/cohort/start?mode=spoiled'
curl -sS http://localhost:8181/api/dashboard | python3 -m json.tool
mvn -pl philosopher-service -am -Dtest=PhilosopherLifecycleTest -Dsurefire.failIfNoSpecifiedTests=false test
./scripts/stop-local.sh
```

L'écran doit montrer repas croissants et transitions ; sa fréquence de 2 s peut manquer des états courts. Le test de cycle de vie ne prouve pas une distribution statistique uniforme des durées. Avantage : isoler le cycle et l'observation. Limite : aucune exclusion à étudier ici. Différence avec la situation initiale : on passe d'un récit à des processus réels, sans ajouter encore de contention.

Question : « Pourquoi parler déjà de Lamport ? » Pour ordonner les événements locaux et préparer les messages distribués. Sans réception inter-philosophes dans ce mode, deux compteurs locaux ne révèlent pas une causalité entre participants.

<a id="ch10"></a>
## 10. Scénario 2 — Superviseur naïf (`naive`)

### Problème et solution insuffisante

Une fourchette est maintenant exclusive et partagée. Le philosophe demande d'abord `id`, ensuite `(id+1)%N`. `available` informe ; `one` tente réellement l'affectation. Le superviseur ne dit jamais « tu peux manger » : le participant compose deux accords. Chaque fourchette est bien protégée localement, mais un accord sur l'ensemble peut ne jamais arriver.

```text
pour F dans [id, (id+1)%N] :
  tant que non acquise :
    lire available(F)
    si disponible : tenter one(id,F)
    si pas acquis : dormir 25 ms
après les deux accords : mesurer attente ; meal
finally : release(id)
```

```mermaid
sequenceDiagram
  participant A as P0
  participant B as P1
  participant C as P2
  participant S as Superviseur
  A->>S: prendre F0
  S-->>A: accord
  B->>S: prendre F1
  S-->>B: accord
  C->>S: prendre F2
  S-->>C: accord
  A->>S: disponibilité F1
  B->>S: disponibilité F2
  C->>S: disponibilité F0
  Note over A,C: chacun garde sa première et attend la seconde
```

Le cercle satisfait les quatre conditions de Coffman. Un ordre de démarrage différent peut éviter ce cycle lors d'une exécution ; cela ne corrige pas l'algorithme. Les erreurs réseau donnent aussi ERROR, distinct du cycle. Un timeout n'est pas utilisé pour retirer une fourchette détenue par un autre.

### Deux démonstrations différentes

Pour observer librement les boucles :

```bash
./scripts/run-local.sh naive
curl -i -X POST 'http://localhost:8181/api/cohort/start?mode=naive'
curl -sS http://localhost:8180/api/state | python3 -m json.tool
./scripts/stop-local.sh
```

Pour **forcer le cycle** avec le script existant, créer une cohorte neuve et ne pas démarrer ses boucles :

```bash
./scripts/run-local.sh naive
python3 scripts/scenarios.py --hold 10 --output /tmp/dining-deadlock-demo.json
./scripts/stop-local.sh
```

`scenarios.py` prend les trois premières fourchettes puis appelle les trois secondes prises et vérifie leur refus. Pendant dix secondes, le dashboard montre `[0,1,2]` et `deadlock=true`. Les cartes philosophes restent inactives : le script agit directement sur le superviseur, il ne fabrique pas des repas. Son `finally` libère et vérifie `[-1,-1,-1]`. Le détecteur n'est complet que pour ce motif instrumenté, comme expliqué au chapitre 5.

Test : `ForksTest.naiveCircularWaitReproducible`. Avantage : simplicité et attribution individuelle exclusive. Limite : possession partielle et attente circulaire ; récupération manuelle de démonstration. Différence avec `spoiled` : les repas deviennent contraints par de vrais états partagés.

Question : « Pourquoi `synchronized one` n'évite-t-il pas le deadlock ? » Il sérialise chaque prise, pas la séquence de deux prises effectuées sur plusieurs requêtes.

<a id="ch11"></a>
## 11. Scénario 3 — Réservation sans verrou (`unsafe`)

### Le piège de vérifier puis agir

L'idée paraît meilleure : demander les deux fourchettes en une seule requête. Mais deux threads du serveur peuvent traverser le test avant l'une des écritures. Une seule requête ne signifie pas une seule opération atomique. Classes : `Philosopher.centralized`, `ForksController.pair`, `Forks.pairUnsafe`.

```text
si owner[id] ou owner[right] n'est pas libre : refuser
afterCheck()       // yield en HTTP, barrière en test
owner[id] = id
owner[right] = id
accorder
```

Trace **pédagogique compatible avec le test**, N=3, ressources initialement libres :

| Étape | Thread T0, paire F0/F1 | Thread T1, paire F1/F2 | Conséquence |
|---|---|---|---|
| 1 | Lit F0 et F1 libres | — | Pas encore de réservation |
| 2 | Attend à la barrière de test | Lit F1 et F2 libres | Les deux tests ont réussi |
| 3 | Écrit F0=0,F1=0 | Sort de barrière | P0 va recevoir true |
| 4 | Retour true | Écrit F1=1,F2=1, retour true | P1 aussi ; F1 a autorisé deux repas |

Le tableau final peut être `[0,1,1]`, sans deux valeurs dans une même case. L'erreur porte sur les **droits accordés**, pas sur la possibilité de stocker deux nombres simultanément dans un entier.

```mermaid
sequenceDiagram
  participant T0 as Requête P0 / thread T0
  participant F as Tableau owner
  participant T1 as Requête P1 / thread T1
  T0->>F: lire F0,F1 libres
  T1->>F: lire F1,F2 libres
  T0->>F: écrire F0,F1 à 0
  T1->>F: écrire F1,F2 à 1
  Note over T0,T1: deux réponses accordées, ressource F1 commune
```

### Expérience et interprétation

```bash
./scripts/run-local.sh unsafe
curl -i -X POST 'http://localhost:8181/api/cohort/start?mode=unsafe'
curl -sS http://localhost:8181/api/dashboard | python3 -m json.tool
mvn -pl supervisor-service -am -Dtest=ForksTest -Dsurefire.failIfNoSpecifiedTests=false test
./scripts/stop-local.sh
```

Sur l'écran, des repas peuvent se recouvrir, mais le hasard et l'échantillonnage peuvent cacher la course. Le test `unsafePairDemonstratesCheckThenAct` la force avec `CyclicBarrier(2)`. Le test est vert lorsque les deux accords incorrects sont reproduits. `Thread.yield` n'est ni une garantie de changement de thread ni un correctif.

Avantage de l'expérience : rendre visible l'absence d'atomicité. Limite de la solution : elle est intentionnellement incorrecte ; on ne la défend pas comme architecture sûre. Différence avec naïf : elle évite de garder délibérément une seule fourchette entre deux appels, mais introduit une course sur la paire.

Question : « Suffirait-il de rendre les cases volatiles ? » Non : visibilité et atomicité composée diffèrent ; même des lectures récentes permettent le même entrelacement.

<a id="ch12"></a>
## 12. Scénario 4 — Réservation avec verrou (`locked`)

### Solution réelle : le moniteur de l'objet Forks

Un verrou protège l'ensemble du raisonnement « vérifier et affecter ». Le code réel utilise `synchronized`, pas `ReentrantLock`, pas un sémaphore et pas ZooKeeper.

```java
public synchronized boolean pairLocked(int id) {
  check(id);                              // validation dans la section protégée
  int right = (id + 1) % owner.length;
  if (owner[id] != -1 || owner[right] != -1) return false;
  owner[id] = id;                          // les deux écritures restent sous le verrou
  owner[right] = id;
  return true;
}
```

L'entrée acquiert le moniteur associé à **cette instance** de Forks. Un autre thread qui veut le même moniteur attend ; la sortie le libère, y compris via un `return` ou une exception. Il est réentrant pour le thread détenteur. L'implémentation JVM peut optimiser la prise non disputée et bloquer des threads en contention ; le contrat Java, et non une hypothèse sur une instruction CPU précise, fonde le raisonnement. La sortie publie les écritures aux acquisitions suivantes du même moniteur.

```text
acquérir moniteur de Forks
  valider id
  si une case occupée : répondre false sans affecter
  sinon affecter les deux et répondre true
libérer moniteur
repas hors du moniteur ; l'attribution reste dans owner
release(id) sous le même moniteur
```

```mermaid
sequenceDiagram
  participant T0
  participant F as Forks et son moniteur
  participant T1
  T0->>F: pairLocked(0), entre
  T1->>F: pairLocked(1), attend le moniteur
  F-->>T0: true après deux affectations
  Note over F: sortie du moniteur ; F1 occupée
  F-->>T1: entre puis false
```

Le verrou est tenu pendant la réservation, **pas pendant le repas**. Ce sont les propriétaires enregistrés qui protègent l'usage après la sortie. À N=5, deux paires disjointes peuvent être accordées même si les courtes opérations de réservation ont été sérialisées. À N=3, toutes les paires se chevauchent.

### Lancer et vérifier

```bash
./scripts/run-local.sh locked
curl -i -X POST 'http://localhost:8181/api/cohort/start?mode=locked'
curl -sS http://localhost:8180/api/state | python3 -m json.tool
mvn -pl supervisor-service -am test
./scripts/stop-local.sh
```

Le dashboard doit montrer progression et propriétaires cohérents ; une photo seule ne prouve pas toutes les absences de chevauchement. Test `protectedPairNeverSharesAFork` : compteur des repas accordés pour trois philosophes, 300 tentatives concurrentes. Avantage : invariant local simple, pas de possession partielle lors d'un refus. Limites : autorité centrale, état volatil, pas d'équité garantie, aucune protection entre deux superviseurs indépendants.

Différence avec unsafe : même fonction métier, mais le test et les affectations ne peuvent plus être intercalés entre threads respectant ce verrou. Question : « Est-ce déjà un verrou distribué ? » Non : les philosophes passent par une autorité centrale qui protège **sa mémoire locale**. Le verrou Java n'est pas transmis sur le réseau.

<a id="ch13"></a>
## 13. Scénario 5 — Le protocole HTTP par jetons (`token`)

### 13.1. Problème et choix d'architecture

On retire le superviseur de l'attribution. Chaque Pi héberge initialement Fi. Un **jeton** représente le droit exclusif d'utiliser une fourchette ; ce n'est pas un secret d'authentification ni une simple copie JSON. Le droit est défini par les transitions d'état autorisées.

Le protocole réel comporte deux étages :

1. **Admission globale**, inspirée de Ricart–Agrawala : tous les pairs accordent l'accès selon la priorité `(timestamp,id)`.
2. **Collecte des deux jetons**, toujours F0 et F1, puis repas et libération de l'admission.

Il n'y a pas de service fourchette, conformément au sujet. Un philosophe peut demander une paire sans être voisin de ses propriétaires initiaux. Choisir les deux plus petits identifiants est une règle automatique simple ; elle ne répartit pas les repas sur toutes les fourchettes. Même avec cinq philosophes, F2,F3,F4 ne servent pas aux repas de cette politique. **Un seul candidat est admis à la fois**, donc un seul repas ; ne pas prétendre avoir maximisé le parallélisme du problème classique.

### 13.2. Mémoires et messages exacts

| Objet | Champs / signification | Propriétaire de la mémoire |
|---|---|---|
| `Admission.Request` | `epoch,id,sequence,timestamp` ; identité de tentative et priorité initiale | Créé par demandeur, copié chez pairs |
| `Admission.Reply` | `granted,clock` ; accord ou différé avec horloge de réponse | Réponse du pair |
| `Admission.own` / `entered` | Ma demande et mon état d'admission | Un participant |
| `requests` | Dernière demande active mémorisée par id | Chaque pair |
| `grants` | Accords déjà donnés pour les demandes exactes | Chaque pair |
| `completed` | Plus grande séquence terminée par id | Chaque pair, tombstone compacte |
| `TokenProtocol.Move` | `token,request` | Commande du candidat aux donneurs possibles |
| `TokenStore.Transfer` | `epoch,token,version,from,to,transferId` | Intention de transfert stable |
| `TokenProtocol.Delivery` | `transfer,clock` | Enveloppe réseau horodatée |
| `TokenProtocol.Ack` | `clock` | Réponse HTTP de la cible |
| `owned` | Jeton → version, droits utilisables | Magasin du détenteur |
| `versions` | Maximum de version déjà connu par jeton | Magasin, même après sortie du jeton |
| `outbox` | Transferts préparés sans ACK confirmé | Donneur ; mémoire volatile |

Exemples de schéma, pas de captures expérimentales :

```json
{"epoch":"cours","id":2,"sequence":1,"timestamp":3}
```

```json
{"token":1,"request":{"epoch":"cours","id":2,"sequence":1,"timestamp":3}}
```

```json
{"transfer":{"epoch":"cours","token":1,"version":2,"from":0,"to":2,"transferId":"cours:1:2:0:2"},"clock":20}
```

L'horloge de la demande fixe la priorité et reste inchangée aux retransmissions. L'enveloppe Delivery peut recevoir une nouvelle horloge à chaque envoi. `transferId` est déterministe, pas un UUID aléatoire : `epoch:token:version:from:to`. Le destinataire vérifie cette égalité. Les versions et l'époque distinguent les anciens transferts ; elles n'authentifient pas un émetteur malveillant.

### 13.3. Admission : pourquoi une priorité et tous les accords ?

`begin` crée une seule demande locale avec séquence nouvelle et `clock.tick()`. `acquire` initialise les accords avec son propre id puis contacte les autres. Chaque `request(r)` valide et avance Lamport. Une séquence déjà terminée est refusée ; une demande différente du même id alors qu'une autre est mémorisée est rejetée. Le pair accorde si cet accord existe déjà ou si, n'étant pas entré, il n'a pas de demande locale plus prioritaire. Sinon, il répond `granted=false`. Le demandeur retente les pairs manquants après 25 ms ; les accords obtenus ne sont pas redemandés.

La variante HTTP utilise donc des **réponses négatives puis polling**, plutôt qu'un callback REPLY différé envoyé spontanément plus tard. Il ne faut pas annoncer le coût exact classique `2(N−1)` messages : les répétitions et transferts ajoutent du trafic.

Un accord déjà donné reste mémorisé jusqu'à RELEASE. Cela évite de changer arbitrairement la décision pour la même tentative. `completed.merge(...,Math::max)` fait qu'une fin ancienne n'annule pas une nouvelle séquence et qu'un REQUEST ancien arrivé après sa fin ne ressuscite pas une attente.

### 13.4. Pseudocode fidèle au code

```text
ACQUIRE :
  q = admission.begin()                       // une seule création et timestamp
  accords = {moi} ; deadline = maintenantNano + 30 s
  essayer :
    tant que accords ne contient pas tous les membres :
      vérifier interruption
      pour chaque pair sans accord :
        essayer POST /api/protocol/request(q)
        avancer Lamport avec l'horloge de réponse
        si granted : ajouter pair aux accords
        sur erreur réseau/runtime : garder pair manquant
      flush()                                // retente anciennes sorties
      si deadline dépassée : lever erreur
      dormir 25 ms
    admission.enter(q)
    tant que je ne possède pas à la fois F0 et F1 :
      vérifier interruption
      pour chaque jeton manquant parmi 0 et 1 :
        pour chaque autre pair :
          essayer POST /api/tokens/move(token,q), ignorer erreur de tentative
      flush()
      si deadline dépassée : erreur, aucun droit recréé
      dormir 25 ms
    retourner q
  sur RuntimeException ou interruption : RELEASE(q), puis propager

MOVE(token,q) chez un donneur :
  flush()                                    // aussi si sa boucle est inactive
  clock.receive(q.timestamp)
  sous moniteur Admission :
    exiger hasGranted(q)
    t = tokens.prepare(token, q.id)
  DELIVER(t)                                  // réseau hors moniteur

DELIVER(t) :
  ack = POST vers t.to /api/tokens/receive(Delivery(t,clock.tick()))
  clock.receive(ack.clock)
  tokens.acknowledged(t)                      // seulement si réponse reçue

RECEIVE(delivery) :
  clock.receive(delivery.clock)
  tokens.receive(delivery.transfer)
  retourner Ack(clock.tick())

RELEASE(q) :
  admission.finish()                         // ne plus utiliser les jetons
  pour chaque autre pair :
    jusqu'à 3 tentatives POST /api/protocol/release(q)
    si aucune confirmation : erreur « arrêter la cohorte »
  flush()
```

Dans `loop`, après `acquire`, `meal` est entouré de `try/finally { protocol.release(r); }`. Le délai de 30 s couvre admission **et** collecte ; il n'est pas renouvelé après admission. Une erreur de nettoyage peut masquer l'exception initiale : ce code fait remonter un échec, il ne fournit pas un rapport causal complet de toutes les erreurs.

### 13.5. Transfert : la ligne qui préserve l'exclusivité

Extrait réel de `TokenStore.prepare`, à lire avec la validation qui le précède :

```java
Long v = owned.remove(token);                 // ne plus être utilisable ici
if (v == null)
  return outbox.values().stream()
      .filter(t -> t.token() == token && t.to() == target)
      .findFirst()
      .orElseThrow(() -> new IllegalStateException("Jeton absent"));
long next = Math.incrementExact(v);
versions.put(token, next);
String key = epoch + ":" + token + ":" + next + ":" + id + ":" + target;
var t = new Transfer(epoch, token, next, id, target, key);
outbox.put(key, t);
```

Si la réponse disparaît après réception, la source ne sait pas si la cible détient le jeton. Elle garde l'outbox et renvoie le **même Transfer**. La cible applique : si `version <= versionMaxConnue`, ne rien recréer, puis le contrôleur peut encore répondre un ACK. Si la version est nouvelle mais que la cible possède déjà ce jeton, erreur. La source enlève seulement l'intention confirmée ; elle ne reprend jamais le droit sur timeout.

Un jeton peut être reçu et retransféré avant que le premier donneur ait reçu son ACK. La copie ancienne ne doit alors pas réactiver le droit au premier destinataire. C'est pour cela que `versions` conserve son maximum après la sortie d'`owned`. Une simple déduplication « si actuellement possédé » serait insuffisante.

**Important :** le magasin ne connaît pas lui-même l'état EATING. La protection de l'usage résulte de sa composition avec Admission et des chemins internes coopératifs. `move` exige un accord pour la demande cible ; l'admission exclusive empêche une autre collecte pendant le repas. Un appel forgé à `receive` hors de ce modèle n'est pas couvert.

### 13.6. Exemple calculé avec trois philosophes

Exemple pédagogique, tous les compteurs démarrent à 0. Chacun émet THINKING (`L=1`), HUNGRY (`L=2`) et appelle `begin` (`timestamp=3`, séquence 1). Distribution initiale : P0:{F0v0}, P1:{F1v0}, P2:{F2v0}. Les priorités sont q0=(3,0), q1=(3,1), q2=(3,2).

Pour ne pas inventer une trace de scheduler, calculons d'abord un préfixe explicite d'appels :

| Appel séquentiellement considéré | Horloge avant réception | Calcul du destinataire puis réponse | Décision |
|---|---:|---|---|
| q0 reçu par P1 | 3 | `receive(3)`→4, `tick()` réponse→5 | accorde q0, priorité plus petite |
| q0 reçu par P2 | 3 | 4 puis 5 | accorde q0 |
| P0 reçoit ces deux Reply (5) | 3 | `receive(5)`→6, puis `receive(5)`→7 | tous accords pour P0 |
| q1 reçu par P0 encore demandeur ou entré | 7 | `receive(3)`→8, réponse→9 | diffère q1 |
| q2 reçu par P0 | 9 | 10 puis 11 | diffère q2 |

Ce préfixe suffit à comprendre la priorité. Les autres requêtes et retries augmentent les compteurs mais ne changent pas le timestamp fixé à 3. P0 peut être admis, demander F1 à P1 et recevoir son transfert v1. Dans une suite possible, P0 passe EATING, puis DONE et libère q0 ; P1 obtient ensuite les accords manquants, puis P2.

| Phase | États principaux | F0 utilisable | F1 utilisable | Pourquoi |
|---|---|---|---|---|
| initiale | tous THINKING | P0 v0 | P1 v0 | un jeton initial par Pi |
| q0 admise | P0 HUNGRY, P1/P2 HUNGRY | P0 v0 | transit P1→P0 v1 puis P0 | aucune autre collecte admise |
| repas q0 | P0 EATING | P0 v0 | P0 v1 | les deux droits sont présents |
| q0 terminée | P0 DONE puis THINKING, q1 admise | transit vers P1 v1 | transit vers P1 v2 | on n'envoie pas automatiquement « à la maison » |
| repas q1 | P1 EATING | P1 v1 | P1 v2 | P0 n'utilise plus ces droits |
| q2 admise | P2 HUNGRY puis EATING | vers P2 v2 | vers P2 v3 | F2 initial reste chez P2 mais ne sert pas au repas |

```mermaid
sequenceDiagram
  participant P0
  participant P1
  participant P2
  P0->>P1: REQUEST q0=(3,0)
  P0->>P2: REQUEST q0
  P1-->>P0: accord
  P2-->>P0: accord
  P1->>P0: REQUEST q1=(3,1)
  P0-->>P1: différé
  P0->>P1: MOVE F1 pour q0
  P1->>P0: Delivery F1 v1, retrait local préalable
  P0-->>P1: Ack
  Note over P0: EATING puis DONE
  P0->>P1: RELEASE q0
  P0->>P2: RELEASE q0
  P1->>P0: REQUEST q1 inchangée, retry
  P0-->>P1: accord
  Note over P1: après tous accords, collecte F0 et F1
```

### 13.7. Exemple calculé avec cinq philosophes

Cet exemple explique le cœur générique pour N=5 ; les scripts/Compose/YAML livrés configurent trois membres et doivent être adaptés **ensemble et à froid** pour le lancer. Il ne constitue pas un benchmark réalisé à cinq.

Tous créent leur demande après THINKING/HUNGRY : timestamp initial 3 pour chacun. Ordre total : q0<q1<q2<q3<q4. Chaque pair doit accorder q0 ; P0 diffère les autres tant que q0 est active. Chaque réception de q0 par un pair encore à L=3 donne 4, puis réponse 5. P0, en recevant quatre réponses à 5 sans autre réception intercalée, progresse 6,7,8,9. Les messages des autres demandes peuvent s'intercaler dans une vraie exécution ; ils augmentent son compteur sans changer q0.

| Tour de repas dans cette exécution supposée | Demandes anciennes encore en attente | Propriétaire F0 / version | Propriétaire F1 / version | Autres jetons |
|---|---|---|---|---|
| Initialisation | aucune | P0 v0 | P1 v0 | F2 chez P2, F3 chez P3, F4 chez P4, toutes v0 |
| P0 obtient tous les accords | q1,q2,q3,q4, timestamp 3 | P0 v0 | P0 v1 après transfert | inchangés |
| P1 après RELEASE q0 | q2,q3,q4 | P1 v1 | P1 v2 | inchangés |
| P2 après RELEASE q1 | q3,q4 | P2 v2 | P2 v3 | inchangés |
| P3 après RELEASE q2 | q4 | P3 v3 | P3 v4 | inchangés |
| P4 après RELEASE q3 | aucune des cinq initiales | P4 v4 | P4 v5 | inchangés |

À chaque ligne, le participant choisi passe HUNGRY→EATING→DONE ; les suivants restent HUNGRY. Les horloges de **ses événements** montent après ses réceptions/transferts ; elles ne restent pas égales au timestamp 3 de sa demande. Si P0 redemande après avoir reçu q4, sa nouvelle horloge dépasse 3 : il ne se replace pas devant q4 simplement parce que son id vaut 0. Ce mécanisme de causalité et de priorité donne l'intuition de l'équité conditionnelle.

Deuxième cas, demandes non simultanées : si P4 envoie une demande de timestamp 12 et qu'un pair déjà plus avancé crée ensuite une demande de timestamp 40, P4 est prioritaire malgré son id plus grand. L'id ne départage **que les égalités d'horloge**. Les compteurs ne mesurent pas douze ou quarante millisecondes d'attente.

### 13.8. Arguments de sûreté et d'absence de cycle

**Admission exclusive.** Supposons A et B admis pour deux demandes, qA<qB. A ne donne pas un nouvel accord à B pendant son attente plus prioritaire ni pendant son admission. Si A avait accordé B avant de créer qA, la réception de qB aurait fait avancer l'horloge de A, donc qA serait plus récente que qB, contradiction. La mémorisation des accords ne permet pas de les réutiliser pour une autre séquence. Cet argument suppose transitions locales atomiques, participants corrects et pas de perte de mémoire/restauration d'une ancienne incarnation.

**Droit unique par fourchette.** À l'initialisation, un seul Pi crée Fi dans la cohorte correcte. Un transfert retire le droit utilisable à la source avant toute acceptation à la cible. Les anciennes copies ne créent pas un nouveau droit grâce au maximum de version ; la source ne récupère pas le droit sur timeout. Par induction sur ces transitions autorisées, au plus une instance dispose du droit utilisable. Pendant un transfert il peut y en avoir zéro temporairement. Ne pas additionner naïvement `owned+outbox` comme deux droits : l'outbox est une intention, pas une possession utilisable.

**Pas de cycle de collectes concurrentes.** Un seul candidat admis collecte ; les autres ne gardent pas une collecte concurrente en attendant la sienne. L'admission ordonnée élimine aussi le cycle entre demandes de priorité strictement croissante qui reviendrait au départ. Cela ne signifie pas absence de tout blocage : un pair perdu, un transfert incertain ou une fin non confirmée peuvent empêcher la progression.

### 13.9. Équité et famine : ce que l'on peut défendre

Dans le protocole abstrait sans abandon, des demandes en nombre fini, ordonnées, avec messages finalement livrés, ordonnanceurs équitables, processus coopératifs et repas finis, la demande minimale doit pouvoir progresser. Après sa fin, on applique le même raisonnement à la suivante. Une nouvelle demande créée après réception d'une ancienne ne peut continuellement la dépasser avec une horloge plus basse.

Mais le **programme réel abandonne après 30 s** d'admission/collecte. La livraison « un jour » ne garantit pas qu'un repas se produise avant cette limite. L'affirmation opérationnelle correcte est : progression observée dans les tests et conditionnelle à des délais compatibles avec le budget, des demandes non annulées et des libérations confirmées. Ni égalité du nombre de repas à chaque instant, ni attente maximale universelle, ni absence de famine sous réseau arbitrairement lent n'est démontrée.

### 13.10. Pannes, limites et lancement

| Panne | État et décision réels | Ce qui n'est pas implémenté |
|---|---|---|
| REQUEST perdu | Pair manque aux accords, même demande retentée | Détection parfaite de panne |
| ACK de jeton perdu | Source sans droit, transfert en outbox, cible peut déjà posséder ; nouvelle livraison idempotente | Recréation locale par expiration |
| Partition réseau | Aucun accès sans tous les accords ; erreur au dépassement constaté du budget | Disponibilité dans chaque partition |
| Donneur crash avant confirmation | Son outbox volatile peut être perdue ; cible peut posséder ou non | Journal durable et reprise du transfert |
| Receveur crash après acceptation | Droit en mémoire perdu ; pas de réallocation opportuniste | Reconstruction automatique du propriétaire |
| RELEASE non confirmé | Trois tentatives par pair puis erreur ; arrêt de cohorte requis | Diffusion persistante garantie jusqu'à convergence |
| Redémarrage isolé | Garde `(epoch,id)` et marqueur de conteneur le refusent si stockage conservé | Restauration des anciennes structures |

```bash
./scripts/run-local.sh token
curl -i -X POST 'http://localhost:8181/api/cohort/start?mode=token'
for port in 8200 8201 8202; do curl -sS "http://localhost:$port/api/tokens"; done
mvn -pl philosopher-service -am -Dtest='AdmissionTest,TokenStoreTest,ProtocolFaultTest,HttpCohortTest' -Dsurefire.failIfNoSpecifiedTests=false test
./scripts/stop-local.sh
```

Sur le dashboard : demandes horodatées, `entered`, possessions et versions ; les jetons peuvent rester chez le dernier mangeur après DONE. Tests et preuves : chapitre 23. Avantages : autorité répartie sans service fourchette, gestion explicite de l'incertitude et des copies. Limites : tous les accords, polling, un repas, mémoire volatile. Différence avec locked : on remplace l'autorité mémoire unique par des décisions coordonnées entre JVM.

Questions : « Puis-je recréer un jeton sur timeout ? » Non. « Une époque suffit-elle si l'ancien processus vit encore ? » Non ; la réinitialisation impose son extinction. « Est-ce du consensus ? » L'admission d'une section critique n'est pas une implémentation générale d'un consensus durable sur la récupération.

<a id="ch14"></a>
## 14. Scénario 6 — ZooKeeper (`zookeeper`)

### 14.1. Pourquoi une infrastructure de coordination ?

Écrire soi-même les règles de messages, de répétition et d'état est instructif mais délicat. ZooKeeper fournit un service de petites métadonnées coordonnées ; Curator propose une recette de mutex. On conserve les philosophes indépendants, on change l'autorité qui organise leurs droits. Le protocole HTTP token n'appelle pas secrètement ZooKeeper : ce sont deux modes séparés.

Un **znode** est un nœud d'un arbre de métadonnées. Persistant, il survit à la fin d'un client ; éphémère, il est lié à une session ; séquentiel, son nom reçoit un suffixe ordonné. La recette `InterProcessMutex` utilise des candidats éphémères séquentiels, examine l'ordre et attend normalement la disparition du prédécesseur. Un **watcher** notifie un changement : il faut relire et revalider, pas en déduire aveuglément « je suis propriétaire ». Curator encapsule ces opérations ; notre classe ne crée pas elle-même une liste de znodes ou un watcher de verrou explicite.

Une session survit à certaines déconnexions brèves ; son expiration constatée par ZooKeeper fait disparaître ses nœuds éphémères. Un ensemble ZooKeeper réplique les décisions avec quorum ; le laboratoire ne déploie qu'un serveur, donc pas de tolérance à sa perte par majorité de serveurs.

### 14.2. Fonctionnement exact de ZooKeeperDining

Le constructeur crée le client avec session demandée 6000 ms, connexion 3000 ms, politique `ExponentialBackoffRetry(100,3)`, puis l'écouteur de connexion. CONNECTED/RECONNECTED mettent `valid=true`. Un autre état met false et interrompt `holder` si présent. Le client démarre ; les chemins sont préfixés `/dining/<epoch>`.

```text
eat(action), synchronisée localement :
  attendre connexion au plus 4 s, sinon erreur
  créer mutex a sur /dining/epoch/fork-0 et b sur fork-1
  holder = thread actuel
  essayer :
    acquérir a avec délai 5 s ; sinon erreur
    acquérir b avec délai 5 s ; sinon erreur
    si session non valide : erreur
    action.run()                             // addWait puis meal
    si session non valide : erreur
  finally imbriqué :
    si b acquis : tenter release b
    même si erreur : si a acquis, tenter release a
    holder = null
```

```mermaid
sequenceDiagram
  participant P as Philosophe
  participant C as ZooKeeperDining / Curator
  participant Z as ZooKeeper 2181
  P->>C: eat(action)
  C->>Z: connexion/session, candidat fork-0
  Z-->>C: acquisition selon ordre des candidats
  C->>Z: candidat fork-1
  Z-->>C: acquisition
  C->>P: action.run : EATING, attente, DONE
  C->>Z: libérer fork-1 puis fork-0
  opt suspension ou perte de session
    Z-->>C: état de connexion incertain/perdu
    C->>P: interruption du thread holder
  end
```

Tous acquièrent 0 puis 1 : un cycle exigerait une suite de rangs strictement croissants revenant à son point de départ, impossible. Comme les deux chemins sont communs, un seul repas est possible ici aussi. Le `synchronized` de `eat` protège la réutilisation locale de la classe ; **l'exclusion entre processus vient des mutex ZooKeeper**, pas de ce mot-clé.

### 14.3. Session perdue et limites

L'interruption arrête la simulation si elle est dans `Thread.sleep`, puis le nettoyage rend ce qui peut être rendu. Une reconnexion n'autorise pas à reprendre un ancien repas arbitrairement : une prochaine invocation doit réacquérir. Les exceptions de libération peuvent remonter.

Une JVM peut être suspendue très longtemps. ZooKeeper peut expirer sa session pendant cette pause et donner le verrou à quelqu'un d'autre. Un ancien effet externe non interrompable pourrait encore s'exécuter au réveil. Un **fencing** serait une génération vérifiée par la ressource externe, qui rejette un détenteur périmé. Il n'est pas implémenté ici. Ne pas confondre la version locale d'un jeton HTTP et un mécanisme de fencing effectivement contrôlé par une base externe.

### 14.4. Lancement, écran et tests

Sur ports libres, pour utiliser le script local avec un ZooKeeper conteneurisé seul :

```bash
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
docker compose up -d zookeeper
./scripts/run-local.sh zookeeper
curl -i -X POST 'http://localhost:8181/api/cohort/start?mode=zookeeper'
curl -sS http://localhost:8181/api/dashboard | python3 -m json.tool
mvn -pl philosopher-service -am -Dtest=ZooKeeperDiningTest -Dsurefire.failIfNoSpecifiedTests=false test
./scripts/stop-local.sh
docker compose stop zookeeper
```

La variable EPOCH satisfait l'interpolation Compose ; le script local crée sa propre époque commune pour ses JVM, ce qui convient car le serveur ZooKeeper ne fixe pas l'époque applicative. Conserver les variables Compose pour viser le bon projet. Pour le laboratoire entièrement conteneurisé, utiliser `MODE=zookeeper` avec nouvelle cohorte, comme au chapitre 21.

L'écran montre mode zookeeper, repas et attentes. Les maps de jetons HTTP existent encore dans les objets, mais **elles ne décrivent pas la propriété des mutex ZooKeeper** et ne sont pas l'autorité du repas de ce mode. Inspecter les chemins avec `docker compose exec zookeeper zkCli.sh -server localhost:2181`, puis `ls /dining` et `ls /dining/<epoch>/fork-0` en remplaçant l'époque observée.

`ZooKeeperDiningTest` vérifie huit actions concurrentes via deux clients, la suspension après arrêt du serveur et l'expiration réelle de session injectée par `KillSession`, avec abandon puis nouvelle acquisition. Ce n'est ni une preuve de fencing ni une campagne de perte de quorum multi-serveurs.

Avantages : recette maintenue, ordre de candidats et traitement des sessions. Limites : infrastructure supplémentaire, délais et perte de session, configuration mono-serveur, effets externes hors garantie. Différence avec token : une infrastructure de coordination externe remplace admission HTTP et mobilité des jetons. Question : « Qui gère les watchers ? » Curator pour sa recette ; notre code écoute aussi les états de connexion.

### 14.5. Grand tableau comparatif des six scénarios

| Critère | Gâtés | Naïf | Sans verrou | Avec verrou | Jetons HTTP | ZooKeeper |
|---|---|---|---|---|---|---|
| Mode | spoiled | naive | unsafe | locked | token | zookeeper |
| Problème étudié | cycle autonome | attente circulaire | course test/écriture | atomicité locale | droits entre processus | coordination par outil |
| Ressources du repas | aucune partagée | Fi puis Fi+1 | paire Fi/Fi+1 | même paire | toujours F0,F1 | chemins fork-0,fork-1 |
| Autorité | aucune | superviseur | superviseur incorrect | superviseur unique | tous les pairs + détenteurs | ZooKeeper/Curator |
| Atomicité clé | sans objet | une prise seulement | absente | moniteur Java | transitions locales + protocole | recette distribuée |
| Sûreté d'une fourchette | non applicable | individuelle sous hypothèses | violée volontairement | locale sous discipline | conditionnelle au modèle de cohorte | droit de lock, limites de session/effets |
| Cycle classique | pas de ressources | possible | autre défaut principal | pas de possession partielle | collecte sérialisée | ordre 0 puis 1 |
| Équité | pas d'arbitrage | non garantie | non défendable | pas FIFO garanti | ordre Lamport conditionnel, budget 30 s | ordre des candidats, conditions de session et délais |
| Repas simultanés N=3 | jusqu'à 3 | au plus 1 sans erreur | accords incompatibles possibles | au plus 1 | au plus 1 | au plus 1 |
| Repas simultanés N=5 | jusqu'à 5 | au plus 2 sans blocage | incorrect | jusqu'à 2 paires disjointes | au plus 1 | au plus 1 |
| État durable métier | non | non | non | non | non ; marqueurs seulement | session gérée par outil, pas repas durable |
| Panne de l'autorité | observation possible | superviseur bloque/échoue | déjà incorrect | superviseur bloque/échoue | un pair peut bloquer tous | serveur unique indisponible |
| Test phare | cycle de vie | cycle canonique | barrière de course | 300 demandes | HTTP + pertes/versions | session perdue |
| Usage pédagogique | base d'observation | contre-exemple de vivacité | contre-exemple de sûreté | solution mono-JVM | raisonnement réparti | comparaison avec recette |

Les plafonds de repas pour les paires voisines supposent les identités valides, un seul usage par id et l'absence de mélange des modes. Ils ne sont pas des mesures de débit. Les avantages théoriques ne remplacent pas les résultats réels, analysés au chapitre 23.

<a id="ch15"></a>
## 15. Cours approfondi de concurrence et de systèmes distribués

### 15.1. Une méthode de raisonnement

Pour chaque mécanisme, chercher : la ressource, les acteurs qui partagent son état, l'opération composée, l'invariant et les hypothèses de panne. Le schéma suivant donne la séparation essentielle du projet :

```mermaid
flowchart LR
  T1[Thread HTTP] --> H[Heap JVM A]
  T2[Thread métier] --> H
  H <-->|messages, aucune référence commune| B[Heap JVM B]
  H --> L[Verrou local : invariant mémoire]
  B --> D[Protocole : invariant entre processus]
```

Les petits schémas textuels de chaque notion représentent un mécanisme précis ; ils complètent les diagrammes Mermaid des scénarios. « Théorie complémentaire » signifie que le concept aide à raisonner mais que nous ne revendiquons pas une implémentation de sa primitive dans le projet.

### 15.2. Processus, threads, mémoire et temps d'exécution

**Processus.** Intuition : une maison avec ses pièces, séparée des autres maisons. Rigoureusement, c'est une exécution avec un espace d'adressage et des ressources gérées par l'OS. Schéma : `JVM P0 [objets] | réseau | JVM P1 [autres objets]`. Dans le projet, deux `java -jar` ne partagent pas `owned`. Une bibliothèque commune partage une définition de type à la compilation, pas les instances. Limite : des processus pourraient utiliser de la mémoire partagée explicite, mais notre code ne le fait pas. Question : « Pourquoi copier un DTO plutôt que passer une référence ? » La référence n'a pas le même sens dans l'espace mémoire distant.

**Thread.** Intuition : plusieurs personnes travaillent dans une même maison. Rigoureusement, un flot d'exécution possède notamment pile et état d'exécution, tout en partageant le heap du processus. Schéma : `Tomcat T1 → Admission ← worker repas`. Dans notre philosophe, un handler peut avancer Lamport pendant que le worker dort. Les piles ne rendent pas privés les objets référencés depuis ces piles. Question : « Pourquoi synchroniser l'horloge avec un seul philosophe ? » Parce qu'un philosophe-processus contient plusieurs threads.

**Mémoire partagée.** Intuition : un tableau blanc visible par plusieurs personnes. Rigoureusement, plusieurs flots peuvent lire/écrire des emplacements communs, avec des règles de visibilité et d'ordre. Schéma : `T0 lit owner[1] ← tableau → T1 écrit owner[1]`. Le tableau du superviseur et les maps du magasin sont partagés localement. `final int[] owner` fixe la référence, pas le contenu du tableau. La mémoire partagée entre JVM est absente ici. Question : « Une Map concurrente suffit-elle pour deux clés ? » Pas si l'invariant exige leur modification indivisible.

**Concurrence.** Intuition : deux tâches ont commencé avant que l'une soit finie. Rigoureusement, leurs périodes d'activité se recouvrent et plusieurs entrelacements d'opérations sont possibles. Schéma sur un cœur : `T0 lecture → T1 lecture → T0 écriture → T1 écriture`. C'est assez pour la course unsafe. Limite : observer une exécution sans course ne valide pas les autres entrelacements. Question : « Faut-il deux cœurs ? » Non.

**Parallélisme.** Intuition : deux tâches s'exécutent au même instant. Rigoureusement, des unités de calcul distinctes effectuent simultanément des instructions. Schéma : `cœur A : partition0 || cœur B : partition1`. Le pool du Master soumet plusieurs appels HTTP ; des Workers distincts peuvent calculer en parallèle. Cela ne garantit pas une accélération si le coût réseau domine ou si l'hôte manque de cœurs. Question : « Un pool de 16 threads donne-t-il 16 fois plus de CPU ? » Non.

**Asynchronisme.** Intuition : envoyer une lettre puis poursuivre avant qu'elle soit lue. Rigoureusement, la poursuite de l'émetteur n'exige pas l'achèvement immédiat du traitement cible. Schéma : `send Event → suite du cycle ... → consume Event`. `KafkaTemplate.send` fournit un futur ; le navigateur utilise `fetch` avec `await` dans une fonction async ; le thread métier HTTP attend en revanche sa réponse. Limite : un envoi dit asynchrone peut bloquer sur un buffer ou des métadonnées ; il ne signifie pas zéro attente ni livraison garantie. Question : « Qui attend quoi ? » Toujours préciser le thread et la frontière.

### 15.3. Atomicité et protection locale

**Atomicité.** Intuition : tout se passe d'un seul bloc pour les observateurs autorisés. Rigoureusement ici, aucune opération concurrente respectant le même verrou ne voit ou ne modifie un état intermédiaire de la réservation. Schéma : `[test F0,F1 + affectation F0,F1]`. `pairLocked` construit cette atomicité ; `pairUnsafe` la viole. Elle ne rend pas le repas et toutes les publications atomiques. Question : « Une requête HTTP unique est-elle atomique ? » Non ; elle peut contenir de nombreuses instructions entrelacées.

**Section critique.** Intuition : un passage étroit où l'on entre chacun son tour. Rigoureusement, région manipulant un invariant d'état partagé qui exige une discipline de synchronisation. Schéma : `entrée verrou → vérifier/réserver → sortie`. Le test **et** les affectations sont dedans ; dormir pendant le repas n'y est pas nécessaire. Mal définir sa frontière laisse un check-then-act non protégé. Question : « Quelle ligne déplacerait le test hors de la protection ? » Enlever `synchronized` de la méthode ou faire le test avant de l'acquérir.

**Race condition / condition de course.** Intuition : deux vendeurs vendent la même dernière place. Rigoureusement, le résultat métier dépend d'un entrelacement sans coordination qui viole l'invariant souhaité. Schéma : `libre lu par A et B → accord A et B`. `pairUnsafe` en donne un contre-exemple déterministe. Une **data race** au sens Java concerne plus précisément des accès conflictuels non ordonnés par happens-before ; les notions sont proches mais une course métier peut aussi exister entre opérations chacune protégée individuellement. Exemple : disponibilité HTTP puis réservation. Question : « Pourquoi la dernière photo ne suffit-elle pas ? » Les accords antérieurs ont déjà pu autoriser deux usages.

**Exclusion mutuelle.** Intuition : un seul utilisateur pour un droit exclusif. Rigoureusement : pour chaque fourchette f, `nombreUtilisateursSimultanés(f) ≤ 1` dans le modèle valide. Schéma : `A entre → B attend → A sort → B entre`. Localement, moniteur Java ; entre philosophes, admission et possession ou mutex ZooKeeper. L'exclusion n'impose pas qu'un seul thread existe dans toute l'application. Question : « Deux repas peuvent-ils être corrects ? » Oui en spoiled, ou avec deux paires disjointes dans le locked à N suffisant.

**Verrou.** Intuition : une clé d'accès à une section. Rigoureusement, primitive d'acquisition/libération dont la possession discipline des accès ; le contrat indique portée, réentrance et visibilité. Schéma : `lock(objetA) protège étatA`, sans lien automatique avec `objetB`. `synchronized` utilise le moniteur de Forks/Admission/TokenStore. ZooKeeper fournit un autre type de verrou, via réseau. Limite : un accès qui ignore le verrou n'est pas protégé par les autres. Question : « Pourquoi unsafe peut-il casser locked ? » Il écrit sans acquérir le même moniteur.

**Sémaphore.** Intuition : un parking avec k tickets. Rigoureusement, compteur de permis acquis et rendus, permettant jusqu'à k accès selon la discipline choisie. Schéma : `k=2 → deux entrées autorisées, troisième en attente`. **Théorie complémentaire : aucun `Semaphore` Java ne protège nos fourchettes.** Un sémaphore binaire peut servir à l'exclusion, mais ne rend pas automatiquement atomique la prise de deux ressources. Alternatives : serveur limitant les clients simultanés. Question : « Pourquoi pas deux sémaphores pris dans n'importe quel ordre ? » On pourrait recréer le cycle de possession/attente.

**Moniteur.** Deux sens à séparer. En concurrence, un objet associe état partagé, exclusion et éventuellement attente conditionnelle ; en Java, `synchronized` acquiert le moniteur de l'objet. Schéma : `Forks {owner + verrou intrinsèque}`. Le **monitor-service**, lui, est une application d'observation et ne verrouille pas le dîner. Notre code utilise les moniteurs intrinsèques sans appeler `wait/notify`. Question piège : « Le monitor-service empêche-t-il deux accès ? » Non.

### 15.4. Blocages et propriétés attendues

**Interblocage / deadlock.** Intuition : chacun attend quelqu'un qui attend lui-même. Rigoureusement, un ensemble d'activités ne peut progresser en raison de dépendances de ressources qu'elles se refusent en les gardant. Schéma : `P0→P1→P2→P0`. Le naïf peut produire cette situation ; le script la force. Un système peut aussi être immobile faute d'un pair, sans cycle de ressources. Question : « Trois HUNGRY prouvent-ils un deadlock ? » Non.

**Conditions de Coffman.** Exclusion mutuelle, possession avec attente, absence de préemption, attente circulaire sont les quatre conditions nécessaires du modèle classique de deadlock de ressources. Schéma : `exclusif + garde/attend + pas de retrait forcé + cycle`. Dans le naïf, les quatre peuvent coexister. La réservation de paire casse la possession partielle lors d'un refus ; l'ordre croissant ZooKeeper casse le cycle ; l'admission token évite les collectes concurrentes. Supprimer l'exclusion pourrait éviter le cycle mais violer la sûreté, donc ce serait un mauvais correctif. Question : « La présence de ces conditions sur toute une application prouve-t-elle déjà un deadlock concret ? » Il faut encore montrer l'état d'attente concerné.

**Famine / starvation.** Intuition : une personne attend toujours pendant que les autres passent. Rigoureusement, une demande admissible ne progresse jamais alors que d'autres continuent, sous le modèle temporel choisi. Schéma : `A attend ; B mange ; C mange ; B mange ; ...`. `pairLocked` n'a pas de file équitable ; l'ordre Lamport réduit les dépassements dans le modèle abstrait. Les 30 s limitent la revendication opérationnelle. Question : « Pas de deadlock implique pas de famine ? » Non.

**Équité.** Intuition : ne pas continuellement contourner le même demandeur. Rigoureusement, il faut nommer la propriété : ordre FIFO, attente bornée en dépassements, équité faible (activité continuellement possible finit par être exécutée) ou forte (possible infiniment souvent, exécutée). Schéma : `q0<q1<q2 → admission dans un ordre compatible`. Ici, la priorité `(Lamport,id)` et des demandes non annulées fondent un argument conditionnel, pas une égalité parfaite des compteurs de repas. Question : « Un id faible gagne-t-il toujours ? » Seulement en égalité de timestamp ; la réception avance les futures demandes.

**Livelock.** Intuition : tout le monde bouge et cède sans jamais aboutir. Rigoureusement, les états changent indéfiniment sans atteindre la progression métier recherchée. Schéma : `A prend/cède || B prend/cède → répétition`. C'est une théorie complémentaire utile pour analyser des retries agressifs ou des stratégies symétriques de retrait. Aucun test ne prétend avoir établi une absence générale de livelock. Le polling produit du trafic ; ce trafic n'est pas en lui-même un repas. Question : « Des logs très actifs prouvent-ils la vivacité ? » Non.

**Sûreté / safety.** Intuition : rien d'interdit ne se produit. Rigoureusement, une violation possède un préfixe fini qui la montre, par exemple deux usages simultanés du même droit. Schéma : `trace → deux accords incompatibles → contre-exemple`. Tests unsafe et token visent des propriétés de sûreté différentes. L'arrêt sur incertitude peut préserver la sûreté tout en bloquant la progression. Question : « Un système qui ne fait rien est-il sûr ? » Il peut l'être pour l'exclusion, mais être inutile faute de vivacité.

**Vivacité / liveness.** Intuition : quelque chose de souhaité finit par arriver. Rigoureusement, une demande finit par progresser sous des hypothèses d'exécution, de communication et de libération. Schéma : `HUNGRY → ... → EATING`. Le test de cohorte exige deux repas par philosophe dans une fenêtre bornée ; cela observe une progression dans cette expérience. Il ne valide pas toutes les futures traces. Question : « Pourquoi énoncer les hypothèses ? » Un processus crashé qui ne revient jamais peut rendre la progression impossible dans un protocole exigeant son accord.

### 15.5. Lamport, causalité et ordres

**Horloge logique de Lamport.** Une horloge physique répond à « quelle heure ? » ; un compteur logique permet « cet événement doit être après ce message ». Au départ L=0. Événement local/envoi horodaté : `L←L+1`. Réception de timestamp r : `L←max(L,r)+1`. Schéma : `envoi t=8 → réception locale L=3 devient 9`. Le max empêche la réception de rester avant l'envoi ; le +1 rend l'ordre strict. Si L=20 et r=8, L devient 21, sans reculer. Les valeurs sont des rangs logiques, pas des durées.

Dans `LamportClock`, `tick`, `receive`, `value` sont synchronisées ; `Math.incrementExact` signale un débordement plutôt que de revenir silencieusement à un compteur négatif. Le protocole utilise l'horloge pour événements, demandes, réponses, mouvements et ACK horodatés. Les GET d'observation n'incrémentent pas Lamport ; HTTP ne devient pas automatiquement un message logique parce qu'il existe sur le réseau. Question : « Pourquoi un compteur partagé entre threads d'une instance ? » Ils produisent tous des événements du même participant logique.

**Relation happened-before.** On écrit `a → b` si a précède b dans l'ordre local modélisé, si a est l'envoi du message reçu en b, ou par transitivité. C'est l'ordre causal du modèle de Lamport ; il ne faut pas le confondre sans précaution avec tous les détails de la relation happens-before du modèle mémoire Java. Schéma : `a(P0) → envoi → réception(P1) → b(P1)`. La propriété est `a→b ⇒ L(a)<L(b)`. La réciproque est fausse. Deux événements indépendants de compteurs 2 et 9 peuvent être concurrents. Question : « Que manque-t-il aux compteurs pour savoir la causalité exacte ? » Les dépendances ou une structure plus riche, par exemple des horloges vectorielles.

**Ordre causal.** Intuition : un effet ne précède pas sa cause. Rigoureusement, il respecte les dépendances envoi/réception et transitives. Schéma : `REQUEST → accord → entrée`. Notre priorité doit rester compatible avec ces dépendances, mais le journal du moniteur ne contient pas tous les événements de réseau nécessaires pour reconstruire le graphe causal. Trier ne retrouve pas les messages absents. Question : « physicalTime permet-il de réparer cela ? » Non, des horloges physiques désynchronisées ne reconstruisent pas les dépendances manquantes.

**Ordre partiel et ordre total.** Un ordre partiel peut laisser a et b incomparables ; l'ordre causal le fait pour des événements concurrents. Un ordre total compare toute paire distincte. Schéma : `a || b` devient conventionnellement `a<b` ou `b<a` par départage. `Request.compareTo` compare timestamp puis id, ce qui départage les demandes des identités uniques. La séquence identifie la tentative mais ne départage pas deux demandes concurrentes du même id : elles sont interdites. `EventJournal.events` ajoute eventId à son tri d'affichage. Question : « Un ordre total prouve-t-il que son premier élément a eu lieu physiquement avant ? » Non.

Exercice : P0 à 4 envoie après tick=5 ; P1 à 8 reçoit et passe à 9, répond après tick=10 ; P0 reçoit à `max(5,10)+1=11`. Un événement indépendant P2 à 7 n'est pas nécessairement entre les deux causalement. Ces valeurs sont un calcul pédagogique.

### 15.6. Coordination et consensus

**Coordination distribuée.** Intuition : se mettre d'accord sur qui peut faire quoi entre mémoires séparées. Rigoureusement, maintenir des invariants interprocessus à partir de messages sous un modèle de panne. Schéma : `état local A + messages + état local B → droit cohérent`. Admission, jetons et mutex ZooKeeper sont des mécanismes de coordination. Limite : DNS et discovery localisent mais ne décident pas la propriété d'une ressource. Question : « Pourquoi Kubernetes ne résout-il pas l'allocation des fourchettes ? » Il gère les processus, pas cet invariant métier.

**Consensus.** Intuition : plusieurs participants doivent retenir une même décision parmi des propositions. Rigoureusement, le problème comporte notamment accord, validité et terminaison selon le modèle de panne. Schéma : `propositions A,B,C → valeur décidée commune`. **Théorie complémentaire au protocole applicatif** : notre admission ne fournit pas un journal de décisions durable répliqué ni une récupération consensuelle des jetons. ZooKeeper s'appuie sur son propre mécanisme d'ordonnancement/réplication pour les métadonnées ; l'application utilise une recette au-dessus. Exclusion mutuelle et consensus sont liés dans certains modèles et constructions, mais ne sont pas la même spécification. Question : « Une seule personne mange à la fois, donc vous avez implémenté Raft ? » Non.

### 15.7. Messages incertains et pannes

**Timeout.** Intuition : arrêter d'attendre, pas lire dans l'esprit du serveur. Rigoureusement, un seuil local au-delà duquel une tentative est abandonnée ou signalée. Schéma : `POST → [réponse non vue avant seuil] → résultat inconnu`. PeerHttp a deux seuils de transport ; TokenProtocol un budget métier 30 s vérifié entre appels ; WorkerTransport d'autres délais. Un délai métier peut être dépassé pendant un appel bloquant avant constat. Question : « Que prouve un timeout ? » Seulement que le client n'a pas obtenu à temps le résultat attendu.

**Retransmission.** Intuition : renvoyer la même lettre avec la même référence. Rigoureusement, nouvelle tentative de la même opération logique, souvent après délai/erreur. Schéma : `q(seq=1,t=3) → q(seq=1,t=3)`. Le protocole garde Request et Transfer stables ; une nouvelle enveloppe peut avoir une horloge différente. Sans espacement, les retries amplifient la surcharge ; 25 ms est un polling simple, sans backoff adaptatif de ces demandes HTTP. Question : « Pourquoi ne pas refaire begin ? » Cela créerait une nouvelle priorité et brouillerait les opérations incertaines.

**Idempotence.** Intuition : appuyer deux fois ne fait pas deux effets. Rigoureusement pour une transformation d'état f, `f(f(s))=f(s)` pour la même opération identifiée et le domaine considéré. Schéma : `receive(t) + receive(t) → un droit`. TokenStore ignore une version déjà connue ; le collecteur accepte au plus une fois un taskId ; EventJournal déduplique dans sa fenêtre. Les réponses et compteurs auxiliaires peuvent changer (nouvel ACK horodaté, compteur duplicates), tandis que l'effet métier visé reste unique. Question : « Le POST est-il automatiquement idempotent ? » Non : le contrat doit l'organiser.

**Déduplication.** Intuition : reconnaître une copie déjà traitée. Rigoureusement, associer une identité/version à un effet et conserver assez d'information pour refuser une répétition. Schéma : `clé → registre des vues → accepter/ignorer`. Trois portées : maximum de version jeton, résultats d'une requête, historique borné du moniteur. Une map volatile ne se souvient plus après crash. Question : « Pourquoi un identifiant unique sans mémoire ne suffit-il pas ? » Le destinataire ne saurait pas s'il l'a déjà appliqué.

**Panne partielle.** Intuition : une pièce est en panne tandis que les autres restent allumées. Rigoureusement, certains composants ou liaisons échouent sans arrêt global instantané. Schéma : `P0 OK ↔ P1 OK ; P2 absent`. Dans token, un pair absent peut empêcher tous les accords ; dans les graphes, un autre Worker peut refaire une tâche. Question : « Pourquoi ces deux réactions différentes ? » Le calcul est réexécutable sans droit exclusif ; la possession ne l'est pas.

**Partition réseau.** Intuition : deux groupes ne peuvent plus se parler. Rigoureusement, certaines communications sont durablement impossibles, tandis que des processus peuvent continuer à agir localement. Schéma : `{P0,P1} || coupure || {P2}`. L'application token ne crée pas de droits supplémentaires côté accessible. Un membre lent et un membre isolé sont difficiles à distinguer depuis un timeout. Question : « Peut-on choisir un propriétaire dans chaque groupe ? » Cela risquerait deux utilisateurs de la même ressource.

**Résilience.** Intuition : réagir de façon contrôlée à un problème. Rigoureusement, absorber ou signaler des perturbations tout en maintenant des propriétés précisées et en rétablissant éventuellement le service. Schéma : `erreur → retry sûr / indication unavailable / arrêt de cohorte`. Le projet possède ces réactions ciblées ; il n'utilise pas Resilience4j malgré sa mention bibliographique dans le sujet. Question : « Résilient veut-il dire toujours disponible ? » Non ; un arrêt explicite peut être le comportement cohérent.

**Tolérance aux pannes.** Intuition : continuer correctement malgré une classe définie de pannes. Rigoureusement, respecter une spécification malgré jusqu'à certaines défaillances sous des hypothèses données. Schéma : `Worker A absent → tâche chez B → résultat complet`. Les graphes tolèrent certaines indisponibilités Worker par retries ; l'état du Master et les jetons perdus ne bénéficient pas de reprise durable. Kafka et ZooKeeper mono-serveur n'offrent pas de haute disponibilité par réplication multi-nœuds ici. Question : « À combien de crashs le dîner résiste-t-il ? » Il faut distinguer sûreté conservée, repas encore possibles et reprise, sans annoncer un chiffre générique.

**CAP, contexte approprié.** CAP traite la possibilité d'offrir simultanément cohérence au sens fort (linéarisabilité) et disponibilité de toutes les opérations de nœuds non défaillants lorsque des partitions surviennent, dans son modèle de stockage distribué. Schéma : `partition → maintenir décision unique ou répondre partout avec risques`. C'est une connaissance complémentaire : notre protocole n'est pas présenté comme un magasin CAP certifié. Son refus de réinventer des droits illustre un arbitrage analogue en faveur de la cohérence de l'exclusivité. « Choisir deux lettres sur trois » est une simplification trompeuse : les partitions ne sont pas un bouton que l'on désactive. Question : « Un timeout choisi à une seconde permet-il d'échapper au problème ? » Non.

<a id="ch16"></a>
## 16. HTTP, REST, JSON et Kafka : deux usages du réseau

### 16.1. Une adresse, un port, une connexion

Le modèle client-serveur décrit des **rôles par échange** : P0 est client quand il demande un accord, serveur quand il reçoit celui de P1. Une IP identifie une interface réseau dans un contexte de routage ; le port sélectionne un service de transport sur la destination. DNS traduit un nom, par exemple `philosopher-1`, en une adresse joignable dans le réseau concerné. Dans Compose, Docker fournit ce DNS ; un navigateur de l'hôte ne résout pas nécessairement ce nom.

IP transporte les paquets entre réseaux ; TCP construit un flux d'octets ordonné, contrôle les pertes/retransmissions et les connexions. HTTP décrit la requête/réponse applicative au-dessus. TCP ordonne les octets **d'une connexion** : il ne fournit pas un ordre métier global de toutes les requêtes des philosophes. Ni TCP ni HTTP ne garantissent que l'application n'a pas exécuté un POST dont la réponse s'est perdue.

### 16.2. Méthodes, en-têtes et réponses

| Méthode | Usage usuel | Exemple / présence dans notre code |
|---|---|---|
| GET | Lire sans effet métier demandé | `/api/state`, `/api/tokens`, `/api/events` ; ne réserve pas. |
| POST | Soumettre une commande, créer ou calculer | Demandes, transferts, start, graphes. Toutes ces routes ne sont pas du REST pur. |
| PUT | Remplacer une ressource à une adresse choisie, opération conçue idempotente | Théorie : configuration complète ; pas de route PUT applicative ici. |
| PATCH | Modification partielle selon un contrat de patch | Théorie : changer une durée ; pas implémenté. |
| DELETE | Demander la suppression d'une ressource | Théorie : supprimer un calcul persisté ; pas implémenté. |

Un header est une métadonnée : `Content-Type: application/json` décrit le corps envoyé ; `Accept: application/json` exprime un format souhaité. Le statut décrit le traitement HTTP : 200 réponse normale, 202 accepté pour exécution sans attendre la boucle, 400 requête invalide, 409 conflit d'état, 503 Workers indisponibles, 500 défaut non converti. Une route inexistante donne 404 ; une connexion refusée n'est **aucun statut HTTP**, car le serveur n'a pas répondu.

REST est un style d'architecture à ressources et interface uniforme, pas le simple fait d'utiliser JSON. `/api/state` représente une ressource observable ; `/api/tokens/move` est une commande proche du RPC. Il est plus exact de parler d'API HTTP JSON à aspects REST que de certifier toutes les contraintes REST.

JSON est du texte d'objets, tableaux, chaînes, nombres, booléens et null. Les composants des records définissent les noms des propriétés. Jackson sérialise l'objet Java puis désérialise vers un **autre objet** ; les clés int d'une Map deviennent des chaînes de clés JSON. Une syntaxe valide ne garantit ni époque correcte, ni droit de propriété, ni identité authentifiée.

### 16.3. Synchrone et asynchrone : pourquoi garder les deux ?

Pour manger, le demandeur a besoin de savoir si les accords et droits sont acquis. HTTP exprime directement ces échanges requête/réponse et respecte le sujet. Pour observer, le consommateur peut traiter l'événement plus tard. Kafka découple cette ingestion : le philosophe n'attend pas l'affichage.

Cela ne veut pas dire qu'une messagerie serait incapable de porter une commande ; il faudrait alors corrélation, réponse, délais et nouveau protocole. Ce n'est pas celui du dépôt. Le gain de Kafka ici est l'étude d'un journal asynchrone et de sa consommation, avec un coût d'exploitation supplémentaire. Pour trois participants et un simple écran, HTTP local peut suffire, d'où les deux modes disponibles.

### 16.4. Kafka depuis l'intuition du journal

Imaginez un cahier où les producteurs ajoutent des lignes, tandis que plusieurs lecteurs gardent chacun leur marque-page. Un message n'est pas retiré du cahier parce qu'un lecteur le lit. Kafka conserve des journaux **partitionnés** avec rétention ; les consommateurs gardent une position.

| Notion | Fonctionnement et exemple réel |
|---|---|
| Broker | Serveur qui héberge les partitions ; un broker `apache/kafka:3.9.1` dans Compose. |
| Topic | Nom logique du flux : `philosopher-events`, utilisé littéralement par EventPublisher. |
| Partition | Journal ordonné distinct ; `KafkaEvents.eventTopic` en demande 3 avec réplication 1. |
| Producer | Chaque EventPublisher actif Kafka ; il envoie la valeur JSON comme String et la clé `String.valueOf(philosopherId)`. |
| Consumer | `KafkaEvents.receive(String payload)` dans monitor-service ; Jackson puis journal. |
| Consumer group | Groupe `monitor` par défaut, configurable par `app.consumer-group`. Les partitions se répartissent entre consommateurs du même groupe. |
| Offset | Position d'un record dans **sa** partition ; pas horloge globale de tous les événements. |
| Réplication | Plusieurs copies de partition sur plusieurs brokers peuvent améliorer la tolérance ; ici facteur 1, donc aucune redondance de broker. |
| Persistance/rétention | Les logs du broker restent selon sa rétention ; le volume Compose monte `/tmp/kraft-combined-logs`. La durée de rétention n'est pas explicitement personnalisée dans ce dépôt. |
| Métadonnées KRaft | Broker et controller configurés dans le même nœud ; quorum à un nœud, pas utilisation du serveur ZooKeeper. |

Une clé identique dirige normalement les événements du même philosophe vers une même partition pour une topologie donnée ; plusieurs ids peuvent partager une partition. Changer le nombre de partitions peut changer l'affectation. L'ordre entre partitions n'est pas défini par leurs offsets. Le tri Lamport du moniteur est une convention d'affichage supplémentaire.

### 16.5. Garanties de livraison : choisir la bonne frontière

« Au plus une fois » peut perdre sans répéter ; « au moins une fois » peut répéter ; « exactement une fois » doit préciser quel effet et quel périmètre transactionnel. Le projet ne configure pas une transaction qui englobe événement, mémoire locale du philosophe, broker et projection du moniteur.

`EventPublisher.publish` peut échouer immédiatement ou ultérieurement via le callback du futur. Il incrémente `failures`, mais n'écrit pas une outbox d'événements durable et ne retente pas indéfiniment au niveau métier. `max.block.ms=1000`, `delivery.timeout.ms=5000`, `request.timeout.ms=1500` bornent certains comportements du producer ; les détails des retries client dépendent aussi de ses valeurs par défaut. Ne pas annoncer une livraison sans perte de tous les événements.

Côté consumer : `enable-auto-commit=false`, `ack-mode=record`. Le conteneur Spring Kafka gère la validation des offsets après traitement des records. La mémoire EventJournal n'est pas transactionnelle avec cet offset. Après crash du moniteur, son historique peut disparaître alors que l'offset est déjà validé ; `auto-offset-reset=earliest` ne rembobine pas un groupe qui possède encore un offset valide. La relecture exige une nouvelle stratégie de groupe/reset, ou une projection durable. Rien de cela n'est automatisé par le code actuel.

### 16.6. Parcours réel d'un événement EATING

1. `Philosopher.meal` appelle `transition("EATING")` après acquisition.
2. Sous moniteur local, `state` change, la séquence avance et `clock.tick` fournit l'horloge ; `physicalTime` est lu uniquement pour l'affichage.
3. EventPublisher reçoit un record comme `{"eventId":"cours:0:3","philosopherId":0,"state":"EATING","clock":18,"physicalTime":1796724000000}`. **Exemple de forme**, pas trace capturée : la valeur 18 dépendrait de tous les messages précédents.
4. Kafka activé : ObjectMapper produit une chaîne ; `send("philosopher-events","0",payload)` place le message vers le broker.
5. Le broker ajoute le record à sa partition ; le consumer du moniteur reçoit selon ses offsets et son groupe.
6. `KafkaEvents.receive` désérialise Event ; `EventJournal.append` valide/déduplique, conserve et éventuellement évince une ancienne entrée.
7. Le navigateur demande `/api/dashboard`. Le contrôleur lit l'état courant du philosophe par HTTP et l'historique du journal. JavaScript remplit les cartes et les 120 derniers événements affichés.

Si Kafka tombe, le calcul d'autorisation n'utilise pas Kafka ; `monitorFailures` peut augmenter et l'historique manquer. Les cartes d'état peuvent encore s'actualiser par HTTP. Si le consumer tombe mais que le broker conserve les records, une consommation ultérieure est possible dans les limites de rétention/offsets ; cela ne reconstruit pas magiquement les anciennes entrées déjà validées puis perdues en mémoire.

### 16.7. Inspecter le vrai flux

Avec les variables EPOCH/MODE du bon projet Compose conservées :

```bash
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe --topic philosopher-events
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic philosopher-events --from-beginning --max-messages 10 --property print.key=true
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --describe --group monitor
```

Le consumer peut attendre le dixième record ; Ctrl+C arrête seulement cette lecture. Le **lag** est un écart de positions de lecture, pas un nombre de philosophes affamés. Le topic du listener est configurable par `app.event-topic`, mais celui du publisher est codé en dur : changer un seul côté déconnecterait production et consommation.

<a id="ch17"></a>
## 17. Graphes, degrés, BFS et performances

### 17.1. Master–Worker : répartir un problème divisible

Le calcul distribué utilise plusieurs processus pour une même opération globale. Le Master doit choisir des unités de travail assez grandes pour que leur calcul compense les transferts. Le **partitionnement** coupe la charge en tâches ; la **distribution** les envoie ; la **collecte** retrouve les réponses attendues ; l'**agrégation** forme le résultat final.

Ici, l'équilibrage est simple : sommets répartis en round-robin par leur position. Il équilibre le nombre de sommets, pas forcément le nombre d'arêtes ni le temps CPU. Un sommet de très grand degré peut rendre une partition beaucoup plus lourde. Les retries déplacent une tâche vers une autre URL en cas d'erreur, ils ne constituent pas un ordonnanceur dynamique évaluant en permanence la charge de chaque machine.

### 17.2. Exemple complet de degrés

Prenons V=[0,1,2,3], et les arcs : 0→1 deux fois, 1→1, 1→2, 2→0. Le sommet 3 est isolé. Ce graphe est précisément celui utilisé dans `GraphAlgorithmsTest`.

```mermaid
flowchart LR
  A((0)) -->|arc a| B((1))
  A -->|arc b distinct| B
  B --> B
  B --> C((2))
  C --> A
  D((3 isolé))
```

| Sommet | Entrant in | Sortant out | Total=in+out |
|---|---:|---:|---:|
| 0 | 1 | 2 | 3 |
| 1 | 3 | 2 | 5 |
| 2 | 1 | 1 | 2 |
| 3 | 0 | 0 | 0 |

Deux Workers reçoivent les propriétaires `{0,2}` et `{1,3}`. W1 a besoin des arcs 0→1 (deux occurrences), 1→2 et 2→0. W2 reçoit les deux 0→1, la boucle 1→1 et 1→2. L'arc de frontière est copié dans plusieurs messages, mais ses incidences sont calculées chez les propriétaires appropriés.

```mermaid
flowchart TB
  M[Master : V et E complets] --> W1["W1 possède 0,2\nproduit 0:(1,2,3), 2:(1,1,2)"]
  M --> W2["W2 possède 1,3\nproduit 1:(3,2,5), 3:(0,0,0)"]
  W1 --> R[Assemblage par sommet unique]
  W2 --> R
```

Pourquoi pas de double comptage ? W1 reçoit 0→1 et incrémente seulement la sortie de 0 ; W2 reçoit le même arc et incrémente seulement l'entrée de 1. Ce sont deux **incidences légitimes**, pas deux calculs du degré de 0. Le Master insère chaque sommet une fois et refuse les revendications doubles.

Formules : orienté, `d(v)=d⁻(v)+d⁺(v)` ; `Σ d⁻(v)=Σ d⁺(v)=|E|`. Non orienté, `Σ d(v)=2|E|`, boucle comptée deux fois. Une boucle orientée ajoute une entrée et une sortie. Les multiarêtes restent des occurrences distinctes ; les supprimer changerait ces valeurs.

### 17.3. BFS séquentiel : explorer par distance

L'accessibilité demande s'il existe un chemin de s à t dans G=(V,E). On autorise un chemin de longueur zéro : s est accessible depuis lui-même. BFS, **Breadth-First Search**, signifie parcours en largeur : d'abord les voisins à un arc, puis deux, etc.

La référence construit une liste d'adjacence, un ensemble `visited` et une file `ArrayDeque`. On marque un sommet **quand on l'enfile**, pour ne pas le placer plusieurs fois. On retire la tête, teste la cible et ajoute ses voisins non visités. File vide signifie que tous les sommets accessibles ont été développés sans trouver t.

```text
visited={s} ; queue=[s]
tant que queue non vide :
  u = retirer tête
  si u==t : vrai
  pour v dans adjacency[u] :
    si visited.add(v) est vrai : ajouter v en fin
faux
```

Avec listes d'adjacence, coût de référence `O(|V|+|E|)` et mémoire `O(|V|+|E|)` pour l'adjacence, plus `O(|V|)` pour visites/file. Les constantes et l'arrêt anticipé dépendent de la cible. Un cycle ne réintroduit pas un sommet déjà visité.

### 17.4. BFS distribué : une frontière par niveau

La frontière F₀={s}. Le Master distribue les sommets de cette frontière ; les Workers retournent leurs voisins. Il calcule `F_(k+1) = (union des voisins de F_k) \ visited`, puis `visited ← visited ∪ F_(k+1)`. Une barrière attend le niveau complet avant de poursuivre.

| Recherche 0→2 dans l'exemple | Frontière | Voisins retournés | Après retrait de visited |
|---|---|---|---|
| niveau 0 | {0} | {1}, malgré deux arcs | {1} |
| niveau 1 | {1} | {1,2} | {2}, cible trouvée |

Pour 0→3 : niveau suivant depuis 2 donne {0}, déjà visité ; nouvelle frontière vide, résultat false. L'absence de réponse d'un Worker n'est **jamais** interprétée comme « aucun voisin » ; après tentatives épuisées, on renvoie 503.

```mermaid
flowchart LR
  F[Frontière du niveau k] --> W[Partitions et Workers]
  W --> U[Union des voisins]
  U --> V[Retirer les visités]
  V --> T{Cible trouvée ?}
  T -->|oui| O[Vrai]
  T -->|non, frontière vide| N[Faux]
  T -->|non, reste des sommets| F
```

Le BFS distribué actuel ne possède pas un stockage d'adjacence permanent réparti : le Master reconstruit les tâches à partir du graphe complet. Il peut relire les listes de sommets/arêtes à plusieurs niveaux et par partition. Il ne faut donc pas lui attribuer automatiquement le coût optimal `O(V+E)` du BFS séquentiel sur listes d'adjacence.

### 17.5. Doublons, résultats tardifs et tâches pures

Une tâche porte un ID dérivé d'un UUID de calcul, de la partition et, pour BFS, du niveau. Le collecteur est borné au calcul/niveau, accepte une seule fois les IDs attendus. La tâche est pure : le Worker ne modifie pas un compteur global de degrés. Refaire la tâche chez un autre Worker est donc sûr ; après cache évincé, le recalcul reste correct. Réutiliser un ID récent avec charge différente est rejeté.

Le Master sépare l'attribution logique des sommets de la machine exécutante : une tâche de partition peut être retentée ailleurs. Une réponse arrivée après timeout ne dispose pas d'une voie autonome pour s'ajouter plus tard à l'agrégation. Si le Master meurt, ce registre disparaît ; il n'existe pas de reprise d'un job persistant.

### 17.6. Lire des performances sans se tromper de dénominateur

Soit `Tseq` le temps séquentiel de la même tâche et `Tp` le temps parallèle avec p Workers. Le **speedup** est `S(p)=Tseq/Tp` ; l'**efficacité** `E(p)=S(p)/p`. Exemple pédagogique : Tseq=100 ms, T2=60 ms donne S=1,667 et E=0,833. Si T2=150 ms, S=0,667 : la distribution ralentit.

Le script fournit **deux comparaisons** : `speedup_vs_one_worker = Tdistribué(1)/Tdistribué(p)` compare deux configurations distribuées ; `speedup_vs_java_sequential = sequential_java_ms/distributed_ms` compare la référence locale Java à la distribution. Accélérer de 1 à 2 Workers ne signifie pas battre la référence locale. La référence Python vérifie les valeurs mais ne sert pas de référence équitable de vitesse Java.

Loi d'Amdahl, modèle simplifié : `S(p) ≤ 1/[f+(1−f)/p]`, f étant la fraction séquentielle du travail initial. Si f=0,2, même des Workers infinis limitent ce modèle à 5. Ici s'ajoutent validation, partitionnement, sérialisation, transferts, agrégation et barrières ; les frais peuvent augmenter avec p. La loi aide à raisonner, elle n'est pas un ajustement mesuré de notre courbe.

Résultats **archivés réellement obtenus**, moyenne du temps distribué serveur en ms, trois répétitions, un échauffement exclu par configuration :

| Sommets / arcs | Opération | 1 Worker | 2 Workers | S distribué 1→2 |
|---|---|---:|---:|---:|
| 100 / 400 | degrés | 6,892 | 5,533 | 1,246 |
| 100 / 400 | accessibilité | 19,899 | 20,664 | 0,963 |
| 1000 / 4000 | degrés | 12,818 | 12,437 | 1,031 |
| 1000 / 4000 | accessibilité | 17,661 | 20,358 | 0,868 |
| 10000 / 40000 | degrés | 51,891 | 35,374 | 1,467 |
| 10000 / 40000 | accessibilité | 16,051 | 23,188 | 0,692 |

[CSV brut](docs/evidence/benchmark-graph.csv), [métadonnées](docs/evidence/benchmark-graph.metadata.json). Les références Java locales sont beaucoup plus courtes dans ces mesures. Par exemple la première ligne brute degrés 100 sommets indique 0,179035 ms séquentiel et 7,396066 ms distribué, soit environ 0,0242 de speedup par rapport au séquentiel. Le deuxième Worker aide certains degrés, mais ne transforme pas ce petit calcul en victoire contre l'appel local.

Limites : une machine, graphes générés par graine `20261208+n`, 4n arcs, trois répétitions, durées JVM/JIT variables, boucles token actives pendant cette première matrice. Pas d'intervalle de confiance, pas de campagne multi-machines et pas de benchmark JMH. Un BFS qui trouve sa cible plus tôt sur un grand graphe peut être plus court que sur un petit ; il ne faut pas conclure que son coût décroît universellement avec n.

Reproduire sur des boucles inactives, en conservant les preuves originales :

```bash
python3 scripts/benchmark.py --master http://localhost:8200 --workers http://localhost:8201 http://localhost:8202 --sizes 100 1000 10000 --repeats 3 --output /tmp/dining-nouveau-benchmark.csv
```

Davantage de Workers signifie davantage de messages, de partitions à construire et parfois des tâches trop petites. Le bénéfice exige du travail assez lourd, un équilibrage adéquat et des ressources CPU/réseau disponibles. C'est un résultat à expliquer, pas une anomalie à cacher.


<a id="ch18"></a>
## 18. Comprendre les outils et leurs différences

### 02 — Java, Maven et Spring Boot dans ce projet

## Java : douze repères

1. **Qu'est-ce que c'est ?** Java est un langage typé ; son compilateur produit du bytecode exécuté par une JVM. Le JDK contient le compilateur `javac`, les outils et une JVM.
2. **Problème résolu.** Des types vérifiés et une bibliothèque de concurrence facilitent la représentation de messages et d'états partagés. La JVM exécute le même bytecode sur plusieurs systèmes compatibles.
3. **Pourquoi ici ?** Le sujet exige Java/Spring. Les `record` représentent des messages immuables et les verrous protègent des invariants locaux.
4. **Fonctionnement interne.** Maven appelle le compilateur ; au lancement, la JVM charge les classes, vérifie le bytecode et peut compiler les portions chaudes en code machine. Le ramasse-miettes libère les objets inaccessibles. Une pause du GC ne signifie pas que le processus a perdu ses droits distribués.
5. **Concepts fondamentaux.** Classe, objet, interface, exception, thread, heap partagée, pile de thread, visibilité mémoire et immutabilité. Une référence `final` ne rend pas un tableau immuable ; un tableau final peut encore être modifié.
6. **Dans le code.** Le compteur Lamport utilise une synchronisation locale ; le superviseur protège les propriétaires ; les tâches graphes transportent des données JSON. Chercher `record`, `synchronized` et `Executor` sous les `src/main/java`.
7. **Configuration.** `<java.version>17</java.version>` dans `pom.xml` ; version de la JVM réellement utilisée visible dans `mvn -version`.
8. **Instructions.** `public` expose un type ou une méthode ; `private` masque un détail ; `synchronized` acquiert le moniteur de l'objet ; `try/finally` garantit le passage dans le nettoyage après une sortie Java normale ou exceptionnelle. Il ne survit pas à `kill -9`.
9. **Lancer/tester/déboguer.** Depuis la racine : `java -version`, `mvn test`, puis `java -jar philosopher-service/target/philosopher-service-1.0.0.jar`. Dans IntelliJ, poser un point d'arrêt dans un contrôleur. Suspendre toute la JVM modifie les hypothèses temporelles : ne pas confondre cet effet avec un bug du verrou.
10. **Limites.** Java ne fournit pas de mémoire commune entre microservices. `volatile` améliore la visibilité d'un champ, mais ne rend pas un test suivi d'une écriture atomique.
11. **Alternatives.** Kotlin sur JVM ; Go pour des goroutines ; Rust pour un contrôle mémoire strict. Elles ne changent pas les problèmes du réseau.
12. **Question d'oral.** « Pourquoi ne pas utiliser une map concurrente et supprimer tous les verrous ? » Parce qu'une structure thread-safe protège ses opérations individuelles ; l'invariant impliquant deux fourchettes exige une opération composée atomique.

## Maven : douze repères

1. **Définition.** Maven construit un projet à partir d'un modèle `pom.xml`.
2. **Problème.** Il évite des compilations manuelles et résout les dépendances transitives.
3. **Rôle ici.** Le POM racine est un agrégateur `packaging=pom`. Son réacteur compile `common` avant les services qui en dépendent.
4. **Interne.** Maven calcule le modèle effectif (parents, propriétés, profils), construit le graphe des modules, télécharge les artefacts absents dans `~/.m2/repository` puis exécute les goals des plugins liés aux phases.
5. **Concepts.** Coordonnées `groupId:artifactId:version`, dépendance, scope, plugin, phase, réacteur et dépôt local. Une dépendance apporte du code ; un plugin exécute une action de construction.
6. **Code concerné.** Les quatre POM de modules définissent leurs besoins. `common` n'est pas une application Boot et n'a pas besoin d'un serveur embarqué.
7. **Configuration.** `pom.xml` racine, `*/pom.xml` ; éventuellement la configuration utilisateur `~/.m2/settings.xml`, qui ne doit pas être publiée avec des identifiants.
8. **Instructions.** `parent` hérite de versions cohérentes ; `modules` donne les projets du réacteur ; `scope=test` exclut JUnit du runtime de production ; le plugin Boot produit un JAR exécutable avec dépendances.
9. **Commandes, racine du dépôt.** `mvn test` exécute les tests Surefire ; `mvn verify` déroule aussi les vérifications liées à cette phase ; `mvn -DskipTests package` construit sans exécuter les tests et ne constitue donc pas une validation. `mvn -pl philosopher-service -am test` ajoute les modules requis. `mvn dependency:tree` aide à expliquer une version transitive.
10. **Limites.** Le premier build nécessite le réseau ou un cache complet. Un succès local peut dépendre d'un cache : une CI propre vérifie la reproductibilité.
11. **Alternatives.** Gradle offre un modèle plus programmable ; une compilation manuelle convient à un fichier, pas à ce laboratoire multi-module.
12. **Question.** « `clean` est-il nécessaire à chaque lancement ? » Non ; il supprime `target`, utile pour éliminer les restes, mais il ralentit les cycles de travail et n'améliore pas le protocole.

## Spring Boot : douze repères

1. **Définition.** Spring Boot assemble une application Spring avec des choix par défaut et de l'auto-configuration.
2. **Problème.** Il fournit rapidement un serveur HTTP, des conversions JSON, une configuration externe et des indicateurs de santé.
3. **Rôle ici.** Chaque philosophe est un microservice Boot autonome ; superviseur et moniteur ont leurs propres processus.
4. **Interne.** `SpringApplication.run` construit le contexte. Le component scan découvre les classes annotées ; l'injection résout leurs constructeurs. L'auto-configuration tient compte du classpath et des propriétés. Spring MVC route la requête ; Jackson convertit son corps JSON ; Tomcat utilise ses threads pour exécuter les contrôleurs.
5. **Concepts.** Bean (objet géré), singleton par contexte, injection de dépendances, auto-configuration, configuration externe, contrôleur et service. Un bean singleton peut être appelé simultanément : singleton ne signifie pas thread unique.
6. **Dans le code.** Les classes `*Application` ouvrent les serveurs. Les contrôleurs exposent les `/api/...` ; les services portent les invariants. Les classes de graphe se trouvent sous `philosopher-service/src/main/java/fr/cytech/philosopher/graph` et sont incluses dans le scan du philosophe.
7. **Configuration.** `*/src/main/resources/application.properties` et variables d'environnement de Compose/Kubernetes. Les paramètres `--server.port=8200` en ligne de commande remplacent les valeurs de fichier.
8. **Instructions.** `@SpringBootApplication` combine configuration, auto-configuration et scan. `@RestController` sérialise les valeurs renvoyées. `@PostMapping` réserve une route HTTP POST. `@RequestBody` désérialise le corps. `@Value` injecte une propriété. `@PreDestroy` intervient à l'arrêt du contexte et permet de demander l'arrêt des exécuteurs.
9. **Lancement/débogage.** À la racine : `mvn package`, puis un `java -jar ... --server.port=...` par terminal. Tester `curl -i http://localhost:8200/actuator/health`. Une connexion refusée signifie qu'aucun serveur n'écoute à cette adresse, pas que le JSON est mal formé. Lire le premier `Caused by` utile dans les logs.
10. **Limites.** Boot n'apporte ni consensus, ni déduplication métier automatique, ni ordre FIFO interservices. Une annotation transactionnelle de base de données ne rend pas plusieurs appels HTTP atomiques.
11. **Alternatives.** Quarkus, Micronaut ou serveur Java explicite. Ici Boot répond au sujet et facilite Actuator et les tests Spring.
12. **Question.** « Pourquoi injecter un transport au lieu de créer un client HTTP dans chaque méthode ? » Pour centraliser les délais et pouvoir tester les pertes et erreurs indépendamment du vrai réseau.

## Trajet concret d'un message

```mermaid
sequenceDiagram
  participant C as curl
  participant T as Tomcat
  participant R as Contrôleur REST
  participant S as État métier
  C->>T: POST JSON
  T->>R: objet Java désérialisé
  R->>S: opération sous verrou local
  S-->>R: photographie / résultat
  R-->>C: statut HTTP et JSON
```

L'objet reçu est un message ; la logique métier valide son époque, son identifiant et sa version. Un corps JSON valide syntaxiquement peut être invalide pour le protocole. Une réponse HTTP 200 n'est une autorisation que si le champ métier attendu l'accorde.

Sources : [Java 17](https://docs.oracle.com/en/java/javase/17/), [Maven](https://maven.apache.org/guides/), [Spring Boot](https://docs.spring.io/spring-boot/), [Spring MVC](https://docs.spring.io/spring-framework/reference/web/webmvc.html).


### 13 — Stratégie de tests et interprétation des preuves

Le sujet distingue unités, intégration, concurrence et résilience. Une même exécution ne couvre pas forcément ces quatre niveaux. Les résultats effectivement obtenus sont dans [RESULTATS_TESTS.md](docs/RESULTATS_TESTS.md) ; ce chapitre explique ce que les tests doivent établir et ce qu'ils ne peuvent pas conclure.

## JUnit 5 : douze repères

1. **Définition.** JUnit fournit le moteur et les APIs de tests Java ; Jupiter est le modèle utilisé pour écrire des `@Test`.
2. **Problème.** Vérifier des propriétés de manière répétable et signaler un écart par un échec exploitable.
3. **Usage ici.** Tester les horloges, fourchettes, requêtes, transferts et graphes sans dépendre d'un clic dans le navigateur.
4. **Interne.** Surefire découvre les classes de test, JUnit instancie leur contexte et exécute les méthodes ; une assertion ou exception inattendue fait échouer le test.
5. **Concepts.** Fixture, assertion, cycle de vie, test paramétré, timeout et isolation entre tests.
6. **Code.** Les tests sont dans `*/src/test/java`, par exemple `AdmissionTest`, `TokenStoreTest`, `ForksTest`, `EventJournalTest`, `GraphAlgorithmsTest` et `GraphMasterTest`.
7. **Configuration.** Dépendance `spring-boot-starter-test` héritée du parent ; configuration Surefire fournie par le parent Maven.
8. **Instructions.** `@Test` déclare un cas ; `assertThrows` vérifie une erreur prévue ; `assertEquals` compare le résultat ; un timeout empêche une attente infinie mais ne prouve pas seul l'absence de deadlock.
9. **Lancer.** À la racine : `mvn test`, ou `mvn -pl philosopher-service -am -Dtest=AdmissionTest -Dsurefire.failIfNoSpecifiedTests=false test`. Lire les rapports sous `target/surefire-reports` de chaque module.
10. **Limites.** Mille itérations sans défaut ne démontrent pas tous les entrelacements possibles. Un test multithread non déterministe peut passer par chance.
11. **Alternatives.** TestNG, property-based testing avec jqwik, exploration de modèles avec TLA+ ou outils de vérification spécifiques.
12. **Question.** « Un test rouge signifie-t-il que l'algorithme est incorrect ? » Il peut aussi révéler un test erroné ou une infrastructure absente ; il faut lire l'assertion et la cause avant de corriger.

## Mockito : douze repères

1. **Définition.** Mockito remplace une dépendance par un objet contrôlable dans un test.
2. **Problème.** Produire précisément une panne Worker ou une réponse tardive sans arrêter un vrai cluster.
3. **Pourquoi ici ?** Les tests du Master peuvent contrôler le transport tout en exécutant réellement partitionnement, relance et agrégation.
4. **Interne.** Un mock intercepte les appels, renvoie les valeurs configurées et mémorise les interactions. Il n'exécute pas le vrai réseau.
5. **Concepts.** Mock, stub, spy, `when/thenReturn`, `thenThrow`, `verify`, argument captor et réponses programmées.
6. **Code.** Chercher les usages de `Mockito` et `mock` dans `philosopher-service/src/test/java`, notamment les tests du transport Worker. Le test doit aussi vérifier la valeur finale, pas seulement le nombre d'appels.
7. **Configuration.** Mockito est apporté par `spring-boot-starter-test` ; ne pas doubler arbitrairement ses versions.
8. **Instructions.** Un `thenThrow` simule une défaillance ; `verify` prouve qu'un chemin a été pris ; un argument capturé permet de vérifier que le même identifiant de tâche a été retenté.
9. **Débogage.** Une erreur « wanted but not invoked » signifie que l'appel attendu n'a pas eu lieu sur ce mock ; cela peut venir d'un autre chemin ou d'une autre instance injectée.
10. **Limites.** Un mock peut reproduire une hypothèse fausse sur HTTP ; il faut des tests d'intégration réels en complément.
11. **Alternatives.** Faux transport écrit à la main, serveur HTTP local programmable, WireMock ou MockWebServer.
12. **Question.** « Pourquoi éviter de mocker la classe dont on teste l'algorithme ? » On testerait surtout ses propres réponses préparées, sans exécuter la logique à valider.

## Testcontainers : douze repères

1. **Définition.** Bibliothèque qui lance des services réels dans des conteneurs temporaires pour les tests.
2. **Problème.** Vérifier Kafka ou une autre dépendance sans exiger une installation permanente et une configuration manuelle identique sur chaque poste.
3. **Usage ici.** Un test Kafka peut publier un vrai événement et attendre sa consommation ; il complète le test unitaire du journal.
4. **Interne.** Le test contacte le moteur Docker, tire une image, démarre le conteneur, attend sa disponibilité et récupère les ports dynamiques. Un mécanisme de nettoyage supprime les conteneurs de test.
5. **Concepts.** Image de test, port mappé, readiness, lifecycle, propriété dynamique et nettoyage.
6. **Code.** La dépendance Kafka Testcontainers est déclarée dans `monitor-service/pom.xml`. Consulter l'inventaire réel des classes de test et [RESULTATS_TESTS.md](docs/RESULTATS_TESTS.md) pour savoir quel test a réellement été exécuté ; la seule dépendance ne prouve pas une intégration.
7. **Configuration.** POM, image référencée dans le test et accès Docker. Aucun port fixe n'est requis si le test utilise le port fourni par le conteneur.
8. **Instructions.** `start()` lance et attend ; `getBootstrapServers()` donne l'adresse utilisable ; une propriété Spring dynamique injecte cette adresse. Tester `localhost:9092` au lieu du port mappé rendrait le test dépendant d'un Kafka externe.
9. **Lancer.** Vérifier `docker info`, puis `RUN_KAFKA_TESTS=true mvn -pl monitor-service -am test` pour activer le test Kafka. Si l'image n'est pas téléchargeable, noter la commande et l'erreur réseau au lieu de déclarer le test réussi.
10. **Limites.** Docker et les images sont nécessaires. Un broker unique temporaire n'éprouve ni réplication multi-broker ni panne de quorum. Un test désactivé faute de Docker est ignoré, pas vérifié.
11. **Alternatives.** Serveur embarqué pour certains outils, Compose de test, services externes dédiés avec nettoyage strict.
12. **Question.** « Pourquoi ne pas utiliser Testcontainers pour chaque addition d'horloge ? » Le test unitaire suffit ; lancer une infrastructure n'apporte aucune preuve pertinente à cette règle arithmétique.

## Tests Spring Boot

Les tests de contrôleur vérifient conversion JSON, statuts et routage. `@SpringBootTest` peut charger une vraie application et un serveur sur port aléatoire ; un test MockMvc peut exercer MVC sans ouvrir de socket. Il faut nommer ce qui est réellement utilisé : l'un n'est pas automatiquement une preuve de plusieurs processus HTTP.

## Matrice de propriétés

| Propriété | Scénario de test pertinent | Observation indispensable |
|---|---|---|
| Horloge correcte | Réceptions grandes/petites, mises à jour concurrentes | Valeur max+1 et aucune perte |
| Course naïve | Barrière après lectures, deux réservations concurrentes | Deux accords incompatibles reproduits |
| Deadlock naïf | Chacun acquiert sa première ressource | Cycle complet des attentes/propriétaires |
| Paire atomique | Nombreux threads disputant les paires | Aucun chevauchement de repas sur une fourchette |
| Admission exclusive | Demandes concurrentes avec égalité d'horloges | Un seul admis, priorité déterministe |
| Transfert idempotent | Même transfert reçu plusieurs fois | Un seul droit, version stable |
| Réponse perdue | Réception réussie puis perte de l'accusé | Pas de remise en possession source |
| Message ancien | RELEASE puis REQUEST retardé | Aucune réouverture de la demande |
| Partition réseau | Pair inaccessible | Blocage sûr, aucune création de jeton |
| Worker indisponible | Exception sur transport, relance ailleurs | Résultat égal à la référence, une seule agrégation |
| BFS cyclique | Arcs en cycle et sommet inaccessible | Terminaison, ensemble visité correct |
| Session ZooKeeper | SUSPENDED/LOST en cours de travail | Activité arrêtée et ancien droit non repris |
| Monitoring dupliqué | Même `eventId` reçu deux fois | Une entrée et compteur doublon |

## Déterminisme et limites

Utiliser `CountDownLatch`, `CyclicBarrier`, futures et transports contrôlés pour imposer les étapes. Une attente bornée empêche le test de pendre, mais la propriété doit être une assertion métier. Conserver la graine des graphes aléatoires. Le benchmark doit distinguer échauffement, échantillons, erreurs et temps de référence.

La preuve de sûreté du protocole dépend de ses hypothèses ; les tests examinent seulement des traces finies. Il reste souhaitable d'explorer formellement réordonnancements et pertes, par exemple avec un modèle TLA+. Aucun résultat de performance ne doit être extrapolé à un cluster distant ou à des graphes en mémoire distribuée sans nouvelle mesure.

Sources : [JUnit 5](https://docs.junit.org/5.12.2/user-guide/), [Mockito](https://javadoc.io/doc/org.mockito/mockito-core/latest/org/mockito/Mockito.html), [Testcontainers](https://java.testcontainers.org/), [tests Boot cités par le sujet](https://docs.spring.io/spring-boot/reference/testing/testcontainers.html).

### Comparaisons à maîtriser

| Outils | Différence à expliquer |
|---|---|
| Maven / Spring Boot | Maven construit les artefacts ; Boot assemble et exécute l'application Spring. |
| Boot / Docker | Boot fonctionne dans la JVM ; Docker isole le processus et son environnement. |
| Docker / VM | Le conteneur partage le noyau ; la VM exécute un noyau invité. |
| Docker / Compose | Le moteur exécute les conteneurs ; Compose décrit leur assemblage sur un moteur. |
| Compose / Kubernetes | Compose suffit au laboratoire local ; Kubernetes réconcilie des objets sur un cluster. |
| HTTP / Kafka | Échanges requête/réponse de coordination contre journal d'événements consommés séparément. |
| Kafka / ZooKeeper | Journal partitionné contre coordination de métadonnées ; Kafka est ici en KRaft. |
| ZooKeeper / verrou Java | Coordination interprocessus contre exclusion dans une JVM. |
| Git / GitHub | Historique local contre plateforme distante d'hébergement. |
| GitHub / Actions | Plateforme de collaboration contre moteur d'automatisation de workflows. |
| Unitaire / intégration | Règle isolée contre assemblage réel de plusieurs composants. |
| CI / CD | Validation des intégrations contre livraison ou déploiement d'une version. |

### Dépendances complémentaires réellement présentes

Jackson convertit les records et Maps en JSON ; sans lui il faudrait coder un format et ses conversions. Le starter web l'apporte avec Spring MVC et Tomcat. Actuator expose santé, informations et métriques : ses routes aident au diagnostic mais ne démontrent pas la cohérence des jetons. Il est configuré dans les trois fichiers `application.properties`. `curl http://localhost:8200/actuator/metrics` liste les métriques disponibles ; aucune sortie Prometheus n'est configurée.

Awaitility, apporté aux tests par le starter test, attend une condition avec une borne plutôt que de dormir arbitrairement longtemps ; par exemple les compteurs d'ingestion Kafka. AssertJ fournit des assertions lisibles dans les tests du moniteur. Le client HTTP JDK gère les connexions utilisées par RestClient ; ce n'est pas un microservice supplémentaire. SLF4J et l'infrastructure de journalisation Boot portent les logs du listener. PyYAML et kubernetes-validate servent seulement au script de validation, avec versions fixées dans `scripts/requirements-validation.txt`. Resilience4j, Redis, une base SQL et un registre de découverte ne sont pas implémentés ici.


<a id="ch19"></a>
## 19. Docker, Compose et Kubernetes en détail

### 09 — Docker et Docker Compose

## Docker : douze repères

1. **Définition.** Docker construit et exécute des images sous forme de conteneurs. Une image décrit un système de fichiers et des métadonnées ; un conteneur est une instance de cette image avec des processus.
2. **Problème.** Les trois services ont besoin de la même JVM et de paramètres connus, tandis que Kafka et ZooKeeper ont leurs propres distributions.
3. **Pourquoi ici ?** Le laboratoire peut être lancé avec des noms réseau stables et des versions d'images explicites. Le Dockerfile commun reçoit le nom du module à construire.
4. **Interne.** Sous Linux, namespaces et cgroups isolent et limitent les processus ; les couches de l'image sont réutilisables. Le conteneur partage le noyau de l'hôte. Une VM possède un noyau invité et du matériel virtualisé : elle offre une frontière différente et coûte généralement davantage en ressources.
5. **Concepts.** Image, tag, digest, conteneur, couche, registre, volume, réseau bridge, port publié et utilisateur. Un tag peut être déplacé par un éditeur ; pour un archivage strict, relever aussi le digest réellement téléchargé.
6. **Code concerné.** `Dockerfile` produit les images des trois applications ; `compose.yaml` fournit le laboratoire et ses variables. Le même JAR de philosophe est instancié trois fois avec des identités différentes.
7. **Configuration.** `Dockerfile`, `.dockerignore`, `compose.yaml` ; aucun mot de passe n'est nécessaire pour le laboratoire local. Les services sont publiés sur `127.0.0.1` pour un usage sur cette machine.
8. **Instructions.** Voir le commentaire ligne par ligne ci-dessous.
9. **Lancer/tester/déboguer.** Commandes depuis la racine : `docker version`, `docker compose version`, `docker compose config`, `docker compose build`, `docker compose up -d`, `docker compose ps`, `docker compose logs -f philosopher-0`. `docker inspect` donne l'état d'un conteneur ; `docker stats` montre ses ressources. Le résultat attendu est un démarrage sain, qui doit être confirmé dans les logs et `/actuator/health`.
10. **Limites.** Un conteneur n'est pas une sauvegarde mémoire. Redémarrer un philosophe réinitialise son état Java. Docker ne protège pas l'unicité des jetons à sa place. L'image actuelle compile avec `-DskipTests` : la CI et le développeur doivent tester séparément.
11. **Alternatives.** Podman pour des conteneurs OCI, JVM lancées directement pour déboguer, VM pour isoler davantage le noyau.
12. **Question.** « Pourquoi ne pas mettre Maven et le code source dans l'image finale ? » Ils ne sont pas nécessaires pour exécuter le JAR ; une construction multi-stage réduit le contenu runtime et sépare compilation et exécution.

## Dockerfile expliqué

```dockerfile
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY . .
ARG MODULE=philosopher-service
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -pl ${MODULE} -am package -DskipTests
```

La première image contient Maven et le JDK. `AS build` nomme cette étape. `WORKDIR` fixe le répertoire des instructions suivantes ; `COPY` fournit les sources. `ARG` définit un paramètre de construction, pas une propriété Java runtime. `-pl` sélectionne le module et `-am` ajoute `common` ; `-B` évite l'interface interactive. Le mount BuildKit conserve le dépôt Maven entre constructions, avec accès sérialisé par `sharing=locked`. Les tests sont exclus de ce build d'image pour ne pas dépendre de Docker imbriqué pendant sa construction ; exécuter `mvn verify` avant d'accepter l'image.

```dockerfile
FROM eclipse-temurin:17-jre-jammy
ARG MODULE=philosopher-service
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid 10001 --home-dir /app --no-create-home app
RUN mkdir -p /state && chown app:app /state
WORKDIR /app
COPY --from=build /workspace/${MODULE}/target/${MODULE}-1.0.0.jar /app/app.jar
COPY --chmod=755 docker/healthcheck.sh /app/healthcheck.sh
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 CMD ["/app/healthcheck.sh"]
ENV SERVER_PORT=8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","/app/app.jar"]
```

L'étape finale contient un JRE. Elle crée un utilisateur sans privilège, copie uniquement le JAR depuis l'étape de compilation et utilise ce compte pour l'exécuter. `EXPOSE` documente le port ; il ne le publie pas sur l'hôte. `ENV` donne une valeur runtime par défaut. La forme tableau d'`ENTRYPOINT` lance Java directement, ce qui facilite la réception du signal d'arrêt. Le pourcentage RAM laisse une marge à la JVM et aux allocations hors heap ; il ne remplace pas une limite de mémoire du conteneur.

Le `HEALTHCHECK` appelle le script HTTP Actuator toutes les dix secondes, laisse quarante secondes de démarrage et marque l'instance unhealthy après cinq échecs. Un état unhealthy ne récupère pas les jetons ; `restart: "no"` évite une réinitialisation automatique.

Chaque instruction qui modifie le système de fichiers peut produire une couche. Copier tout le dépôt avant la compilation est simple mais invalide le cache de compilation après une modification de source ; un découpage plus fin améliorerait les builds fréquents.

## Compose : douze repères

1. **Définition.** Compose décrit plusieurs services, réseaux et volumes dans un fichier YAML.
2. **Problème.** Lancer huit processus à la main avec leurs DNS et ports est source d'erreurs.
3. **Rôle ici.** Trois philosophes, un superviseur, un moniteur, Kafka et ZooKeeper partagent le réseau `dining`.
4. **Interne.** Le client Compose résout variables et ancres YAML, crée les réseaux/volumes puis demande au moteur Docker de démarrer les conteneurs. Il applique les dépendances de lancement ; il ne devient pas un coordinateur du protocole.
5. **Concepts.** Service, `build`, `image`, `environment`, `ports`, `volumes`, `networks`, `depends_on`, `healthcheck` et ancre YAML.
6. **Code.** Le bloc `x-philosopher` mutualise l'image, les pairs et dépendances ; chaque entrée `philosopher-N` définit son propre `APP_ID`.
7. **Configuration.** `compose.yaml` à la racine ; les variables `MODE` et `EPOCH` sont évaluées par Compose avant le démarrage.
8. **Instructions.** `8080` est le port interne ; `127.0.0.1:8200:8080` publie P0 sur le port hôte 8200. `APP_PEERS` utilise les noms des services et le port interne. `localhost` dans P0 désignerait P0, pas P1. `restart: "no"` évite une réinitialisation automatique dangereuse des jetons. `service_healthy` attend la commande du healthcheck, mais ne garantit pas la disponibilité future.
9. **Lancement.** Utiliser les commandes de cohorte ci-dessous. `docker compose config --quiet` vérifie la résolution du fichier ; ce n'est pas un test de l'application.
10. **Limites.** Le Kafka et le ZooKeeper du laboratoire sont chacun uniques : aucune haute disponibilité. Les volumes persistent des données de ces outils, pas les champs Java des philosophes. Les volumes `philosopher-N-safety` conservent uniquement des marqueurs de non-reprise, pas les jetons.
11. **Alternatives.** Plusieurs commandes `docker run`, Podman Compose ou Kubernetes ; ce dernier demande plus de configuration et ne remplace pas les invariants applicatifs.
12. **Question.** « Un conteneur `running` est-il prêt ? » Non ; son processus peut tourner avant que le serveur HTTP ou Kafka n'accepte les requêtes. Il faut une vérification métier ou une probe.

## Commandes sûres pour une cohorte complète

Depuis `/home/cytech/IdeaProjects/dining-philosophers` :

```bash
### Une époque nouvelle pour un groupe entièrement arrêté.
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
export MODE=spoiled
docker compose config --quiet
docker compose build
docker compose up -d
docker compose ps
curl -i http://localhost:8181/actuator/health
```

Le dashboard est `http://localhost:8181`. Pour les autres scénarios, arrêter les activités puis la cohorte entière avant de changer `MODE`. Les valeurs sont `spoiled`, `naive`, `unsafe`, `locked`, `token`, `zookeeper`.

```bash
### Demande l'arrêt des boucles, puis arrête tous les conteneurs du laboratoire.
for port in 8200 8201 8202; do curl -s -X POST "http://localhost:$port/api/stop"; done
docker compose down
```

`down` conserve les volumes nommés. Les marqueurs `/state/started` sur les volumes de sécurité empêchent toute relance des conteneurs philosophes avec un état volatil réinitialisé. Le garde Java utilise en plus `APP_GUARD_DIR=/state/java-guards` pour refuser une deuxième création de jetons d'un couple époque/id. Le mode est fixé par la configuration dès le démarrage et le dashboard ne le change pas à chaud.

Pour une **réinitialisation volontaire complète du laboratoire**, après extinction de tous ses conteneurs, on peut exécuter les commandes suivantes. Elles effacent aussi les historiques Kafka et ZooKeeper de ce laboratoire ; sauvegarder les preuves utiles auparavant :

```bash
docker compose down -v
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
export MODE=token
docker compose up -d
```

Cette suppression est justifiée uniquement pour une expérience vierge ; elle n'est pas une récupération conservant les droits antérieurs. Ne pas exécuter `docker compose restart philosopher-0` en mode jetons, ni supprimer isolément son marqueur pour le forcer à repartir.

Sources : [Dockerfile](https://docs.docker.com/reference/dockerfile/), [Compose](https://docs.docker.com/compose/), [ordre de démarrage](https://docs.docker.com/compose/how-tos/startup-order/).


### 11 — Kubernetes et identités stables

## Douze repères

1. **Définition.** Kubernetes rapproche l'état réel d'applications conteneurisées d'un état souhaité décrit dans des objets API.
2. **Problème.** Il faut placer des conteneurs, offrir du DNS, limiter leurs ressources et détecter leur état, sans écrire un superviseur système artisanal.
3. **Pourquoi ici ?** Le PDF demande une orchestration reproductible ; `k8s/all.yaml` décrit le laboratoire dans un namespace dédié.
4. **Interne.** Le serveur API reçoit les manifestes ; les contrôleurs comparent état souhaité et observé ; le scheduler choisit les nœuds ; kubelet lance et surveille les conteneurs sur chaque nœud. Ce mécanisme ignore l'invariant métier d'un jeton.
5. **Concepts.** Pod : unité de placement, pouvant contenir plusieurs conteneurs. Deployment : gestion de Pods remplaçables. StatefulSet : identité ordinale/DNS et gestion d'instances avec identité stable. Service : accès stable par sélection de labels. Namespace : périmètre logique. ConfigMap : configuration non secrète. Secret : donnée à traiter comme sensible, dont base64 n'est pas un chiffrement.
6. **Code.** Les images construites à partir du Dockerfile sont utilisées dans `k8s/all.yaml`. Les philosophes restent des JVM indépendantes ; aucune hausse de replicas ne doit dupliquer l'état d'un détenteur.
7. **Configuration.** `k8s/all.yaml`, les tags d'images locaux, les trois PVC et les paramètres `APP_ID`, `APP_PEERS`, `APP_EPOCH`, `APP_MODE`. Consulter ce fichier pour les noms d'objets effectivement déclarés.
8. **Instructions.** `apiVersion` et `kind` choisissent le type d'objet ; `metadata.name` son nom ; les labels relient Pods et Services ; `requests` réserve une capacité pour le placement, `limits` borne les usages. `containerPort` documente un port sans le publier sur Linux. Une readiness probe règle l'éligibilité au trafic ; une liveness probe peut provoquer un redémarrage ; une startup probe laisse du temps au démarrage avant les autres vérifications.
9. **Lancer/tester/déboguer.** Construire et charger les images dans Kind ou Minikube ; appliquer les manifestes ; utiliser `kubectl get`, `describe`, `logs` et `port-forward`. Les commandes sont au chapitre 15.
10. **Limites.** Le redémarrage automatique restaure un processus, pas son ancien état mémoire. L'identité stable de P0 ne prouve pas qu'il possède encore F0. Un déploiement valide syntaxiquement ne prouve ni disponibilité ni correction des pannes de nœud.
11. **Alternatives.** Compose suffit au laboratoire sur une machine. Nomad ou des services systemd répondent à d'autres besoins. Kubernetes est pertinent pour étudier l'orchestration, pas nécessaire au raisonnement d'exclusion mutuelle.
12. **Question.** « Un StatefulSet résout-il les pertes de jetons ? » Non ; il stabilise l'identité. Le protocole doit journaliser et récupérer le droit de manière sûre, ou interdire la reprise individuelle.

## Redémarrage : distinguer application et infrastructure

Le mode gâté peut supporter plus facilement un redémarrage, sous réserve de distinguer les nouvelles incarnations dans l'observation. Le mode jetons conserve des droits transférés en mémoire. Si P0 a envoyé F0 à P2 puis redémarre avec son état initial, les deux peuvent croire détenir F0. C'est précisément l'opération à empêcher.

Le laboratoire documente donc les jetons comme un scénario à membership fixe et **sans reprise individuelle**. Dans `k8s/all.yaml`, le StatefulSet utilise `OnDelete` et chaque instance possède un PVC `safety` monté en `/state`. Le shell crée `/state/started` avant Java et refuse de redémarrer si ce marqueur existe. Kubernetes peut alors tenter des redémarrages et afficher CrashLoopBackOff, mais le processus métier ne recrée pas ses droits. Les philosophes ont une readiness probe, sans liveness qui relancerait une activité volatile. Une vraie reprise demanderait un journal durable et un protocole de récupération.

Il ne faut pas utiliser `kubectl scale ... --replicas=6` pour passer de trois à six philosophes. Une extension exige un arrêt coordonné, une nouvelle liste de membres, de nouvelles identités et une nouvelle époque ; les jetons initiaux doivent être créés exactement une fois pour cette cohorte.

## DNS et isolation

Dans le cluster, les applications appellent des noms de Services ou des noms DNS d'instances prévisibles. Les ports 8200–8202 du poste Linux ne sont pas les ports internes du cluster. Un Service ne rend pas plusieurs philosophes interchangeables s'ils portent des identités distinctes : répartir un message destiné à P0 vers P1 casserait le protocole.

Le namespace évite de mélanger ce laboratoire avec les autres TP. Il ne garantit pas à lui seul une frontière de sécurité réseau ; NetworkPolicy et RBAC sont des mécanismes supplémentaires non équivalents à un nom d'espace.

## Probes et ressources

La ConfigMap active `MANAGEMENT_ENDPOINT_HEALTH_PROBES_ENABLED=true` pour fournir les sous-endpoints readiness/liveness des applications. Actuator fournit `/actuator/health`. Une santé UP signifie que les contrôles exposés réussissent ; elle ne certifie pas la cohérence globale des jetons. Le moniteur peut afficher un pair indisponible sans décider qu'il a perdu son droit.

Un CPU throttlé allonge les délais ; une limite mémoire trop faible peut tuer la JVM (OOMKilled). L'absence de réponse peut donc provenir de ressources, pas d'un deadlock. Lire `kubectl describe pod` et les événements avant de conclure.

Les Secrets du cluster, s'ils sont nécessaires dans une évolution, se créent hors Git avec des valeurs réelles fournies par l'opérateur. Aucun registre privé, mot de passe ou cluster distant n'est supposé dans ce projet.

## Validation honnête

`kubectl apply --dry-run=client -f k8s/all.yaml` demande un client et peut encore dépendre de la découverte de schémas ; `--dry-run=server` exige un cluster accessible. Une vérification YAML locale ne remplace pas le serveur API ni un déploiement. [RESULTATS_TESTS.md](docs/RESULTATS_TESTS.md) distingue ces niveaux et signale les outils absents.

Source : [concepts Kubernetes](https://kubernetes.io/docs/concepts/), [StatefulSets](https://kubernetes.io/docs/concepts/workloads/controllers/statefulset/), [probes](https://kubernetes.io/docs/tasks/configure-pod-container/configure-liveness-readiness-startup-probes/).

### Lecture des douze objets Kubernetes réels

Le manifeste contient un Namespace `dining`, une ConfigMap `dining-config`, cinq Services (`supervisor`, `monitor`, `zookeeper`, `kafka`, `philosopher`), quatre Deployments (superviseur, moniteur, ZooKeeper, Kafka) et un StatefulSet philosophe. Les PVC sont demandés par `volumeClaimTemplates` du StatefulSet, pas déclarés comme documents séparés. Le Service philosophe est headless (`clusterIP: None`) afin d'adresser chaque ordinal ; utiliser un équilibrage interchangeable pour les messages d'identité serait incorrect.

La ConfigMap fixe les URL internes, l'époque, Kafka et les probes. Le StatefulSet fixe `APP_MODE=spoiled`, dérive l'id du suffixe HOSTNAME, utilise trois répliques, `podManagementPolicy: Parallel` et `OnDelete`. Ces réglages ne rendent pas les jetons durables. Le shell refuse tout démarrage si `/state/started` existe ; ce garde agit même hors du mode token. `fsGroup:10001` aide à rendre le volume accessible à l'utilisateur applicatif. Les philosophes possèdent une readiness probe mais pas de liveness ; les Deployments applicatifs ont les deux. Les probes TCP Kafka/ZooKeeper prouvent encore moins qu'une opération métier entière fonctionne.

Les requests CPU/mémoire guident le scheduler ; les limits bornent l'usage, avec risque de throttling ou OOM. Une StorageClass est nécessaire aux PVC. Aucun Secret n'est déclaré ; Kafka et ZooKeeper n'ont pas de volume persistant déclaré dans ce manifeste, contrairement à Compose. Un remplacement de leurs Pods peut donc perdre leur stockage local. Les images `:local` doivent être chargées dans le cluster. Une validation stricte de schéma ne teste aucune de ces conditions d'exploitation.


<a id="ch20"></a>
## 20. Git, GitHub Actions et CI/CD

### 12 — Git, GitHub et GitHub Actions

## Git : douze repères

1. **Définition.** Git conserve un historique local de versions sous forme de commits.
2. **Problème.** Il faut expliquer les changements, revenir à une version et distinguer sources, artefacts et traces de validation.
3. **Usage ici.** Le sujet exige un dépôt ; les TP antérieurs restent hors de ce dépôt indépendant.
4. **Interne.** Git conserve des objets adressés par leur contenu ; un commit référence un arbre et ses parents. Une branche est une référence mobile vers un commit. Le répertoire de travail n'est pas automatiquement identique à ce commit.
5. **Concepts.** Working tree, index (staging), commit, branche, merge, diff, dépôt distant et tag. Une branche n'est pas une copie indépendante du disque ; modifier un fichier est visible dans le répertoire courant.
6. **Fichiers.** `.gitignore` exclut `target`, les PID/logs locaux et les paramètres privés ; les preuves choisies sous `docs/evidence` restent consultables.
7. **Configuration.** `.gitignore`, identité Git de l'utilisateur et éventuellement une URL distante. Aucune URL privée n'est inventée.
8. **Instructions.** `git add chemin` prépare le contenu choisi ; `git commit` fige l'index ; `git diff` montre les modifications non préparées ; `git status --short` montre l'état. `git push` transmet les commits à un serveur et constitue une action externe distincte.
9. **Vérifier, racine du dépôt.** `git status`, `git diff --stat`, `git log --oneline --all --decorate`, `git branch -a`. Avant de créer un commit, vérifier les secrets et les fichiers préparés avec `git diff --cached`.
10. **Limites.** Git ne rend pas un test réussi et ne sauvegarde pas un fichier non commité sur un serveur. Un secret ajouté puis supprimé peut rester dans l'historique.
11. **Alternatives.** Mercurial ou systèmes centralisés ; ils ne changent pas la nécessité de preuves reproductibles.
12. **Question.** « Pourquoi ne pas versionner les JAR ? » Ils sont reconstruits à partir des sources et encombrent l'historique ; une release peut les distribuer séparément si nécessaire.

## GitHub : douze repères

1. **Définition.** GitHub héberge des dépôts Git et fournit revue, issues, releases et automatisation.
2. **Problème.** Collaborer et exécuter les mêmes vérifications dans un environnement indépendant.
3. **Usage ici.** Le workflow peut être exécuté après publication autorisée du dépôt ; le projet ne publie rien de lui-même.
4. **Interne.** Le service associe des événements de dépôt à des opérations de plateforme ; les branches et commits restent des objets Git.
5. **Concepts.** Pull request, review, checks, artifact, release, branch protection et permissions de jeton.
6. **Fichiers.** `.github/workflows` contient les automatisations. Les documents décrivent le résultat attendu ; seule une exécution réelle sur GitHub donne un statut de check.
7. **Configuration.** Paramètres du dépôt et éventuels secrets Actions ; aucun secret n'est requis pour les tests locaux.
8. **Instructions.** Une PR permet de discuter le diff ; une protection de branche peut exiger les checks. Un badge écrit dans un README ne crée pas de workflow réussi.
9. **Débogage.** Ouvrir l'onglet Actions, choisir le run puis le job et son premier step en échec. Télécharger les rapports Surefire si archivés.
10. **Limites.** L'hébergeur ne comprend pas les invariants du projet. Un check vert avec des tests incomplets ne démontre pas la sûreté distribuée.
11. **Alternatives.** GitLab, Forgejo ou Bitbucket avec leur CI.
12. **Question.** « Git et GitHub sont-ils la même chose ? » Git est le système de versions local ; GitHub est une plateforme possible autour de lui.

## GitHub Actions : douze repères

1. **Définition.** C'est un moteur de workflows déclenchés par des événements du dépôt.
2. **Problème.** Automatiser compilation, tests et vérifications à chaque modification.
3. **Pourquoi ici ?** La CI détecte une source non compilable, des tests rouges ou une configuration incohérente avant le rendu.
4. **Interne.** Un événement crée un run ; les jobs disposent de runners ; les steps d'un job se suivent et partagent son espace de travail. Des jobs distincts ne partagent pas implicitement leur disque.
5. **Concepts.** Workflow, trigger, job, runner, step, action, cache, artifact et permissions.
6. **Code.** Consulter `.github/workflows` ; la construction Maven utilise le POM racine et les images utilisent `Dockerfile` avec `MODULE`.
7. **Configuration.** Fichiers YAML de workflow et POM ; les secrets de registre/cluster resteraient dans la configuration de plateforme si un jour la publication est demandée.
8. **Instructions.** `on` définit les événements ; `jobs` regroupe le travail ; `runs-on` choisit l'environnement ; `checkout` récupère les sources ; `setup-java` installe le JDK ; `run` exécute une commande et son code de sortie détermine le succès. Un cache Maven accélère les téléchargements mais n'est pas une preuve de test.
9. **Tester/déboguer.** Rejouer les commandes `RUN_KAFKA_TESTS=true mvn -B verify`, la validation Compose et les builds d'images depuis la racine. Lire les logs du job et conserver les rapports même en cas d'échec.
10. **Limites.** L'exécution du fichier local n'est pas un run GitHub. Les tests nécessitant Docker doivent avoir un moteur accessible sur le runner ; les tests Kubernetes serveur exigent un cluster éphémère ou disponible.
11. **Alternatives.** GitLab CI, Jenkins ou un script lancé sur une machine de laboratoire. L'outil change, les validations restent nécessaires.
12. **Question.** « Pourquoi construire les images sans les publier ? » Cela vérifie la conteneurisation sans dépendre d'un compte de registre ni effectuer une action externe non demandée.

## CI, livraison et déploiement

- **Intégration continue** : intégrer fréquemment avec compilation et tests automatiques.
- **Livraison continue** : chaque version validée est préparée pour une mise à disposition ; une décision humaine peut déclencher son utilisation.
- **Déploiement continu** : les changements validés sont déployés automatiquement sur un environnement cible.

Ce laboratoire fournit des constructions et validations ; aucun cluster public et aucun registre privé ne sont utilisés automatiquement. Ajouter une publication demanderait un registre réel, une politique de permissions minimale et un choix explicite de destination. Ajouter un déploiement demanderait une stratégie de cohorte sûre pour les jetons : un rolling update ordinaire ne suffit pas.

## Lecture critique d'un pipeline

Vérifier que les tests ne sont pas tous sautés ; vérifier les versions de Java et Maven ; distinguer validation YAML, validation du schéma Kubernetes et déploiement. Les logs doivent être archivés comme preuves d'une exécution déterminée. Une action tierce peut être épinglée à un SHA pour réduire le risque de changement de tag ; la maintenance de ces versions reste une tâche réelle.

Sources : [Git](https://git-scm.com/doc), [GitHub Actions](https://docs.github.com/actions), [permissions Actions](https://docs.github.com/actions/security-guides/automatic-token-authentication).

## Étapes exactes du workflow fourni

Le job `java` effectue checkout, setup-java Temurin17 avec cache Maven, `RUN_KAFKA_TESTS=true mvn -B verify`, puis archive `**/target/surefire-reports/` même après échec (`if: always()`). Le job `images` lance une matrice de trois builds Docker (`philosopher-service`, `supervisor-service`, `monitor-service`) sans push. Le job `deployment-config` résout Compose avec `EPOCH=ci-validation`, puis installe Python3.12 et les dépendances épinglées du validateur pour exécuter `scripts/validate-configs.py`. Le téléchargement initial des dépendances nécessite le réseau ; une erreur de téléchargement n'est pas un verdict sur le manifeste.

La validation locale de remplacement avec `kubernetes-validate` et le niveau réellement exécuté sont consignés dans les preuves du projet ; le workflow reste à exécuter dans un dépôt GitHub autorisé.

## Validation locale effectivement retenue

La tentative initiale de téléchargement de kubeconform a rencontré un timeout réseau. Le workflow final utilise `actions/setup-python@v5`, installe les versions épinglées de `scripts/requirements-validation.txt`, puis lance `scripts/validate-configs.py`. Le script utilise les schémas distribués par `kubernetes-validate` en mode strict pour Kubernetes1.31, sans contacter de cluster. Les douze ressources du manifeste ont été validées localement. Un schéma valide ne garantit ni la présence de la StorageClass, ni la capacité mémoire, ni les téléchargements d'images du cluster cible. Les résultats d'un workflow GitHub distant restent à vérifier après publication volontaire du dépôt.

Depuis la racine, dans un environnement virtuel choisi par l'étudiant :

```bash
python3 -m venv .venv
.venv/bin/pip install -r scripts/requirements-validation.txt
.venv/bin/python scripts/validate-configs.py
EPOCH=validation docker compose config --quiet
```

## Publication privée et exécution distante

Le workflow comprend maintenant un audit Gitleaks de l'historique et `workflow_dispatch` pour son lancement manuel. Les quatre définitions produisent six jobs effectifs avec la matrice des trois images. Le [guide GitHub Actions](docs/GITHUB_ACTIONS.md) détaille chaque étape, les permissions, les commandes, les artefacts et le diagnostic des échecs. Le [rapport de publication](docs/RESULTATS_GITHUB_ACTIONS.md) distingue les opérations réellement exécutées des procédures à suivre.


### Dépôt GitHub privé et CI : guide pratique

## Ce qui est local et ce qui s'exécute sur GitHub

Le projet est un dépôt Git local. Un dépôt GitHub privé héberge ses commits et restreint leur lecture aux comptes autorisés. La CI s'exécute sur des machines GitHub appelées runners, distinctes de votre ordinateur. Un fichier YAML correct ou un test local vert ne suffit donc pas à affirmer que la CI distante est verte : il faut consulter une exécution réelle terminée et tous ses jobs.

La définition est [.github/workflows/ci.yml](.github/workflows/ci.yml). Le workflow s'appelle **Vérification du projet**. Il construit et vérifie ; il ne publie aucune image et ne déploie sur aucun cluster. La publication privée du dépôt doit être autorisée et précédée de [l'audit de sécurité](docs/AUDIT_SECURITE_GITHUB.md).

## Authentifier GitHub CLI

Depuis un terminal de l'étudiant :

```bash
cd /home/cytech/IdeaProjects/dining-philosophers
gh auth login --hostname github.com --git-protocol https --web --scopes repo,workflow
gh auth status
```

La première commande ouvre une autorisation par navigateur avec un code temporaire. Choisir le compte propriétaire du dépôt et terminer l'autorisation sur GitHub. Le programme mémorise ensuite l'accès dans le stockage prévu par GitHub CLI, en dehors du dépôt. Ne pas copier un jeton ou un code de connexion dans un fichier versionné. `repo` permet notamment de créer et pousser vers un dépôt privé ; `workflow` permet de publier les fichiers d'Actions. `gh auth status` doit confirmer une connexion valide avant les opérations suivantes.

## Créer et pousser sans écraser un dépôt existant

Ces commandes doivent être exécutées depuis la racine du projet, **après** validation de l'audit et vérification du compte :

```bash
gh api user --jq .login
git status --short
git branch --show-current
```

Le dépôt local utilise actuellement la branche `master`. Vérifier si `ghommammahdi9/dining-philosophers` existe déjà :

```bash
gh repo view ghommammahdi9/dining-philosophers --json nameWithOwner,visibility,url
```

Une réponse « not found » d'un compte correctement authentifié permet de créer le dépôt. Un autre échec réseau ou d'autorisation n'est pas une preuve d'absence. S'il existe déjà, examiner son contenu et ses droits avant toute poussée ; ne pas le remplacer ni forcer l'historique.

Pour un dépôt neuf :

```bash
gh repo create ghommammahdi9/dining-philosophers --private --source=. --remote=origin \
 --description 'Projet pédagogique : philosophes distribués, jetons HTTP, ZooKeeper et Master–Worker'
gh repo view ghommammahdi9/dining-philosophers --json visibility,isPrivate,url
git push --set-upstream origin master
```

`--private` choisit la confidentialité dès la création ; `--source=.` rattache le répertoire courant ; `--remote=origin` ajoute la destination Git. La poussée est séparée pour vérifier `isPrivate:true` avant d'envoyer le contenu. Aucun `--force` n'est nécessaire. Les règles `.gitignore` ne retirent pas un fichier déjà suivi de l'historique : le contrôle Gitleaks s'effectue avant la poussée et à nouveau dans Actions.

## Les trois déclenchements

```yaml
on:
  push:
  pull_request:
  workflow_dispatch:
```

- `push` démarre une exécution après une poussée de commits. Il n'y a pas de filtre de branche ni de chemin dans ce projet : une correction documentaire déclenche aussi les contrôles.
- `pull_request` vérifie les changements lors des événements usuels d'une PR ; ce dépôt n'utilise pas `pull_request_target` pour exécuter des changements avec des permissions privilégiées.
- `workflow_dispatch` ajoute le bouton manuel **Run workflow**. Le fichier doit être présent sur la branche par défaut pour que ce déclenchement soit disponible. Choisir ensuite la branche à tester.

La première poussée démarre donc déjà la CI. Pour demander explicitement une exécution manuelle :

```bash
gh workflow run ci.yml --repo ghommammahdi9/dining-philosophers --ref master
gh run list --repo ghommammahdi9/dining-philosophers --workflow ci.yml --limit 10
```

Plusieurs exécutions peuvent exister pour un même commit, par exemple une `push` et une `workflow_dispatch`. Comparer leur événement, leur branche et leur SHA avant d'interpréter les résultats. Un résultat sur un ancien SHA ne valide pas les nouveaux commits.

## Tous les jobs, étape par étape

Les quatre définitions de jobs produisent **six jobs effectifs**, car `images` est une matrice de trois services. Ils peuvent s'exécuter en parallèle : aucun `needs` ne les relie. Le workflow entier n'est réussi que si les six réussissent.

| Job effectif | Étapes et fonctionnement | Ce que le succès établit |
|---|---|---|
| `secrets` — Audit des secrets | Checkout avec `fetch-depth:0`, puis Gitleaks8.24.3 sur toutes les références Git, image figée par digest, montage du dépôt en lecture seule et sortie masquée | Aucun secret détecté par les règles du scanner dans l'historique récupéré |
| `java` — Compilation et tests Java | Checkout ; installation Temurin17 ; cache Maven ; `mvn -B verify` avec `RUN_KAFKA_TESTS=true` ; archivage des rapports Surefire | Le code compile, les tests réellement lancés passent et les JAR sont empaquetés |
| `images` — philosopher-service | Checkout puis build du Dockerfile avec `MODULE=philosopher-service` | L'image de philosophe est constructible, sans publication dans un registre |
| `images` — supervisor-service | Même Dockerfile avec `MODULE=supervisor-service` | L'image du superviseur est constructible |
| `images` — monitor-service | Même Dockerfile avec `MODULE=monitor-service` | L'image du moniteur est constructible |
| `deployment-config` — Configurations Docker et Kubernetes | Checkout ; résolution Compose avec époque fictive de validation ; Python3.12 ; dépendances épinglées ; validation stricte des12 ressources selon le schéma Kubernetes1.31 | Compose est analysable et les ressources respectent le schéma ; aucun déploiement sur cluster n'est effectué |

### Secrets

Un checkout superficiel ne permettrait pas d'examiner les anciens commits ; `fetch-depth:0` récupère l'historique. `--log-opts=--all` demande au scanner de parcourir les références disponibles. `--redact` évite d'imprimer la valeur d'un secret éventuel dans le journal. Le digest fixe le contenu de l'image du scanner, indépendamment d'un déplacement de tag.

Un échec de ce job interdit de qualifier la CI de réussie. Il peut aussi provenir du réseau ou d'un téléchargement d'image : lire la première erreur et distinguer un secret détecté d'un problème d'infrastructure. Ne pas désactiver le job pour obtenir artificiellement un statut vert.

### Java et tests

`actions/setup-java@v4` installe le JDK17 utilisé pour ce projet. Le cache Maven réduit les téléchargements des dépendances ; il ne remplace ni compilation ni tests. `-B` active le mode non interactif. La phase Maven `verify` exécute les phases précédentes, dont compilation, tests et empaquetage des applications Spring Boot.

`RUN_KAFKA_TESTS=true` active le test externe Kafka qui serait sinon ignoré. Le runner Ubuntu fournit un démon Docker ; Testcontainers lance un broker éphémère. Le test vérifie la réception et la déduplication d'un événement réel. Les tests ZooKeeper utilisent un serveur de test Curator et ne nécessitent pas de cluster externe.

Le step `upload-artifact` possède `if:always()` : les XML et rapports texte sont conservés même après un test échoué, dans la mesure où les rapports ont été produits. Ils restent disponibles sept jours via l'artefact **rapports-tests**. Lire les compteurs d'échecs, d'erreurs et d'ignorés : un test ignoré n'est pas un test réussi.

### Images

Chaque valeur de `matrix.module` crée un runner et un build indépendants. `fail-fast:false` conserve l'exécution des autres images lorsqu'une image échoue, ce qui facilite le diagnostic complet. Le Dockerfile compile avec Maven dans une étape de construction puis copie le JAR vers une image JRE17. `-DskipTests` dans le Dockerfile évite de répéter les tests : ils sont exécutés séparément dans `java`.

Le tag `:ci` reste local au runner. Il n'y a ni `docker login`, ni `docker push`, ni identifiant de registre. Construire une image ne démontre pas à lui seul un démarrage complet ; les preuves Compose du projet restent des vérifications distinctes.

### Configurations

`EPOCH=ci-validation` satisfait la variable obligatoire du fichier Compose uniquement pour son analyse. Il ne faut pas réutiliser cette époque pour démarrer des détenteurs de jetons réels. `docker compose config --quiet` ne lance aucun conteneur.

Les versions Python sont listées dans `scripts/requirements-validation.txt`. `scripts/validate-configs.py` valide les12 documents de `k8s/all.yaml`, refuse les champs inconnus en mode strict et n'appelle aucun cluster. Un schéma valide ne prouve pas l'existence d'une StorageClass, la disponibilité des images ni la capacité mémoire d'un cluster cible.

## Permissions, délais et confidentialité

`permissions:contents:read` limite le jeton automatique du workflow à la lecture des sources. Le pipeline n'a besoin d'aucun secret de registre, de cloud ou de cluster. Chaque job a un délai maximal explicite :10minutes pour audit/configurations,20minutes pour Java/images. Un job bloqué finit donc en échec visible.

Le dépôt doit rester privé. Les logs et artefacts restent soumis aux droits du dépôt, mais ne doivent quand même pas contenir de secrets. L'audit automatisé complète la revue des fichiers ; il ne remplace pas un jugement sur la sensibilité de documents ou de données personnelles.

## Consulter les résultats dans GitHub

1. Ouvrir le dépôt `ghommammahdi9/dining-philosophers` et vérifier la mention **Private**.
2. Ouvrir l'onglet **Actions** puis **Vérification du projet**.
3. Choisir l'exécution correspondant au bon commit et au bon déclenchement.
4. Lire l'état global puis les six jobs. Cliquer sur un job pour développer ses étapes et consulter ses logs.
5. En cas d'échec, ouvrir la première étape rouge et rechercher la première erreur utile ; le résumé final ne contient pas toujours la cause.
6. Pour les tests, revenir au résumé de l'exécution, section **Artifacts**, télécharger **rapports-tests** et lire les fichiers XML/texte Surefire.
7. Conserver l'URL de l'exécution, son SHA et sa conclusion pour le rapport de soutenance. Une capture de couleur verte sans commit ni date ne suffit pas à identifier ce qui a été testé.

Commandes équivalentes, depuis la racine ou en précisant `--repo` :

```bash
gh run list --repo ghommammahdi9/dining-philosophers --workflow ci.yml --limit 10
### Remplacer RUN_ID par l'identifiant affiché ci-dessus.
gh run watch RUN_ID --repo ghommammahdi9/dining-philosophers --exit-status
gh run view RUN_ID --repo ghommammahdi9/dining-philosophers
gh run view RUN_ID --repo ghommammahdi9/dining-philosophers --log-failed
gh run download RUN_ID --repo ghommammahdi9/dining-philosophers \
 --name rapports-tests --dir /tmp/dining-rapports-tests
```

`watch --exit-status` termine avec un code non nul si le run échoue. `view --log-failed` facilite l'analyse des étapes échouées. Le téléchargement dans `/tmp` évite de versionner involontairement les artefacts reçus.

## Corriger et relancer

Lire les logs, reproduire la cause localement lorsque possible, corriger la source ou le workflow, puis pousser un nouveau commit. Un nouveau run `push` contrôle alors le nouveau SHA. Pour un incident externe transitoire, relancer la même exécution peut suffire :

```bash
gh run rerun RUN_ID --repo ghommammahdi9/dining-philosophers --failed
```

Cette commande ne teste pas une modification locale non poussée. Une correction doit être commitée et poussée avant d'évaluer sa nouvelle exécution. Aucun échec ne doit être masqué avec `continue-on-error` sur les validations requises.

## Niveau de validation constaté

Les exécutions réelles et éventuels blocages de publication doivent être consignés dans [RESULTATS_GITHUB_ACTIONS.md](docs/RESULTATS_GITHUB_ACTIONS.md). Ce guide explique les opérations ; il ne constitue pas une preuve qu'un dépôt a été créé ou qu'un run distant a réussi.

Sources officielles : [déclenchement manuel](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow), [consultation des runs](https://docs.github.com/en/actions/monitoring-and-troubleshooting-workflows/monitoring-workflows/using-workflow-run-logs), [GitHub CLI : création de dépôt](https://cli.github.com/manual/gh_repo_create), [CLI : exécutions](https://cli.github.com/manual/gh_run), [Gitleaks](https://github.com/gitleaks/gitleaks).


<a id="ch21"></a>
## 21. Installation, exécution et dépannage Linux

### 15 — Guide Linux, du premier build aux expériences

Ce guide utilise le chemin réel `/home/cytech/IdeaProjects/dining-philosophers`. Sur une autre machine, remplacer uniquement ce chemin par celui du dépôt. Les « résultats attendus » décrivent le comportement à vérifier ; les résultats exécutés durant la réalisation sont exclusivement dans [RESULTATS_TESTS.md](docs/RESULTATS_TESTS.md).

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
### Terminal 1 : superviseur centralisé, trois fourchettes.
java -jar supervisor-service/target/supervisor-service-1.0.0.jar --server.port=8180 --app.count=3
### Terminal 2 : moniteur, événements HTTP pour cette expérience.
java -jar monitor-service/target/monitor-service-1.0.0.jar --server.port=8181 --app.kafka-enabled=false
### Terminal 3 : philosophe 0.
java -jar philosopher-service/target/philosopher-service-1.0.0.jar --server.port=8200 --app.id=0 --app.epoch=EPOQUE-COMMUNE --app.mode=spoiled
### Terminal 4 : philosophe 1.
java -jar philosopher-service/target/philosopher-service-1.0.0.jar --server.port=8201 --app.id=1 --app.epoch=EPOQUE-COMMUNE --app.mode=spoiled
### Terminal 5 : philosophe 2.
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
### Sur un superviseur neuf et sans boucles actives.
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
### Destructif pour les historiques Kafka/ZooKeeper et marqueurs de CE laboratoire.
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

Ces étapes nécessitent `kubectl` et Kind ou Minikube installés selon leurs documentations officielles. Elles ne sont pas présentées comme déjà exécutées si ces outils manquent dans [RESULTATS_TESTS.md](docs/RESULTATS_TESTS.md).

Avec Kind, depuis la racine :

```bash
kind create cluster --name dining
### Construire les trois images locales avant chargement.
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

### Ressources et éditeurs

Pour le laboratoire complet, prévoir à titre de recommandation pratique 4 cœurs, 8 Go de RAM et plusieurs Go de disque disponibles ; ce n'est pas un minimum mesuré. Les builds d'images et un cluster local peuvent exiger davantage. Les ports hôtes sont 8180, 8181, 8200–8202, 9092 et 2181. Vérifier `ss -ltnp` avant lancement.

Dans Visual Studio Code, ouvrir le dossier racine avec `code .`, installer le support Java et Maven si nécessaire, choisir un JDK 17 compatible et laisser importer les quatre modules. Utiliser les mêmes arguments que les commandes Java du présent chapitre pour les configurations de débogage. Ni VS Code ni IntelliJ ne sont requis à l'exécution terminal. Ne pas lancer deux configurations sur les mêmes ports.

Pour lancer via Maven après installation du réacteur avec `mvn install -DskipTests`, utiliser par exemple `mvn -pl supervisor-service spring-boot:run`, puis dans un autre terminal `mvn -pl monitor-service spring-boot:run`. Pour chaque philosophe, ajouter `-Dspring-boot.run.arguments="--server.port=8201 --app.id=1 --app.epoch=EPOQUE-COMMUNE --app.mode=spoiled"`, en adaptant port/id. Ne pas employer `-am spring-boot:run` pour essayer de lancer aussi la bibliothèque common. La méthode JAR et le script restent plus directs pour une cohorte complète.

Les procédures d'installation et de cluster sont des instructions à exécuter sur la machine cible ; elles ne sont pas de nouvelles validations réalisées pendant la rédaction. Pour Docker Ubuntu, employer le dépôt officiel décrit dans [l'installation Docker](https://docs.docker.com/engine/install/ubuntu/). Pour le client et le cluster local, suivre [kubectl Linux](https://kubernetes.io/docs/tasks/tools/install-kubectl-linux/) et [Kind](https://kind.sigs.k8s.io/docs/user/quick-start/) ; choisir des versions compatibles et vérifier leurs sommes de contrôle.

<a id="ch22"></a>
## 22. Suivre une exécution dans le code

### Trace token, du démarrage à l'écran

| Étape | Code à suivre | Mutation / communication |
|---|---|---|
| 1 | PhilosopherApplication.main → constructeur Philosopher | propriétés, garde, horloge et protocole local |
| 2 | PhilosopherController.start → Philosopher.start | active, soumission au pool |
| 3 | loop → transition THINKING | state, sequence, clock, Event |
| 4 | sleep puis transition HUNGRY | événement et début mesure d'attente |
| 5 | TokenProtocol.acquire → Admission.begin | own, séquence et timestamp fixe |
| 6 | PeerHttp.post → pair request | JSON, receive Lamport, requests et grants |
| 7 | acquire → admission.enter | tous accords, entered=true |
| 8 | move → prepare → deliver → receive | retrait owned, version, outbox, réception idempotente et ACK |
| 9 | addWait puis meal | EATING, sommeil, meals++, DONE |
| 10 | finally protocol.release | finish local puis tombstones distantes ; les jetons restent transférables |
| 11 | EventPublisher → journal | HTTP local ou Kafka ; erreurs comptées |
| 12 | DashboardController.dashboard → JavaScript refresh | états interrogés et historique affiché |

### Trace d'un calcul avec un Worker lent

GraphController.degrees reçoit le graphe ; Graph valide les sommets. GraphMaster.degrees calcule la référence puis partitions crée les tâches. execute soumet les futures. HttpWorkerTransport attend au plus son délai de lecture ; une tâche peut continuer chez le Worker lent après expiration. La tentative suivante utilise le même taskId sur une autre URL. GraphWorker.execute calcule ou reprend un cache identique. validateResult contrôle la forme, ResultCollector.accept insère au plus une fois. Le Master attend la barrière, assemble les sommets et compare la référence, puis met à jour ses métriques. La réponse tardive de l'ancien appel n'a aucun callback autonome d'agrégation.

### Trace d'une interruption centralisée

stop place le drapeau et interrompt worker ; Thread.sleep lève InterruptedException ; le finally de centralized tente release(id). La boucle préserve le signal d'interruption puis son finally remet active à false. Si la libération échoue, l'erreur doit être examinée ; le nettoyage Java ne transforme pas le réseau en transaction. Ne pas conclure de active=false que tous les autres processus ont confirmé leur état.


<a id="ch23"></a>
## 23. Tests, validation et résultats réels

### Résultats réellement obtenus — 8 décembre 2026

## Compilation et tests automatisés

Commande **effectivement exécutée depuis la racine** :

```bash
RUN_KAFKA_TESTS=true mvn -B clean verify
```

Résultat final : **BUILD SUCCESS, 45 tests, 0 échec, 0 erreur, 0 ignoré**. Durée Maven : **40,426 s**, fin le 08/12/2026 à 11:24:38 Europe/Paris. Preuve brute : [maven-final-verify.log](docs/evidence/maven-final-verify.log). [Résumé extrait des XML Surefire](docs/evidence/test-summary.json). Le test Kafka n'a pas été sauté : son activation explicite est indispensable pour le reproduire.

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
- Régression outbox : un donneur dont la boucle de dîner est inactive retente un ancien transfert lors d'une nouvelle demande de déplacement. Le test a échoué avant le correctif : [outbox-regression-red.log](docs/evidence/outbox-regression-red.log).
- Cycle de vie : cent démarrages/arrêts immédiats, refus de changer de mode et mesure de l'attente centralisée. Ce dernier contrôle a trouvé un compteur resté à zéro ; preuve rouge [central-wait-red.log](docs/evidence/central-wait-red.log), puis suite finale verte.
- HTTP réel : trois applications Spring Boot à ports distincts demandent simultanément, les trois progressent ; le récepteur d'événements vérifie l'absence de repas simultanés dans le scénario token. Ces contextes partagent une JVM de test ; l'exécution Compose ci-dessous fournit également trois processus isolés.
- ZooKeeper : serveur de test Curator réel, clients distincts, exclusion, arrêt du serveur/SUSPENDED et expiration réelle injectée par `KillSession`/LOST, interruption de l'ancien repas et acquisition avec nouvelle session. Cela ne démontre aucun fencing d'une ressource externe.
- Graphes : degrés orientés/non orientés, boucles, multiarêtes, frontières de partition, BFS avec cycles et références séquentielles, résultats dupliqués, Worker indisponible, réponse HTTP retardée après timeout et relance alternative.
- Moniteur : validation, tri, rétention, déduplication et API Spring Boot. Testcontainers lance un vrai broker Kafka, envoie deux fois le même événement et vérifie une seule entrée.

## Exécution locale et Compose

| Vérification réelle | Observation | Preuve |
|---|---|---|
| `scripts/run-local.sh spoiled`, démarrage via API, puis stop | Trois JVM philosophes : au moins 2 repas chacune ; dashboard HTTP200 ; arrêt des cinq services | [états](docs/evidence/local-spoiled-states.json), [lancement](docs/evidence/local-spoiled-launch.log), [arrêt](docs/evidence/local-spoiled-stop.log) |
| Même séquence en `locked` | Trois philosophes : 2 repas chacun | [états](docs/evidence/local-locked-states.json), [lancement](docs/evidence/local-locked-launch.log) |
| Images applicatives | Builds supervisor, monitor et philosopher réussis | [supervisor](docs/evidence/docker-supervisor-build.log), [monitor](docs/evidence/docker-monitor-build.log), [philosopher final](docs/evidence/docker-philosopher-final-build.log) |
| Compose, projet isolé `dining-audit` | Kafka/ZK disponibles, API santé UP ; 3 conteneurs philosophes progressent via HTTP et événements Kafka collectés | [santé](docs/evidence/compose-health.json), [trace](docs/evidence/compose-token-trace.json) |
| Arrêt de la cohorte token | Repas cumulés [99,101,103], états finaux inactifs sans erreur, 1218 événements dans le snapshot | [snapshot complet](docs/evidence/compose-token-final.json) |
| Recréation isolée après down sans suppression des volumes | Sortie78 et message de refus ; pas de réinitialisation d'un jeton | [résultat](docs/evidence/compose-guard-result.txt), [journal](docs/evidence/compose-guard-restart.log) |
| Healthchecks de l'image finale | 7 conteneurs de mesure observés healthy | [conteneurs](docs/evidence/measure-zookeeper-containers.json) |
| `python3 scripts/scenarios.py` | Chacun garde une fourchette, secondes prises refusées, deadlock=true ; annulation contrôlée puis toutes libres | [JSON](docs/evidence/deadlock-http.json), [sortie](docs/evidence/deadlock-http.log) |

Le contrôle des ports du script local a été corrigé : `SO_REUSEADDR` distingue un port libre ayant des connexions TCP TIME_WAIT d'un vrai serveur en écoute. Le relancement immédiat a ensuite fonctionné. Les commandes de fin de mission ont arrêté les cohortes créées ; aucune exposition publique n'a été effectuée. Les volumes des trois projets Compose expérimentaux sont conservés.

## Benchmarks de graphes : mesures réelles

Commande depuis la racine, avec Master accessible sur l'hôte et Workers nommés sur le réseau    Compose :

```bash
python3 scripts/benchmark.py \
  --workers http://philosopher-1:8080 http://philosopher-2:8080 \
  --sizes 100 1000 10000 --repeats 3
```

36 mesures vérifiées : 3 tailles × 2 opérations × 2 nombres de Workers × 3 répétitions, après un échauffement par configuration. Chaque graphe a 4 fois plus d'arcs que de sommets, générés avec graine20261208+n. [CSV brut](docs/evidence/benchmark-graph.csv), [métadonnées](docs/evidence/benchmark-graph.metadata.json), [console](docs/evidence/benchmark-graph-console.log).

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

Preuves : [jetons](docs/evidence/benchmark-token.json), [ZooKeeper](docs/evidence/benchmark-zookeeper.json). Script de reproduction :

```bash
python3 scripts/benchmark-coordination.py --seconds 12 --output docs/evidence/ma-mesure.json
```

La cohorte doit déjà être active et uniforme. Changer d'algorithme exige une nouvelle cohorte, pas un simple deuxième appel start. **Un paquet ZooKeeper n'est pas une requête HTTP** ; les deux lignes de comptage ne permettent pas un ratio direct de coût réseau. Les2 paquets observés pendant la phase token proviennent notamment de l'administration/healthchecks et ne signifient pas que le protocole token utilise ZooKeeper. Les attentes sont des échantillons de la dernière attente connue, pas la moyenne exacte de chaque repas. Durées aléatoires sans graine et fenêtre courte : comparaison exploratoire, sans démonstration de supériorité générale ni d'équité universelle. Tous les philosophes ont progressé dans les deux fenêtres.

## Déploiement, CI et blocages réels

- `EPOCH=validation docker compose config --quiet` : succès.
- Syntaxe Bash des lanceurs/healthcheck, compilation Python des scripts et `node --check` sur le JavaScript du tableau de bord : succès. Le dashboard a été servi via HTTP ; aucune validation visuelle dans un navigateur ni capture d'écran n'est revendiquée.
- `PYTHONPATH=/tmp/dining-validation python3 scripts/validate-configs.py` : **12 ressources Kubernetes valides en schéma1.31 strict**, [preuve](docs/evidence/kubernetes-schema-final.log). Dépendances épinglées dans `scripts/requirements-validation.txt` ; installation reproductible en environnement virtuel au chapitre12.
- Le téléchargement initial de kubeconform a rencontré des timeouts GitHub/GHCR : [preuve](docs/evidence/kubeconform-download.log). La solution de remplacement a réellement validé les schémas. Le workflow final utilise ce même validateur Python.
- `kubectl` et Kind/Minikube ne sont pas installés : **aucun déploiement sur cluster Kubernetes n'est vérifié**. Installer ces outils puis suivre `docs/15_GUIDE_EXECUTION.md` et `kubectl apply -f k8s/all.yaml`.
- **Aucun run GitHub Actions distant n'a été exécuté**. La compilation, les tests, les images et les validations équivalentes ont été exécutés localement. Un dépôt distant doit être choisi et publié volontairement par l'étudiant avant d'observer les checks.
- Une erreur initiale Testcontainers avec l'API Docker29 a été corrigée en épinglant `api.version=1.44` dans `monitor-service/src/test/resources/docker-java.properties` ; [trace initiale](docs/evidence/monitor-kafka-api-error.log). Le test réel final est vert.

Les fichiers `*red.log`, `*-error.log` et les premières étapes de compilation gardent les échecs de construction et régressions détectées ; leur présence n'est pas le résultat final. La commande finale et ses XML font référence. Les tests explorent des exécutions finies ; ils ne prouvent pas tous les entrelacements, toutes les pannes ni une disponibilité permanente. La progression du protocole token suppose des délais compatibles avec le budget métier30s, des processus coopératifs et aucune incarnation restaurée avec état perdu.

### Vérification exécutée pendant cette rédaction

Avant la nouvelle consigne de ne pas compiler pour les modifications Markdown, `RUN_KAFKA_TESTS=true mvn -B verify` a été exécuté et a terminé le 8 décembre 2026 à 15:21:47 Europe/Paris avec BUILD SUCCESS, durée Maven 50,690 s. Journal temporaire : `/tmp/dining-guide-maven-verify.log`. Les mesures historiques ci-dessus n'ont pas été rejouées ; aucune nouvelle campagne de performance n'est revendiquée.

Un test unitaire vérifie une règle isolée ; une intégration traverse plusieurs composants réels ; un test de concurrence impose ou observe des entrelacements ; un test de résilience injecte une perturbation ; un benchmark mesure des durées avec un protocole expérimental ; une vérification formelle explore ou prouve un modèle sous hypothèses. Ces niveaux ne se remplacent pas mutuellement. Un succès sur un nombre fini de traces ne constitue pas une preuve mathématique générale.

<a id="ch24"></a>
## 24. Questions de soutenance

### 18 — Préparer la soutenance

Les réponses ci-dessous expliquent le projet effectivement retenu et ses limites. Avant l'oral, reproduire les commandes du chapitre 15 et lire les preuves de [RESULTATS_TESTS.md](docs/RESULTATS_TESTS.md). Un résultat attendu n'est pas une mesure ; les exemples de séquences du chapitre 05 sont explicitement théoriques.

## Questions théoriques

### 1. Quel est le problème des philosophes ?

Des processus veulent utiliser plusieurs ressources exclusives pour progresser. Si chacun garde une ressource en attendant une autre, ils peuvent former un cycle d'attente. Le problème sert à distinguer correction d'une attribution individuelle, atomicité d'une paire et coordination entre mémoires séparées.

### 2. Pourquoi commencer par des philosophes « gâtés » ?

Ils exécutent le cycle de base sans ressource partagée : des repas simultanés y sont corrects. Cette étape permet de valider la machine à états, les durées, les événements et l'observation avant d'ajouter la coordination. Elle donne aussi un comportement de référence pour comprendre ce que l'exclusion mutuelle réduit.

### 3. Quelle différence entre processus et thread ?

Chaque JVM philosophe est un processus avec sa mémoire. À l'intérieur, le thread du cycle et les threads HTTP partagent les mêmes objets. Un verrou Java peut coordonner ces threads, mais ne touche pas ceux d'une autre JVM.

### 4. La concurrence nécessite-t-elle plusieurs cœurs ?

Non : un seul cœur peut alterner plusieurs threads entre une lecture et une écriture et produire une course. Plusieurs cœurs permettent en plus le parallélisme physique. Le raisonnement de correction doit couvrir les entrelacements, pas seulement la simultanéité matérielle.

### 5. Qu'est-ce qu'une machine à états dans ce code ?

Le philosophe passe de THINKING à HUNGRY puis EATING et revient après DONE. Les transitions structurent la boucle et produisent les événements. L'état affiché ne constitue pas une réservation : l'autorisation résulte de l'algorithme choisi.

### 6. Qu'est-ce qu'une section critique ?

C'est un bloc qui accède à un état partagé dont un invariant doit être préservé. Ici il faut vérifier les deux propriétaires et les affecter ensemble. Protéger seulement la dernière affectation laisse encore deux threads accepter une paire incompatible.

### 7. Que garantit `synchronized` ?

Sur une même instance, un seul thread exécute à la fois une section synchronisée utilisant son moniteur. La sortie et l'acquisition suivante établissent aussi une relation de visibilité mémoire. Cela ne protège pas une méthode non synchronisée qui accède au même tableau et ne coordonne pas deux processus.

### 8. Pourquoi `volatile` ne suffit-il pas pour deux fourchettes ?

Il ne fusionne pas plusieurs opérations en une opération atomique. Deux threads peuvent lire les valeurs récentes, conclure tous deux qu'elles sont libres et écrire ensuite. L'invariant de paire a besoin d'une section critique composée.

### 9. Que sont les quatre conditions de Coffman ?

Exclusion mutuelle, possession avec attente, absence de préemption et attente circulaire. Le scénario naïf permet les quatre : chacun garde sa gauche, attend sa droite et ne peut pas retirer celle d'un voisin. La réservation atomique casse la possession partielle suivie d'attente ; l'ordre de verrous casse le cycle.

### 10. Deadlock et starvation sont-ils identiques ?

Un deadlock bloque un ensemble de processus par dépendance circulaire. La starvation peut ne concerner qu'un demandeur continuellement dépassé alors que le reste du système progresse. Les solutions doivent donc traiter l'ordre d'accès, pas seulement éviter les cycles.

### 11. Un timeout prouve-t-il un deadlock ?

Non : un pair lent, une partition ou un CPU saturé donnent aussi une absence de réponse. Pour démontrer le scénario naïf, on montre les propriétaires et le cycle des attentes. Le timeout borne une expérience, mais ne constitue pas cette preuve structurelle.

### 12. Pourquoi ne pas comparer les heures des ordinateurs ?

Les horloges physiques peuvent être désynchronisées, ajustées ou retardées. Lamport donne un ordre compatible avec les dépendances des messages sans exiger une heure identique. Les dates physiques restent utiles à l'affichage, pas à l'arbitrage retenu.

### 13. Comment met-on à jour Lamport ?

Un événement local incrémente le compteur. Une réception horodatée t remplace L par `max(L,t)+1`. La mise à jour est protégée dans `LamportClock` pour éviter les pertes quand plusieurs threads reçoivent simultanément.

### 14. Que signifie happened-before ?

C'est l'ordre local d'un processus, l'envoi avant sa réception et la fermeture transitive de ces liens. Si a précède b selon cette relation, son horloge est plus petite. Deux événements sans lien dans les deux sens sont concurrents, même si leurs compteurs diffèrent.

### 15. Une horloge plus petite prouve-t-elle une causalité ?

Non : Lamport ne garantit que l'implication causalité vers ordre numérique. Le tri d'événements indépendants peut choisir un ordre sans les rendre causalement liés. Pour distinguer concurrence et causalité, une horloge vectorielle apporte plus d'information, avec un coût supplémentaire.

### 16. Comment départager deux demandes au même compteur ?

Le protocole compare le couple `(timestamp,idPhilosophe)`. L'unicité des identifiants assure un départage déterministe. La séquence et l'époque distinguent les tentatives et cohortes ; une retransmission conserve la priorité initiale.

## Questions sur le protocole HTTP

### 17. Pourquoi conserver des jetons si l'admission est déjà exclusive ?

Le sujet impose des droits exclusifs mobiles représentant les fourchettes. L'admission dit qui peut commencer à les collecter ; le magasin de jetons prouve où se trouvent les ressources requises. Un philosophe ne commence donc pas à manger après les seuls accords : il attend aussi les deux jetons.

### 18. Qui décide de l'admission ?

Tous les autres philosophes accordent ou diffèrent selon leur état local et la priorité de la demande. Aucun pair permanent ni le moniteur ne décide pour les autres. Le demandeur collecte tous les accords, ce qui le rend dépendant de la disponibilité de tous dans cette version.

### 19. Pourquoi avoir choisi Ricart–Agrawala comme principe ?

L'ordre Lamport et les réponses différées donnent un raisonnement clair d'exclusion mutuelle entre processus sans mémoire partagée. Le projet adapte le différé à HTTP par répétition d'une demande identifiée. Le polling augmente le nombre de messages par rapport à la version à réponse différée unique.

### 20. Quelles fourchettes un demandeur reçoit-il ?

La règle automatique choisit F0 et F1, les deux plus petits identifiants, indépendamment de la position du philosophe. Elle satisfait l'absence de contrainte de voisinage. Elle ne cherche pas à utiliser toutes les paires disponibles : ce choix et l'admission globale limitent le débit à un repas.

### 21. Quelle limite de parallélisme assumez-vous ?

Un seul repas est admis en mode jetons, même si N permettrait plusieurs paires disjointes. La contrepartie est une preuve d'absence de réservation circulaire plus simple. Une optimisation devrait conserver l'unicité et l'équité tout en coordonnant les paires disjointes, et demanderait une nouvelle validation.

### 22. Pourquoi HTTP ne garantit-il pas un FIFO global ?

Les messages utilisent plusieurs connexions et plusieurs handlers peuvent travailler en parallèle. TCP ordonne les octets d'une connexion, pas toutes les opérations de toutes les connexions. Les identifiants, versions et tombstones rendent le protocole indépendant de cet ordre d'arrivée.

### 23. Quelle est l'identité d'une demande ?

Époque, identifiant du philosophe et numéro de séquence identifient la tentative ; le timestamp initial fixe sa priorité. Une retransmission renvoie cette même demande, pas une demande à priorité fraîche. Un accord reçu pour une ancienne tentative ne peut donc pas autoriser la suivante.

### 24. Pourquoi mémoriser les demandes terminées ?

Un REQUEST peut arriver après son RELEASE à cause de délais différents. Sans trace de fin, il pourrait rouvrir une attente fantôme. `completed` mémorise la plus grande séquence terminée par pair et rejette les messages plus anciens.

### 25. Quelle ligne est décisive dans `TokenStore.prepare` ?

La suppression du jeton d'`owned` précède la création/envoi du transfert. La source cesse ainsi de l'utiliser avant que la cible puisse l'accepter. La période en transit peut réduire la disponibilité, mais aucun timeout ne réinsère arbitrairement ce droit.

### 26. Que se passe-t-il si la cible reçoit mais que son ACK se perd ?

La source garde le transfert en outbox et retransmet le même identifiant et la même version. La cible reconnaît la version déjà traitée et répond sans recréer un droit. La source n'utilise pas le jeton pendant cette incertitude.

### 27. Pourquoi utiliser des versions en plus d'un identifiant de transfert ?

Le magasin conserve la version maximale déjà vue pour chaque jeton, ce qui reconnaît une vieille copie même après plusieurs déplacements. L'identifiant déterministe est validé et corrèle la source, la cible et la génération ; il n'est pas nécessaire de conserver tous les anciens identifiants. Une copie de génération précédente ne doit pas réactiver une possession après son départ.

### 28. Que signifie idempotence ?

Répéter la même opération a le même effet métier que l'effectuer une fois. Le transfert répété ne crée pas deux jetons et la fin répétée ne recrée pas une demande. L'absence de doublons réseau n'est pas nécessaire ; c'est l'effet qui doit être unique.

### 29. Le protocole est-il disponible pendant une partition ?

Pas nécessairement : obtenir tous les accords et certains jetons peut devenir impossible. Il choisit de bloquer ou d'annoncer l'erreur plutôt que de deviner que l'autre côté a perdu ses droits. La sûreté n'est donc pas confondue avec disponibilité permanente.

### 30. Quelle équité pouvez-vous défendre ?

Dans le modèle abstrait sans abandon, sous membership fixe, processus coopératifs, repas finis et livraison éventuelle, la priorité empêche les dépassements indéfinis par de nouvelles demandes informées. L'application réelle abandonne cependant après 30 secondes pour admission et collecte puis passe en ERROR. Sa progression suppose donc des demandes non annulées et des délais compatibles avec cette borne ; la livraison éventuelle seule ne garantit pas un repas. Les tests observent la progression dans leurs conditions, sans prouver une absence de famine sous délais arbitraires.

### 31. Pourquoi ne pas expirer un jeton après dix secondes ?

Une JVM peut être suspendue ou isolée tout en détenant le droit. À son retour, une réattribution par timeout produirait deux détenteurs. Le timeout est un outil d'attente, pas une preuve permettant de créer une ressource exclusive.

### 32. Peut-on redémarrer seulement P0 ?

Pas en réinitialisant son état mémoire en mode jetons : F0 peut déjà être chez P2. Le laboratoire bloque les incarnations réutilisant un état initial dangereux et demande une nouvelle cohorte complète avec une nouvelle époque après extinction de l'ancienne. Une vraie reprise demanderait un journal durable et un protocole de récupération.

### 33. L'époque suffit-elle si une ancienne JVM reste vivante ?

Non : les messages étrangers peuvent être rejetés, mais une ancienne activité pourrait encore agir sur une ressource externe non protégée. La procédure exige l'extinction des anciens processus et, en production, une validation de génération côté ressource. L'époque n'est pas une baguette magique de fencing.

### 34. Pourquoi ne pas garder le verrou Java pendant un POST HTTP ?

Un handler de réponse ou une autre demande peut avoir besoin du même verrou pour progresser. Attendre le réseau sous ce verrou introduirait un cycle local-réseau artificiel et dégraderait la disponibilité. Le code prépare les transitions sous verrou puis effectue l'appel à l'extérieur.

## ZooKeeper et graphes

### 35. Qu'est-ce qu'un znode éphémère séquentiel ?

C'est une entrée ZooKeeper liée à une session, dont le nom reçoit un suffixe ordonné à la création. L'éphémère facilite le retrait après expiration de session ; le séquentiel permet une file. La suppression dépend de la session constatée par le service, pas d'un timer Java arbitraire côté voisin.

### 36. Quel intérêt d'attendre son prédécesseur dans la recette de verrou ?

Cela évite de réveiller tous les demandeurs à chaque libération. Un changement du prédécesseur déclenche la relecture pertinente. Le watcher indique qu'il faut revalider l'état, pas qu'on détient automatiquement le verrou.

### 37. Comment éviter le deadlock avec deux verrous ZooKeeper ?

Tous acquièrent F0 avant F1 et libèrent en sens inverse. Une attente ne peut donc aller que vers un rang supérieur, ce qui empêche un cycle. Le nettoyage rend F0 si F1 n'est pas obtenu ou si une exception survient.

### 38. Que fait le code sur SUSPENDED ou LOST ?

Il considère la session inutilisable et demande l'interruption du repas simulé. Une reconnexion n'autorise pas à reprendre un ancien droit sans réacquisition. Pour une écriture externe, l'interruption coopérative seule ne suffit pas : la ressource doit contrôler un fencing.

### 39. ZooKeeper garantit-il une disponibilité absolue ?

Non : son ensemble a besoin d'un quorum et ses clients peuvent perdre leur session. Le serveur unique de laboratoire n'est même pas hautement disponible. On compare donc des garanties de coordination et une configuration donnée, sans prétendre tolérer toute panne.

### 40. Qui est le Master dans ce projet ?

L'instance philosophe dont on appelle l'API de graphe. Son `GraphMaster` partitionne et distribue les tâches ; les autres philosophes exécutent `GraphWorker`. Le Master des graphes n'est pas un coordinateur des jetons et n'est pas un microservice séparé.

### 41. Comment partitionnez-vous les degrés ?

Chaque sommet a un propriétaire logique unique, selon sa position répartie entre les partitions. Le Worker reçoit les arêtes incidentes nécessaires à ses sommets. Les résultats se réunissent par identifiant de sommet et le Master refuse une revendication doublée.

### 42. Une arête entre deux partitions est-elle comptée deux fois ?

Elle peut être transmise dans les deux partitions, mais chacune ne compte que l'incidence de son sommet propriétaire. Pour une arête non orientée u-v, cela produit exactement une unité pour u et une pour v. Ne pas supprimer l'une des incidences sous prétexte de déduplication.

### 43. Quelles conventions pour les boucles et multiarêtes ?

Une boucle non orientée ajoute deux au degré de son sommet ; une boucle orientée ajoute une entrée et une sortie. Les arêtes parallèles restent des occurrences distinctes et contribuent chacune. Le contrat du graphe conserve donc la liste des arêtes au lieu de la transformer en ensemble.

### 44. Pourquoi l'identifiant de tâche est-il indispensable ?

Un Worker peut recevoir une tâche, calculer, puis perdre sa réponse ; le Master la relance. Les deux résultats peuvent arriver. La collection accepte une seule fois le résultat correspondant à la tâche attendue, évitant les doubles agrégations et les réponses d'un ancien calcul.

### 45. Quand pouvez-vous relancer une tâche sans risque ?

Lorsque le calcul est pur pour sa partition et que l'agrégation est idempotente par tâche. Les degrés et l'expansion d'une frontière répondent à ce modèle. Une tâche qui débiterait un compte ou modifierait un système externe demanderait des garanties supplémentaires.

### 46. Comment le BFS distribué traite-t-il les cycles ?

Le Master conserve `visited`. Les Workers développent la frontière du niveau ; le Master unit les voisins, retire ceux déjà visités, puis crée le niveau suivant. Le cycle 0→1→2→0 ne réintroduit pas 0 indéfiniment.

### 47. Quelle est la condition d'arrêt du BFS ?

On arrête lorsque la cible est découverte ou lorsque la nouvelle frontière est vide. Le cas source=cible est accessible par un chemin de longueur zéro. L'absence de nouvelle frontière après traitement complet d'un niveau prouve qu'aucun sommet supplémentaire n'est atteignable dans le graphe fourni.

### 48. Comment vérifiez-vous les résultats distribués ?

Une implémentation séquentielle indépendante calcule la référence. Les tests comparent les degrés complets et le booléen d'accessibilité sur graphes ciblés et générés. Les réponses API exposent également la comparaison ; un désaccord ne doit pas être masqué comme un succès.

### 49. Que représentent speedup et efficacité ?

Le speedup vaut `T_séquentiel / T_parallèle` et l'efficacité ce speedup divisé par le nombre de Workers. Pour de petits graphes, sérialisation, HTTP, partitionnement et barrières peuvent rendre le speedup inférieur à 1. Il faut donner les tailles, répétitions et machines avec les chiffres.

### 50. Que dit la loi d'Amdahl ici ?

Si une fraction f reste séquentielle, le gain idéal avec p unités est borné par `1/(f+(1-f)/p)`. Le Master, les partitions, l'agrégation et les niveaux BFS imposent du travail et des barrières séquentiels. Le coût réseau réel ajoute encore du temps à cette borne idéale.

## Outils, tests et limites

### 51. Kafka est-il indispensable au protocole de jetons ?

Non : ses communications restent HTTP. Kafka transporte les événements d'observation afin de découpler les producteurs du consommateur et permettre des relectures. Une panne de Kafka dégrade l'historique, mais ne doit pas donner une autorisation de repas.

### 52. Que garantissent les partitions Kafka sur l'ordre ?

Un ordre existe dans chaque partition. La clé philosophe dirige ses événements vers une partition pour une topologie donnée ; plusieurs partitions ne créent pas un ordre global. Lamport et les identifiants restent nécessaires pour une présentation cohérente et la déduplication métier.

### 53. Pourquoi le moniteur déduplique-t-il ?

Une livraison répétée est possible avec retries et consommation au moins une fois. `EventJournal` conserve une entrée par `eventId` tant qu'elle reste dans sa fenêtre mémoire. Cette fenêtre bornée et le redémarrage limitent la garantie ; ce n'est pas une base d'historique durable.

### 54. Image, conteneur et VM : quelles différences ?

L'image est un modèle versionné de fichiers ; le conteneur en exécute des processus isolés avec le noyau hôte. Une VM possède un noyau invité sur une virtualisation matérielle. Ni le conteneur ni la VM ne récupèrent automatiquement les champs Java d'un processus terminé.

### 55. Pourquoi les pairs utilisent-ils des DNS différents dans Compose ?

Dans un conteneur, localhost désigne ce conteneur. P0 doit donc contacter `philosopher-1:8080`, tandis que le navigateur de l'hôte utilise localhost:8201. Les ports publiés et les ports internes sont deux espaces différents.

### 56. Kubernetes peut-il réparer un jeton perdu en redémarrant un Pod ?

Non : il rétablit un processus selon une spécification, pas son ancien invariant métier. Le StatefulSet stabilise le nom ; les marqueurs empêchent une réinitialisation dangereuse. Une reprise automatique correcte demanderait une persistance et un protocole supplémentaires.

### 57. Que prouvent JUnit, Mockito et Testcontainers chacun ?

JUnit exécute les assertions ; Mockito contrôle une dépendance pour produire des scénarios précis ; Testcontainers lance une vraie dépendance comme Kafka. Un mock ne prouve pas l'intégration HTTP, et un conteneur Kafka unique ne teste pas toutes les pannes de réplication. Les outils se complètent.

### 58. Pourquoi les tests de concurrence utilisent-ils des barrières ?

Elles imposent l'ordre des étapes qui provoque une course au lieu d'espérer un changement de thread. Le test devient reproductible et démontre un contre-exemple concret. Les tests de la version protégée observent aussi les autorisations pendant les repas, pas seulement le tableau final.

### 59. Que fait réellement la CI ?

Elle récupère les sources, prépare Java, compile et teste, construit les images et vérifie les configurations. Les rapports sont archivés pour diagnostiquer. Un fichier workflow présent n'est pas une exécution réussie ; ce projet ne prétend pas avoir déployé un service public.

### 60. Quelles limites présentez-vous spontanément au jury ?

Admission sérialisante, mémoire volatile, membership fixe, absence de reprise individuelle des jetons, disponibilité non garantie sous partition et absence de fencing externe industriel. Le Master conserve le graphe en mémoire et les benchmarks locaux ne représentent pas un grand cluster. Présenter ces limites précise le domaine de validité au lieu de réduire la valeur des tests réellement faits.


### Complément de méthode pour les 60 réponses précédentes

Chaque réponse précédente constitue la formulation orale et son raisonnement initial. Pour l'approfondir, suivre la classe citée dans les chapitres 4 à 7, fabriquer un cas normal et un cas de panne, puis répondre à la relance : « quelle hypothèse exacte permet cette conclusion ? ». Les questions suivantes ajoutent des situations pratiques distinctes.

#### 61. Comptez les processus du laboratoire ?

**Catégorie :** Microservices. **Réponse orale :** Trois philosophes, un superviseur et un moniteur donnent cinq processus applicatifs ; Kafka et ZooKeeper portent le total Compose à sept.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [compose.yaml](compose.yaml) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 62. Montrez où se trouve le Master ?

**Catégorie :** Architecture. **Réponse orale :** GraphMaster est un bean du philosophe ; il utilise le même serveur et le même JAR.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [GraphMaster.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphMaster.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 63. Pourquoi Forks n’est-il pas un bean Service ? ?

**Catégorie :** Spring. **Réponse orale :** Le contrôleur le construit explicitement ; Spring gère le contrôleur, qui possède cet objet.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [ForksController.java](supervisor-service/src/main/java/fr/cytech/supervisor/ForksController.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 64. Expliquez le redémarrage du moniteur ?

**Catégorie :** Pratique. **Réponse orale :** Son journal mémoire disparaît ; les offsets Kafka déjà validés ne sont pas automatiquement remis à zéro.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [EventJournal.java](monitor-service/src/main/java/fr/cytech/monitor/EventJournal.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 65. Expliquez la dernière attente affichée ?

**Catégorie :** Pratique. **Réponse orale :** waitMillis est la dernière acquisition terminée, pas un chronomètre de la faim actuelle.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Philosopher.java](philosopher-service/src/main/java/fr/cytech/philosopher/Philosopher.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 66. Expliquez le défaut du détecteur canonique ?

**Catégorie :** Pratique. **Réponse orale :** La boucle naïve peut rester dans available=false sans appeler one, donc sans mettre waiting à true.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Forks.java](supervisor-service/src/main/java/fr/cytech/supervisor/Forks.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 67. Expliquez les limites du précontrôle de cohorte ?

**Catégorie :** Pratique. **Réponse orale :** Les vérifications et les POST sont successifs ; une panne intermédiaire peut produire un démarrage partiel.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [DashboardController.java](monitor-service/src/main/java/fr/cytech/monitor/DashboardController.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 68. Expliquez la portée du cache Worker ?

**Catégorie :** Pratique. **Réponse orale :** Il est borné ; après éviction un calcul pur peut être refait sans modifier un résultat global.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [GraphWorker.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphWorker.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 69. Expliquez la version maximale des jetons ?

**Catégorie :** Pratique. **Réponse orale :** Elle reste mémorisée après transfert pour empêcher une ancienne copie de réactiver une possession.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenStore.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenStore.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 70. Expliquez les marqueurs de sécurité ?

**Catégorie :** Pratique. **Réponse orale :** Ils empêchent une seconde initialisation ; ils ne restaurent aucune map de droits.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenBootGuard.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenBootGuard.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 71. Expliquez la clé Kafka ?

**Catégorie :** Pratique. **Réponse orale :** Le producteur utilise l’id philosophe en chaîne pour choisir une partition ; cela ne supprime pas les doublons.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [EventPublisher.java](philosopher-service/src/main/java/fr/cytech/philosopher/EventPublisher.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 72. Expliquez l’éviction du journal ?

**Catégorie :** Pratique. **Réponse orale :** La plus ancienne insertion sort, pas nécessairement la plus petite horloge logique.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [EventJournal.java](monitor-service/src/main/java/fr/cytech/monitor/EventJournal.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 73. Expliquez les Workers malveillants ?

**Catégorie :** Pratique. **Réponse orale :** La validation de forme ne prouve pas chaque valeur ; le modèle suppose des participants coopératifs.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [GraphMaster.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphMaster.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 74. Montrez Admission.begin et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode crée une seule demande et fixe sa priorité. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Admission.java](philosopher-service/src/main/java/fr/cytech/philosopher/Admission.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 75. Montrez Admission.request et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode mémorise et décide l’accord selon la priorité. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Admission.java](philosopher-service/src/main/java/fr/cytech/philosopher/Admission.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 76. Montrez Admission.release et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode mémorise la séquence terminée sans annuler une nouvelle demande. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Admission.java](philosopher-service/src/main/java/fr/cytech/philosopher/Admission.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 77. Montrez Admission.enter et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode marque l’entrée après collecte des accords par le protocole. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Admission.java](philosopher-service/src/main/java/fr/cytech/philosopher/Admission.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 78. Montrez Admission.finish et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode retire la demande locale et quitte l’admission. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Admission.java](philosopher-service/src/main/java/fr/cytech/philosopher/Admission.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 79. Montrez TokenStore.prepare et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode retire le droit avant tout envoi et conserve un transfert stable. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenStore.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenStore.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 80. Montrez TokenStore.receive et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode valide époque et version avant acceptation. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenStore.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenStore.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 81. Montrez TokenStore.acknowledged et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode retire seulement le transfert confirmé de l’outbox. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenStore.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenStore.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 82. Montrez TokenProtocol.flush et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode retente les transferts existants sans recréer de droits. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenProtocol.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenProtocol.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 83. Montrez TokenProtocol.move et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode exige un accord d’admission avant de préparer un déplacement. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenProtocol.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenProtocol.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 84. Montrez TokenProtocol.acquire et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode attend tous les accords puis les jetons 0 et 1. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenProtocol.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenProtocol.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 85. Montrez TokenProtocol.release et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode tente trois confirmations par pair puis signale une erreur. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [TokenProtocol.java](philosopher-service/src/main/java/fr/cytech/philosopher/TokenProtocol.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 86. Montrez PeerHttp.post et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode compte une tentative et effectue une requête synchrone bornée. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [PeerHttp.java](philosopher-service/src/main/java/fr/cytech/philosopher/PeerHttp.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 87. Montrez Philosopher.transition et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode modifie l’état et crée l’événement avant publication hors verrou. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Philosopher.java](philosopher-service/src/main/java/fr/cytech/philosopher/Philosopher.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 88. Montrez Philosopher.meal et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode suppose l’acquisition réalisée et simule un repas. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Philosopher.java](philosopher-service/src/main/java/fr/cytech/philosopher/Philosopher.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 89. Montrez Philosopher.stop et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode demande une interruption coopérative. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Philosopher.java](philosopher-service/src/main/java/fr/cytech/philosopher/Philosopher.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 90. Montrez Philosopher.close et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode arrête l’exécuteur et ferme le client ZooKeeper. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Philosopher.java](philosopher-service/src/main/java/fr/cytech/philosopher/Philosopher.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 91. Montrez ZooKeeperDining.eat et justifiez sa frontière ?

**Catégorie :** Lecture du code. **Réponse orale :** Cette méthode acquiert les chemins dans l’ordre et libère en sens inverse. Il faut examiner son appelant et distinguer l’invariant local de la garantie réseau.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [ZooKeeperDining.java](philosopher-service/src/main/java/fr/cytech/philosopher/ZooKeeperDining.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 92. Pourquoi le port interne reste 8080 ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Chaque conteneur possède son espace réseau ; la publication hôte distingue les instances.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [compose.yaml](compose.yaml) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 93. Pourquoi EXPOSE ne publie pas un port ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** C’est une métadonnée de l’image ; ports dans Compose configure la publication.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Dockerfile](Dockerfile) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 94. Pourquoi le build Docker saute les tests ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** La CI Java les exécute séparément ; construire une image ne constitue pas une validation métier.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Dockerfile](Dockerfile) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 95. Pourquoi OnDelete ne restaure pas l’état ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Il contrôle les mises à jour des Pods, pas la mémoire Java perdue.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [all.yaml](k8s/all.yaml) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 96. Pourquoi le Service philosophe est headless ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Les messages ciblent des identités précises via leurs noms DNS ordinaux.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [all.yaml](k8s/all.yaml) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 97. Pourquoi une probe TCP ne prouve pas un repas ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Elle vérifie une connexion, pas les accords ni les ressources.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [all.yaml](k8s/all.yaml) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 98. Pourquoi aucune CD distante n’est démontrée ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Le workflow construit et valide sans publier d’image ni appliquer de manifeste.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [ci.yml](.github/workflows/ci.yml) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 99. Pourquoi six jobs effectifs ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** La matrice des trois images ajoute trois exécutions aux trois autres jobs.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [ci.yml](.github/workflows/ci.yml) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 100. Pourquoi conserver les rapports après échec ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** if always permet de diagnostiquer assertions et erreurs sans masquer le statut du job.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [ci.yml](.github/workflows/ci.yml) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 101. Pourquoi comparer aussi une référence Python ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Elle contrôle les valeurs via une autre implémentation ; sa vitesse n’est pas le dénominateur du speedup Java.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [benchmark.py](scripts/benchmark.py) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 102. Pourquoi les numéros de sommets ne donnent pas la partition ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Le partitionnement emploie la position dans vertices modulo le nombre de Workers.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [GraphMaster.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphMaster.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 103. Pourquoi la boucle compte deux incidences ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Une boucle possède deux extrémités au même sommet ; elle ajoute deux au total.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [GraphAlgorithms.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphAlgorithms.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 104. Pourquoi ne pas supprimer les multiarêtes ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Le contrat les conserve ; chaque occurrence contribue aux degrés.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Graph.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/Graph.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 105. Pourquoi une tâche vide peut disparaître ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Aucun sommet sélectionné dans cette partition ne nécessite un appel Worker.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [GraphMaster.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphMaster.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 106. Pourquoi le Worker sérialise ses appels ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** execute est synchronisée sur toute la méthode ; le parallélisme vient de plusieurs instances.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [GraphWorker.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/GraphWorker.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 107. Pourquoi une annulation locale ne tue pas le calcul distant ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** L’expiration du client ne constitue pas une commande coopérative d’annulation au Worker.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [HttpWorkerTransport.java](philosopher-service/src/main/java/fr/cytech/philosopher/graph/HttpWorkerTransport.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 108. Pourquoi ne pas changer de mode au bouton ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Les ressources et hypothèses de la cohorte sont fixées au démarrage ; start refuse le changement.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Philosopher.java](philosopher-service/src/main/java/fr/cytech/philosopher/Philosopher.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 109. Pourquoi un faux événement est accepté en laboratoire ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** L’ingestion valide des champs, pas une signature ni une transition prouvée du philosophe.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [EventJournal.java](monitor-service/src/main/java/fr/cytech/monitor/EventJournal.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 110. Pourquoi le topic configurable peut être mal raccordé ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Le listener est paramétrable tandis que le publisher utilise un nom littéral.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [KafkaEvents.java](monitor-service/src/main/java/fr/cytech/monitor/KafkaEvents.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 111. Pourquoi le script teste les ports ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Il évite une cohorte partiellement lancée sur des ports déjà occupés.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [run-local.sh](scripts/run-local.sh) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 112. Pourquoi le script vérifie les PID ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Un PID peut être réutilisé ; le script vérifie aussi le répertoire et la commande.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [stop-local.sh](scripts/stop-local.sh) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 113. Pourquoi choisir une époque commune ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Les messages étrangers sont rejetés ; trois époques différentes empêchent la coordination.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [Admission.java](philosopher-service/src/main/java/fr/cytech/philosopher/Admission.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 114. Pourquoi ne pas publier automatiquement le dépôt ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** La rédaction n’implique pas une publication distante ; l’état réel doit rester distingué de la procédure.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [RESULTATS_GITHUB_ACTIONS.md](docs/RESULTATS_GITHUB_ACTIONS.md) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 115. Pourquoi l’état actuel peut différer du dernier événement ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Les cartes lisent les pairs par HTTP alors que les événements arrivent par un canal retardable.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [DashboardController.java](monitor-service/src/main/java/fr/cytech/monitor/DashboardController.java) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 116. Que changer en production en priorité ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Journal durable, reprise cohérente, authentification, fencing externe, infrastructure répliquée et nouvelle validation sont nécessaires.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [17_RESILIENCE.md](docs/17_RESILIENCE.md) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?

#### 117. Que signifie apprendre grâce à ce projet ?

**Catégorie :** Questions pratiques et pièges. **Réponse orale :** Savoir expliquer une décision, construire un contre-exemple et reproduire un résultat sous ses hypothèses est plus utile que mémoriser le discours.

**Approfondissement :** suivre le chemin concerné dans le code et son invariant, puis considérer une interruption entre deux étapes. La garantie ne doit pas être étendue à une autre instance ou à une reprise avec mémoire perdue sans mécanisme supplémentaire.

**Exemple et référence :** ouvrir [projet.txt](docs/source/projet.txt) dans le laboratoire à trois philosophes, repérer l’opération décrite et comparer son état avant/après. **Relance :** quel changement de configuration ou quelle panne rendrait votre conclusion invalide ?



#### 118. Peut-on déduire une causalité de deux compteurs différents ?

**Réponse orale et approfondissement :** Non. Lamport implique que la causalité entraîne un ordre numérique, mais la réciproque est fausse. Deux événements indépendants peuvent porter 2 et 9. Pour répondre, dessiner les liens envoi/réception plutôt que trier seulement les nombres.

**Exemple :** appliquer ce raisonnement à la cohorte de trois philosophes et comparer les observations aux transitions décrites. **Code ou preuve :** [LamportClock.java](common/src/main/java/fr/cytech/common/LamportClock.java). **Relance :** quelle observation supplémentaire permettrait de renforcer votre conclusion ?

#### 119. Comment distinguer délai réseau et interblocage ?

**Réponse orale et approfondissement :** Un timeout ne distingue pas ces causes. Pour le naïf, montrer les propriétaires et le cycle des ressources attendues. Pour token, inspecter accords manquants et transferts incertains avant de conclure.

**Exemple :** appliquer ce raisonnement à la cohorte de trois philosophes et comparer les observations aux transitions décrites. **Code ou preuve :** [Forks.java](supervisor-service/src/main/java/fr/cytech/supervisor/Forks.java). **Relance :** quelle observation supplémentaire permettrait de renforcer votre conclusion ?

#### 120. Que doit conserver une preuve expérimentale ?

**Réponse orale et approfondissement :** La commande, la version du code, les hypothèses, les entrées, les compteurs et les mesures brutes. Un résultat attendu ou un YAML présent ne prouve aucune exécution distante.

**Exemple :** appliquer ce raisonnement à la cohorte de trois philosophes et comparer les observations aux transitions décrites. **Code ou preuve :** [RESULTATS_TESTS.md](docs/RESULTATS_TESTS.md). **Relance :** quelle observation supplémentaire permettrait de renforcer votre conclusion ?

<a id="ch25"></a>
## 25. Démonstration progressive de 18 minutes


Préparer dépendances et images avant l'oral. Ne pas consacrer la séance aux téléchargements. Les preuves enregistrées sont un secours à annoncer comme tel, jamais une exécution en direct.

| Minutes | Action et fichier à ouvrir | Discours, résultat attendu et secours |
|---|---|---|
| 0–2 | Architecture du guide, compose.yaml | Compter services, instances et rôles ; sans infrastructure, dessiner les frontières mémoire. |
| 2–4 | run-local.sh spoiled, POST cohort start ; Philosopher.loop | Montrer indépendance et événements ; secours : états local-spoiled archivés. |
| 4–6 | Cohorte naïve neuve sans boucles, scenarios.py ; Forks.one | Cycle de Coffman et différence avec une course ; secours : deadlock-http.json. |
| 6–8 | ForksTest et pairLocked | Montrer barrière unsafe puis test/réservation atomique ; secours : code et rapports déjà produits. |
| 8–11 | Nouvelle cohorte token ; Admission et TokenStore.prepare | Priorité, deux droits, retrait avant envoi et ACK perdu ; secours : compose-token-trace.json. |
| 11–12 | ZooKeeperDining.eat | Ordre des locks et session ; montrer preuve ZooKeeper si démarrage trop long. |
| 12–15 | Deux curl graphes du chapitre 7 ; GraphMaster.partitions | Compter incidences et suivre BFS ; secours : calcul manuel du graphe à quatre sommets. |
| 15–16 | EventPublisher, KafkaEvents, topic Kafka | HTTP décide, Kafka observe ; secours : record archivé et schéma exact. |
| 16–17 | k8s/all.yaml et ci.yml | Schéma validé ≠ cluster déployé ; CI préparée ≠ run distant. |
| 17–18 | Tableau benchmark et limites | Deux Workers peuvent aider sans battre la référence séquentielle ; conclure sur les hypothèses, pas un gain universel. |

Pour chaque transition de mode, arrêter la cohorte entière avec `./scripts/stop-local.sh`, puis lancer le nouveau mode avec `./scripts/run-local.sh MODE`. Montrer l'ouverture des classes pendant les attentes. Une panne de démonstration se justifie par les logs et le contrat, pas en supprimant un marqueur pour forcer un redémarrage dangereux.


<a id="ch26"></a>
## 26. Parcours d’apprentissage personnalisé


| Étape | Lire / ouvrir | Expérience et critère avant de continuer |
|---|---|---|
| 1 | Chapitres 1–3, pom.xml | Dessiner cinq processus ; distinguer type, instance, thread et conteneur. |
| 2 | 4, 8, 9 ; Philosopher | Lancer spoiled, suivre un événement et expliquer DONE. |
| 3 | 5, 10–12, 15 ; ForksTest | Prédire la course et le cycle ; placer précisément la section critique. |
| 4 | 13 et LamportClock/Admission | Calculer trois réceptions et expliquer priorité sans heure physique. |
| 5 | TokenStore/TokenProtocol, chapitres 13 et 22 | Expliquer ACK perdu puis ancienne copie après retransfert sans recréer un droit. |
| 6 | 14 et ZooKeeperDining | Expliquer session, watcher, ordre et limite du fencing. |
| 7 | 7, 17 ; GraphMaster/Worker | Calculer manuellement degrés/BFS, puis vérifier par curl. |
| 8 | 16, 18–21 ; configurations | Expliquer les deux DNS, ports, Kafka et les niveaux de validation CI/Kubernetes. |
| 9 | 23–25 | Répondre sans lire, ouvrir une classe à la demande et refaire la démonstration chronométrée. |

**Trois jours.** Jour 1 : étapes 1–3, exécutions locales et vingt questions sur les bases. Jour 2 : étapes 4–7, traces de jetons, panne incertaine et graphes à la main. Jour 3 : outils, résultats, limites et deux répétitions de soutenance avec questions aléatoires. Chaque soir, expliquer cinq notions à voix haute sans support et noter les points incertains.

**Quelques heures.** 30 min architecture et cycle ; 45 min concurrence et trois méthodes Forks ; 60 min admission/transfert/ACK et limites ; 30 min graphes ; 30 min commandes et résultats ; 20 min démonstration. Priorité absolue : savoir pourquoi un timeout ne recrée pas un jeton, pourquoi Master n'est pas un service séparé et pourquoi les tests ne sont pas une preuve générale.


<a id="ch27"></a>
## 27. Fiche finale de révision


**30 concepts :** processus, thread, heap, concurrence, parallélisme, asynchronisme, atomicité, section critique, course, exclusion, moniteur, verrou, interblocage, Coffman, famine, équité, sûreté, vivacité, Lamport, causalité, ordre total, timeout, retry, idempotence, déduplication, partition, session, offset, partitionnement de graphe, BFS.

**20 commandes à retrouver :** `java -version` ; `mvn -version` ; `git status` ; `git diff` ; `mvn verify` ; `RUN_KAFKA_TESTS=true mvn verify` ; `./scripts/run-local.sh spoiled` ; POST cohort/start ; GET dashboard ; GET state ; GET tokens ; POST cohort/stop ; `./scripts/stop-local.sh` ; `docker compose config --quiet` ; `docker compose up --build -d` ; `docker compose ps` ; `docker compose logs -f monitor` ; `docker compose down` ; `python3 scripts/validate-configs.py` après installation des dépendances ; `kubectl -n dining get pods`. Les URL et arguments complets figurent aux chapitres 4–7 et 21.

**30 questions prioritaires :** reprendre les questions 1–16, 17–21, 25–32 et 40 du chapitre 24. S'y ajoutent comme exercices : dessiner le transfert, calculer une boucle de graphe et expliquer les jobs CI.

**Classes centrales :** Philosopher, Admission, TokenStore, TokenProtocol, Forks, ZooKeeperDining, EventPublisher, EventJournal, KafkaEvents, GraphMaster, GraphWorker, GraphAlgorithms et ResultCollector. Savoir ouvrir chacune et retrouver sa méthode essentielle avec `rg -n`.

**Rôles et ports :** philosophes 8200–8202, superviseur 8180, moniteur 8181 ; HTTP interne conteneur 8080, Kafka 9092, ZooKeeper 2181. HTTP coordonne et calcule ; Kafka observe ; Curator utilise ZooKeeper. Le tableau comparatif des six scénarios est au chapitre 14.

**Formules :** réception Lamport `max(L,r)+1` ; priorité `(timestamp,id)` ; degré total orienté `in+out` ; somme degrés non orientés `2|E|` ; nouvelle frontière `voisins(frontière) moins visited` ; speedup `Tseq/Tp` ; efficacité `S/p` ; Amdahl `1/(f+(1-f)/p)`.

**Erreurs à éviter :** confondre module et service, DONE et arrêt, moniteur Java et moniteur d'observation, transfert et copie de texte, timeout et preuve de panne, réplique et partage mémoire, schéma Kubernetes et déploiement, tests verts et preuve mathématique, speedup distribué et victoire contre le séquentiel. Ne pas présenter une propriété observée comme universelle.
### 20 — Glossaire relié au projet

| Terme | Définition et exemple concret |
|---|---|
| ACK | Accusé de réception ; confirme un transfert mais peut lui-même se perdre. |
| Actuator | Endpoints Spring Boot de santé et métriques, par exemple `/actuator/health`. |
| Admission | Autorisation distribuée de commencer la collecte des deux jetons. |
| Agrégation | Réunion des résultats des partitions par le Master, une fois par tâche. |
| API | Contrat d'accès à un composant ; les routes `/api/graph/...` sont l'API publique des graphes. |
| Arête de frontière | Arête reliant des sommets de partitions différentes ; ses incidences restent comptées chez leurs propriétaires. |
| Atomicité | Indivisibilité d'une opération composée ; test et réservation d'une paire sous le même verrou. |
| BFS | Parcours en largeur ; expansion de la frontière niveau par niveau pour l'accessibilité. |
| Bean | Objet géré par le contexte Spring ; un singleton peut recevoir plusieurs appels concurrents. |
| Broker | Serveur Kafka qui conserve les partitions du journal. |
| Causalité | Dépendance entre événements, représentée par happened-before. |
| CI | Intégration continue : compilation et tests automatiques à chaque évolution. |
| Classe | Définition d'un type Java ; `TokenStore` définit le magasin local de droits. |
| Coffman | Quatre conditions nécessaires au deadlock classique : exclusion, possession-attente, non-préemption, cycle. |
| Cohorte | Ensemble fixe d'incarnations de philosophes partageant une époque et un membership. |
| Commit | Version Git immuable des fichiers préparés dans l'index. |
| Concurrence | Activités qui se recouvrent, y compris par alternance sur un seul cœur. |
| Condition de course | Résultat dépendant d'un entrelacement non protégé ; deux accords pour des fourchettes communes. |
| ConfigMap | Objet Kubernetes de configuration non secrète, par exemple la liste des pairs. |
| Consumer | Lecteur Kafka ; le moniteur consomme les événements. |
| Consumer group | Ensemble de consommateurs partageant la lecture des partitions selon le groupe. |
| Conteneur | Processus isolé exécutant une image ; ce n'est pas une mémoire Java persistante. |
| Curator | Bibliothèque Java de recettes ZooKeeper, dont le mutex interprocessus. |
| Deadlock / interblocage | Ensemble de processus attendant circulairement des droits qu'ils se refusent en les gardant. |
| Degré entrant | Nombre d'arcs vers un sommet ; une boucle orientée contribue un. |
| Degré sortant | Nombre d'arcs partant d'un sommet ; une boucle orientée contribue un. |
| Déduplication | Reconnaissance d'une répétition identifiée pour éviter un effet supplémentaire. |
| Deployment | Contrôleur Kubernetes de répliques remplaçables ; ne partage pas leur heap. |
| DNS | Résolution d'un nom vers une adresse ; `philosopher-1` dans Compose. |
| Efficacité parallèle | Speedup divisé par nombre de Workers ; mesure l'usage relatif du parallélisme. |
| Époque | Identité d'une cohorte ; empêche d'accepter des messages d'une ancienne expérience. |
| Exclusion mutuelle | Au plus un détenteur d'un droit exclusif ou un thread dans une section protégée. |
| Famine / starvation | Attente indéfinie d'un demandeur pendant que les autres progressent. |
| Fencing | Contrôle d'une génération croissante par la ressource externe pour rejeter les anciens détenteurs. |
| FIFO | Ordre premier arrivé, premier servi ; aucune propriété FIFO globale n'est supposée pour HTTP. |
| Frontière BFS | Sommets du niveau courant à développer. |
| Graphe orienté | Graphe dont les arcs ont un sens ; 0→1 n'implique pas 1→0. |
| Happened-before | Ordre causal défini par ordre local, envoi-réception et transitivité. |
| Healthcheck | Commande Docker vérifiant une forme de disponibilité ; pas une preuve de cohérence des jetons. |
| Horloge logique | Compteur ordonnant les événements de façon compatible avec leur causalité. |
| HTTP | Protocole requête/réponse utilisé par demandes, transferts et tâches. |
| Idempotence | Répéter la même opération ne produit pas d'effet supplémentaire. |
| Image Docker | Modèle de système de fichiers et configuration utilisé pour créer des conteneurs. |
| Incarnation | Exécution particulière d'un processus portant une identité ; un redémarrage en crée une nouvelle. |
| Injection | Fourniture d'une dépendance par Spring via un constructeur, utile pour séparer transport et logique. |
| Jeton | Droit exclusif d'utiliser une fourchette identifiée ; le texte JSON n'est que sa représentation en transit. |
| JSON | Format texte des messages ; sa validité syntaxique ne valide pas leur sens métier. |
| JVM | Machine virtuelle Java qui exécute le bytecode et gère le heap. |
| JUnit | Infrastructure d'exécution et d'assertions des tests Java. |
| Lamport | Horloge `max(local,reçu)+1` à la réception ; ne révèle pas toute la concurrence. |
| Lag Kafka | Écart entre fin d'une partition et position validée d'un groupe. |
| Liveness / progression | Possibilité de finir par avancer sous les hypothèses données. |
| Master | Philosophe qui partitionne, distribue et agrège un calcul de graphe. |
| Maven | Outil de construction piloté par les POM et un réacteur multi-module. |
| Membership | Liste de participants avec identités et adresses, fixe durant une cohorte. |
| Microservice | Processus autonome exposant une interface réseau ; plusieurs instances peuvent partager le même JAR. |
| Mockito | Outil de dépendances contrôlées dans les tests, par exemple un Worker qui échoue. |
| Moniteur Java | Verrou associé à un objet par `synchronized`, différent du service d'observation. |
| Monitor-service | Application qui collecte et affiche ; aucune décision d'attribution. |
| Multiarêtes | Plusieurs occurrences d'une arête entre mêmes extrémités, conservées et comptées. |
| Namespace | Périmètre logique Kubernetes ; le laboratoire utilise `dining`. |
| Offset | Position d'un enregistrement dans une partition Kafka. |
| Outbox | Transferts préparés dont l'accusé reste incertain ; le droit n'est plus utilisable à la source. |
| Parallélisme | Exécution physique simultanée sur plusieurs unités de calcul. |
| Partition réseau | Séparation empêchant certains processus de communiquer ; priorité à la sûreté des droits. |
| Partition de graphe | Sous-ensemble de sommets propriétaires avec les arêtes nécessaires à leur calcul. |
| Partition Kafka | Séquence ordonnée d'un topic ; pas de comparaison globale d'offsets entre partitions. |
| Pod | Unité de placement Kubernetes portant un ou plusieurs conteneurs. |
| POM | Modèle Maven d'un module : coordonnées, dépendances et plugins. |
| Probe | Vérification Kubernetes de readiness, liveness ou démarrage. |
| Processus | Programme en exécution avec son espace mémoire ; chaque philosophe est une JVM distincte. |
| Producer | Client Kafka qui publie les événements. |
| Propriété de sûreté | Rien d'interdit ne se produit ; aucune fourchette utilisée par deux philosophes simultanément. |
| PVC | Demande de volume persistant Kubernetes ; ici peut conserver un marqueur anti-redémarrage dangereux. |
| Quorum | Nombre de membres nécessaires à une décision répliquée ; son absence limite la disponibilité ZooKeeper. |
| Readiness | Aptitude d'un Pod à recevoir le trafic de service ; différente de sa simple présence. |
| Record Java | Type concis de données avec composants fixés ; utilisé pour les messages. |
| Référence séquentielle | Algorithme local de comparaison pour les résultats distribués. |
| Réplique | Instance d'une application ; elle n'hérite pas automatiquement de l'état d'une autre. |
| Retry | Nouvelle tentative ; conserve l'identité d'une opération incertaine. |
| Section critique | Région protégeant un invariant d'état partagé. |
| Secret | Donnée sensible ; un Secret Kubernetes n'est pas sécurisé par le seul encodage base64. |
| Service Kubernetes | Accès DNS/réseau stable à des Pods sélectionnés par labels. |
| Session ZooKeeper | Identité de connexion longue durée portant notamment les znodes éphémères. |
| Speedup | Temps séquentiel divisé par temps parallèle, pour la même tâche et un protocole de mesure défini. |
| StatefulSet | Contrôleur Kubernetes stabilisant noms ordinaux et association de volumes ; pas une récupération métier. |
| Thread | Flot d'exécution partageant le heap d'un processus avec ses autres threads. |
| Timeout | Borne d'attente ; ne démontre pas la disparition d'une opération ou d'un détenteur. |
| Tombstone | Mémoire d'une fin pour empêcher qu'un ancien message ressuscite une opération. |
| Topic | Journal logique Kafka divisé en partitions. |
| Version de jeton | Génération croissante d'un droit transféré, utilisée contre les anciennes copies. |
| Volume | Stockage dont la vie peut dépasser celle d'un conteneur ; ne rend pas les champs Java durables. |
| Watcher | Notification ZooKeeper invitant à relire un état modifié. |
| Worker | Philosophe exécutant une tâche pure du calcul de graphe. |
| Znode | Nœud de l'arbre de métadonnées ZooKeeper, persistant ou lié à une session. |


<a id="ch28"></a>
## 28. Références, limites et vérifications


Les sources de vérité sont les classes liées dans les chapitres, le PDF original, les XML Surefire et les fichiers de preuves explicitement cités. Les cours antérieurs restent accessibles via [l’index](docs/INDEX.md). Les répétitions entre un cours consolidé et un ancien chapitre ne doivent pas prévaloir sur le code actuel : en particulier les méthodes illustratives des anciens cours ne constituent pas des endpoints supplémentaires.

**Non implémenté :** reprise durable des jetons, reconfiguration à chaud, consensus applicatif de récupération, fencing d'effets externes, authentification de laboratoire, reprise du Master, stockage distribué du graphe et déploiement continu distant. **Non validé dans les preuves disponibles :** cluster Kubernetes réel, run GitHub Actions distant, haute disponibilité multi-broker/multi-serveur, campagne de pannes exhaustive et rendu visuel navigateur. Les mesures historiques ne sont pas une nouvelle campagne exécutée pour ce document.

Les commandes opérationnelles sont liées à leurs préconditions et au contexte réseau. Les procédures destructrices du laboratoire sont présentées dans leur contexte de réinitialisation complète ; aucune suppression de volume n'a été exécutée pour rédiger ce guide. Aucune fonctionnalité Java ou configuration de déploiement n'a été modifiée.
