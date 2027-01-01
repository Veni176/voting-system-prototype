package votingsystem.registry;

import java.time.LocalDate;

/**
 * The only way the voting system asks about citizens. Today a mock table;
 * later a real population-register (GRAO) integration, without changing any
 * caller. The system asks one minimal question and never copies the register.
 */
public interface EligibilityRegistry {

    /**
     * @param nationalId  normalized 10-digit personal number
     * @param electionDay the day age is measured on
     */
    Eligibility check(String nationalId, LocalDate electionDay);
}
