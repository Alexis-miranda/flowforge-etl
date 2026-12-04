package com.flowforge.etl.core.outcome;

/** Read-only view of the values that steps shared during one execution. */
public interface ContextReader {

    /**
     * Returns the value stored under {@code key}, or {@code null} when absent.
     *
     * @throws ClassCastException when the stored value is not a {@code type}
     */
    <T> T get(String key, Class<T> type);
}
