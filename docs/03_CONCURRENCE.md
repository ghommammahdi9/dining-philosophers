# 03 — Concurrence, sections critiques et interblocages

## Du processus au thread

Un processus possède son espace mémoire et ses ressources système. Chaque JAR lancé donne un processus JVM. Un thread est un flot d'exécution dans ce processus ; il possède sa pile, mais partage les objets du heap avec les autres threads. Les requêtes HTTP de deux philosophes peuvent donc modifier simultanément le même service superviseur.

La **concurrence** signifie que plusieurs activités progressent dans des périodes qui se recouvrent ; elles peuvent alterner sur un seul cœur. Le **parallélisme** signifie qu'elles s'exécutent au même instant sur plusieurs unités de calcul. Une erreur de concurrence peut apparaître avec un seul cœur si le système change de thread entre une lecture et une écriture.

## Machine à états

```mermaid
stateDiagram-v2
  [*] --> THINKING
  THINKING --> HUNGRY: délai aléatoire écoulé
  HUNGRY --> EATING: autorisation + deux ressources
  EATING --> THINKING: DONE et libération
  HUNGRY --> STOPPED: arrêt contrôlé
  EATING --> STOPPED: interruption + nettoyage
```

Dans le scénario gâté, la condition « deux ressources » disparaît. Les états sont des observations de l'activité ; ils ne constituent pas un verrou. Écrire `state=EATING` dans une variable n'empêche personne d'autre d'écrire le même état.

## Trois erreurs différentes

| Variante | Problème voulu | Exemple reproductible |
|---|---|---|
| Acquisition individuelle naïve | Acquisition correcte de chaque fourchette, mais pas de décision globale | P0 garde F0 et attend F1 ; P1 garde F1 et attend F2 ; P2 garde F2 et attend F0 |
| Réservation de paire non protégée | Course entre disponibilité et affectation | T0 et T1 lisent « libre » avant que l'un écrive ; les deux annoncent un accord |
| Réservation de paire protégée | Invariant préservé dans une JVM | Seul un thread peut vérifier et affecter la paire ; le second observe le nouvel état |

Le test de la variante volontairement erronée réussit lorsqu'il met en évidence l'erreur attendue. Il ne faut pas corriger cette variante jusqu'à faire disparaître son rôle pédagogique, ni présenter son comportement comme celui de la version protégée.

## Pourquoi un simple `if` ne suffit pas

```text
T0 : lit F0 libre et F1 libre
T1 : lit F0 libre et F1 libre
T0 : affecte F0,F1 à P0 ; répond accord
T1 : affecte F0,F1 à P1 ; répond accord
```

L'état final peut ne montrer qu'un propriétaire, alors que les deux réponses ont autorisé un repas. Vérifier seulement la dernière valeur du tableau manquerait la double attribution. Un test doit observer les autorisations et l'occupation pendant la section de repas.

Une barrière de test placée après les lectures force cet entrelacement sans compter sur la chance ni sur `sleep(1)`. La barrière n'est pas le correctif : elle permet de reproduire le défaut.

## Le verrou, ligne par ligne

L'extrait suivant illustre l'invariant de la méthode atomique du superviseur ; les noms exacts et les tests sont repérables dans `supervisor-service/src/main/java` et `src/test/java`.

```java
public synchronized boolean reservePair(int philosopher, int a, int b) {
    // 1. synchronized acquiert le moniteur de CET objet avant la première ligne.
    if (owners[a] != FREE || owners[b] != FREE) {
        return false; // 2. un refus ne modifie aucune des deux ressources.
    }
    owners[a] = philosopher; // 3. toujours sous le même moniteur.
    owners[b] = philosopher; // 4. aucun autre appel protégé ne voit un demi-résultat.
    return true; // 5. la sortie libère le moniteur, même après une exception Java.
}
```

Le code est un extrait explicatif, pas une API supplémentaire. Les lectures d'observation et la libération doivent utiliser la même discipline de verrouillage. Utiliser un verrou pour écrire et un autre pour lire ne protège pas l'invariant. Le moniteur assure aussi une relation de visibilité : la libération du verrou précède l'acquisition suivante du même verrou au sens du modèle mémoire Java.

Avec `ReentrantLock`, le schéma est `lock.lock(); try { ... } finally { lock.unlock(); }`. `finally` empêche un chemin d'erreur d'oublier le déverrouillage. La réentrance permet au thread détenteur de reprendre son propre verrou. Le verrou ne doit pas être conservé pendant un appel HTTP lent si le traitement du message de réponse exige ce même verrou.

## Atomicité et exclusion mutuelle

L'atomicité signifie qu'une opération composée paraît indivisible pour les observateurs qui respectent la synchronisation. L'exclusion mutuelle limite à un le nombre de threads dans la section protégée. Elle permet ici de construire l'atomicité de « tester et affecter deux cases ». Elle ne promet pas que toute l'application s'exécute seule : les philosophes peuvent réfléchir en parallèle.

`volatile` ne suffit pas : la visibilité des valeurs ne fusionne pas deux lectures et deux écritures en une transaction. Une `ConcurrentHashMap` ne garantit pas davantage l'atomicité d'une réservation répartie sur deux clés.

## Les quatre conditions de Coffman

1. **Exclusion mutuelle** : une fourchette ne sert qu'à un philosophe.
2. **Possession et attente** : un philosophe garde une fourchette pendant qu'il attend l'autre.
3. **Absence de préemption** : le détenteur doit rendre la ressource ; on ne la lui retire pas arbitrairement.
4. **Attente circulaire** : P0 attend P1, P1 attend P2, P2 attend P0.

Le scénario naïf permet les quatre. La réservation atomique casse la possession partielle suivie d'attente. L'ordre global d'acquisition casse l'attente circulaire. Le protocole distribué ajoute une admission avant les ressources : un seul repas est candidat à collecter les jetons. Il ne retire jamais un jeton sur une simple estimation de panne.

## Interblocage, lenteur et famine

Un timeout est un symptôme, pas une preuve d'interblocage : un pair peut simplement répondre lentement. Pour démontrer le cycle naïf, il faut montrer les propriétaires et la ressource attendue par chacun. La famine signifie qu'un demandeur est continuellement dépassé alors que d'autres mangent. Un système peut ne jamais se bloquer globalement tout en affamant un processus.

Un verrou local n'est pas forcément équitable. Une file ordonnée peut borner les dépassements sous des hypothèses d'exécution et de livraison, mais aucune durée maximale absolue n'est possible si le réseau ou l'ordonnanceur peuvent retarder indéfiniment une activité.

## Limite de la solution locale

Deux répliques du superviseur, chacune avec son tableau et son verrou Java, pourraient toutes deux accorder F0. Augmenter `replicas` ne partage ni le tableau ni le moniteur. La correction locale vaut pour une seule autorité mémoire ; la partie distribuée exige des messages et un invariant interprocessus.

Expérience : exécuter les tests du superviseur depuis la racine avec `mvn -pl supervisor-service -am test`. Les résultats réellement obtenus, et non le résultat attendu décrit ici, sont dans [RESULTATS_TESTS.md](RESULTATS_TESTS.md).

Source : [Java Concurrency](https://docs.oracle.com/javase/tutorial/essential/concurrency/), [modèle mémoire Java](https://docs.oracle.com/javase/specs/jls/se17/html/jls-17.html).
