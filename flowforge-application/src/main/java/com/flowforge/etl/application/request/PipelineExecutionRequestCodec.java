package com.flowforge.etl.application.request;

/**
 * Converts execution requests to and from the byte payload stored in the
 * outbox and carried by the message broker.
 *
 * <p>The application owns this contract so that the database outbox and the
 * broker adapter agree on one wire format without depending on each other.
 * Implementations throw {@link PipelineExecutionRequestSerializationException}
 * when a payload cannot be produced or read.</p>
 */
public interface PipelineExecutionRequestCodec {

    byte[] serialize(PipelineExecutionRequest request);

    PipelineExecutionRequest deserialize(byte[] payload);
}
