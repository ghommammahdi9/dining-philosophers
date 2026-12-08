# 09 — Docker et Docker Compose

## Docker : douze repères

1. **Définition.** Docker construit et exécute des images sous forme de conteneurs. Une image décrit un système de fichiers et des métadonnées ; un conteneur est une instance de cette image avec des processus.
2. **Problème.** Les trois services ont besoin de la même JVM et de paramètres connus, tandis que Kafka et ZooKeeper ont leurs propres distributions.
3. **Pourquoi ici ?** Le laboratoire peut être lancé avec des noms réseau stables et des versions d'images explicites. Le Dockerfile commun reçoit le nom du module à construire.
4. **Interne.** Sous Linux, namespaces et cgroups isolent et limitent les processus ; les couches de l'image sont réutilisables. Le conteneur partage le noyau de l'hôte. Une VM possède un noyau invité et du matériel virtualisé : elle offre une frontière différente et coûte généralement davantage en ressources.
5. **Concepts.** Image, tag, digest, conteneur, couche, registre, volume, réseau bridge, port publié et utilisateur. Un tag peut être déplacé par un éditeur ; pour un archivage strict, relever aussi le digest réellement téléchargé.
6. **Code concerné.** `Dockerfile` produit les images des trois applications ; `compose.yaml` fournit le laboratoire et ses variables. Le même JAR de philosophe est instancié trois fois avec des identités différentes.
7. **Configuration.** `Dockerfile`, `.dockerignore`, `compose.yaml` ; aucun mot de passe n'est nécessaire pour le laboratoire local. Les services sont publiés sur `127.0.0.1` pour un usage sur cette machine.
8. **Instructions.** Voir le commentaire ligne par ligne ci-dessous.
9. **Lancer/tester/déboguer.** Commandes depuis la racine : `docker version`, `docker compose version`, `docker compose config`, `docker compose build`, `docker compose up -d`, `docker compose ps`, `docker compose logs -f philosopher-0`. `docker inspect` donne l'état d'un conteneur ; `docker stats` montre ses ressources. Le résultat attendu est un démarrage sain, qui doit être confirmé dans les logs et `/actuator/health`.
10. **Limites.** Un conteneur n'est pas une sauvegarde mémoire. Redémarrer un philosophe réinitialise son état Java. Docker ne protège pas l'unicité des jetons à sa place. L'image actuelle compile avec `-DskipTests` : la CI et le développeur doivent tester séparément.
11. **Alternatives.** Podman pour des conteneurs OCI, JVM lancées directement pour déboguer, VM pour isoler davantage le noyau.
12. **Question.** « Pourquoi ne pas mettre Maven et le code source dans l'image finale ? » Ils ne sont pas nécessaires pour exécuter le JAR ; une construction multi-stage réduit le contenu runtime et sépare compilation et exécution.

## Dockerfile expliqué

```dockerfile
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY . .
ARG MODULE=philosopher-service
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -pl ${MODULE} -am package -DskipTests
```

La première image contient Maven et le JDK. `AS build` nomme cette étape. `WORKDIR` fixe le répertoire des instructions suivantes ; `COPY` fournit les sources. `ARG` définit un paramètre de construction, pas une propriété Java runtime. `-pl` sélectionne le module et `-am` ajoute `common` ; `-B` évite l'interface interactive. Le mount BuildKit conserve le dépôt Maven entre constructions, avec accès sérialisé par `sharing=locked`. Les tests sont exclus de ce build d'image pour ne pas dépendre de Docker imbriqué pendant sa construction ; exécuter `mvn verify` avant d'accepter l'image.

```dockerfile
FROM eclipse-temurin:17-jre-jammy
ARG MODULE=philosopher-service
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid 10001 --home-dir /app --no-create-home app
RUN mkdir -p /state && chown app:app /state
WORKDIR /app
COPY --from=build /workspace/${MODULE}/target/${MODULE}-1.0.0.jar /app/app.jar
COPY --chmod=755 docker/healthcheck.sh /app/healthcheck.sh
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 CMD ["/app/healthcheck.sh"]
ENV SERVER_PORT=8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","/app/app.jar"]
```

L'étape finale contient un JRE. Elle crée un utilisateur sans privilège, copie uniquement le JAR depuis l'étape de compilation et utilise ce compte pour l'exécuter. `EXPOSE` documente le port ; il ne le publie pas sur l'hôte. `ENV` donne une valeur runtime par défaut. La forme tableau d'`ENTRYPOINT` lance Java directement, ce qui facilite la réception du signal d'arrêt. Le pourcentage RAM laisse une marge à la JVM et aux allocations hors heap ; il ne remplace pas une limite de mémoire du conteneur.

Le `HEALTHCHECK` appelle le script HTTP Actuator toutes les dix secondes, laisse quarante secondes de démarrage et marque l'instance unhealthy après cinq échecs. Un état unhealthy ne récupère pas les jetons ; `restart: "no"` évite une réinitialisation automatique.

Chaque instruction qui modifie le système de fichiers peut produire une couche. Copier tout le dépôt avant la compilation est simple mais invalide le cache de compilation après une modification de source ; un découpage plus fin améliorerait les builds fréquents.

## Compose : douze repères

1. **Définition.** Compose décrit plusieurs services, réseaux et volumes dans un fichier YAML.
2. **Problème.** Lancer huit processus à la main avec leurs DNS et ports est source d'erreurs.
3. **Rôle ici.** Trois philosophes, un superviseur, un moniteur, Kafka et ZooKeeper partagent le réseau `dining`.
4. **Interne.** Le client Compose résout variables et ancres YAML, crée les réseaux/volumes puis demande au moteur Docker de démarrer les conteneurs. Il applique les dépendances de lancement ; il ne devient pas un coordinateur du protocole.
5. **Concepts.** Service, `build`, `image`, `environment`, `ports`, `volumes`, `networks`, `depends_on`, `healthcheck` et ancre YAML.
6. **Code.** Le bloc `x-philosopher` mutualise l'image, les pairs et dépendances ; chaque entrée `philosopher-N` définit son propre `APP_ID`.
7. **Configuration.** `compose.yaml` à la racine ; les variables `MODE` et `EPOCH` sont évaluées par Compose avant le démarrage.
8. **Instructions.** `8080` est le port interne ; `127.0.0.1:8200:8080` publie P0 sur le port hôte 8200. `APP_PEERS` utilise les noms des services et le port interne. `localhost` dans P0 désignerait P0, pas P1. `restart: "no"` évite une réinitialisation automatique dangereuse des jetons. `service_healthy` attend la commande du healthcheck, mais ne garantit pas la disponibilité future.
9. **Lancement.** Utiliser les commandes de cohorte ci-dessous. `docker compose config --quiet` vérifie la résolution du fichier ; ce n'est pas un test de l'application.
10. **Limites.** Le Kafka et le ZooKeeper du laboratoire sont chacun uniques : aucune haute disponibilité. Les volumes persistent des données de ces outils, pas les champs Java des philosophes. Les volumes `philosopher-N-safety` conservent uniquement des marqueurs de non-reprise, pas les jetons.
11. **Alternatives.** Plusieurs commandes `docker run`, Podman Compose ou Kubernetes ; ce dernier demande plus de configuration et ne remplace pas les invariants applicatifs.
12. **Question.** « Un conteneur `running` est-il prêt ? » Non ; son processus peut tourner avant que le serveur HTTP ou Kafka n'accepte les requêtes. Il faut une vérification métier ou une probe.

## Commandes sûres pour une cohorte complète

Depuis `/home/cytech/IdeaProjects/dining-philosophers` :

```bash
# Une époque nouvelle pour un groupe entièrement arrêté.
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
export MODE=spoiled
docker compose config --quiet
docker compose build
docker compose up -d
docker compose ps
curl -i http://localhost:8181/actuator/health
```

Le dashboard est `http://localhost:8181`. Pour les autres scénarios, arrêter les activités puis la cohorte entière avant de changer `MODE`. Les valeurs sont `spoiled`, `naive`, `unsafe`, `locked`, `token`, `zookeeper`.

```bash
# Demande l'arrêt des boucles, puis arrête tous les conteneurs du laboratoire.
for port in 8200 8201 8202; do curl -s -X POST "http://localhost:$port/api/stop"; done
docker compose down
```

`down` conserve les volumes nommés. Les marqueurs `/state/started` sur les volumes de sécurité empêchent toute relance des conteneurs philosophes avec un état volatil réinitialisé. Le garde Java utilise en plus `APP_GUARD_DIR=/state/java-guards` pour refuser une deuxième création de jetons d'un couple époque/id. Le mode est fixé par la configuration dès le démarrage et le dashboard ne le change pas à chaud.

Pour une **réinitialisation volontaire complète du laboratoire**, après extinction de tous ses conteneurs, on peut exécuter les commandes suivantes. Elles effacent aussi les historiques Kafka et ZooKeeper de ce laboratoire ; sauvegarder les preuves utiles auparavant :

```bash
docker compose down -v
export EPOCH="$(cat /proc/sys/kernel/random/uuid)"
export MODE=token
docker compose up -d
```

Cette suppression est justifiée uniquement pour une expérience vierge ; elle n'est pas une récupération conservant les droits antérieurs. Ne pas exécuter `docker compose restart philosopher-0` en mode jetons, ni supprimer isolément son marqueur pour le forcer à repartir.

Sources : [Dockerfile](https://docs.docker.com/reference/dockerfile/), [Compose](https://docs.docker.com/compose/), [ordre de démarrage](https://docs.docker.com/compose/how-tos/startup-order/).
