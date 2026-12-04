package com.flowforge.etl.application.request;

/** Indicates that a pipeline execution request could not be converted to or from its wire payload. */
public class PipelineExecutionRequestSerializationException extends RuntimeException {

    public PipelineExecutionRequestSerializationException(String message) {
        super(message);
    }

    public PipelineExecutionRequestSerializationException(
            String message,
            Throwable cause) {
        super(message, cause);
    }
}
