package com.flowforge.etl.cash.execution;

import com.flowforge.etl.application.pipeline.PipelineDescriptor;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CashPipelineDescriptorTest {

    @Test
    void documentsExactlyTheParametersTheResolverAccepts() {
        Set<String> documented = CashPipelineDescriptor.DESCRIPTOR.parameters().stream()
                .map(PipelineDescriptor.Parameter::name)
                .collect(Collectors.toSet());

        assertEquals(CashPipelineExecutionRequestResolver.ALLOWED_PARAMETERS, documented);
    }

    @Test
    void usesTheTypeAndIdTheResolverRuns() {
        assertEquals("cash", CashPipelineDescriptor.DESCRIPTOR.type());
        assertEquals("cash-etl", CashPipelineDescriptor.DESCRIPTOR.definitionId());
    }
}
