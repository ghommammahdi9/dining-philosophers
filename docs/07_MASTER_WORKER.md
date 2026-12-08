# Un philosophe devient Master, les autres deviennent Workers

Le sujet impose que le Master soit porté par un philosophe. Il n'existe donc aucun cinquième service Master : `GraphController` et `GraphMaster` sont chargés dans chaque instance de `philosopher-service`. Une requête adressée à P0 fait de P0 le Master de ce calcul. Les URL présentes dans `workers` désignent les autres philosophes. Les mêmes philosophes continuent à exposer leurs API du dîner. Il ne faut pas mesurer leur calcul pendant une démonstration de panne du protocole par jetons.

## Contrat et trajet d'un calcul

Le graphe est chargé par JSON dans `Graph`. Il reste en mémoire pendant la requête ; les résultats et le travail en cours ne survivent pas à la disparition du Master. Le générateur déterministe de `scripts/benchmark.py` peut produire des graphes de différentes tailles.

```mermaid
sequenceDiagram
    participant C as curl
    participant M as P0 / GraphMaster
    participant W1 as P1 / GraphWorker
    participant W2 as P2 / GraphWorker
    C->>M: POST /api/graph/degrees, graphe et workers
    M->>M: validation, UUID de calcul, partitions de sommets
    par Partition 0
        M->>W1: POST /internal/graph/task, taskId et arêtes incidentes
        W1-->>M: degrés des seuls sommets possédés
    and Partition 1
        M->>W2: POST /internal/graph/task
        W2-->>M: résultat avec le même taskId
    end
    M->>M: validation des résultats, acceptation unique, assemblage
    M-->>C: degrés, temps, tâches et tentatives
```

La partition est définie par la position du sommet dans la liste des sommets : position modulo nombre de Workers. Une partition reçoit ses sommets et **toutes les arêtes incidentes à au moins un de ces sommets**. Une arête reliant deux partitions est donc envoyée deux fois, mais chacun des Workers ne calcule que la contribution de son propre sommet. Le Master assemble des résultats de sommets disjoints : il ne somme jamais deux degrés associés au même sommet.

Exemple non orienté : partitions `{0,2}` et `{1,3}`, arête `{0,1}`. W1 ajoute 1 au degré de 0 ; W2 ajoute 1 au degré de 1. Le résultat correct a deux contributions d'incidence. Compter une seule contribution pour l'ensemble du graphe serait faux : la somme des degrés vaut deux fois le nombre d'arêtes, boucles comprises.

## Une tâche, plusieurs tentatives

Chaque calcul reçoit un UUID, chaque tâche un identifiant dérivé incluant opération, niveau BFS et partition. Le Master soumet une tâche à un Worker puis, en cas d'erreur ou de délai HTTP dépassé, la relance auprès d'un autre Worker. La charge utile est identique et l'identifiant ne change pas. Les calculs des Workers sont purs : refaire une tâche produit le même résultat et aucune addition externe n'a lieu dans le Worker.

`ResultCollector` vérifie le `taskId`, puis accepte au plus un résultat par tâche. Les réponses d'une tentative HTTP expirée ne disposent d'aucune voie de rappel vers le collecteur : elles ne sont jamais agrégées plus tard. Le cache du Worker accélère les doublons récents. Il est borné à 64 tâches et 200 000 unités de charge (sommets, arêtes et frontière cumulés) ; une très grande tâche peut donc être recalculée sans être conservée. Après éviction, une tâche peut être recalculée sans modifier la correction. Réutiliser un identifiant récent avec une charge différente est rejeté.

Les réponses sont validées avant l'agrégation : ID attendu, ensemble exact des sommets possédés pour les degrés, aucun degré négatif. Une réponse mal formée déclenche une nouvelle tentative. Cela protège contre les erreurs de protocole ordinaires, pas contre un Worker malveillant donnant un entier plausible mais faux.

La disparition d'un Worker réduit donc la performance et peut épuiser les tentatives. Si tous les Workers sont indisponibles, le Master échoue explicitement : il ne retourne aucun résultat partiel présenté comme complet. Une tâche lente peut continuer à consommer du CPU sur le Worker après expiration de son appel HTTP. C'est un coût réel des retries ; annuler une requête locale ne tue pas un calcul distant.

## Classes à lire dans cet ordre

1. `Graph` décrit les sommets, arêtes et conventions de validation.
2. `GraphAlgorithms` est la référence séquentielle indépendante de HTTP.
3. `GraphTask` et `GraphResult` sont les messages JSON.
4. `GraphWorker` calcule une partition et assure l'idempotence récente.
5. `HttpWorkerTransport` borne les connexions et lectures HTTP.
6. `GraphMaster` partitionne, parallélise, relance et agrège.
7. `GraphController` expose les API et les métriques.
8. Les tests de `graph` comparent les calculs, injectent des pannes et rejettent les doublons.

## Performances et méthode expérimentale

Depuis la racine du projet, une fois trois philosophes démarrés :

```bash
python3 scripts/benchmark.py --master http://localhost:8200 --workers http://localhost:8201 http://localhost:8202 --sizes 100 1000 10000 --repeats 3 --output docs/evidence/benchmark-graph.csv
```

Le script varie le nombre de Workers de 1 jusqu'au nombre d'URL fourni, mesure plusieurs répétitions, compare chaque réponse au calcul séquentiel Python et enregistre le CSV. Le temps séquentiel Python est un contrôle de référence, **pas** un dénominateur équitable de speedup Java. Le speedup réseau présenté par le script utilise le temps distribué avec un Worker : `S(p)=T_distribué(1)/T_distribué(p)`, et `E(p)=S(p)/p`. Le champ `elapsedNanos` mesure le calcul réparti, partitionnement et vérification inclus. Le Master calcule aussi la référence séquentielle juste avant cette mesure et expose sa durée dans `sequentialNanos`. Le temps client inclut les deux calculs, la désérialisation et le trajet HTTP. Le CSV distingue ces durées : ne pas assimiler le temps serveur au temps de réponse complet. La comparaison avec le temps séquentiel Java exposé par le Master permet aussi de constater les frais du protocole. Les premières requêtes échauffent la JVM ; conserver versions, machine, tailles et graines avec les résultats.

Selon Amdahl, `S(p) <= 1 / (f + (1-f)/p)` si la fraction séquentielle vaut `f`, avant même les frais supplémentaires. Ici, validation, partitionnement, sérialisation JSON, agrégation et barrières BFS sont séquentiels. Les degrés demandent peu de CPU : les communications dominent souvent et un speedup inférieur à 1 est parfaitement plausible. Le partitionnement doit lire les arêtes pour construire les messages ; cette première version pédagogique n'est pas un moteur de graphes Big Data hors mémoire.

Les résultats réellement obtenus figurent dans `RESULTATS_TESTS.md` et les CSV présents. Une commande fournie n'est pas une preuve qu'elle a été exécutée.

## Questions à défendre

**Pourquoi ne pas simplement additionner les résultats ?** Chaque sommet a un propriétaire unique ; le Master insère son résultat une fois. Additionner les doublons de tâches doublerait son degré.

**Pourquoi le Master est-il un point de panne ?** Son état de calcul est en mémoire dans un philosophe. Les tâches sont réessayables, mais la reprise d'un Master perdu nécessiterait un journal durable et une nouvelle instance capable de reprendre son identifiant de calcul.

**Pourquoi ne pas envoyer uniquement les arêtes internes au sous-graphe ?** Cela perdrait les incidences des arêtes traversant les partitions. Il faut transmettre les incidences de frontière ou une liste d'adjacence complète pour chaque sommet possédé.

**Peut-on ajouter des Workers pendant un calcul ?** La liste est figée pour la requête. Une modification dynamique demanderait un annuaire et une politique de replanification ; une nouvelle requête peut utiliser une autre liste.
