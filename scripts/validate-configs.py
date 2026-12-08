#!/usr/bin/env python3
"""Valide localement les schémas Kubernetes ; ne contacte et ne modifie aucun cluster."""
from pathlib import Path
import yaml
import kubernetes_validate
root=Path(__file__).resolve().parents[1]
count=0
for resource in yaml.safe_load_all((root/'k8s/all.yaml').read_text()):
    if resource is None:continue
    kubernetes_validate.validate(resource,'1.31.0',strict=True)
    count+=1
    print(resource['kind'],resource['metadata']['name'],'VALIDE schéma1.31 strict')
assert count==12, f'Nombre inattendu de ressources : {count}'
print(f'{count} objets validés. Cette vérification ne prouve pas un déploiement sur cluster.')
