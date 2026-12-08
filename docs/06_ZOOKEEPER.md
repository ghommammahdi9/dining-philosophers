# 06 — ZooKeeper et Curator

## ZooKeeper : douze repères

1. **Définition.** ZooKeeper est un service de coordination distribué organisant de petites métadonnées dans un arbre de znodes.
2. **Problème.** Plusieurs JVM doivent s'accorder sur un ordre et une possession sans partager leur mémoire.
3. **Usage ici.** La seconde solution du sujet remplace l'admission HTTP et la circulation des jetons par des verrous interprocessus sur les chemins des fourchettes. Les modes sont distincts : ZooKeeper n'est pas une autorité cachée du protocole par jetons.
4. **Interne.** Un ensemble ZooKeeper ordonne ses écritures via son protocole de réplication et un quorum. Les clients maintiennent une session. Un serveur unique dans le laboratoire permet les expériences, mais n'assure aucune haute disponibilité.
5. **Concepts.** Un znode persistant reste après déconnexion. Un znode éphémère disparaît après expiration de sa session. Un znode séquentiel reçoit un suffixe ordonné lors de sa création. Un watcher avertit d'un changement ; il ne remplace ni la relecture ni la validation de l'état. Les watches classiques sont à réinstaller, les APIs de watch persistant ont une autre durée de vie.
6. **Code.** Le composant ZooKeeper de `philosopher-service` crée un client Curator et acquiert les verrous des fourchettes selon un ordre commun. Le philosophe reste le client qui mange ; il n'existe pas de processus Worker ZooKeeper séparé.
7. **Configuration.** Adresse du serveur dans les propriétés du philosophe ; définition du service ZooKeeper dans Compose et les manifestes Kubernetes. Les délais de connexion/session sont des paramètres différents.
8. **Instructions.** Une adresse `zookeeper:2181` désigne le nom DNS du conteneur dans son réseau. `localhost:2181` convient à un client lancé sur l'hôte si ce port est publié. Le chemin de verrou est une clé logique partagée : deux applications utilisant des chemins différents ne se bloquent pas.
9. **Exécution.** Démarrer ZooKeeper avant le scénario. Depuis la racine, définir d'abord `export EPOCH="$(cat /proc/sys/kernel/random/uuid)"` si aucune cohorte n'est déjà définie, puis `docker compose up -d zookeeper`, puis consulter `docker compose logs zookeeper`. L'outil `zkCli.sh` dans l'image permet `ls /`, `get /chemin` et `stat /chemin`. Le chemin exact des recettes se découvre pendant une acquisition, car les nœuds de lock sont dynamiques.
10. **Limites.** L'expiration de session peut libérer un verrou alors qu'une JVM suspendue n'a pas encore constaté la perte. Un effet externe protégé exige un mécanisme de fencing validé côté ressource. ZooKeeper ne garantit pas la disponibilité en l'absence de quorum.
11. **Alternatives.** etcd ou Consul proposent des primitives de coordination ; une base SQL peut arbitrer certains usages. Un verrou Redis exige une analyse spécifique des pannes et ne devient pas équivalent par son seul nom.
12. **Question.** « Pourquoi le verrou local ne suffit-il pas ? » Parce que le moniteur Java d'une JVM est inconnu des autres ; ZooKeeper expose un ordre et une session partagés via le réseau.

## Curator : douze repères

1. **Définition.** Curator est une bibliothèque Java de client et de recettes pour ZooKeeper.
2. **Problème.** Réessayer une connexion, surveiller une session et écrire correctement une recette à znodes est délicat.
3. **Usage ici.** Le projet utilise une recette de mutex distribué pour éviter de réinventer la file de znodes.
4. **Interne.** La recette crée des nœuds éphémères séquentiels, vérifie sa position et attend normalement son prédécesseur. Surveiller le prédécesseur réduit le réveil inutile de tous les concurrents.
5. **Concepts.** `CuratorFramework` gère le client ; une retry policy borne ou espace les nouvelles tentatives ; `InterProcessMutex` implémente un mutex réentrant ; les `ConnectionState` signalent notamment SUSPENDED, LOST et RECONNECTED.
6. **Code.** Le composant dédié au scénario ZooKeeper encapsule le client et les acquisitions ; son test utilise un serveur de test Curator lorsque possible.
7. **Configuration.** Dépendance `org.apache.curator:curator-recipes` et `curator-test` dans `philosopher-service/pom.xml`. La version est épinglée via `curator.version` du POM racine.
8. **Instructions.** `client.start()` démarre les connexions ; `acquire(timeout, unit)` peut refuser après délai ; `release()` doit être exécuté par le thread détenteur selon le contrat réentrant ; `close()` termine la session. Une exception lors de la libération reste à exposer, pas à convertir en repas réussi.
9. **Débogage.** Examiner l'état de session et les logs avant de modifier les délais. Comparer les chemins de verrou entre instances. Pour un test, arrêter le serveur, observer le changement de connexion puis l'expiration ; ne pas assimiler toute brève déconnexion à une expiration immédiate.
10. **Limites.** Curator simplifie la recette ; il ne peut pas annuler rétroactivement une écriture déjà effectuée dans un système externe. Une reconnexion n'autorise pas à reprendre un ancien travail sans réacquisition et validation.
11. **Alternatives.** Client ZooKeeper bas niveau, plus instructif mais plus risqué ; `InterProcessSemaphoreMutex` lorsque la réentrance n'est pas requise.
12. **Question.** « Pourquoi ne pas ignorer SUSPENDED et attendre LOST ? » Dès la suspension, le client ne sait plus s'il reste propriétaire ; interrompre l'activité simulée privilégie la sûreté. Pour des effets externes, il faut aussi un fencing, car une interruption coopérative n'arrête pas instantanément toute activité.

## Acquérir plusieurs ressources sans cycle

Tous les philosophes acquièrent les verrous dans l'ordre croissant des identifiants, ici F0 puis F1. Si F1 n'est pas obtenu, le code libère F0 dans le nettoyage. La libération s'effectue dans l'ordre inverse. Un philosophe ne commence le repas qu'après les deux succès et une session considérée utilisable.

```mermaid
sequenceDiagram
  participant P as Philosophe
  participant C as Curator
  participant Z as ZooKeeper
  P->>C: acquire(lock/F0)
  C->>Z: créer nœud éphémère séquentiel
  Z-->>C: rang autorisé
  P->>C: acquire(lock/F1)
  Z-->>C: rang autorisé
  Note over P: repas si session valide
  P->>C: release(F1), puis release(F0)
  C->>Z: suppression des nœuds
```

La preuve anti-cycle repose sur un ordre strict : un processus attend toujours un verrou de rang supérieur à ceux qu'il garde. Un cycle exigerait une suite strictement croissante qui reviendrait à son point de départ, impossible.

## Comparaison rigoureuse

| Critère | Protocole HTTP du projet | ZooKeeper + Curator |
|---|---|---|
| Autorité | Pairs avec admission distribuée | Ensemble de coordination externe |
| Ressource représentée | Jeton mobile, unique par fourchette | Possession d'un chemin verrouillé |
| Ordre | Priorité Lamport et identifiant | Ordre séquentiel de la recette |
| Messages | Diffusion et polling, plus transferts | Opérations ZooKeeper et notifications |
| Parallélisme retenu | Un repas | Deux verrous communs → un repas |
| Partition | Attend les pairs manquants | Dépend d'une session et du quorum |
| Redémarrage | Reprise individuelle non supportée, état volatil | Session renouvelée ; ancien droit perdu ; réacquisition nécessaire |
| Charge opérationnelle | Pas de service de coordination | Ensemble ZooKeeper à exploiter |
| Effets externes | Pas de fencing externe fourni | Fencing externe nécessaire aussi |

Cette table compare des mécanismes, pas des performances mesurées. Pour une expérience juste : même nombre de philosophes, mêmes durées configurées, mêmes ressources, machine au repos, échauffement, plusieurs répétitions, médiane et dispersion. Mesurer attente par repas, débit, erreurs et messages avec une méthode explicitée. Un succès sur un serveur ZooKeeper local ne valide pas les pannes de quorum.

Voir [RESULTATS_TESTS.md](RESULTATS_TESTS.md) pour les comparaisons réellement exécutées et les expériences bloquées. Aucun chiffre n'est déduit de cette table.

Sources officielles du sujet : [ZooKeeper recipes](https://zookeeper.apache.org/doc/current/recipes.html), [Curator recipes](https://curator.apache.org/docs/recipes/), [Curator error handling](https://curator.apache.org/docs/errors/).
