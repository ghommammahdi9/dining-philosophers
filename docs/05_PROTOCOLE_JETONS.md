# 05 — Conception du protocole HTTP par jetons

## Objectif, modèle et compromis

Chaque philosophe est un processus indépendant. Au démarrage d'une **nouvelle cohorte**, Pi détient uniquement le jeton Fi. Aucun service fourchette et aucun superviseur ne décide des transferts. Le moniteur est un observateur. Les demandes et transferts utilisent HTTP, conformément à la section 3.3 du PDF.

Le protocole sépare deux problèmes : **admission** (qui peut collecter les ressources maintenant ?) et **possession** (où se trouve chaque droit exclusif ?). L'admission reprend le principe de Ricart–Agrawala : tous les pairs accordent l'accès selon une priorité Lamport. Ensuite, le candidat obtient deux jetons. La règle automatique choisit les deux plus petits identifiants de fourchettes, F0 et F1 ; elle ne dépend pas du voisinage du candidat. Les autres jetons restent présents mais ne sont pas nécessaires à cette politique.

Cette règle satisfait « deux fourchettes quelconques » sans exiger une optimisation d'utilisation. Elle limite volontairement le parallélisme à un repas. C'est une limite pédagogique explicite, et non une affirmation de débit optimal. Autoriser plusieurs repas disjoints exigerait un protocole de réservations compatible avec les mêmes preuves de sûreté.

## Hypothèses exactes

| Domaine | Hypothèse / comportement |
|---|---|
| Identités | Identifiants uniques `0..N-1`, N≥2 ; liste des URL fixe et identique partout |
| Époque | Même identifiant de cohorte ; messages d'une autre époque rejetés |
| Réseau | Messages HTTP retardés, perdus, répétés et réordonnés ; pas de FIFO global supposé |
| Confiance | Pas de participant malveillant, pas de falsification d'identité ; laboratoire local |
| Exécution | Les threads continuent à être ordonnancés et un repas finit dans le modèle sans panne |
| Progression opérationnelle | Participants disponibles, repas finis et appels/livraisons suffisamment rapides pour terminer avant le délai métier de 30 secondes ; demandes non annulées |
| Panne/partition | L'incertitude bloque la progression ; aucun timeout ne recrée un droit |
| Stockage | État mémoire volatil ; redémarrage individuel non supporté en mode jetons |

La sûreté est privilégiée : une partition peut arrêter tous les repas. Une disponibilité continue de tous les côtés d'une partition serait incompatible avec l'unicité de droits que l'on recréerait arbitrairement.

## Messages et mémoires

Une demande est identifiée par `(époque, philosophe, séquence)` et porte un horodatage initial. Chaque philosophe conserve sa demande courante, les demandes reçues, les autorisations accordées ou différées et les fins de demande mémorisées. Une fin constitue une **tombstone** : un REQUEST ancien reçu après RELEASE ne doit pas rouvrir une demande terminée.

Un transfert contient l'identifiant de fourchette, son détenteur source, la cible, la version suivante et un `transferId` stable. Le destinataire mémorise la plus grande version déjà vue par jeton (`versions`), plutôt qu'une liste infinie de tous les identifiants. Une nouvelle tentative de la même version, ou une copie plus ancienne, est sans effet et peut recevoir un nouvel accusé sans créer une deuxième possession.

Les structures sont protégées localement. Un appel réseau ne doit pas conserver le verrou qui serait nécessaire à la réception d'un autre message, sinon l'implémentation pourrait ajouter un interblocage absent du protocole abstrait.

## Pseudocode d'admission

```text
vouloir_manger():
  sous verrou local:
    créer demande q avec timestamp Lamport fixé et séquence nouvelle
    publier q comme demande locale en attente
  tant que chaque autre pair n'a pas accordé q:
    envoyer REQUEST(q) aux pairs manquants
    conserver q inchangée lors des retransmissions
    attendre brièvement sans conserver le verrou local
  marquer l'admission acquise
  collecter F0 et F1
  si les deux jetons sont possédés et utilisables: manger
  arrêter l'utilisation des jetons
  terminer q localement puis diffuser RELEASE(q), de façon idempotente

recevoir REQUEST(q):
  valider époque, identité et séquence
  avancer Lamport à la réception
  si q est déjà terminée: ne pas rouvrir q
  mémoriser q
  si je suis admis: différer
  sinon si ma demande existe et sa priorité est inférieure à celle de q:
    différer
  sinon:
    accorder q

recevoir RELEASE(q):
  avancer Lamport
  mémoriser q comme terminée
  supprimer l'attente de q
```

« Différer » signifie ici répondre que l'accord n'est pas encore donné et laisser le demandeur retransmettre. Ce polling est une adaptation explicite du mécanisme à réponses différées ; il augmente le nombre de messages par rapport à la forme classique à un unique REPLY final.

## Pourquoi l'admission est exclusive

Supposons deux candidats A et B admis simultanément. Leurs priorités sont différentes grâce au départage par identifiant. Supposons `qA < qB`. B ne peut obtenir l'accord de A pendant que A attend avec cette priorité ou est admis. S'il l'a obtenu auparavant, la réception de qB a fait avancer l'horloge de A : une nouvelle qA créée après cette réception aurait une priorité supérieure à qB. Cela contredit `qA < qB`. Les autorisations identifiées par demande et l'absence de redémarrage empêchent de réutiliser un ancien accord pour une autre tentative.

Cette justification suppose le comportement correct de tous les processus et l'atomicité des transitions locales. Les tests concurrentiels cherchent des contre-exemples dans un ensemble fini ; ils ne remplacent pas cette argumentation.

## Transfert exclusif

```text
source prépare TRANSFER(F, version+1, cible, transferId):
  sous verrou local:
    vérifier qu'elle détient F et qu'il n'est pas utilisé
    retirer F des droits utilisables de la source
    conserver le transfert en cours, immuable
  envoyer le même transfert à la cible jusqu'à confirmation
  ne jamais remettre F dans les droits source sur un simple timeout

cible reçoit TRANSFER:
  valider époque, cible, source et version
  sous verrou local:
    si version ≤ plus grande version déjà vue de ce jeton: ne rien recréer
    sinon accepter la version et mémoriser cette nouvelle version maximale
  répondre
```

Le `transferId` déterministe est validé à partir des champs. La déduplication locale utilise le maximum de version par jeton ; l'ACK peut porter une nouvelle horloge Lamport à chaque réception.

La source cesse d'utiliser F **avant** de l'envoyer. Entre ce retrait et l'acceptation, le jeton peut être en transit, donc temporairement inutilisable. Si la réponse est perdue, la source retransmet le même transfert ; elle n'en crée pas un nouveau et ne suppose pas que l'absence d'accusé signifie absence de réception.

Après le repas, le droit d'utilisation cesse ; il n'est pas nécessaire de renvoyer le jeton à son détenteur initial. Il reste chez le détenteur courant jusqu'à une demande ultérieure. « Libérer » signifie rendre le droit transférable, pas détruire puis recréer le jeton.

## Séquence de trois demandes simultanées

Le diagramme est un exemple raisonné, **pas une trace expérimentale fabriquée**. On suppose des horodatages initiaux égaux à 1. Les horloges d'enveloppe réellement observées peuvent différer.

```mermaid
sequenceDiagram
  participant P0 as P0 (F0)
  participant P1 as P1 (F1)
  participant P2 as P2 (F2)
  par faim simultanée
    P0->>P1: REQUEST q0=(1,0)
    P0->>P2: REQUEST q0
  and
    P1->>P0: REQUEST q1=(1,1)
    P1->>P2: REQUEST q1
  and
    P2->>P0: REQUEST q2=(1,2)
    P2->>P1: REQUEST q2
  end
  P1-->>P0: accord q0
  P2-->>P0: accord q0
  P0-->>P1: différé q1
  P0-->>P2: différé q2
  P0->>P1: demander mouvement de F1 vers P0
  P1->>P0: TRANSFER F1, v1, identifiant stable
  P0-->>P1: accusé
  Note over P0: possède F0,F1 → EATING puis DONE
  P0->>P1: RELEASE q0
  P0->>P2: RELEASE q0
  P1->>P0: retransmission REQUEST q1
  P0-->>P1: accord q1
  P2-->>P1: accord q1
  P0->>P1: TRANSFER F0 et F1 (versions suivantes)
  Note over P1: EATING puis DONE ; RELEASE q1
  P2->>P0: retransmission REQUEST q2
  P2->>P1: retransmission REQUEST q2
  P0-->>P2: accord q2
  P1-->>P2: accord q2
  P1->>P2: TRANSFER F0 et F1
  Note over P2: EATING puis DONE
```

| Étape logique | P0 | P1 | P2 | Jetons utiles |
|---|---|---|---|---|
| Initialisation | pense | pense | pense | F0 chez P0 ; F1 chez P1 |
| Demandes | attend q0 | attend q1 | attend q2 | aucun droit dupliqué |
| Admission q0 | admis | différé | différé | F1 peut circuler vers P0 |
| Repas q0 | mange | attend | attend | F0,F1 utilisables seulement par P0 |
| Fin q0 | pense | admis q1 | attend | transferts vers P1 |
| Fin q1 | pense | pense | admis q2 | transferts vers P2 |

Si un message RELEASE dépasse un ancien REQUEST, la tombstone empêche le retour de cette ancienne demande. Si un accusé de transfert est perdu, la répétition du même `transferId` est sans effet supplémentaire.

## Progression, famine et coût

Dans le protocole abstrait sans abandon, la demande de priorité minimale finit par recevoir tous les accords si les messages retentés sont éventuellement livrés et les participants restent coopératifs. Un détenteur non admis ne bloque pas indéfiniment les jetons ; le repas finit ; la demande est retirée. Une induction sur une file finie de demandes justifie cette progression abstraite.

**L'implémentation possède toutefois un délai métier de 30 secondes**, couvrant admission puis collecte des deux jetons. À son expiration, la demande est abandonnée, une libération est tentée et la boucle passe en ERROR ; elle ne reste pas indéfiniment dans la file. La simple livraison éventuelle, sans borne temporelle, ne suffit donc pas à garantir qu'une demande réelle mange. L'argument de progression opérationnelle s'applique aux demandes non annulées dont l'attente, les communications et les repas des prédécesseurs restent compatibles avec ce délai. Un appel réseau déjà en cours peut aussi retarder le constat de l'expiration.

Un nouveau demandeur ayant reçu une demande antérieure avance son horloge ; il ne peut continuellement se replacer devant elle avec une horloge basse. Cette propriété d'ordre évite le dépassement indéfini dans le modèle sans abandon ; elle ne constitue pas un théorème d'absence de famine de l'application sous délais arbitraires. Les tests observent la progression dans leurs conditions mesurées. Des retransmissions peuvent produire beaucoup de messages ; avec polling, le coût n'est pas exactement `2(N−1)` par repas.

## Pannes et reprise

- Pair inaccessible avant admission : aucun repas sans son accord ; attente ou arrêt sûr.
- Coupure pendant transfert : la source garde l'intention et ne réutilise plus le droit ; répétition du même transfert.
- Cible disparue après réception : le droit n'est pas réalloué. Une intervention globale est nécessaire dans cette version volatile.
- Pause JVM : aucun bail d'expiration ne réattribue le jeton ; la disponibilité peut baisser mais la pause ne crée pas un second détenteur.
- Redémarrage : l'identité stable seule ne reconstruit pas l'état. Ne pas redémarrer une instance en réinitialisant Fi. Arrêter toute la cohorte et changer d'époque après extinction des anciens processus.

Une évolution de production demanderait un journal durable des transitions, une reprise négociée, un membership cohérent et éventuellement des jetons de fencing validés par les ressources externes. Ni un fichier de PID ni un timeout ne remplacent ces mécanismes.

## Vérification à reproduire

Les classes et routes finales sont expliquées dans [16_GUIDE_CODE.md](16_GUIDE_CODE.md) et [14_API_REST.md](14_API_REST.md). Exécuter `mvn -pl philosopher-service -am test`, puis les scénarios HTTP du guide. Les traces réelles et leurs limitations sont consignées dans [RESULTATS_TESTS.md](RESULTATS_TESTS.md).

Sources : [notes citées dans le PDF](https://people.cs.rutgers.edu/~pxk/classes/417/notes/mutex.html), [Lamport 1978](https://lamport.azurewebsites.net/pubs/time-clocks.pdf). Le présent protocole combine ces principes avec un transfert versionné propre au projet ; il ne prétend pas être une implémentation certifiée d'un protocole industriel.
