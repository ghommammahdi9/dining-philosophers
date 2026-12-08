# 13 — Stratégie de tests et interprétation des preuves

Le sujet distingue unités, intégration, concurrence et résilience. Une même exécution ne couvre pas forcément ces quatre niveaux. Les résultats effectivement obtenus sont dans [RESULTATS_TESTS.md](RESULTATS_TESTS.md) ; ce chapitre explique ce que les tests doivent établir et ce qu'ils ne peuvent pas conclure.

## JUnit 5 : douze repères

1. **Définition.** JUnit fournit le moteur et les APIs de tests Java ; Jupiter est le modèle utilisé pour écrire des `@Test`.
2. **Problème.** Vérifier des propriétés de manière répétable et signaler un écart par un échec exploitable.
3. **Usage ici.** Tester les horloges, fourchettes, requêtes, transferts et graphes sans dépendre d'un clic dans le navigateur.
4. **Interne.** Surefire découvre les classes de test, JUnit instancie leur contexte et exécute les méthodes ; une assertion ou exception inattendue fait échouer le test.
5. **Concepts.** Fixture, assertion, cycle de vie, test paramétré, timeout et isolation entre tests.
6. **Code.** Les tests sont dans `*/src/test/java`, par exemple `AdmissionTest`, `TokenStoreTest`, `ForksTest`, `EventJournalTest`, `GraphAlgorithmsTest` et `GraphMasterTest`.
7. **Configuration.** Dépendance `spring-boot-starter-test` héritée du parent ; configuration Surefire fournie par le parent Maven.
8. **Instructions.** `@Test` déclare un cas ; `assertThrows` vérifie une erreur prévue ; `assertEquals` compare le résultat ; un timeout empêche une attente infinie mais ne prouve pas seul l'absence de deadlock.
9. **Lancer.** À la racine : `mvn test`, ou `mvn -pl philosopher-service -am -Dtest=AdmissionTest -Dsurefire.failIfNoSpecifiedTests=false test`. Lire les rapports sous `target/surefire-reports` de chaque module.
10. **Limites.** Mille itérations sans défaut ne démontrent pas tous les entrelacements possibles. Un test multithread non déterministe peut passer par chance.
11. **Alternatives.** TestNG, property-based testing avec jqwik, exploration de modèles avec TLA+ ou outils de vérification spécifiques.
12. **Question.** « Un test rouge signifie-t-il que l'algorithme est incorrect ? » Il peut aussi révéler un test erroné ou une infrastructure absente ; il faut lire l'assertion et la cause avant de corriger.

## Mockito : douze repères

1. **Définition.** Mockito remplace une dépendance par un objet contrôlable dans un test.
2. **Problème.** Produire précisément une panne Worker ou une réponse tardive sans arrêter un vrai cluster.
3. **Pourquoi ici ?** Les tests du Master peuvent contrôler le transport tout en exécutant réellement partitionnement, relance et agrégation.
4. **Interne.** Un mock intercepte les appels, renvoie les valeurs configurées et mémorise les interactions. Il n'exécute pas le vrai réseau.
5. **Concepts.** Mock, stub, spy, `when/thenReturn`, `thenThrow`, `verify`, argument captor et réponses programmées.
6. **Code.** Chercher les usages de `Mockito` et `mock` dans `philosopher-service/src/test/java`, notamment les tests du transport Worker. Le test doit aussi vérifier la valeur finale, pas seulement le nombre d'appels.
7. **Configuration.** Mockito est apporté par `spring-boot-starter-test` ; ne pas doubler arbitrairement ses versions.
8. **Instructions.** Un `thenThrow` simule une défaillance ; `verify` prouve qu'un chemin a été pris ; un argument capturé permet de vérifier que le même identifiant de tâche a été retenté.
9. **Débogage.** Une erreur « wanted but not invoked » signifie que l'appel attendu n'a pas eu lieu sur ce mock ; cela peut venir d'un autre chemin ou d'une autre instance injectée.
10. **Limites.** Un mock peut reproduire une hypothèse fausse sur HTTP ; il faut des tests d'intégration réels en complément.
11. **Alternatives.** Faux transport écrit à la main, serveur HTTP local programmable, WireMock ou MockWebServer.
12. **Question.** « Pourquoi éviter de mocker la classe dont on teste l'algorithme ? » On testerait surtout ses propres réponses préparées, sans exécuter la logique à valider.

## Testcontainers : douze repères

1. **Définition.** Bibliothèque qui lance des services réels dans des conteneurs temporaires pour les tests.
2. **Problème.** Vérifier Kafka ou une autre dépendance sans exiger une installation permanente et une configuration manuelle identique sur chaque poste.
3. **Usage ici.** Un test Kafka peut publier un vrai événement et attendre sa consommation ; il complète le test unitaire du journal.
4. **Interne.** Le test contacte le moteur Docker, tire une image, démarre le conteneur, attend sa disponibilité et récupère les ports dynamiques. Un mécanisme de nettoyage supprime les conteneurs de test.
5. **Concepts.** Image de test, port mappé, readiness, lifecycle, propriété dynamique et nettoyage.
6. **Code.** La dépendance Kafka Testcontainers est déclarée dans `monitor-service/pom.xml`. Consulter l'inventaire réel des classes de test et [RESULTATS_TESTS.md](RESULTATS_TESTS.md) pour savoir quel test a réellement été exécuté ; la seule dépendance ne prouve pas une intégration.
7. **Configuration.** POM, image référencée dans le test et accès Docker. Aucun port fixe n'est requis si le test utilise le port fourni par le conteneur.
8. **Instructions.** `start()` lance et attend ; `getBootstrapServers()` donne l'adresse utilisable ; une propriété Spring dynamique injecte cette adresse. Tester `localhost:9092` au lieu du port mappé rendrait le test dépendant d'un Kafka externe.
9. **Lancer.** Vérifier `docker info`, puis `RUN_KAFKA_TESTS=true mvn -pl monitor-service -am test` pour activer le test Kafka. Si l'image n'est pas téléchargeable, noter la commande et l'erreur réseau au lieu de déclarer le test réussi.
10. **Limites.** Docker et les images sont nécessaires. Un broker unique temporaire n'éprouve ni réplication multi-broker ni panne de quorum. Un test désactivé faute de Docker est ignoré, pas vérifié.
11. **Alternatives.** Serveur embarqué pour certains outils, Compose de test, services externes dédiés avec nettoyage strict.
12. **Question.** « Pourquoi ne pas utiliser Testcontainers pour chaque addition d'horloge ? » Le test unitaire suffit ; lancer une infrastructure n'apporte aucune preuve pertinente à cette règle arithmétique.

## Tests Spring Boot

Les tests de contrôleur vérifient conversion JSON, statuts et routage. `@SpringBootTest` peut charger une vraie application et un serveur sur port aléatoire ; un test MockMvc peut exercer MVC sans ouvrir de socket. Il faut nommer ce qui est réellement utilisé : l'un n'est pas automatiquement une preuve de plusieurs processus HTTP.

## Matrice de propriétés

| Propriété | Scénario de test pertinent | Observation indispensable |
|---|---|---|
| Horloge correcte | Réceptions grandes/petites, mises à jour concurrentes | Valeur max+1 et aucune perte |
| Course naïve | Barrière après lectures, deux réservations concurrentes | Deux accords incompatibles reproduits |
| Deadlock naïf | Chacun acquiert sa première ressource | Cycle complet des attentes/propriétaires |
| Paire atomique | Nombreux threads disputant les paires | Aucun chevauchement de repas sur une fourchette |
| Admission exclusive | Demandes concurrentes avec égalité d'horloges | Un seul admis, priorité déterministe |
| Transfert idempotent | Même transfert reçu plusieurs fois | Un seul droit, version stable |
| Réponse perdue | Réception réussie puis perte de l'accusé | Pas de remise en possession source |
| Message ancien | RELEASE puis REQUEST retardé | Aucune réouverture de la demande |
| Partition réseau | Pair inaccessible | Blocage sûr, aucune création de jeton |
| Worker indisponible | Exception sur transport, relance ailleurs | Résultat égal à la référence, une seule agrégation |
| BFS cyclique | Arcs en cycle et sommet inaccessible | Terminaison, ensemble visité correct |
| Session ZooKeeper | SUSPENDED/LOST en cours de travail | Activité arrêtée et ancien droit non repris |
| Monitoring dupliqué | Même `eventId` reçu deux fois | Une entrée et compteur doublon |

## Déterminisme et limites

Utiliser `CountDownLatch`, `CyclicBarrier`, futures et transports contrôlés pour imposer les étapes. Une attente bornée empêche le test de pendre, mais la propriété doit être une assertion métier. Conserver la graine des graphes aléatoires. Le benchmark doit distinguer échauffement, échantillons, erreurs et temps de référence.

La preuve de sûreté du protocole dépend de ses hypothèses ; les tests examinent seulement des traces finies. Il reste souhaitable d'explorer formellement réordonnancements et pertes, par exemple avec un modèle TLA+. Aucun résultat de performance ne doit être extrapolé à un cluster distant ou à des graphes en mémoire distribuée sans nouvelle mesure.

Sources : [JUnit 5](https://docs.junit.org/5.12.2/user-guide/), [Mockito](https://javadoc.io/doc/org.mockito/mockito-core/latest/org/mockito/Mockito.html), [Testcontainers](https://java.testcontainers.org/), [tests Boot cités par le sujet](https://docs.spring.io/spring-boot/reference/testing/testcontainers.html).
