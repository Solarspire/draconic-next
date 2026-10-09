package net.solarspire.draconicnext.api.reactor;

/**
 * Reactor lifecycle. {@code WARMING_UP} is priming (field compression heats the core), {@code RUNNING} is online,
 * {@code STOPPING} is the scram tail, {@code COOLING} holds decay heat, {@code BEYOND_HOPE} is irreversible containment
 * failure. Persist by name, never by ordinal.
 */
public enum ReactorPhase { INVALID, COLD, WARMING_UP, RUNNING, STOPPING, COOLING, BEYOND_HOPE }
