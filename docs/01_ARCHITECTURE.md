# 01 — Architecture et lecture du sujet

Le sujet officiel est conservé dans [source/projet.pdf](source/projet.pdf) ; sa transcription est [source/projet.txt](source/projet.txt). Il comporte six pages. Il demande une progression : absence de ressources, superviseur naïf, section critique locale, coordination HTTP distribuée, ZooKeeper, graphes, puis exploitation. Les exigences pédagogiques supplémentaires de la mission sont suivies dans [AUDIT.md](AUDIT.md). Une case vérifiée correspond à une preuve répertoriée dans [RESULTATS_TESTS.md](RESULTATS_TESTS.md), pas seulement à un fichier présent.

## Quatre modules, plusieurs processus

| Module Maven | Responsabilité | Ressources et état | Dépendances d'exécution |
|---|---|---|---|
| `common` | Messages partagés et horloge logique | Types Java et compteur par instance | Aucune application à lancer |
| `philosopher-service` | Un philosophe par processus, coordination et rôle Master/Worker | État du cycle, horloge, jetons et requêtes en mémoire | HTTP vers les pairs ; Kafka facultatif ; ZooKeeper selon scénario |
| `supervisor-service` | Versions pédagogiques des fourchettes centralisées | Tableau des propriétaires partagé par ses threads | HTTP ; aucune autorité en mode jetons |
| `monitor-service` | Collecte, historique, tableau de bord | Projection des événements, déduplication | HTTP et/ou consommation Kafka selon configuration |

Le module est une unité de compilation. Le microservice est un processus déployé. Trois instances du même JAR `philosopher-service` donnent trois processus avec trois mémoires séparées. Il n'existe pas de JVM commune qui rendrait un `synchronized` global.

```mermaid
flowchart LR
  U[Étudiant / curl / navigateur] --> M[monitor-service :8181]
  P0[Philosophe 0 :8200\nMaster possible] <-->|HTTP demandes et jetons| P1[Philosophe 1 :8201\nWorker]
  P1 <-->|HTTP| P2[Philosophe 2 :8202\nWorker]
  P2 <-->|HTTP| P0
  P0 & P1 & P2 -->|événements| K[Kafka]
  K -->|consumer| M
  P0 & P1 & P2 -. scénario centralisé .-> S[supervisor-service :8180]
  P0 & P1 & P2 -. scénario ZooKeeper .-> Z[ZooKeeper]
```

Les liens pointillés sont des alternatives de scénario. Le protocole par jetons n'appelle ni le superviseur ni ZooKeeper pour décider une attribution. Le moniteur ne participe jamais à une autorisation : sa panne peut dégrader l'observation sans donner le droit de manger.

## Communications et frontières

HTTP transporte les requêtes d'admission, les transferts de jetons et les tâches de graphes. Un client attend une réponse ou un timeout : cette communication est synchrone du point de vue du thread appelant, même si d'autres threads continuent. Kafka découple la publication des événements de leur consommation : le philosophe n'attend pas l'affichage du navigateur pour poursuivre.

Le Master est une fonctionnalité du service philosophe : l'étudiant appelle l'API de graphe d'une instance choisie. Cette instance partitionne les données et contacte les autres instances, qui deviennent Workers pour ce calcul. Le rôle ne crée pas de service Master distinct et n'intervient pas dans l'exclusion mutuelle des repas.

Le sens du mot « jeton » est précis : c'est le droit exclusif sur une fourchette identifiée. Un identifiant de requête ou un UUID de tâche n'est pas ce jeton. L'unicité d'un UUID ne prouve pas l'exclusivité d'une ressource.

## Scénarios et changement contrôlé

1. Gâtés : aucun contrôle de fourchettes ; plusieurs repas simultanés sont attendus.
2. Naïf : acquisition d'une fourchette puis de l'autre ; cycle d'attente possible.
3. Paire non protégée : deux threads peuvent observer les mêmes fourchettes libres.
4. Paire verrouillée : test et réservation sont atomiques dans le superviseur.
5. Jetons : admission répartie et transferts HTTP, membership fixe.
6. ZooKeeper : verrous interprocessus acquis dans un ordre commun.

Un changement de scénario nécessite l'arrêt des cycles et la fin ou l'annulation contrôlée des acquisitions. Pour les jetons volatils, un redémarrage individuel peut recréer un droit déjà transféré : il est interdit. Arrêter toute la cohorte, vérifier qu'aucun ancien processus ne tourne, choisir une nouvelle époque commune puis démarrer toutes les instances constitue le protocole de réinitialisation pédagogique. Il ne faut pas « réparer » l'écran en inventant des propriétaires.

## Choix techniques

Java cible 17 rend explicites les threads, verrous et types. Spring Boot fournit HTTP, sérialisation JSON, injection et Actuator. Maven ordonne les modules. Le choix de Spring Boot 3.5.6 est épinglé dans le POM pour la reproductibilité ; les versions ne sont pas déclarées « dernières » et une utilisation durable nécessite une revue de mises à jour. Docker Compose décrit le laboratoire ; Kubernetes illustre l'orchestration sans transformer automatiquement un état mémoire en état durable.

L'admission globale par priorité Lamport réduit le parallélisme en mode jetons à un repas à la fois. C'est un compromis assumé : le raisonnement d'ordre et l'absence de réservations partielles concurrentes deviennent plus accessibles. La progression réelle dépend aussi du délai métier de 30 secondes et des demandes non annulées (chapitre 05). Un protocole plus fin pourrait permettre jusqu'à `floor(N/2)` repas, au prix d'invariants et de tests plus difficiles.

## Parcours conseillé

Lire les chapitres 03 et 04 avant 05, puis 06 pour comparer les garanties. Les chapitres 07 et 08 concernent les calculs de graphes. Le chapitre 15 contient le lancement depuis Linux. Le chapitre 16 relie les explications aux sources et le chapitre 18 prépare la soutenance.

Sources : [Spring Boot](https://docs.spring.io/spring-boot/), [notes d'exclusion mutuelle citées par le sujet](https://people.cs.rutgers.edu/~pxk/classes/417/notes/mutex.html).
