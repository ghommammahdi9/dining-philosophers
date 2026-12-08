# Degrés et accessibilité : du calcul séquentiel au calcul réparti

## Modèle mathématique exactement utilisé

`Graph` reçoit une liste de sommets entiers distincts et une liste d'arêtes `{from,to}`. Les extrémités doivent figurer dans la liste des sommets ; les sommets isolés sont conservés. Une liste d'arêtes est utilisée plutôt qu'un ensemble afin de **conserver les arêtes multiples**. Une boucle est autorisée. Un graphe vide est valide pour les degrés ; une recherche d'accessibilité exige que la source et la cible existent.

| Convention | Graphe orienté | Graphe non orienté |
|---|---|---|
| Arête `u→v` | +1 à `out(u)`, +1 à `in(v)` | +1 à `total(u)` et +1 à `total(v)` |
| Boucle `u→u` | +1 entrant et +1 sortant, total +2 | total +2 |
| Arêtes répétées | chaque occurrence compte | chaque occurrence compte |
| Champ total | `in+out` | degré usuel |
| Champs in/out | degrés entrant et sortant | zéro, car pas de direction |
| Accessibilité | suit `from→to` | suit les deux sens |

Exemple orienté avec les arcs `0→1`, `0→1`, `1→1`, `1→2`, `2→0` et le sommet isolé 3 :

| Sommet | in | out | total |
|---|---:|---:|---:|
| 0 | 1 | 2 | 3 |
| 1 | 3 | 2 | 5 |
| 2 | 1 | 1 | 2 |
| 3 | 0 | 0 | 0 |

La somme des entrants et celle des sortants valent chacune 5. La somme des totaux vaut 10. Les tests vérifient explicitement ces conventions.

## Degrés : calcul local et partitionnement

La référence `GraphAlgorithms.degrees` initialise un compteur à zéro pour chaque sommet puis parcourt les arêtes. Son coût est `O(|V|+|E|)` et son espace de sortie `O(|V|)`. Pour une boucle, les deux mises à jour concernent le même sommet ; elles doivent toutes deux être effectuées.

Le Worker applique les mêmes règles mais n'écrit que pour ses sommets propriétaires. S'il reçoit une arête de frontière `0→1` dans la partition `{0,2}`, il compte uniquement le degré sortant de 0. Le Worker propriétaire de 1 compte uniquement son degré entrant. Aucune hypothèse de voisinage entre les philosophes n'intervient dans le calcul des graphes.

```mermaid
flowchart LR
    G["Graphe : 0→1, 1→2, 2→0"] --> M["Master dans P0"]
    M --> A["W1 possède 0,2<br/>reçoit 0→1,1→2,2→0"]
    M --> B["W2 possède 1<br/>reçoit 0→1,1→2"]
    A --> R["Assemblage par sommet unique"]
    B --> R
```

## BFS distribué par niveaux

BFS signifie parcours en largeur. La frontière du niveau 0 est `{source}`. Au niveau suivant, les Workers calculent les voisins de la frontière, puis le Master enlève les sommets déjà visités. Il attend tous les résultats du niveau avant de lancer le suivant : c'est une barrière de synchronisation.

```text
visited ← {s}
frontier ← {s}
si s = t : retourner vrai
pendant frontier non vide :
    répartir frontier entre les Workers
    neighbors ← union des résultats des tâches du niveau
    next ← neighbors \ visited
    si t ∈ next : retourner vrai
    visited ← visited ∪ next
    frontier ← next
retourner faux
```

L'union est une opération idempotente : recevoir deux fois le voisin 7 ne le visite pas deux fois. Le collecteur de tâches empêche en plus d'accepter deux fois le même résultat. Le graphe peut contenir un cycle `0→1→2→0` : après le niveau 2, 0 est déjà visité ; il n'entre pas dans la nouvelle frontière. Chaque sommet est donc développé au plus une fois. Le chemin de longueur zéro existe : `reachable(s,s)` retourne vrai.

Sur l'exemple ci-dessus, recherche 0 vers 2 :

| Niveau | Frontière | Voisins | Prochaine frontière |
|---|---|---|---|
| 0 | {0} | {1} malgré deux arcs | {1} |
| 1 | {1} | {1,2} | {2}, cible atteinte |

Recherche 0 vers 3 : les trois sommets du cycle sont visités, puis la frontière devient vide ; résultat faux. L'absence de réponse d'un Worker n'est **jamais** interprétée comme une frontière vide : c'est une erreur de calcul après épuisement des retries.

Cette implémentation transmet les arêtes utiles à chaque tâche. Elle évite un protocole de stockage distribué du graphe et rend les requêtes autonomes, mais le Master demeure responsable de la construction des partitions. Pour de très grands graphes, un stockage d'adjacence persistant sur chaque Worker et un moteur BSP/Pregel réduiraient les transferts.

## API et exemples à exécuter

Depuis la racine du projet, avec P0 sur 8200, P1 sur 8201 et P2 sur 8202 :

```bash
curl -sS http://localhost:8200/api/graph/degrees -H 'Content-Type: application/json' -d '{"graph":{"vertices":[0,1,2,3],"edges":[{"from":0,"to":1},{"from":1,"to":2},{"from":2,"to":0}],"directed":true},"workers":["http://localhost:8201","http://localhost:8202"]}'
curl -sS http://localhost:8200/api/graph/reachable -H 'Content-Type: application/json' -d '{"graph":{"vertices":[0,1,2,3],"edges":[{"from":0,"to":1},{"from":1,"to":2},{"from":2,"to":0}],"directed":true},"workers":["http://localhost:8201","http://localhost:8202"],"source":0,"target":2}'
curl -sS http://localhost:8200/api/graph/metrics
```

La première réponse contient `degrees`, la deuxième `reachable`, ainsi que les temps, tâches et tentatives. Les erreurs d'entrée donnent HTTP 400 ; l'épuisement des tentatives donne HTTP 503. Le endpoint Worker est interne au réseau de démonstration ; aucune authentification n'est implémentée, donc ne pas exposer ces ports sur Internet.

Tests ciblés depuis la racine :

```bash
mvn -pl philosopher-service -am -Dtest='Graph*Test' -Dsurefire.failIfNoSpecifiedTests=false test
```

`GraphAlgorithmsTest` vérifie les conventions ; `GraphMasterTest` les partitions et pannes ; `GraphHttpIntegrationTest` fait de vrais appels HTTP vers des contrôleurs Spring sur ports éphémères. Les tests et benchmarks ne démontrent pas la correction pour tout graphe possible : l'argument de propriétaire unique et l'invariant BFS sont les justifications générales, sous les hypothèses indiquées.
