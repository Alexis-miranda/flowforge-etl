package com.flowforge.etl.cash.execution;

import com.flowforge.etl.application.pipeline.PipelineDescriptor;
import com.flowforge.etl.application.pipeline.PipelineDescriptor.Parameter;

import java.util.List;

/** How the Cash pipeline presents itself to the application (pipeline list, API). */
public final class CashPipelineDescriptor {

    public static final PipelineDescriptor DESCRIPTOR = new PipelineDescriptor(
            CashPipelineExecutionRequestResolver.PIPELINE_TYPE,
            CashPipelineExecutionRequestResolver.PIPELINE_ID,
            "Cash ETL",
            "Validates Cash adjustment CSV files, keeps accepted and rejected rows with their "
                    + "reasons, and publishes a FRONT CSV of the accepted rows.",
            List.of(
                    new Parameter("input", "Path of the CSV file to load, readable by the worker", true),
                    new Parameter("backOfficeCode", "Back-office code used in the output file name", true),
                    new Parameter("outputDirectory", "Directory where the FRONT CSV is published", true),
                    new Parameter("sourceFile", "Load identifier; a repeated value is rejected as a duplicate load", false),
                    new Parameter("columns", "FRONT output columns (default accountCode,currency,amount)", false),
                    new Parameter("sourceCode", "Registered source the file belongs to", false),
                    new Parameter("delimiter", "CSV delimiter (default ,)", false),
                    new Parameter("hasHeader", "Whether the CSV has a header row (default true)", false)));

    private CashPipelineDescriptor() {
    }
}
