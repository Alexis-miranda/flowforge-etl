package com.flowforge.etl.api.execution;

import com.flowforge.etl.application.pipeline.ListPipelines;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/pipelines")
public class PipelineController {

    private final ListPipelines listPipelines;

    public PipelineController(ListPipelines listPipelines) {
        this.listPipelines = listPipelines;
    }

    @GetMapping
    public List<ListPipelines.PipelineOverview> list() {
        return listPipelines.list();
    }

    @GetMapping("/{type}")
    public ListPipelines.PipelineOverview get(@PathVariable("type") String type) {
        return listPipelines.find(type).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Pipeline not found"));
    }
}
