package com.flowforge.etl.application.pipeline;

import java.util.List;

/**
 * What a business module tells the application about one pipeline it provides.
 *
 * @param type the pipeline type used in execution requests, such as {@code cash}
 * @param definitionId the id the executions of this pipeline are recorded under
 */
public record PipelineDescriptor(
        String type,
        String definitionId,
        String name,
        String description,
        List<Parameter> parameters) {

    public PipelineDescriptor {
        if (type == null || type.isBlank() || definitionId == null || definitionId.isBlank()
                || name == null || name.isBlank()) {
            throw new IllegalArgumentException("Pipeline type, definition id and name are required");
        }
        description = description == null ? "" : description;
        parameters = List.copyOf(parameters);
    }

    public record Parameter(String name, String description, boolean required) {
    }
}
