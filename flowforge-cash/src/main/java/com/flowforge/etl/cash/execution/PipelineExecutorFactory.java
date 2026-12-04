package com.flowforge.etl.cash.execution;

import com.flowforge.etl.cash.delivery.CashFrontCsvLoader;
import com.flowforge.etl.cash.delivery.CashFrontCsvPrepareLoader;
import com.flowforge.etl.cash.delivery.CashOutputDeliveryRepository;
import com.flowforge.etl.cash.delivery.CashOutputPublisherLoader;
import com.flowforge.etl.cash.delivery.LocalFilePublisher;
import com.flowforge.etl.cash.validation.CashValidator;
import com.flowforge.etl.connectors.file.csv.CsvExtractor;
import com.flowforge.etl.connectors.file.csv.CsvLoader;
import com.flowforge.etl.core.execution.PipelineExecutionListener;
import com.flowforge.etl.core.execution.PipelineExecutor;
import com.flowforge.etl.core.execution.StepExecutor;
import com.flowforge.etl.core.repository.PipelineExecutionRepository;
import com.flowforge.etl.core.transform.ColumnMappingTransformer;
import com.flowforge.etl.core.transform.UppercaseTransformer;

import java.util.List;
import java.util.Objects;

/**
 * Builds the executor for the Cash pipeline from its persistence adapters.
 *
 * <p>The adapters are passed in, so this class does not know which database is used;
 * the executables (worker and command-line tools) choose the PostgreSQL ones.</p>
 */
public final class PipelineExecutorFactory {

    private PipelineExecutorFactory() {
    }

    public static PipelineExecutor create(
            CashOutputDeliveryRepository deliveryRepository,
            StepExecutor cashStagingLoader,
            PipelineExecutionListener listener,
            PipelineExecutionRepository repository) {
        return new PipelineExecutor(
                createExecutors(deliveryRepository, cashStagingLoader), listener, repository);
    }

    static List<StepExecutor> createExecutors(
            CashOutputDeliveryRepository deliveryRepository,
            StepExecutor cashStagingLoader) {
        Objects.requireNonNull(deliveryRepository, "Delivery repository must not be null");
        Objects.requireNonNull(cashStagingLoader, "Cash staging loader must not be null");
        return List.of(
                new CsvExtractor(),
                new CashValidator(),
                new ColumnMappingTransformer(),
                new UppercaseTransformer(),
                new CsvLoader(),
                new CashFrontCsvLoader(),
                new CashFrontCsvPrepareLoader(),
                new CashOutputPublisherLoader(deliveryRepository, new LocalFilePublisher()),
                cashStagingLoader);
    }
}
