# 12 — Git, GitHub et GitHub Actions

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

Le workflow comprend maintenant un audit Gitleaks de l'historique et `workflow_dispatch` pour son lancement manuel. Les quatre définitions produisent six jobs effectifs avec la matrice des trois images. Le [guide GitHub Actions](GITHUB_ACTIONS.md) détaille chaque étape, les permissions, les commandes, les artefacts et le diagnostic des échecs. Le [rapport de publication](RESULTATS_GITHUB_ACTIONS.md) distingue les opérations réellement exécutées des procédures à suivre.
