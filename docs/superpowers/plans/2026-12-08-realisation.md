# Réalisation du sujet des philosophes

Objectif : implémenter et expliquer les six pages du PDF, plus le guide étudiant demandé.
Architecture : quatre modules Java 17 / Spring Boot 3.5.6. Master et Workers embarqués dans les philosophes. HTTP pour les jetons, Kafka pour les événements.
Source : ../../source/projet.pdf, SHA256 9ff121793f354d34c8f914687796e3ec7cedf06df7e68d8c89343245c2bf9cd8.

- [ ] common : Lamport, événements ; tests horloge concurrente.
- [ ] supervisor : individuel naïf, paire non protégée, paire atomique ; tests barrière et cycle d’attente.
- [ ] philosopher : admission Ricart–Agrawala idempotente, transferts HTTP versionnés, boucle aléatoire, Curator ; tests pertes, doublons, concurrence, session.
- [ ] graphes : partition par propriétaire de sommet, BFS par niveaux, retries et ID ; comparaison séquentielle et benchmark.
- [ ] monitor : historique dédupliqué, Kafka et tableau de bord.
- [ ] exploitation : Compose, Kubernetes à identités fixes, CI, scripts et tests réels.
- [ ] documentation française : matrice PDF, 20 chapitres, 50 questions, résultats mesurés.

Décisions : membership fixe, aucun redémarrage individuel en mode jetons ; arrêt sûr en cas d’incertitude. Admission globale distribuée sérialise les repas. Aucune publication distante. Les TP existants sont conservés sans modification. Ne pas confondre résultats existants et tests exécutés ici.
