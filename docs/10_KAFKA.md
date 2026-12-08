# 10 — Kafka pour le monitoring asynchrone

## Douze repères

1. **Définition.** Apache Kafka conserve des journaux de messages organisés en topics partitionnés.
2. **Problème.** Les événements de plusieurs philosophes doivent être collectés sans que chacun attende l'affichage du moniteur ; le consommateur peut être relancé et relire le journal dans la limite de sa rétention.
3. **Pourquoi ici ?** HUNGRY, EATING et DONE sont des faits d'observation adaptés à une file asynchrone. Les décisions de possession restent HTTP : Kafka n'est pas utilisé comme raccourci pour remplacer le protocole imposé par le sujet.
4. **Interne.** Un producer choisit une partition et le broker y ajoute l'enregistrement. Le consumer lit des offsets ; son groupe mémorise une progression. La réplication peut conserver plusieurs copies sur plusieurs brokers ; le laboratoire à un broker ne bénéficie pas de cette tolérance aux pertes de machine.
5. **Concepts.** Broker (serveur), topic (journal logique), partition (séquence ordonnée), producer (émetteur), consumer (lecteur), consumer group (répartition du travail), offset (position dans une partition), réplication et rétention.
6. **Code.** Le philosophe publie les événements ; `monitor-service/.../KafkaEvents.java` utilise `@KafkaListener`, désérialise `Event` puis appelle `EventJournal.append`. Ce journal déduplique avec `eventId`. Le chemin HTTP `/api/events` permet un fonctionnement local sans broker selon configuration.
7. **Configuration.** `compose.yaml`, les propriétés `spring.kafka.*` et `app.kafka-enabled` dans les applications. Le topic créé par le moniteur est `philosopher-events`, avec trois partitions et un facteur de réplication 1. Le groupe du moniteur est `monitor` ; `app.consumer-group` peut le remplacer. Le listener accepte `app.event-topic`, mais le publisher envoie actuellement vers `philosopher-events` : changer seulement le listener ne reconfigure pas le producteur.
8. **Instructions.** `bootstrap-servers` sert à découvrir le cluster. Les adresses advertised doivent être joignables depuis le client : `kafka:9092` dans le réseau des conteneurs et `localhost:9092` depuis l'hôte. `auto-offset-reset=earliest` concerne un groupe sans offset valide, pas une promesse de relecture systématique à chaque lancement. `enable-auto-commit=false` et `ack-mode=record` lient l'avancée au traitement du record par le listener. Cela ne rend pas atomique le journal mémoire et l'offset Kafka.
9. **Lancement/débogage.** Démarrer le laboratoire avec `APP_KAFKA_ENABLED=true` via Compose ; vérifier les commandes ci-dessous. Lire les logs de producer et consumer si le topic reçoit des messages mais que l'interface ne change pas.
10. **Limites.** La livraison peut être répétée ; une clé ne rend pas le payload unique. Le journal du moniteur est borné et volatil, donc la déduplication n'est ni infinie ni durable. La perte du moniteur après commit peut perdre sa projection mémoire ; une reconstruction exige une relecture explicite ou un stockage durable. Aucun exactly-once métier n'est revendiqué.
11. **Alternatives.** HTTP direct est plus simple pour quelques événements sans besoin de conservation/relecture. RabbitMQ convient à d'autres styles de routage. Une base de données peut suffire à un historique modeste. Kafka serait inutile pour un unique compteur dans un processus.
12. **Question.** « Pourquoi l'ordre Kafka ne donne-t-il pas un ordre global ? » Chaque partition a son ordre ; deux partitions n'ont pas de position globale comparable. La causalité distribuée reste une autre information.

## Clé de partitionnement et événements

La clé est l'identité du philosophe, représentée en texte. Les événements d'un même philosophe sont ainsi dirigés vers la même partition pour une topologie de topic donnée. Plusieurs producteurs ou des retransmissions applicatives peuvent encore compliquer l'ordre ; conserver la priorité horloge pour l'état projeté reste utile. Modifier le nombre de partitions peut changer l'affectation d'une clé.

Le format réellement défini par `common/.../Event.java` est :

```json
{
  "eventId": "demo-epoch:0:1",
  "philosopherId": 0,
  "state": "HUNGRY",
  "clock": 1,
  "physicalTime": 1796724000000
}
```

C'est un **exemple de structure**, pas un événement prétendument capturé. Les identifiants générés sont à observer dans `GET /api/events`. `physicalTime` sert à l'affichage ; aucune attribution ne compare cette date. Un EATING puis un DONE gardent la même identité de philosophe, mais chacun possède son propre `eventId` et une horloge croissante.

## Garanties de livraison

- **Au plus une fois** : un message peut être perdu, mais n'est pas livré deux fois.
- **Au moins une fois** : les nouvelles tentatives évitent certaines pertes mais autorisent les doublons.
- **Exactement une fois** : propriété à définir à une frontière précise. Des transactions Kafka ne rendent pas automatiquement une écriture dans une autre mémoire ou base exactement unique.

Le projet rend l'ingestion idempotente pendant la fenêtre de rétention de sa mémoire de déduplication. Si deux copies de même `eventId` arrivent, une seule enrichit l'historique ; le compteur de doublons donne une observation de cette situation. Si deux événements de sens identique ont des identifiants différents, ils ne sont pas des doublons techniques au sens de ce filtre.

## Inspection depuis la racine

Avec la cohorte Compose démarrée et les variables `EPOCH`/`MODE` définies :

```bash
# Topics existants : philosopher-events doit apparaître après création/publication.
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --list
# Partitions, leaders et réplication du topic.
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe --topic philosopher-events
# Lire au plus dix enregistrements pour limiter l'affichage.
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server kafka:9092 --topic philosopher-events --from-beginning --max-messages 10 --property print.key=true
# Observer la progression du groupe.
docker compose exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:9092 --describe --group monitor
```

Une commande consumer peut attendre si moins de dix messages existent ; `Ctrl+C` arrête ce lecteur sans arrêter le broker. Le lag est l'écart entre la fin des partitions et la position validée du groupe, pas le nombre de repas en attente.

La configuration utilise Kafka KRaft (`broker,controller`), donc Kafka n'utilise pas le ZooKeeper du projet. Ce dernier sert uniquement à l'expérience de verrous distribués.

Sources : [documentation Apache Kafka](https://kafka.apache.org/documentation/), [Spring Kafka](https://docs.spring.io/spring-kafka/reference/), [topic/partition Kafka](https://kafka.apache.org/documentation/#intro_concepts_and_terms).
