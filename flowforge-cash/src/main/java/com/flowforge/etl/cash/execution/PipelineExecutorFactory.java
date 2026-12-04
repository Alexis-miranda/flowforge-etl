package com.flowforge.etl.cash.execution;

import com.flowforge.etl.connectors.database.DatabaseAdapterFactory;
import com.flowforge.etl.connectors.file.csv.CsvExtractor;
import com.flowforge.etl.connectors.file.csv.CsvLoader;
import com.flowforge.etl.cash.validation.CashValidator;

import com.flowforge.etl.cash.persistence.DatabaseCashStagingLoader;
import com.flowforge.etl.cash.delivery.CashFrontCsvLoader;
import com.flowforge.etl.cash.delivery.CashFrontCsvPrepareLoader;
import com.flowforge.etl.cash.delivery.CashOutputDeliveryRepository;
import com.flowforge.etl.cash.delivery.CashOutputPublisherLoader;
import com.flowforge.etl.cash.delivery.LocalFilePublisher;
import com.flowforge.etl.cash.delivery.DatabaseCashOutputDeliveryRepository;
import com.flowforge.etl.core.execution.PipelineExecutor;
import com.flowforge.etl.core.execution.PipelineExecutionListener;
import com.flowforge.etl.core.execution.StepExecutor;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.core.transform.ColumnMappingTransformer;
import com.flowforge.etl.core.transform.UppercaseTransformer;

import java.util.List;

public final class PipelineExecutorFactory {

    private PipelineExecutorFactory() {
    }

    public static PipelineExecutor create() {
        PipelineExecutionRepository repository = DatabaseAdapterFactory.isConfigured()
                ? DatabaseAdapterFactory.executionRepository() : null;

        return create(null, repository);
    }

    public static PipelineExecutor create(
            PipelineExecutionListener listener,
            PipelineExecutionRepository repository
    ) {
        CashOutputDeliveryRepository deliveryRepository =
                new DatabaseCashOutputDeliveryRepository();

        return new PipelineExecutor(
                createExecutors(deliveryRepository), listener, repository);
    }

    static List<StepExecutor> createExecutors(
            CashOutputDeliveryRepository deliveryRepository) {
        List<StepExecutor> executors = List.of(
                new CsvExtractor(),
                new CashValidator(),
                new ColumnMappingTransformer(),
                new UppercaseTransformer(),
                new CsvLoader(),
                new CashFrontCsvLoader(),
                new CashFrontCsvPrepareLoader(),
                new CashOutputPublisherLoader(
                        deliveryRepository, new LocalFilePublisher()),
                new DatabaseCashStagingLoader()
        );

        return executors;
    }
}
