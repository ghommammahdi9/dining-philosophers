# Dépôt GitHub privé et CI : guide pratique

## Ce qui est local et ce qui s'exécute sur GitHub

Le projet est un dépôt Git local. Un dépôt GitHub privé héberge ses commits et restreint leur lecture aux comptes autorisés. La CI s'exécute sur des machines GitHub appelées runners, distinctes de votre ordinateur. Un fichier YAML correct ou un test local vert ne suffit donc pas à affirmer que la CI distante est verte : il faut consulter une exécution réelle terminée et tous ses jobs.

La définition est [.github/workflows/ci.yml](../.github/workflows/ci.yml). Le workflow s'appelle **Vérification du projet**. Il construit et vérifie ; il ne publie aucune image et ne déploie sur aucun cluster. La publication privée du dépôt doit être autorisée et précédée de [l'audit de sécurité](AUDIT_SECURITE_GITHUB.md).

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
# Remplacer RUN_ID par l'identifiant affiché ci-dessus.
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

Les exécutions réelles et éventuels blocages de publication doivent être consignés dans [RESULTATS_GITHUB_ACTIONS.md](RESULTATS_GITHUB_ACTIONS.md). Ce guide explique les opérations ; il ne constitue pas une preuve qu'un dépôt a été créé ou qu'un run distant a réussi.

Sources officielles : [déclenchement manuel](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow), [consultation des runs](https://docs.github.com/en/actions/monitoring-and-troubleshooting-workflows/monitoring-workflows/using-workflow-run-logs), [GitHub CLI : création de dépôt](https://cli.github.com/manual/gh_repo_create), [CLI : exécutions](https://cli.github.com/manual/gh_run), [Gitleaks](https://github.com/gitleaks/gitleaks).
