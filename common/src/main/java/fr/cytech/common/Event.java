package fr.cytech.common;

/** physicalTime ne sert qu'à l'affichage, jamais à l'arbitrage distribué. */
public record Event(
    String eventId, int philosopherId, String state, long clock, long physicalTime) {}
