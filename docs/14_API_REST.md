# 14 — HTTP, REST, JSON et endpoints

Toutes les commandes ci-dessous s'exécutent depuis la racine du dépôt. Les URL concernent les processus locaux ou les ports publiés par Compose : superviseur 8180, moniteur 8181, philosophes 8200 à 8202. Les endpoints internes du protocole sont destinés aux pairs : les appeler à la main pendant une exécution active peut invalider ses hypothèses.

## HTTP : douze repères

1. **Définition.** Protocole requête/réponse transportant méthode, cible, en-têtes, statut et corps éventuel.
2. **Problème.** Les JVM ne partagent pas leurs objets et doivent échanger des représentations via le réseau.
3. **Usage ici.** Le PDF impose HTTP pour les communications du protocole distribué. Les Workers reçoivent aussi leurs tâches par HTTP.
4. **Interne.** Le client résout le DNS, établit une connexion, envoie une requête et attend une réponse. Une connexion TCP garantit un flux ordonné pour cette connexion ; plusieurs connexions ou requêtes concurrentes ne donnent aucun FIFO global.
5. **Concepts.** GET, POST, URL, statut, Content-Type, timeout et corps de réponse. Une réponse vide peut être normale pour une opération de commande.
6. **Code.** `PeerHttp` encapsule `RestClient`, connexion 700 ms et lecture 1500 ms. `HttpWorkerTransport` fournit le transport des graphes avec ses propres délais.
7. **Configuration.** `app.peers`, `app.monitor`, `app.supervisor` et ports dans les propriétés ; DNS/ports internes dans Compose et Kubernetes.
8. **Instructions.** `curl -i` affiche statut et en-têtes ; `-X POST` fixe la méthode ; `-H 'Content-Type: application/json'` déclare le format ; `-d` fournit le corps ; `--max-time` borne l'attente de curl.
9. **Tester/déboguer.** Commencer par `/actuator/health`, puis une route GET d'état, puis un POST. Une 404 peut signaler une mauvaise route ou le mauvais service. Une 409 exprime un conflit métier, pas forcément un serveur en panne.
10. **Limites.** Un timeout laisse le résultat métier incertain ; HTTP ne fournit ni déduplication, ni transaction interservices, ni ordre total.
11. **Alternatives.** gRPC pour des contrats binaires, messagerie asynchrone pour des événements. Ici remplacer HTTP dans le protocole ne respecterait pas le PDF.
12. **Question.** « Si curl annonce un timeout, puis-je renvoyer une nouvelle opération ? » Il faut retenter la même opération avec le même identifiant si son résultat est incertain.

## REST : douze repères

1. **Définition.** Style d'architecture fondé sur des ressources et une interface uniforme ; toutes les APIs JSON ne remplissent pas toutes ses contraintes.
2. **Problème.** Donner une interface lisible aux états et commandes des services.
3. **Usage ici.** Les routes `/api/state`, `/api/tokens` et `/api/events` exposent des représentations. Les routes de protocole et de tâches sont des commandes HTTP proches du RPC ; on ne les présente pas comme un REST pur.
4. **Interne.** Spring MVC associe méthode et chemin à une méthode Java, puis sérialise la réponse.
5. **Concepts.** Ressource, représentation, statuts, sûreté d'une méthode et idempotence. GET ne doit pas démarrer un repas.
6. **Code.** `PhilosopherController`, `ForksController`, `EventController`, `DashboardController` et `GraphController`.
7. **Configuration.** Annotations `@RequestMapping`, `@GetMapping`, `@PostMapping` ; port Spring `server.port`.
8. **Instructions.** Le tableau des routes donne les corps attendus. Les exceptions de validation deviennent 400 ; un démarrage pendant une boucle active devient 409.
9. **Débogage.** Vérifier route, méthode et JSON ; comparer le message d'erreur avec la validation du contrôleur et du type reçu.
10. **Limites.** Une méthode POST peut être idempotente par contrat métier même si POST ne le garantit pas naturellement. Le client doit connaître ce contrat.
11. **Alternatives.** API RPC explicite ou GraphQL ; elles ne simplifient pas automatiquement le raisonnement de concurrence.
12. **Question.** « Pourquoi ne pas utiliser GET pour acquérir F0 ? » L'acquisition modifie les droits ; un lecteur, cache ou préchargement ne doit pas déclencher cet effet.

## JSON : douze repères

1. **Définition.** Format texte de valeurs objets, tableaux, chaînes, nombres, booléens et null.
2. **Problème.** Échanger des messages indépendamment des adresses d'objets Java.
3. **Usage ici.** Événements, demandes Lamport, transferts et partitions de graphes ont des représentations JSON.
4. **Interne.** Jackson mappe les champs JSON aux composants des records et aux types Java ; la logique métier valide ensuite leurs valeurs.
5. **Concepts.** Schéma de message, type, champ obligatoire, encodage UTF-8 et compatibilité de version. L'ordre des champs d'un objet n'est pas leur sens métier.
6. **Code.** `Event`, `Admission.Request`, `TokenStore.Transfer`, `TokenProtocol.Delivery`, `GraphTask` et `GraphResult`.
7. **Configuration.** Jackson est apporté par le starter web ; les noms des composants de record définissent ici les propriétés exposées.
8. **Instructions.** Les chaînes utilisent des guillemets doubles ; les identifiants longs doivent conserver leur précision dans les clients. Les clés d'une map d'entiers deviennent des chaînes dans un objet JSON.
9. **Débogage.** `python3 -m json.tool` met une réponse en forme et vérifie sa syntaxe ; il ne valide pas les invariants du protocole.
10. **Limites.** Un JSON bien formé peut contenir une époque incorrecte ou une version ancienne. JSON ne chiffre et n'authentifie rien.
11. **Alternatives.** Protobuf ou Avro imposent des contrats plus explicites, au prix d'outils supplémentaires ; XML a d'autres usages mais serait plus verbeux ici.
12. **Question.** « La copie JSON d'un jeton est-elle un deuxième jeton ? » Un message est une représentation ; le droit utilisable dépend des transitions versionnées de possession, pas du nombre de copies du texte.

## API du philosophe

| Méthode et route | Corps / paramètres | Effet et réponse |
|---|---|---|
| GET `/api/state` | Aucun | id, époque, mode, état, activité, horloge, repas, attente, erreurs et admission |
| POST `/api/start` | `?mode=token` facultatif | 202 si lancé, 409 si déjà actif ou mode différent ; mode fixé dès le démarrage du processus |
| POST `/api/stop` | Aucun | Demande l'interruption ; la fin du nettoyage peut prendre du temps |
| POST `/api/protocol/request` | `Admission.Request` | `{granted,clock}` ; refus temporaire ≠ erreur réseau |
| POST `/api/protocol/release` | Même demande | Mémorise la séquence terminée ; répétition sans effet supplémentaire |
| GET `/api/tokens` | Aucun | `owner`, map `owned` token→version, liste `outgoing` |
| POST `/api/tokens/move` | `{token,request}` | Prépare et envoie un transfert si l'admission a été accordée |
| POST `/api/tokens/receive` | `{transfer,clock}` | Reçoit idempotemment puis renvoie `{clock}` |
| POST `/api/graph/degrees` | `{graph,workers}` | Degrés, temps, tâches, tentatives et comparaison référence |
| POST `/api/graph/reachable` | `{graph,workers,source,target}` | Accessibilité, niveaux, visités et comparaison référence |
| GET `/api/graph/metrics` | Aucun | Compteurs agrégés et dernier calcul du Master de cette instance |
| POST `/internal/graph/task` | `GraphTask` | Calcul pur du Worker ; destiné au Master |

Une requête d'admission possède les noms de champs exacts suivants :

```json
{"epoch":"demo-2026","id":0,"sequence":1,"timestamp":7}
```

Une livraison de transfert a une enveloppe horodatée distincte du timestamp initial de la demande :

```json
{
  "transfer": {
    "epoch":"demo-2026","token":1,"version":1,
    "from":1,"to":0,"transferId":"demo-2026:1:1:1:0"
  },
  "clock":12
}
```

Exemples de schéma ; ne pas injecter ces données dans une cohorte active. La valeur de `transferId` doit correspondre aux champs ; la présence d'un UUID quelconque ne suffit pas à valider un transfert.

## API du superviseur

| Méthode et route | Corps | Rôle |
|---|---|---|
| GET `/api/forks/{fork}` | Aucun | `{available:true/false}` ; observation non réservante |
| POST `/api/forks/one` | `{"id":0,"fork":0}` | Demande une fourchette, `{granted:...}` |
| POST `/api/forks/pair?mode=unsafe` | `{"id":0,"fork":0}` | Paire `(id,(id+1)%N)` volontairement non atomique |
| POST `/api/forks/pair?mode=locked` | Même corps | Même paire, test/réservation atomiques |
| POST `/api/forks/release` | Même corps | Libère les ressources dont id est propriétaire |
| GET `/api/state` | Aucun | Propriétaires des fourchettes et détecteur du cycle canonique naïf |

Une fourchette libre est représentée par **−1** ; 0 est un philosophe valide. Le champ `fork` du corps de paire ne choisit pas deux ressources : la paire est dérivée de l'identifiant. Le détecteur `deadlock` reconnaît le cycle canonique où chacun garde sa gauche et attend sa droite, pas tous les graphes d'attente possibles.

## API du moniteur

| Méthode et route | Rôle |
|---|---|
| GET `/` | Tableau de bord HTML |
| GET `/api/dashboard` | Photographie agrégée des pairs, jetons, superviseur, graphes et événements |
| GET `/api/events` | Historique borné trié par horloge, id, eventId |
| POST `/api/events` | Ingestion HTTP de `Event` ; `{accepted:false}` pour un doublon mémorisé |
| POST `/api/cohort/start?mode=token` | Vérifie la cohorte puis transmet les démarrages ; ne change pas les modes configurés |
| POST `/api/cohort/stop` | Transmet une demande d'arrêt à chaque pair |

La commande de cohorte est une commodité d'exploitation et n'est pas un superviseur d'attribution. Le démarrage de plusieurs services ne constitue pas une transaction distribuée : lire les résultats par pair si un appel échoue après le précontrôle.

## Exemples curl

```bash
curl -i http://localhost:8200/api/state
curl -s http://localhost:8200/api/tokens | python3 -m json.tool
curl -i -X POST http://localhost:8200/api/start
curl -i -X POST http://localhost:8200/api/stop
curl -s http://localhost:8181/api/dashboard | python3 -m json.tool
```

Calculer les degrés d'un graphe orienté de trois sommets :

```bash
curl -s -H 'Content-Type: application/json' \
  -d '{"graph":{"vertices":[0,1,2],"edges":[{"from":0,"to":1},{"from":1,"to":2}],"directed":true},"workers":["http://localhost:8201","http://localhost:8202"]}' \
  http://localhost:8200/api/graph/degrees | python3 -m json.tool
```

Le résultat attendu sur les degrés totaux est 0→1, 1→2, 2→1 ; les champs `in` et `out` distinguent le sens. Dans Compose, le Master tourne dans un conteneur : les URL Workers du corps doivent alors être `http://philosopher-1:8080` et `http://philosopher-2:8080`, même si curl est lancé sur l'hôte.

Actuator expose `/actuator/health`, `/actuator/info` et `/actuator/metrics` sur chacun des services. Une métrique ne devient pas automatiquement un endpoint Prometheus ; aucune installation Grafana n'est nécessaire pour lire ce laboratoire.

Sources : [HTTP Semantics, RFC 9110](https://www.rfc-editor.org/rfc/rfc9110), [JSON, RFC 8259](https://www.rfc-editor.org/rfc/rfc8259), [Spring MVC](https://docs.spring.io/spring-framework/reference/web/webmvc.html).
