# 11 — Kubernetes et identités stables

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

`kubectl apply --dry-run=client -f k8s/all.yaml` demande un client et peut encore dépendre de la découverte de schémas ; `--dry-run=server` exige un cluster accessible. Une vérification YAML locale ne remplace pas le serveur API ni un déploiement. [RESULTATS_TESTS.md](RESULTATS_TESTS.md) distingue ces niveaux et signale les outils absents.

Source : [concepts Kubernetes](https://kubernetes.io/docs/concepts/), [StatefulSets](https://kubernetes.io/docs/concepts/workloads/controllers/statefulset/), [probes](https://kubernetes.io/docs/tasks/configure-pod-container/configure-liveness-readiness-startup-probes/).
