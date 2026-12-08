# 18 — Préparer la soutenance

Les réponses ci-dessous expliquent le projet effectivement retenu et ses limites. Avant l'oral, reproduire les commandes du chapitre 15 et lire les preuves de [RESULTATS_TESTS.md](RESULTATS_TESTS.md). Un résultat attendu n'est pas une mesure ; les exemples de séquences du chapitre 05 sont explicitement théoriques.

## Questions théoriques

### 1. Quel est le problème des philosophes ?

Des processus veulent utiliser plusieurs ressources exclusives pour progresser. Si chacun garde une ressource en attendant une autre, ils peuvent former un cycle d'attente. Le problème sert à distinguer correction d'une attribution individuelle, atomicité d'une paire et coordination entre mémoires séparées.

### 2. Pourquoi commencer par des philosophes « gâtés » ?

Ils exécutent le cycle de base sans ressource partagée : des repas simultanés y sont corrects. Cette étape permet de valider la machine à états, les durées, les événements et l'observation avant d'ajouter la coordination. Elle donne aussi un comportement de référence pour comprendre ce que l'exclusion mutuelle réduit.

### 3. Quelle différence entre processus et thread ?

Chaque JVM philosophe est un processus avec sa mémoire. À l'intérieur, le thread du cycle et les threads HTTP partagent les mêmes objets. Un verrou Java peut coordonner ces threads, mais ne touche pas ceux d'une autre JVM.

### 4. La concurrence nécessite-t-elle plusieurs cœurs ?

Non : un seul cœur peut alterner plusieurs threads entre une lecture et une écriture et produire une course. Plusieurs cœurs permettent en plus le parallélisme physique. Le raisonnement de correction doit couvrir les entrelacements, pas seulement la simultanéité matérielle.

### 5. Qu'est-ce qu'une machine à états dans ce code ?

Le philosophe passe de THINKING à HUNGRY puis EATING et revient après DONE. Les transitions structurent la boucle et produisent les événements. L'état affiché ne constitue pas une réservation : l'autorisation résulte de l'algorithme choisi.

### 6. Qu'est-ce qu'une section critique ?

C'est un bloc qui accède à un état partagé dont un invariant doit être préservé. Ici il faut vérifier les deux propriétaires et les affecter ensemble. Protéger seulement la dernière affectation laisse encore deux threads accepter une paire incompatible.

### 7. Que garantit `synchronized` ?

Sur une même instance, un seul thread exécute à la fois une section synchronisée utilisant son moniteur. La sortie et l'acquisition suivante établissent aussi une relation de visibilité mémoire. Cela ne protège pas une méthode non synchronisée qui accède au même tableau et ne coordonne pas deux processus.

### 8. Pourquoi `volatile` ne suffit-il pas pour deux fourchettes ?

Il ne fusionne pas plusieurs opérations en une opération atomique. Deux threads peuvent lire les valeurs récentes, conclure tous deux qu'elles sont libres et écrire ensuite. L'invariant de paire a besoin d'une section critique composée.

### 9. Que sont les quatre conditions de Coffman ?

Exclusion mutuelle, possession avec attente, absence de préemption et attente circulaire. Le scénario naïf permet les quatre : chacun garde sa gauche, attend sa droite et ne peut pas retirer celle d'un voisin. La réservation atomique casse la possession partielle suivie d'attente ; l'ordre de verrous casse le cycle.

### 10. Deadlock et starvation sont-ils identiques ?

Un deadlock bloque un ensemble de processus par dépendance circulaire. La starvation peut ne concerner qu'un demandeur continuellement dépassé alors que le reste du système progresse. Les solutions doivent donc traiter l'ordre d'accès, pas seulement éviter les cycles.

### 11. Un timeout prouve-t-il un deadlock ?

Non : un pair lent, une partition ou un CPU saturé donnent aussi une absence de réponse. Pour démontrer le scénario naïf, on montre les propriétaires et le cycle des attentes. Le timeout borne une expérience, mais ne constitue pas cette preuve structurelle.

### 12. Pourquoi ne pas comparer les heures des ordinateurs ?

Les horloges physiques peuvent être désynchronisées, ajustées ou retardées. Lamport donne un ordre compatible avec les dépendances des messages sans exiger une heure identique. Les dates physiques restent utiles à l'affichage, pas à l'arbitrage retenu.

### 13. Comment met-on à jour Lamport ?

Un événement local incrémente le compteur. Une réception horodatée t remplace L par `max(L,t)+1`. La mise à jour est protégée dans `LamportClock` pour éviter les pertes quand plusieurs threads reçoivent simultanément.

### 14. Que signifie happened-before ?

C'est l'ordre local d'un processus, l'envoi avant sa réception et la fermeture transitive de ces liens. Si a précède b selon cette relation, son horloge est plus petite. Deux événements sans lien dans les deux sens sont concurrents, même si leurs compteurs diffèrent.

### 15. Une horloge plus petite prouve-t-elle une causalité ?

Non : Lamport ne garantit que l'implication causalité vers ordre numérique. Le tri d'événements indépendants peut choisir un ordre sans les rendre causalement liés. Pour distinguer concurrence et causalité, une horloge vectorielle apporte plus d'information, avec un coût supplémentaire.

### 16. Comment départager deux demandes au même compteur ?

Le protocole compare le couple `(timestamp,idPhilosophe)`. L'unicité des identifiants assure un départage déterministe. La séquence et l'époque distinguent les tentatives et cohortes ; une retransmission conserve la priorité initiale.

## Questions sur le protocole HTTP

### 17. Pourquoi conserver des jetons si l'admission est déjà exclusive ?

Le sujet impose des droits exclusifs mobiles représentant les fourchettes. L'admission dit qui peut commencer à les collecter ; le magasin de jetons prouve où se trouvent les ressources requises. Un philosophe ne commence donc pas à manger après les seuls accords : il attend aussi les deux jetons.

### 18. Qui décide de l'admission ?

Tous les autres philosophes accordent ou diffèrent selon leur état local et la priorité de la demande. Aucun pair permanent ni le moniteur ne décide pour les autres. Le demandeur collecte tous les accords, ce qui le rend dépendant de la disponibilité de tous dans cette version.

### 19. Pourquoi avoir choisi Ricart–Agrawala comme principe ?

L'ordre Lamport et les réponses différées donnent un raisonnement clair d'exclusion mutuelle entre processus sans mémoire partagée. Le projet adapte le différé à HTTP par répétition d'une demande identifiée. Le polling augmente le nombre de messages par rapport à la version à réponse différée unique.

### 20. Quelles fourchettes un demandeur reçoit-il ?

La règle automatique choisit F0 et F1, les deux plus petits identifiants, indépendamment de la position du philosophe. Elle satisfait l'absence de contrainte de voisinage. Elle ne cherche pas à utiliser toutes les paires disponibles : ce choix et l'admission globale limitent le débit à un repas.

### 21. Quelle limite de parallélisme assumez-vous ?

Un seul repas est admis en mode jetons, même si N permettrait plusieurs paires disjointes. La contrepartie est une preuve d'absence de réservation circulaire plus simple. Une optimisation devrait conserver l'unicité et l'équité tout en coordonnant les paires disjointes, et demanderait une nouvelle validation.

### 22. Pourquoi HTTP ne garantit-il pas un FIFO global ?

Les messages utilisent plusieurs connexions et plusieurs handlers peuvent travailler en parallèle. TCP ordonne les octets d'une connexion, pas toutes les opérations de toutes les connexions. Les identifiants, versions et tombstones rendent le protocole indépendant de cet ordre d'arrivée.

### 23. Quelle est l'identité d'une demande ?

Époque, identifiant du philosophe et numéro de séquence identifient la tentative ; le timestamp initial fixe sa priorité. Une retransmission renvoie cette même demande, pas une demande à priorité fraîche. Un accord reçu pour une ancienne tentative ne peut donc pas autoriser la suivante.

### 24. Pourquoi mémoriser les demandes terminées ?

Un REQUEST peut arriver après son RELEASE à cause de délais différents. Sans trace de fin, il pourrait rouvrir une attente fantôme. `completed` mémorise la plus grande séquence terminée par pair et rejette les messages plus anciens.

### 25. Quelle ligne est décisive dans `TokenStore.prepare` ?

La suppression du jeton d'`owned` précède la création/envoi du transfert. La source cesse ainsi de l'utiliser avant que la cible puisse l'accepter. La période en transit peut réduire la disponibilité, mais aucun timeout ne réinsère arbitrairement ce droit.

### 26. Que se passe-t-il si la cible reçoit mais que son ACK se perd ?

La source garde le transfert en outbox et retransmet le même identifiant et la même version. La cible reconnaît la version déjà traitée et répond sans recréer un droit. La source n'utilise pas le jeton pendant cette incertitude.

### 27. Pourquoi utiliser des versions en plus d'un identifiant de transfert ?

Le magasin conserve la version maximale déjà vue pour chaque jeton, ce qui reconnaît une vieille copie même après plusieurs déplacements. L'identifiant déterministe est validé et corrèle la source, la cible et la génération ; il n'est pas nécessaire de conserver tous les anciens identifiants. Une copie de génération précédente ne doit pas réactiver une possession après son départ.

### 28. Que signifie idempotence ?

Répéter la même opération a le même effet métier que l'effectuer une fois. Le transfert répété ne crée pas deux jetons et la fin répétée ne recrée pas une demande. L'absence de doublons réseau n'est pas nécessaire ; c'est l'effet qui doit être unique.

### 29. Le protocole est-il disponible pendant une partition ?

Pas nécessairement : obtenir tous les accords et certains jetons peut devenir impossible. Il choisit de bloquer ou d'annoncer l'erreur plutôt que de deviner que l'autre côté a perdu ses droits. La sûreté n'est donc pas confondue avec disponibilité permanente.

### 30. Quelle équité pouvez-vous défendre ?

Dans le modèle abstrait sans abandon, sous membership fixe, processus coopératifs, repas finis et livraison éventuelle, la priorité empêche les dépassements indéfinis par de nouvelles demandes informées. L'application réelle abandonne cependant après 30 secondes pour admission et collecte puis passe en ERROR. Sa progression suppose donc des demandes non annulées et des délais compatibles avec cette borne ; la livraison éventuelle seule ne garantit pas un repas. Les tests observent la progression dans leurs conditions, sans prouver une absence de famine sous délais arbitraires.

### 31. Pourquoi ne pas expirer un jeton après dix secondes ?

Une JVM peut être suspendue ou isolée tout en détenant le droit. À son retour, une réattribution par timeout produirait deux détenteurs. Le timeout est un outil d'attente, pas une preuve permettant de créer une ressource exclusive.

### 32. Peut-on redémarrer seulement P0 ?

Pas en réinitialisant son état mémoire en mode jetons : F0 peut déjà être chez P2. Le laboratoire bloque les incarnations réutilisant un état initial dangereux et demande une nouvelle cohorte complète avec une nouvelle époque après extinction de l'ancienne. Une vraie reprise demanderait un journal durable et un protocole de récupération.

### 33. L'époque suffit-elle si une ancienne JVM reste vivante ?

Non : les messages étrangers peuvent être rejetés, mais une ancienne activité pourrait encore agir sur une ressource externe non protégée. La procédure exige l'extinction des anciens processus et, en production, une validation de génération côté ressource. L'époque n'est pas une baguette magique de fencing.

### 34. Pourquoi ne pas garder le verrou Java pendant un POST HTTP ?

Un handler de réponse ou une autre demande peut avoir besoin du même verrou pour progresser. Attendre le réseau sous ce verrou introduirait un cycle local-réseau artificiel et dégraderait la disponibilité. Le code prépare les transitions sous verrou puis effectue l'appel à l'extérieur.

## ZooKeeper et graphes

### 35. Qu'est-ce qu'un znode éphémère séquentiel ?

C'est une entrée ZooKeeper liée à une session, dont le nom reçoit un suffixe ordonné à la création. L'éphémère facilite le retrait après expiration de session ; le séquentiel permet une file. La suppression dépend de la session constatée par le service, pas d'un timer Java arbitraire côté voisin.

### 36. Quel intérêt d'attendre son prédécesseur dans la recette de verrou ?

Cela évite de réveiller tous les demandeurs à chaque libération. Un changement du prédécesseur déclenche la relecture pertinente. Le watcher indique qu'il faut revalider l'état, pas qu'on détient automatiquement le verrou.

### 37. Comment éviter le deadlock avec deux verrous ZooKeeper ?

Tous acquièrent F0 avant F1 et libèrent en sens inverse. Une attente ne peut donc aller que vers un rang supérieur, ce qui empêche un cycle. Le nettoyage rend F0 si F1 n'est pas obtenu ou si une exception survient.

### 38. Que fait le code sur SUSPENDED ou LOST ?

Il considère la session inutilisable et demande l'interruption du repas simulé. Une reconnexion n'autorise pas à reprendre un ancien droit sans réacquisition. Pour une écriture externe, l'interruption coopérative seule ne suffit pas : la ressource doit contrôler un fencing.

### 39. ZooKeeper garantit-il une disponibilité absolue ?

Non : son ensemble a besoin d'un quorum et ses clients peuvent perdre leur session. Le serveur unique de laboratoire n'est même pas hautement disponible. On compare donc des garanties de coordination et une configuration donnée, sans prétendre tolérer toute panne.

### 40. Qui est le Master dans ce projet ?

L'instance philosophe dont on appelle l'API de graphe. Son `GraphMaster` partitionne et distribue les tâches ; les autres philosophes exécutent `GraphWorker`. Le Master des graphes n'est pas un coordinateur des jetons et n'est pas un microservice séparé.

### 41. Comment partitionnez-vous les degrés ?

Chaque sommet a un propriétaire logique unique, selon sa position répartie entre les partitions. Le Worker reçoit les arêtes incidentes nécessaires à ses sommets. Les résultats se réunissent par identifiant de sommet et le Master refuse une revendication doublée.

### 42. Une arête entre deux partitions est-elle comptée deux fois ?

Elle peut être transmise dans les deux partitions, mais chacune ne compte que l'incidence de son sommet propriétaire. Pour une arête non orientée u-v, cela produit exactement une unité pour u et une pour v. Ne pas supprimer l'une des incidences sous prétexte de déduplication.

### 43. Quelles conventions pour les boucles et multiarêtes ?

Une boucle non orientée ajoute deux au degré de son sommet ; une boucle orientée ajoute une entrée et une sortie. Les arêtes parallèles restent des occurrences distinctes et contribuent chacune. Le contrat du graphe conserve donc la liste des arêtes au lieu de la transformer en ensemble.

### 44. Pourquoi l'identifiant de tâche est-il indispensable ?

Un Worker peut recevoir une tâche, calculer, puis perdre sa réponse ; le Master la relance. Les deux résultats peuvent arriver. La collection accepte une seule fois le résultat correspondant à la tâche attendue, évitant les doubles agrégations et les réponses d'un ancien calcul.

### 45. Quand pouvez-vous relancer une tâche sans risque ?

Lorsque le calcul est pur pour sa partition et que l'agrégation est idempotente par tâche. Les degrés et l'expansion d'une frontière répondent à ce modèle. Une tâche qui débiterait un compte ou modifierait un système externe demanderait des garanties supplémentaires.

### 46. Comment le BFS distribué traite-t-il les cycles ?

Le Master conserve `visited`. Les Workers développent la frontière du niveau ; le Master unit les voisins, retire ceux déjà visités, puis crée le niveau suivant. Le cycle 0→1→2→0 ne réintroduit pas 0 indéfiniment.

### 47. Quelle est la condition d'arrêt du BFS ?

On arrête lorsque la cible est découverte ou lorsque la nouvelle frontière est vide. Le cas source=cible est accessible par un chemin de longueur zéro. L'absence de nouvelle frontière après traitement complet d'un niveau prouve qu'aucun sommet supplémentaire n'est atteignable dans le graphe fourni.

### 48. Comment vérifiez-vous les résultats distribués ?

Une implémentation séquentielle indépendante calcule la référence. Les tests comparent les degrés complets et le booléen d'accessibilité sur graphes ciblés et générés. Les réponses API exposent également la comparaison ; un désaccord ne doit pas être masqué comme un succès.

### 49. Que représentent speedup et efficacité ?

Le speedup vaut `T_séquentiel / T_parallèle` et l'efficacité ce speedup divisé par le nombre de Workers. Pour de petits graphes, sérialisation, HTTP, partitionnement et barrières peuvent rendre le speedup inférieur à 1. Il faut donner les tailles, répétitions et machines avec les chiffres.

### 50. Que dit la loi d'Amdahl ici ?

Si une fraction f reste séquentielle, le gain idéal avec p unités est borné par `1/(f+(1-f)/p)`. Le Master, les partitions, l'agrégation et les niveaux BFS imposent du travail et des barrières séquentiels. Le coût réseau réel ajoute encore du temps à cette borne idéale.

## Outils, tests et limites

### 51. Kafka est-il indispensable au protocole de jetons ?

Non : ses communications restent HTTP. Kafka transporte les événements d'observation afin de découpler les producteurs du consommateur et permettre des relectures. Une panne de Kafka dégrade l'historique, mais ne doit pas donner une autorisation de repas.

### 52. Que garantissent les partitions Kafka sur l'ordre ?

Un ordre existe dans chaque partition. La clé philosophe dirige ses événements vers une partition pour une topologie donnée ; plusieurs partitions ne créent pas un ordre global. Lamport et les identifiants restent nécessaires pour une présentation cohérente et la déduplication métier.

### 53. Pourquoi le moniteur déduplique-t-il ?

Une livraison répétée est possible avec retries et consommation au moins une fois. `EventJournal` conserve une entrée par `eventId` tant qu'elle reste dans sa fenêtre mémoire. Cette fenêtre bornée et le redémarrage limitent la garantie ; ce n'est pas une base d'historique durable.

### 54. Image, conteneur et VM : quelles différences ?

L'image est un modèle versionné de fichiers ; le conteneur en exécute des processus isolés avec le noyau hôte. Une VM possède un noyau invité sur une virtualisation matérielle. Ni le conteneur ni la VM ne récupèrent automatiquement les champs Java d'un processus terminé.

### 55. Pourquoi les pairs utilisent-ils des DNS différents dans Compose ?

Dans un conteneur, localhost désigne ce conteneur. P0 doit donc contacter `philosopher-1:8080`, tandis que le navigateur de l'hôte utilise localhost:8201. Les ports publiés et les ports internes sont deux espaces différents.

### 56. Kubernetes peut-il réparer un jeton perdu en redémarrant un Pod ?

Non : il rétablit un processus selon une spécification, pas son ancien invariant métier. Le StatefulSet stabilise le nom ; les marqueurs empêchent une réinitialisation dangereuse. Une reprise automatique correcte demanderait une persistance et un protocole supplémentaires.

### 57. Que prouvent JUnit, Mockito et Testcontainers chacun ?

JUnit exécute les assertions ; Mockito contrôle une dépendance pour produire des scénarios précis ; Testcontainers lance une vraie dépendance comme Kafka. Un mock ne prouve pas l'intégration HTTP, et un conteneur Kafka unique ne teste pas toutes les pannes de réplication. Les outils se complètent.

### 58. Pourquoi les tests de concurrence utilisent-ils des barrières ?

Elles imposent l'ordre des étapes qui provoque une course au lieu d'espérer un changement de thread. Le test devient reproductible et démontre un contre-exemple concret. Les tests de la version protégée observent aussi les autorisations pendant les repas, pas seulement le tableau final.

### 59. Que fait réellement la CI ?

Elle récupère les sources, prépare Java, compile et teste, construit les images et vérifie les configurations. Les rapports sont archivés pour diagnostiquer. Un fichier workflow présent n'est pas une exécution réussie ; ce projet ne prétend pas avoir déployé un service public.

### 60. Quelles limites présentez-vous spontanément au jury ?

Admission sérialisante, mémoire volatile, membership fixe, absence de reprise individuelle des jetons, disponibilité non garantie sous partition et absence de fencing externe industriel. Le Master conserve le graphe en mémoire et les benchmarks locaux ne représentent pas un grand cluster. Présenter ces limites précise le domaine de validité au lieu de réduire la valeur des tests réellement faits.

## Démonstration de quinze minutes

Préparer les images et dépendances avant l'oral : les téléchargements ne doivent pas consommer la séance. Préparer également les fenêtres de logs et les commandes, avec les preuves conservées si une infrastructure est bloquée. Ne jamais présenter un fichier de trace comme une exécution en direct.

| Temps | Action | Message à expliquer |
|---|---|---|
| 0:00–1:15 | Montrer architecture et gâtés sur dashboard | Trois processus ; cycles indépendants ; EATING simultanés corrects |
| 1:15–2:30 | Test de course déterministe du superviseur | Même état lu par deux threads ; double accord volontairement incorrect |
| 2:30–3:45 | Séquence naïve première puis seconde fourchette | Montrer `[0,1,2]`, attentes et quatre conditions de Coffman |
| 3:45–4:45 | Libération manuelle puis test de paire protégée | La prévention vient de la réservation atomique, pas du timeout |
| 4:45–7:00 | Nouvelle cohorte token ; observer propriétaires et versions | Demandes Lamport, admission distribuée, deux droits requis, ACK perdu traité sans duplication |
| 7:00–8:15 | Montrer scénario ZooKeeper et chemins de locks | Ordre F0,F1, session et limite après perte de droit |
| 8:15–10:00 | Appeler degrés puis accessibilité cyclique | Master dans P0, tâches chez P1/P2, référence et absence de double comptage |
| 10:00–11:15 | Lire événement Kafka et montrer Compose | Clé philosophe, topic, conteneur vs image, HTTP maintenu pour les jetons |
| 11:15–12:30 | Montrer manifestes et état cluster si disponible | StatefulSet, identités, PVC de protection, redémarrage non équivalent à récupération |
| 12:30–14:00 | Afficher tests et benchmark réellement enregistrés | Compteurs, échecs/ignorés, résultats de référence ; aucun speedup inventé |
| 14:00–15:00 | Résumer domaine de validité et répondre | Sûreté sous hypothèses ; disponibilité sacrifiée en cas d'incertitude |

Une démonstration complète de tous les builds et déploiements ne tient pas en quinze minutes. Les étapes lourdes se préparent ; on montre le mécanisme et les preuves, puis on fournit les commandes reproductibles. Si Kubernetes n'a pas pu être exécuté, dire explicitement « manifestes fournis et niveau de validation indiqué dans les résultats », sans faire passer une lecture YAML pour un cluster fonctionnel.

## Exercices sans assistant

Avant le jury, dessiner le cycle de Coffman, calculer trois réceptions Lamport, suivre le départ d'un jeton dans le code, expliquer le cas ACK perdu et compter à la main un graphe avec boucle et arêtes parallèles. Réussir ces exercices établit la compréhension attendue par la section 8.2 du PDF.
