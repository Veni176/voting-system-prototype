package votingsystem.identity;

/**
 * How sure we are about who logged in, following the eIDAS levels.
 * Declared from weakest to strongest, so {@code compareTo} orders them.
 */
public enum AssuranceLevel { LOW, SUBSTANTIAL, HIGH }
