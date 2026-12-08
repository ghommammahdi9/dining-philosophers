# 20 — Glossaire relié au projet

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
