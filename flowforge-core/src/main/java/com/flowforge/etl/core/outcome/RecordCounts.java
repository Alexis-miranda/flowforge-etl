package com.flowforge.etl.core.outcome;

/** Record counts reported for an execution; all zero when a pipeline does not count records. */
public record RecordCounts(int total, int valid, int rejected) {

    public static final RecordCounts NONE = new RecordCounts(0, 0, 0);

    public RecordCounts {
        if (total < 0 || valid < 0 || rejected < 0) {
            throw new IllegalArgumentException("Record counts must not be negative");
        }
    }
}
