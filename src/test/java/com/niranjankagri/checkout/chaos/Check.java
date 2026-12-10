package com.niranjankagri.checkout.chaos;

/**
 * One checked statement: a hypothesis about the scenario, or an invariant of the data.
 *
 * @param kind     "hypothesis" or "invariant"
 * @param text     the statement
 * @param passed   whether it held
 * @param observed what was measured
 */
public record Check(String kind, String text, boolean passed, String observed) {

    public static Check hypothesis(String text, boolean passed, String observed) {
        return new Check("hypothesis", text, passed, observed);
    }

    public static Check invariant(String text, boolean passed, String observed) {
        return new Check("invariant", text, passed, observed);
    }
}
