package votingsystem.setup;

/** Mirrors the PostgreSQL enum {@code election_status}. Names must match exactly. */
public enum ElectionStatus { SETUP, OPEN, CLOSED, MIXING, TALLIED }
