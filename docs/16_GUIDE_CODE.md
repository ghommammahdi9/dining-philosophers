# 16 — Lire le code et expliquer ses méthodes

Lire les classes dans cet ordre : horloge et événements, superviseur, admission, magasin de jetons, transport, protocole, boucle philosophe, ZooKeeper, graphes, moniteur. Les chemins ci-dessous sont relatifs à la racine du dépôt. Les extraits sont commentés pour comprendre ; les sources Java sont l'autorité sur les signatures exactes.

## `common` : une horloge par processus

Fichier `common/src/main/java/fr/cytech/common/LamportClock.java`.

```java
private long value;
public synchronized long tick() {
    return value = Math.incrementExact(value);
}
public synchronized long receive(long remote) {
    if (remote < 0) throw new IllegalArgumentException("Horloge négative");
    return value = Math.incrementExact(Math.max(value, remote));
}
```

`value` est encapsulé : un autre composant ne peut pas diminuer le compteur directement. `synchronized` sérialise les incréments de tous les threads partageant cette instance. `Math.max` compare l'état local et l'horloge reçue ; `incrementExact` signale un dépassement plutôt que de revenir silencieusement à une valeur négative. `value()` lit le compteur sous le même moniteur, sans créer un événement.

`Event.java` définit le message `Event(eventId, philosopherId, state, clock, physicalTime)`. Le record copie des valeurs, pas une ressource partagée entre JVM. `physicalTime` est utilisé pour l'observation ; le protocole arbitre avec l'horloge logique.

## `Forks` : les trois expériences locales

Fichier `supervisor-service/src/main/java/fr/cytech/supervisor/Forks.java`.

- Le constructeur crée N propriétaires initialisés à **−1**, valeur « libre », et les indicateurs d'attente.
- `available(fork)` observe la disponibilité sans réserver. Un autre thread peut agir dès le retour : ce résultat n'est pas une réservation.
- `one(id,fork)` protège l'attribution d'une seule case. Une attribution individuelle correcte n'empêche pas un cycle d'attente entre deux acquisitions.
- `pairUnsafe(id,afterCheck)` lit deux cases puis appelle le hook `afterCheck` avant les écritures. En test, ce hook place une barrière pour forcer la course. En HTTP, il ne constitue pas un verrou.
- `pairLocked(id)` protège l'invariant de paire avec le moniteur de l'objet.
- `release(id)` ne libère que les cases dont cet id est propriétaire.
- `owners()` renvoie une photographie, pas le tableau mutable interne.
- `deadlock()` reconnaît le cycle canonique naïf où chacun tient sa gauche et attend sa droite. Il ne fait pas une analyse générale de tous les graphes d'attente.

La méthode protégée est courte mais chaque ligne est nécessaire :

```java
public synchronized boolean pairLocked(int id) { // prendre le moniteur de this
    check(id);                                  // valider les bornes
    int right = (id + 1) % owner.length;         // dernier philosophe → F0
    if (owner[id] != -1 || owner[right] != -1)
        return false;                           // refus sans écriture partielle
    owner[id] = id;                              // première affectation protégée
    owner[right] = id;                           // seconde dans la même section
    return true;                                // le moniteur est rendu à la sortie
}
```

Protéger uniquement les deux affectations laisserait deux threads franchir le `if` ; la vérification doit être dedans. Le modificateur `synchronized` de cette méthode ne protège pas `pairUnsafe`, qui est volontairement hors de cette discipline. Les scénarios doivent donc être exécutés sur des cohortes distinctes.

`ForksController` transforme les JSON en `Ask(id,fork)` et appelle ces méthodes. Le contrôleur ne remplace pas l'invariant métier et ne doit pas être dupliqué en plusieurs répliques ayant des tableaux différents.

## `Admission` : priorité des demandes

Fichier `philosopher-service/src/main/java/fr/cytech/philosopher/Admission.java`.

`Request` contient `epoch,id,sequence,timestamp`. `compareTo` compare d'abord l'horodatage, puis l'identifiant ; il ne consulte pas l'heure système. Une seule demande est active par philosophe.

`begin()` refuse une seconde demande locale, incrémente sa séquence et fixe son timestamp avec `clock.tick()`. `request(r)` valide l'époque et les champs, avance l'horloge, rejette les séquences déjà terminées puis mémorise la demande du pair. Il accorde si l'accord était déjà mémorisé, ou si cette instance n'est pas entrée et ne possède aucune demande plus prioritaire. Sinon l'accord est différé et le demandeur réessaiera.

L'ensemble `grants` rend l'accord d'une demande stable entre retransmissions ; le numéro de séquence empêche son utilisation pour une tentative ultérieure. `completed` garde le plus grand numéro terminé de chaque philosophe : c'est une tombstone compacte. `release(r)` enlève les anciennes demandes et accords du pair sans rouvrir des séquences antérieures.

`enter(r)` marque l'admission après que `TokenProtocol` a obtenu tous les accords ; cette méthode n'appelle pas le réseau. `finish()` quitte l'état admis et retire la demande locale. La responsabilité de récolter tous les accords se trouve donc dans le protocole, pas dans un appel isolé à `enter`.

`snapshot()` permet d'expliquer une trace : `own`, `entered`, demandes mémorisées et numéros terminés. Une photographie locale n'est pas une photographie atomique du cluster.

## `TokenStore` : posséder ou transférer

Fichier `philosopher-service/src/main/java/fr/cytech/philosopher/TokenStore.java`.

Le constructeur crée exactement le jeton initial d'id égal à l'id du philosophe, version 0. `owned` décrit uniquement les droits utilisables de cette instance. `versions` mémorise la génération la plus récente déjà connue ; `outbox` conserve les transferts non confirmés.

`prepare(token,target)` :

1. Valide les identifiants et interdit une cible égale à la source.
2. Retire le jeton d'`owned` **avant tout envoi** ; la source cesse donc de l'utiliser.
3. Si le jeton est déjà sorti, retrouve le même transfert en attente vers cette cible au lieu d'en fabriquer un autre.
4. Incrémente sa version et forme la clé `epoch:token:version:from:to`.
5. Mémorise le transfert dans l'outbox puis le renvoie au code réseau.

`receive(t)` valide la cohorte, la cible, la source, les bornes et la cohérence de la clé. Une version déjà vue est sans effet. Une nouvelle version n'est acceptée que si aucun droit de ce jeton n'est déjà présent. `acknowledged(t)` enlève exactement le transfert confirmé. Il ne crée ni ne détruit un droit chez la source.

La déduplication n'est pas un « verrou distribué caché » : elle empêche qu'une copie retardée restaure une ancienne possession. Un message byzantin inventant une version supérieure n'est pas dans le modèle de confiance du laboratoire.

## `PeerHttp` et `TokenProtocol` : sortir du verrou avant le réseau

`PeerHttp.java` construit un `HttpClient` Java et un `RestClient` Spring avec des délais explicites. `post` et `get` fournissent les primitives réseau. Ils n'offrent aucune nouvelle tentative métier automatique ; cette décision appartient au protocole appelant.

`TokenProtocol.java` compose `Admission`, `TokenStore`, l'horloge et le transport. Ses messages `Move`, `Delivery` et `Ack` distinguent la demande de déplacement du transfert et de sa confirmation. Une `Delivery` a une horloge d'envoi ; sa réception et l'ACK font aussi avancer Lamport.

`acquire()` crée une demande une seule fois, contacte tous les pairs manquants puis conserve les accords déjà obtenus. Les erreurs HTTP laissent le pair manquant. Les retransmissions gardent le même `Request`. Le délai métier limite l'attente de l'expérience ; une expiration déclenche une erreur sûre, pas un jeton de remplacement.

Après admission, la méthode demande les jetons 0 et 1 aux autres pairs jusqu'à les posséder. Un détenteur répond en les transférant, à condition d'avoir accordé l'admission à cette demande. `move()` contrôle ce lien : n'importe quel appel de déplacement ne doit pas pouvoir extraire un droit sans admission.

`deliver()` poste l'enveloppe vers la cible ; seul un accusé reçu permet de supprimer l'outbox. `flush()` réessaie les transferts en attente. Un donneur peut ne pas avoir de boucle active ; le chemin de traitement des demandes de déplacement doit également pouvoir faire progresser son outbox. Les tests de réponse perdue vérifient ce point.

`release(request)` cesse l'admission localement puis transmet la fin aux pairs. Une fin non confirmée est signalée ; masquer cette erreur ferait croire à une cohorte propre alors qu'un pair conserve de l'état. Les appels réseau sont effectués hors des moniteurs Java qui protègent l'état : un handler entrant reste capable d'avancer pendant qu'un autre attend HTTP.

## `Philosopher` : une boucle pédagogique

`Philosopher.java` est le bean métier d'une instance. Le constructeur lit identité, liste des pairs, époque, mode et durées ; il vérifie les bornes et l'unicité de configuration avant de lancer une activité. Un exécuteur à un thread exécute la boucle du philosophe ; les threads HTTP restent distincts et peuvent recevoir des demandes pendant qu'il attend ou mange.

`start()` refuse un lancement déjà actif et tout mode différent de la configuration du processus, y compris au premier appel. `loop()` enchaîne THINKING, attente aléatoire, HUNGRY, acquisition propre au mode et repas. `meal()` émet EATING, attend la durée du repas puis incrémente `meals` et émet DONE. Le code `finally` restitue l'autorisation après la phase protégée.

`transition()` crée un nouvel `eventId` préfixé par époque et identité, incrémente Lamport et publie le fait. L'événement peut arriver tard au moniteur ; l'état local reste la source de vérité d'observation de l'instance. `snapshot()` expose notamment `monitorFailures` : une panne de monitoring est visible sans devenir une autorité de ressources.

`stop()` demande une interruption coopérative. `close()` est appelé à l'arrêt Spring pour interrompre et attendre l'exécuteur puis fermer Curator. Un `kill -9` contourne ces méthodes : c'est pourquoi elles ne sont pas une stratégie de reprise distribuée.

`TokenBootGuard.claim` utilise une création de fichier `CREATE_NEW`, atomique vis-à-vis d'une création concurrente dans le même répertoire. En mode jetons, il empêche une deuxième incarnation avec le même couple époque/id ; le répertoire par défaut est `/tmp/dining-token-guards` et `app.guard-dir` permet un volume persistant. Les marqueurs persistants de Compose/Kubernetes complètent cette protection. Ils bloquent une recréation, mais ne récupèrent pas un droit perdu.

## `ZooKeeperDining` : ressource et session

Cette classe construit `CuratorFramework` avec retry policy et écoute les états de connexion. `eat(action)` attend une connexion, acquiert F0 puis F1, vérifie la validité, exécute l'activité simulée et rend les verrous dans l'ordre inverse. Un `finally` imbriqué assure que la tentative de libérer F0 a lieu même si libérer F1 échoue.

Le listener invalide l'usage lors d'une suspension ou perte et interrompt le thread détenteur. Cela demande l'arrêt coopératif de la simulation ; les limites de fencing sont exposées au chapitre 06. Les verrous sont nommés sous `/dining/<epoch>/fork-0` et `fork-1` : deux cohortes volontairement distinctes ne partagent pas ces chemins.

## Les classes de graphe

Sous `philosopher-service/src/main/java/fr/cytech/philosopher/graph` :

| Classe | Méthodes ou éléments à expliquer |
|---|---|
| `Graph` | Record validant sommets uniques, extrémités connues, boucles et multiarêtes conservées |
| `GraphAlgorithms` | Références séquentielles degrés/accessibilité ; conventions in/out/total |
| `GraphTask` | Identifiant stable de tâche, opération DEGREES/FRONTIER, sommets propriétaires, arêtes et frontière |
| `GraphWorker` | Calcul pur sur une partition, pas d'agrégation globale |
| `WorkerTransport` | Interface permettant de remplacer HTTP en test |
| `HttpWorkerTransport` | Appel `/internal/graph/task` et délais de transport |
| `ResultCollector` | Ensemble des identifiants attendus et acceptation unique |
| `GraphMaster` | `partitions`, `execute`, validation des réponses, retries, `degrees`, BFS `reachable`, `metrics` |
| `GraphController` | Routes publiques du Master et interne du Worker dans le même philosophe |

Le Master possède l'ensemble du graphe en mémoire. Le partitionnement attribue chaque sommet à un seul Worker logique, avec ses arêtes incidentes nécessaires. Une arête entre partitions est transmise dans plusieurs partitions mais chaque sommet n'est compté que par son propriétaire. C'est l'invariant à défendre au tableau ; « on supprime les doublons d'arêtes » serait incorrect pour un multigraphe.

Le BFS conserve `visited` au Master et distribue l'expansion de la frontière du niveau. L'union des voisins, moins `visited`, constitue le prochain niveau. Une barrière attend les résultats du niveau avant de poursuivre ; les identifiants incluent le calcul et le niveau.

## Moniteur et tableau de bord

`EventJournal.append` valide un événement, vérifie `eventId`, conserve une seule copie puis évince la plus ancienne entrée reçue au-delà de `app.history-limit` (10 000 par défaut). `events()` trie par horloge, philosophe et id. Ce tri est une convention ; il n'invente aucune causalité.

`EventController` expose l'ingestion et l'historique HTTP. `KafkaEvents` est conditionnel à `app.kafka-enabled`; il désérialise le message puis utilise le même journal. Un message invalide est logué et rejeté ; le listener ne doit pas faire passer un JSON corrompu pour un événement de repas.

`DashboardController.dashboard()` consulte successivement les pairs, les jetons, le superviseur et les métriques du Master. Un pair inaccessible devient une indication `unavailable`, pas une preuve de perte de ses droits. `start(mode)` précontrôle cohorte et mode avant de transmettre les demandes de démarrage. Il ne décide pas qui mange.

`monitor-service/src/main/resources/static/index.html` est l'interface : lecture des photographies et commandes d'exploitation. La sélection de mode reste contrôlée ; une requête ne doit pas conserver des jetons d'un autre algorithme.

## Exercice de lecture pour la soutenance

Choisir un message EATING du moniteur, retrouver `transition`, puis `meal`, puis l'acquisition qui le précède. Expliquer pourquoi le mode token exige **admission et deux droits**, tandis que le mode gâté n'en exige aucun. Ensuite, suivre un transfert depuis `Move` jusqu'à l'ACK et montrer la ligne qui enlève le droit chez la source avant l'appel HTTP.
