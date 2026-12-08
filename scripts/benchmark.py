#!/usr/bin/env python3
"""Mesure réelle via HTTP ; aucun résultat n'est créé si les réponses sont incorrectes."""
import argparse
import collections
import csv
import json
from pathlib import Path
import platform
import random
import statistics
import sys
import time
import urllib.error
import urllib.request


def generated_graph(size, factor, seed):
    rng = random.Random(seed)
    return {"vertices": list(range(size)), "edges": [
        {"from": rng.randrange(size), "to": rng.randrange(size)}
        for _ in range(size * factor)], "directed": True}


def degrees(graph):
    result = {str(v): {"in": 0, "out": 0, "total": 0} for v in graph["vertices"]}
    for edge in graph["edges"]:
        left, right = result[str(edge["from"])], result[str(edge["to"])]
        if graph["directed"]:
            left["out"] += 1
            right["in"] += 1
        left["total"] += 1
        right["total"] += 1
    return result


def reachable(graph, source, target):
    adjacency = {v: [] for v in graph["vertices"]}
    for edge in graph["edges"]:
        adjacency[edge["from"]].append(edge["to"])
        if not graph["directed"]:
            adjacency[edge["to"]].append(edge["from"])
    visited, queue = {source}, collections.deque([source])
    while queue:
        vertex = queue.popleft()
        if vertex == target:
            return True
        for neighbor in adjacency[vertex]:
            if neighbor not in visited:
                visited.add(neighbor)
                queue.append(neighbor)
    return False


def post(master, operation, payload, timeout):
    request = urllib.request.Request(master.rstrip("/") + "/api/graph/" + operation,
        json.dumps(payload, separators=(",", ":")).encode("utf-8"), {"Content-Type": "application/json"})
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return json.load(response)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--master", default="http://localhost:8200")
    parser.add_argument("--workers", nargs="+", default=["http://localhost:8201", "http://localhost:8202"])
    parser.add_argument("--sizes", nargs="+", type=int, default=[100, 1000, 10000])
    parser.add_argument("--repeats", type=int, default=3)
    parser.add_argument("--edge-factor", type=int, default=4)
    parser.add_argument("--seed", type=int, default=20261208)
    parser.add_argument("--timeout", type=float, default=120)
    parser.add_argument("--output", type=Path, default=Path("docs/evidence/benchmark-graph.csv"))
    args = parser.parse_args()
    if args.repeats < 1 or args.edge_factor < 0 or any(n < 1 for n in args.sizes):
        parser.error("Tailles et répétitions positives ; facteur d'arêtes >= 0")
    if len(set(args.workers)) != len(args.workers):
        parser.error("Les URL Workers doivent être distinctes")
    rows = []
    for size in args.sizes:
        graph = generated_graph(size, args.edge_factor, args.seed + size)
        start = time.perf_counter_ns()
        degree_reference = degrees(graph)
        degree_reference_ns = time.perf_counter_ns() - start
        start = time.perf_counter_ns()
        reachability_reference = reachable(graph, 0, size - 1)
        reachability_reference_ns = time.perf_counter_ns() - start
        for count in range(1, len(args.workers) + 1):
            for operation, reference, reference_ns in [
                ("degrees", degree_reference, degree_reference_ns),
                ("reachable", reachability_reference, reachability_reference_ns)]:
                payload = {"graph": graph, "workers": args.workers[:count]}
                if operation == "reachable":
                    payload.update(source=0, target=size - 1)
                # Une requête d'échauffement par configuration, exclue du CSV.
                warmup = post(args.master, operation, payload, args.timeout)
                if warmup.get(operation) != reference:
                    raise RuntimeError(f"Résultat d'échauffement incorrect : {operation}, n={size}")
                for repeat in range(1, args.repeats + 1):
                    start = time.perf_counter_ns()
                    result = post(args.master, operation, payload, args.timeout)
                    client_ns = time.perf_counter_ns() - start
                    if result.get(operation) != reference or result.get("referenceMatches") is not True:
                        raise RuntimeError(f"Résultat distribué incorrect : {operation}, n={size}, p={count}")
                    row = dict(seed=args.seed + size, vertices=size, edges=len(graph["edges"]),
                        workers=count, repeat=repeat, operation=operation,
                        distributed_ms=result["elapsedNanos"] / 1e6,
                        sequential_java_ms=result["sequentialNanos"] / 1e6,
                        client_ms=client_ns / 1e6, python_reference_ms=reference_ns / 1e6,
                        tasks=result["tasks"], attempts=result["attempts"], reference_matches=True)
                    rows.append(row)
                    print(f"n={size}, p={count}, {operation}, répétition {repeat}: "
                          f"serveur={row['distributed_ms']:.3f} ms, client={row['client_ms']:.3f} ms", flush=True)
    means = {}
    for size in args.sizes:
        for operation in ("degrees", "reachable"):
            for count in range(1, len(args.workers) + 1):
                means[size, operation, count] = statistics.mean(row["distributed_ms"] for row in rows
                    if row["vertices"] == size and row["operation"] == operation and row["workers"] == count)
    for row in rows:
        baseline = means[row["vertices"], row["operation"], 1]
        current = means[row["vertices"], row["operation"], row["workers"]]
        row["speedup_vs_one_worker"] = baseline / current
        row["efficiency"] = row["speedup_vs_one_worker"] / row["workers"]
        row["speedup_vs_java_sequential"] = row["sequential_java_ms"] / row["distributed_ms"]
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with args.output.open("w", newline="", encoding="utf-8") as file:
        writer = csv.DictWriter(file, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)
    args.output.with_suffix(".metadata.json").write_text(json.dumps({
        "date_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "platform": platform.platform(), "python": sys.version, "master": args.master,
        "workers": args.workers, "sizes": args.sizes, "repeats": args.repeats,
        "edge_factor": args.edge_factor, "base_seed": args.seed,
        "measurement": "elapsedNanos serveur hors référence séquentielle ; client inclut HTTP et référence ; échauffement exclu"
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"{len(rows)} mesures vérifiées enregistrées dans {args.output}")


if __name__ == "__main__":
    try:
        main()
    except (urllib.error.URLError, TimeoutError, RuntimeError) as error:
        print(f"Benchmark interrompu sans résultat final : {error}", file=sys.stderr)
        sys.exit(1)
