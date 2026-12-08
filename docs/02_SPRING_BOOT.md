# 02 — Java, Maven et Spring Boot dans ce projet

## Java : douze repères

1. **Qu'est-ce que c'est ?** Java est un langage typé ; son compilateur produit du bytecode exécuté par une JVM. Le JDK contient le compilateur `javac`, les outils et une JVM.
2. **Problème résolu.** Des types vérifiés et une bibliothèque de concurrence facilitent la représentation de messages et d'états partagés. La JVM exécute le même bytecode sur plusieurs systèmes compatibles.
3. **Pourquoi ici ?** Le sujet exige Java/Spring. Les `record` représentent des messages immuables et les verrous protègent des invariants locaux.
4. **Fonctionnement interne.** Maven appelle le compilateur ; au lancement, la JVM charge les classes, vérifie le bytecode et peut compiler les portions chaudes en code machine. Le ramasse-miettes libère les objets inaccessibles. Une pause du GC ne signifie pas que le processus a perdu ses droits distribués.
5. **Concepts fondamentaux.** Classe, objet, interface, exception, thread, heap partagée, pile de thread, visibilité mémoire et immutabilité. Une référence `final` ne rend pas un tableau immuable ; un tableau final peut encore être modifié.
6. **Dans le code.** Le compteur Lamport utilise une synchronisation locale ; le superviseur protège les propriétaires ; les tâches graphes transportent des données JSON. Chercher `record`, `synchronized` et `Executor` sous les `src/main/java`.
7. **Configuration.** `<java.version>17</java.version>` dans `pom.xml` ; version de la JVM réellement utilisée visible dans `mvn -version`.
8. **Instructions.** `public` expose un type ou une méthode ; `private` masque un détail ; `synchronized` acquiert le moniteur de l'objet ; `try/finally` garantit le passage dans le nettoyage après une sortie Java normale ou exceptionnelle. Il ne survit pas à `kill -9`.
9. **Lancer/tester/déboguer.** Depuis la racine : `java -version`, `mvn test`, puis `java -jar philosopher-service/target/philosopher-service-1.0.0.jar`. Dans IntelliJ, poser un point d'arrêt dans un contrôleur. Suspendre toute la JVM modifie les hypothèses temporelles : ne pas confondre cet effet avec un bug du verrou.
10. **Limites.** Java ne fournit pas de mémoire commune entre microservices. `volatile` améliore la visibilité d'un champ, mais ne rend pas un test suivi d'une écriture atomique.
11. **Alternatives.** Kotlin sur JVM ; Go pour des goroutines ; Rust pour un contrôle mémoire strict. Elles ne changent pas les problèmes du réseau.
12. **Question d'oral.** « Pourquoi ne pas utiliser une map concurrente et supprimer tous les verrous ? » Parce qu'une structure thread-safe protège ses opérations individuelles ; l'invariant impliquant deux fourchettes exige une opération composée atomique.

## Maven : douze repères

1. **Définition.** Maven construit un projet à partir d'un modèle `pom.xml`.
2. **Problème.** Il évite des compilations manuelles et résout les dépendances transitives.
3. **Rôle ici.** Le POM racine est un agrégateur `packaging=pom`. Son réacteur compile `common` avant les services qui en dépendent.
4. **Interne.** Maven calcule le modèle effectif (parents, propriétés, profils), construit le graphe des modules, télécharge les artefacts absents dans `~/.m2/repository` puis exécute les goals des plugins liés aux phases.
5. **Concepts.** Coordonnées `groupId:artifactId:version`, dépendance, scope, plugin, phase, réacteur et dépôt local. Une dépendance apporte du code ; un plugin exécute une action de construction.
6. **Code concerné.** Les quatre POM de modules définissent leurs besoins. `common` n'est pas une application Boot et n'a pas besoin d'un serveur embarqué.
7. **Configuration.** `pom.xml` racine, `*/pom.xml` ; éventuellement la configuration utilisateur `~/.m2/settings.xml`, qui ne doit pas être publiée avec des identifiants.
8. **Instructions.** `parent` hérite de versions cohérentes ; `modules` donne les projets du réacteur ; `scope=test` exclut JUnit du runtime de production ; le plugin Boot produit un JAR exécutable avec dépendances.
9. **Commandes, racine du dépôt.** `mvn test` exécute les tests Surefire ; `mvn verify` déroule aussi les vérifications liées à cette phase ; `mvn -DskipTests package` construit sans exécuter les tests et ne constitue donc pas une validation. `mvn -pl philosopher-service -am test` ajoute les modules requis. `mvn dependency:tree` aide à expliquer une version transitive.
10. **Limites.** Le premier build nécessite le réseau ou un cache complet. Un succès local peut dépendre d'un cache : une CI propre vérifie la reproductibilité.
11. **Alternatives.** Gradle offre un modèle plus programmable ; une compilation manuelle convient à un fichier, pas à ce laboratoire multi-module.
12. **Question.** « `clean` est-il nécessaire à chaque lancement ? » Non ; il supprime `target`, utile pour éliminer les restes, mais il ralentit les cycles de travail et n'améliore pas le protocole.

## Spring Boot : douze repères

1. **Définition.** Spring Boot assemble une application Spring avec des choix par défaut et de l'auto-configuration.
2. **Problème.** Il fournit rapidement un serveur HTTP, des conversions JSON, une configuration externe et des indicateurs de santé.
3. **Rôle ici.** Chaque philosophe est un microservice Boot autonome ; superviseur et moniteur ont leurs propres processus.
4. **Interne.** `SpringApplication.run` construit le contexte. Le component scan découvre les classes annotées ; l'injection résout leurs constructeurs. L'auto-configuration tient compte du classpath et des propriétés. Spring MVC route la requête ; Jackson convertit son corps JSON ; Tomcat utilise ses threads pour exécuter les contrôleurs.
5. **Concepts.** Bean (objet géré), singleton par contexte, injection de dépendances, auto-configuration, configuration externe, contrôleur et service. Un bean singleton peut être appelé simultanément : singleton ne signifie pas thread unique.
6. **Dans le code.** Les classes `*Application` ouvrent les serveurs. Les contrôleurs exposent les `/api/...` ; les services portent les invariants. Les classes de graphe se trouvent sous `philosopher-service/src/main/java/fr/cytech/philosopher/graph` et sont incluses dans le scan du philosophe.
7. **Configuration.** `*/src/main/resources/application.properties` et variables d'environnement de Compose/Kubernetes. Les paramètres `--server.port=8200` en ligne de commande remplacent les valeurs de fichier.
8. **Instructions.** `@SpringBootApplication` combine configuration, auto-configuration et scan. `@RestController` sérialise les valeurs renvoyées. `@PostMapping` réserve une route HTTP POST. `@RequestBody` désérialise le corps. `@Value` injecte une propriété. `@PreDestroy` intervient à l'arrêt du contexte et permet de demander l'arrêt des exécuteurs.
9. **Lancement/débogage.** À la racine : `mvn package`, puis un `java -jar ... --server.port=...` par terminal. Tester `curl -i http://localhost:8200/actuator/health`. Une connexion refusée signifie qu'aucun serveur n'écoute à cette adresse, pas que le JSON est mal formé. Lire le premier `Caused by` utile dans les logs.
10. **Limites.** Boot n'apporte ni consensus, ni déduplication métier automatique, ni ordre FIFO interservices. Une annotation transactionnelle de base de données ne rend pas plusieurs appels HTTP atomiques.
11. **Alternatives.** Quarkus, Micronaut ou serveur Java explicite. Ici Boot répond au sujet et facilite Actuator et les tests Spring.
12. **Question.** « Pourquoi injecter un transport au lieu de créer un client HTTP dans chaque méthode ? » Pour centraliser les délais et pouvoir tester les pertes et erreurs indépendamment du vrai réseau.

## Trajet concret d'un message

```mermaid
sequenceDiagram
  participant C as curl
  participant T as Tomcat
  participant R as Contrôleur REST
  participant S as État métier
  C->>T: POST JSON
  T->>R: objet Java désérialisé
  R->>S: opération sous verrou local
  S-->>R: photographie / résultat
  R-->>C: statut HTTP et JSON
```

L'objet reçu est un message ; la logique métier valide son époque, son identifiant et sa version. Un corps JSON valide syntaxiquement peut être invalide pour le protocole. Une réponse HTTP 200 n'est une autorisation que si le champ métier attendu l'accorde.

Sources : [Java 17](https://docs.oracle.com/en/java/javase/17/), [Maven](https://maven.apache.org/guides/), [Spring Boot](https://docs.spring.io/spring-boot/), [Spring MVC](https://docs.spring.io/spring-framework/reference/web/webmvc.html).
