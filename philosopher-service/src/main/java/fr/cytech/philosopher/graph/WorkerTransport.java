package fr.cytech.philosopher.graph;

@FunctionalInterface
public interface WorkerTransport {
  GraphResult execute(String workerUrl, GraphTask task);
}
