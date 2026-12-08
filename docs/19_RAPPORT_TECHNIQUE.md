# 19 — Rapport technique universitaire

**Projet :** Le dîner des philosophes en microservices — Du comportement naïf à l'exclusion mutuelle et à l'interblocage.

**Référence :** [PDF officiel, six pages](source/projet.pdf). **Implémentation :** dépôt `dining-philosophers`, Java cible 17, Spring Boot, Maven. **Preuves :** [AUDIT](AUDIT.md), [RESULTATS_TESTS](RESULTATS_TESTS.md) et fichiers explicitement référencés sous `docs/evidence`.

## Résumé

Le projet étudie progressivement la coordination de processus indépendants. Une première version autorise les repas simultanés sans ressources. Un superviseur naïf révèle un cycle d'attente ; une réservation de paire sans protection révèle une course. Une section critique locale rend la paire atomique dans une JVM. Le système est ensuite distribué : chaque philosophe porte initialement un jeton, diffuse des demandes HTTP horodatées et reçoit les droits nécessaires après une admission décidée par tous les pairs. Une seconde solution utilise Curator et ZooKeeper. Enfin, les mêmes services philosophes réalisent des calculs de degrés et d'accessibilité sous une architecture Master–Worker.

Le critère principal est la correction et sa compréhension. L'implémentation ne revendique pas disponibilité permanente ou récupération transparente après perte mémoire. Les limites sont un élément du résultat technique.

## État initial et périmètre

L'audit a trouvé des philosophes dans les TP `tp2-spring`, `tp3-kafka` et `tp5-resilience`. Les sources examinées répondaient à d'autres sujets : notamment acquisition de fourchettes voisines et absence du protocole par diffusion Lamport demandé ici. Ces projets n'ont pas été modifiés. Le dépôt indépendant évite de changer leur fonction et de confondre leurs anciens résultats avec de nouvelles validations.

Les deux exemplaires du PDF retrouvés dans Downloads possédaient la même empreinte SHA-256 ; une copie et sa transcription sont conservées sous `docs/source` pour la traçabilité. Les exigences précises et leur niveau d'avancement sont dans la matrice d'audit, qui prime sur toute formulation générale de ce rapport.

## Architecture retenue

Quatre modules Maven séparent types communs, philosophe, superviseur et moniteur. Un module de code n'est pas nécessairement un microservice : `common` n'a aucun processus autonome. Le même JAR philosophe est exécuté N fois avec des identités uniques. Le Master est un composant du philosophe choisi pour traiter une requête de graphe ; les autres instances exécutent les tâches Workers.

Les appels de coordination et de calcul utilisent HTTP. Kafka transporte des faits d'observation. Le moniteur ne participe pas à l'attribution et ses photographies successives ne forment pas un instantané distribué atomique. Actuator facilite santé et diagnostic ; il ne démontre pas à lui seul un invariant de sûreté.

## Progression expérimentale

L'étape gâtée valide boucle, durée et émission de HUNGRY/EATING/DONE. Le superviseur individuel protège chaque attribution mais permet possession partielle et cycle. Le test sans verrou impose un entrelacement où deux threads lisent les ressources libres avant d'écrire. La variante `pairLocked` couvre disponibilité et réservation sous le même moniteur, empêchant ce contre-exemple dans une JVM unique.

Les erreurs de ces variantes sont intentionnelles et identifiées. Une défaillance observée dans la variante protégée ou dans les jetons ne serait pas une « démonstration » acceptable : elle exigerait un correctif et un nouveau test.

## Protocole HTTP

L'admission suit une priorité `(Lamport,id)` et exige tous les accords. Le demandeur conserve son identifiant et son timestamp initial lors des retries. Chaque pair mémorise les demandes, accords et séquences terminées ; une ancienne copie ne peut rouvrir une demande libérée.

Le candidat admis collecte F0 et F1, règle automatique indépendante du voisinage. Chaque transfert enlève le droit de la source avant envoi et porte une version et un identifiant déterministe. La cible déduplique en conservant la version maximale déjà vue par jeton ; l'outbox de la source permet de confirmer une livraison sans recréer le jeton après timeout.

L'admission globale limite le parallélisme à un repas. Ce compromis simplifie la preuve d'absence de collecte concurrente circulaire. L'argument d'équité du protocole abstrait suppose livraison éventuelle, participants disponibles et repas finis. L'application abandonne toutefois l'admission et la collecte après un délai métier de 30 secondes ; sa progression réelle suppose donc des demandes non annulées et des délais compatibles avec cette borne. La livraison éventuelle seule ne suffit pas à prouver un repas et aucun théorème d'absence de famine sous délais arbitraires n'est revendiqué. Une partition mène à l'attente ou à une erreur sûre.

## ZooKeeper

Curator implémente la recette de mutex à znodes éphémères séquentiels. Les verrous sont acquis dans le même ordre pour tous les participants et rendus en sens inverse. Le code surveille les changements de connexion et abandonne l'activité simulée lorsque le droit devient incertain.

La session ne garantit pas qu'un ancien processus suspendu arrête immédiatement un effet externe. Un fencing vérifié par la ressource serait nécessaire en production. L'instance ZooKeeper unique du laboratoire ne fournit pas de haute disponibilité ; la comparaison expérimentale, lorsqu'exécutée, doit être interprétée dans cette configuration.

## Graphes et traitement des doublons

Le partitionnement donne un propriétaire unique à chaque sommet et transmet les arêtes incidentes nécessaires. Les arêtes traversant plusieurs partitions peuvent apparaître dans plusieurs messages ; seules les incidences des sommets propriétaires sont comptées. Cette règle conserve les boucles et multiarêtes conformément au contrat.

Les tâches possèdent des identifiants uniques. Un échec ou dépassement de délai permet une relance d'un calcul pur sur un autre Worker. La collection accepte une réponse valide par tâche attendue. Le BFS procède par niveaux : expansion de frontière, union, retrait des visités puis barrière avant le niveau suivant. Les cycles n'empêchent pas sa terminaison sur un graphe fini.

## Exploitation et reproductibilité

Le Dockerfile multi-stage construit puis exécute les JAR sous un utilisateur non privilégié. Compose définit adresses internes, ports hôtes, Kafka KRaft et ZooKeeper. Les philosophes disposent de protections de démarrage pour éviter une recréation silencieuse des droits volatils. Kubernetes apporte les identités et l'orchestration, avec les mêmes restrictions applicatives de reprise.

La CI décrit compilation, tests, construction des images et validation des configurations. Aucun déploiement public ni registre privé fictif n'est inclus. Un workflow présent est un livrable exécutable ; son succès doit être constaté sur un run réel avant d'être revendiqué.

## Validation et mesures

Les tests unitaires ciblent des règles précises. Les tests de concurrence imposent certains entrelacements et observent les autorisations. Les tests de réseau et de sessions examinent les cas de réponse perdue, répétition, retard et indisponibilité selon leur inventaire réel. Les graphes distribués sont comparés à une référence séquentielle. Les benchmarks font varier taille et nombre de Workers avec graines et répétitions documentées.

Les chiffres, commandes, nombres de tests et blocages ne sont pas recopiés ici pour éviter une divergence avec les preuves. Consulter [RESULTATS_TESTS.md](RESULTATS_TESTS.md). Un outil absent, un test ignoré ou une image non téléchargeable y est une limite, jamais un succès implicite.

## Difficultés et choix justifiés

La principale difficulté est l'incertitude après une requête HTTP : la perte d'une réponse ne prouve pas la perte d'une opération. Les identifiants et versions rendent les nouvelles tentatives sûres ; l'absence de recréation par timeout protège l'exclusivité. La seconde difficulté est la reprise : ni un nom stable ni un redémarrage Docker ne restaurent l'état distribué. Le laboratoire bloque donc la reprise individuelle dangereuse et documente une réinitialisation complète par époque.

Le calcul de degrés paraît simple mais les arêtes de frontière et multiarêtes demandent un contrat exact. Le propriétaire de sommet évite les doubles agrégations sans supprimer des occurrences légitimes. Pour les petits graphes, les coûts HTTP peuvent dépasser le gain CPU : un résultat plus lent est un enseignement sur la granularité, pas une mesure à cacher.

## Limites et perspectives

Le projet utilise un membership fixe, un état de jetons volatil, des participants coopératifs et une admission sérialisante. Il ne fournit pas consensus de récupération, reconfiguration en ligne, protection byzantine ou fencing d'une ressource externe. Le Master conserve le graphe complet en mémoire et le partitionnement simple n'optimise pas les coupes d'arêtes.

Les prolongements pertinents sont un modèle formel du protocole, un journal durable avec reprise, une réservation de paires disjointes, des ensembles ZooKeeper/Kafka multi-nœuds et un partitionnement de graphes mesuré sur plusieurs machines. Chacun modifie les hypothèses et nécessite de nouvelles preuves, pas seulement des paramètres supplémentaires.

## Bibliographie

- [Spring Boot](https://docs.spring.io/spring-boot/).
- [ZooKeeper recipes](https://zookeeper.apache.org/doc/current/recipes.html).
- [Curator recipes](https://curator.apache.org/docs/recipes/).
- [Testcontainers et Spring Boot](https://docs.spring.io/spring-boot/reference/testing/testcontainers.html).
- [Cours sur l'exclusion mutuelle cité par le PDF](https://people.cs.rutgers.edu/~pxk/classes/417/notes/mutex.html).
- [Article original sur les horloges logiques](https://lamport.azurewebsites.net/pubs/time-clocks.pdf).
- [Kafka](https://kafka.apache.org/documentation/), [Docker](https://docs.docker.com/), [Kubernetes](https://kubernetes.io/docs/), [Maven](https://maven.apache.org/guides/), [GitHub Actions](https://docs.github.com/actions).
