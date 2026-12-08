# 04 — Horloges de Lamport et causalité

Une heure physique répond à « quelle heure était-il ? ». Une horloge logique répond à « quel événement doit être après quel autre ? ». Les horloges système de deux machines peuvent dériver ou être corrigées ; le protocole ne compare donc pas leurs dates pour attribuer les ressources.

## Trois règles

Chaque philosophe possède un compteur entier `L`, initialement nul.

```text
événement local ou envoi : L ← L + 1 ; joindre L au message
réception d'un message horodaté t : L ← max(L, t) + 1
lecture pour affichage : ne pas changer L
```

Le `max` garantit que la réception a une horloge supérieure à l'émission, même si le récepteur était en retard. Le `+1` rend l'avancée stricte. La mise à jour doit être atomique dans la JVM : deux threads recevant simultanément des messages ne doivent pas perdre une incrémentation.

L'horloge de la demande d'admission est fixée une seule fois à sa création. Une retransmission conserve la même priorité et le même identifiant de demande ; elle peut avoir une nouvelle horloge d'enveloppe, sans remplacer la priorité initiale. Sinon, le demandeur changerait de place à chaque timeout.

## Happened-before

On note `a → b` (« a est arrivé avant b ») si :

- a et b appartiennent au même processus et a précède b dans son ordre local ;
- a est l'envoi d'un message et b sa réception ;
- ou il existe c tel que `a → c` et `c → b` (transitivité).

Alors `L(a) < L(b)`. La réciproque est fausse : `L(a) < L(b)` peut aussi concerner deux événements indépendants. Lorsque ni `a → b` ni `b → a`, ils sont concurrents, même si leurs horloges diffèrent.

```mermaid
sequenceDiagram
  participant P0
  participant P1
  participant P2
  Note over P0: L=1 : HUNGRY
  P0->>P1: REQUEST, t=2
  Note over P1: L=max(0,2)+1=3
  Note over P2: L=1 : HUNGRY indépendant
  P1->>P2: message, t=4
  Note over P2: L=max(1,4)+1=5
```

Le premier événement de P2 ne dépend pas du premier de P0. La réception chez P2 dépend de l'envoi de P1 et, par transitivité, de l'envoi de P0. Les nombres ne représentent pas des millisecondes.

## Ordre total déterministe

Le protocole compare les demandes par `(horodatageInitial, identifiantPhilosophe)`. L'identifiant départage deux demandes horodatées 7. Le numéro de séquence et l'époque distinguent les tentatives successives ; ils ne doivent pas faire disparaître la priorité Lamport de la tentative en cours.

Exemple **théorique**, non mesure d'une exécution :

| Demande | Priorité | Rang |
|---|---|---|
| P2, séquence 1 | (5,2) | 3 |
| P0, séquence 1 | (5,0) | 1 |
| P1, séquence 1 | (5,1) | 2 |

Cet ordre total est un choix de l'algorithme compatible avec la causalité, pas une découverte de l'ordre physique exact de deux actions concurrentes.

## Le moniteur et ses limites

Chaque événement porte au minimum un identifiant unique, l'identité du philosophe, son type et son horloge. Le moniteur peut classer les événements et dédupliquer leurs copies. Il reçoit parfois DONE avant EATING si les canaux, les tentatives ou les délais changent. Il ne doit pas conclure automatiquement à une exécution impossible sur la seule base de l'ordre d'arrivée.

Un tri `(Lamport, philosophe, identifiant)` produit une présentation stable. Pour un philosophe donné, conserver la plus grande horloge pour l'état courant évite qu'un ancien HUNGRY retarde artificiellement la projection après un DONE. Cette projection reste une observation potentiellement incomplète si des événements sont perdus.

Pour reconstruire la causalité, il faut aussi connaître les relations envoi/réception et les identifiants corrélés. Une simple liste triée de compteurs ne donne pas tous les liens. Les horloges vectorielles peuvent distinguer causalité et concurrence au prix d'un vecteur de taille liée au nombre de participants.

## Ce que les tests doivent vérifier

- Deux événements locaux font croître strictement le compteur.
- Recevoir t=100 après L=3 donne 101 ; recevoir t=2 après L=101 donne 102.
- Des mises à jour concurrentes ne perdent pas d'incrément.
- Une retransmission ne crée pas une nouvelle demande prioritaire.
- Le moniteur ne compte pas deux fois le même événement.

Les tests horloge se trouvent dans le module `common`. Ils vérifient des règles calculables ; la preuve `a → b ⇒ L(a)<L(b)` se fait ensuite par induction sur les trois clauses de happened-before.

Sources : [article de Lamport, 1978](https://lamport.azurewebsites.net/pubs/time-clocks.pdf), [cours cité dans le sujet](https://people.cs.rutgers.edu/~pxk/classes/417/notes/mutex.html).
