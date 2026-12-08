# 17 — Pannes, délais et récupération

La résilience ne signifie pas que tout continue en toute circonstance. Le projet définit ce qui reste sûr, ce qui peut progresser et quand une intervention est nécessaire. Le réseau ne fournit ni détection parfaite des pannes ni livraison exactement une fois.

## Tableau des pannes

| Situation | Décision du projet | Conséquence |
|---|---|---|
| Timeout d'une demande HTTP | Retenter le même identifiant | Ne pas transformer une incertitude en nouvelle demande indépendante |
| REQUEST ancien après RELEASE | Reconnaître la demande terminée | Pas de réouverture ni blocage fantôme |
| Accusé de transfert perdu | Retenter le même transfert | Le destinataire déduplique ; la source ne recrée pas le jeton |
| Partition entre philosophes | Attendre ou arrêter le cycle | Sûreté privilégiée ; disponibilité non garantie |
| JVM source arrêtée en transit | Ne pas réattribuer par expiration | Récupération globale nécessaire dans la version volatile |
| Worker lent ou absent | Refaire une tâche pure identifiée | Résultats multiples n'alimentent qu'une fois l'agrégation |
| Perte de session ZooKeeper | Abandonner l'usage des anciens verrous | Réacquisition nécessaire ; fencing pour toute ressource externe |
| Kafka inaccessible | Observation dégradée selon la publication | Ne jamais donner un repas grâce au silence du moniteur |
| Moniteur redémarré | Projection mémoire perdue | Relire une source durable ou accepter une nouvelle fenêtre d'observation |

## Pourquoi un timeout ne prouve rien

Après un POST de transfert, trois cas ont la même apparence pour la source : message non reçu ; message reçu et réponse perdue ; cible lente avant réponse. Recréer F0 sur timeout serait sûr seulement dans le premier cas et dangereux dans les autres. Le protocole conserve donc un transfert incertain non utilisable localement. Un état en transit est un coût de disponibilité assumé.

Les délais de connexion bornent la tentative d'établissement ; les délais de lecture bornent l'attente de réponse ; le délai métier borne une acquisition ou un calcul complet. Pour le protocole de jetons, le délai métier est de 30 secondes pour admission puis collecte ; l'expiration abandonne la demande et mène à ERROR, avec tentative de libération. Une réponse éventuellement livrée après ce délai ne prouve donc pas la progression de la demande réelle. Les garanties d'équité opérationnelle sont conditionnées aux demandes non annulées et à des délais compatibles avec cette borne. Une série de retries peut dépasser le délai d'un appel isolé. Les retries nécessitent un espacement pour ne pas amplifier une surcharge ; ils conservent l'identité de l'opération.

## Idempotence à trois niveaux

1. Une même demande d'admission ne devient pas plusieurs entrées prioritaires.
2. Un même transfert ne crée pas plusieurs droits ; son accusé peut être répété.
3. Un même résultat Worker n'est agrégé qu'une fois pour l'identifiant de tâche attendu.

Ces garanties nécessitent de mémoriser les opérations déjà vues. Une mémoire bornée définit une fenêtre de déduplication ; une mémoire volatile disparaît au redémarrage. La documentation ne transforme pas cette limite en garantie durable.

## Arrêt et redémarrage des jetons

L'arrêt demandé par API peut interrompre des boucles et déclencher leur nettoyage. Un arrêt brutal ne passe pas forcément dans `finally`. Les scripts conservent les logs pour diagnostiquer ; le fichier de PID ne fait pas foi sur la possession d'une ressource.

Pour réinitialiser ce laboratoire : arrêter toutes les instances de la cohorte, attendre leur extinction, vérifier les ports/processus, choisir une nouvelle époque et redémarrer toute la liste avec le même membership. Des messages de l'époque précédente sont rejetés. Une ancienne JVM encore vivante rendrait cette procédure incorrecte si elle reste capable d'agir sur la même ressource : l'étape d'extinction est indispensable.

Une reprise individuelle correcte demanderait au minimum un journal atomique des sorties et entrées de jetons, une identité d'incarnation durable, un accord de récupération et un mécanisme empêchant l'ancienne incarnation d'agir. Ce n'est pas équivalent à écrire la dernière horloge dans un fichier.

## Fencing et limites de la simulation

Un verrou ZooKeeper peut expirer pendant une longue pause JVM. À son réveil, l'ancien détenteur pourrait encore tenter une écriture. Le fencing attribue une génération croissante à une possession ; la ressource rejette toute génération plus ancienne que celle déjà acceptée. Sans validation côté ressource, la valeur ne protège rien.

Le repas du laboratoire est une activité simulée et interrompable, sans transaction bancaire ni écriture externe protégée. L'écoute de session et l'interruption coopérative montrent le traitement d'une perte de droit ; elles ne suffisent pas à certifier des effets externes face à toutes les pauses.

## Résilience des graphes

Une tâche de degré ou d'expansion BFS est pure pour les données fournies : l'exécuter deux fois produit le même résultat. Le Master peut la relancer sur un autre Worker. L'identifiant de tâche corrèle la réponse ; la collection accepte un résultat valide attendu et ignore les répétitions. Si tous les Workers échouent, le calcul doit annoncer une erreur, pas un degré partiel présenté comme complet.

Un résultat tardif d'un ancien niveau BFS ne doit pas introduire des sommets dans une autre frontière. Les sommets déjà visités sont filtrés ; une frontière vide termine le calcul. Voir les conventions des chapitres 07 et 08.

## Ce qui reste hors garantie

Pannes byzantines, détournement d'identité, migration de membership en cours de repas, reprise automatique des jetons après perte mémoire et disponibilité sous partition ne sont pas garantis. Le laboratoire local ne remplace pas une configuration de production avec authentification, chiffrement, sauvegardes et journalisation durable. Ces limites ne justifient pas de modifier le protocole avec une réattribution opportuniste.
