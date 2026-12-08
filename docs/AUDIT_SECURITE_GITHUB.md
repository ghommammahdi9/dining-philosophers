# Audit avant publication privée

Audit du 8 décembre 2026, sur le projet `dining-philosophers`. La publication GitHub privée est explicitement demandée par l'étudiant. Aucun dépôt distant n'est utilisé tant que cet audit n'est pas réalisé.

## Périmètre et constats

- Les177 fichiers suivis du commit initial `0f7f399` et son historique complet ont été inspectés. Ce dépôt n'avait initialement qu'un commit.
- Recherche complémentaire de clés privées, jetons GitHub/OpenAI/AWS et URL contenant un couple identifiant/mot de passe : aucun résultat.
- Recherche de fichiers `.env`, clés, certificats privés, cookies ou identifiants suivis : aucun fichier de cette catégorie.
- Gitleaks8.24.3, image Docker figée au digest `sha256:e1b35e12a8c6fa8901f060459cfb6b2fc4c484d3afbe3b029733a3bbfab07055` : historique initial scanné, code de sortie0, aucun secret détecté. Rapport et sortie masquée sous `docs/evidence/security/`.
- Le seul binaire suivi est le PDF pédagogique original de6pages. Son contenu textuel et ses métadonnées ont été examinés : sujet universitaire, aucune pièce d'identité ni donnée de compte, aucun JavaScript ni formulaire PDF. Le document est conservé comme référence demandée.
- Les journaux sélectionnés contiennent des noms de services de laboratoire, ports locaux, chemins Linux et identifiants techniques d'exécutions. Les jetons de fourchettes et UUID du protocole ne sont pas des identifiants d'authentification GitHub. Ces données servent à reproduire les expériences.
- Les commits contiennent l'identité d'auteur Git configurée par l'étudiant, dont son adresse électronique ; cette métadonnée ordinaire n'est pas un secret d'accès. Le dépôt demandé reste privé.
- Les fichiers `.run`, `target`, paramètres IDE et `.env` ne sont pas suivis. Les règles `.gitignore` ont été renforcées pour les variantes `.env.*`, clés, magasins de certificats et répertoires d'identifiants locaux. Les modèles `.env.example`/`.env.sample` restent autorisés sous réserve de contenir uniquement des exemples.

Le contrôle automatisé doit être rejoué sur l'état final avant la poussée et dans la CI. « Aucun secret détecté » décrit le résultat de ces règles et de la revue ; ce n'est pas une garantie mathématique d'absence de toute information confidentielle possible.

## Reproduire sans afficher un secret éventuel

Depuis la racine :

```bash
docker run --rm --user "$(id -u):$(id -g)" -v "$PWD:/repo:ro" \
 zricethezav/gitleaks:v8.24.3@sha256:e1b35e12a8c6fa8901f060459cfb6b2fc4c484d3afbe3b029733a3bbfab07055 \
 git /repo --log-opts=--all --redact --no-banner
```

La sortie est masquée par `--redact`. Un code de sortie non nul doit être analysé avant de publier : retirer un secret seulement du dernier fichier ne l'efface pas des anciens commits. Aucun jeton GitHub, mot de passe ni code temporaire de connexion n'est enregistré dans ce projet.

Le job `secrets` utilise `fetch-depth:0` pour inspecter les anciens commits. Les autres jobs n'ont besoin que des sources courantes. Les permissions `contents:read` suffisent au workflow ; les images sont construites sans push et aucun cluster n'est déployé.
