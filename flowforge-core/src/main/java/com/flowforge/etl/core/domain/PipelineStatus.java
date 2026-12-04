
package com.flowforge.etl.core.domain;

/**
 * Represents the lifecycle status of an ETL pipeline execution.
 */
public enum PipelineStatus {

    /** The pipeline has been created but has not started. */
    CREATED,

    /** The pipeline is currently executing. */
    RUNNING,

    /** The pipeline completed successfully. */
    SUCCEEDED,

    /** The pipeline completed while rejecting one or more input records. */
    PARTIAL_SUCCESS,

    /** The pipeline execution failed. */
    FAILED
}
