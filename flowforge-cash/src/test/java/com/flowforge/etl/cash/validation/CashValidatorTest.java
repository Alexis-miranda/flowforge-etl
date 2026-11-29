
package com.flowforge.etl.cash.validation;


import com.flowforge.etl.core.domain.PipelineStep;
import com.flowforge.etl.core.domain.StepConfiguration;
import com.flowforge.etl.core.domain.StepType;
import com.flowforge.etl.core.execution.PipelineExecutionContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CashValidatorTest {

    private final CashValidator validator = new CashValidator();

    @Test
    void shouldSeparateValidAndRejectedCashRecords() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                Map.of(
                        "accountCode", "ACC001",
                        "adjustmentId", "ADJ001",
                        "currency", "EUR",
                        "amount", "1250.50"
                ),
                Map.of(
                        "accountCode", "",
                        "adjustmentId", "ADJ002",
                        "currency", "EUR",
                        "amount", "100"
                ),
                Map.of(
                        "accountCode", "ACC003",
                        "adjustmentId", "ADJ003",
                        "currency", "XYZ",
                        "amount", "50"
                ),
                Map.of(
                        "accountCode", "ACC004",
                        "adjustmentId", "ADJ004",
                        "currency", "USD",
                        "amount", "not-a-number"
                )
        ));

        validator.execute(step, context);

        List<?> valid = context.get("valid", List.class);
        List<?> rejected = context.get("rejected", List.class);

        assertEquals(1, valid.size());
        assertEquals(3, rejected.size());

        assertEquals(
                "Missing accountCode",
                ((Map<?, ?>) rejected.get(0)).get("rejectionReason")
        );
        assertEquals(
                "Unsupported currency: XYZ",
                ((Map<?, ?>) rejected.get(1)).get("rejectionReason")
        );
        assertEquals(
                "Invalid amount: not-a-number",
                ((Map<?, ?>) rejected.get(2)).get("rejectionReason")
        );
    }

    @Test
    void shouldMarkAllRejectedRecordsAsFailedAndKeepTheirCounts() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected"
        ));
        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                cashRecordWithCurrency("XYZ"),
                cashRecordWithCurrency("ABC")
        ));

        validator.execute(step, context);

        assertTrue(context.get("valid", List.class).isEmpty());
        assertEquals(2, context.get("rejected", List.class).size());
        assertEquals(2, context.get("cash.totalRecords", Integer.class));
        assertEquals(0, context.get("cash.validRecords", Integer.class));
        assertEquals(2, context.get("cash.rejectedRecords", Integer.class));
        assertEquals("FAILED", context.get("cash.processingStatus", String.class));
        assertTrue(context.get("cash.validationErrorMessage", String.class)
                .contains("2 invalid record(s)"));
    }

    @Test
    void shouldMarkEmptyInputAsFailed() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected"
        ));
        var context = new PipelineExecutionContext();
        context.put("cash", List.of());

        validator.execute(step, context);

        assertEquals(0, context.get("cash.totalRecords", Integer.class));
        assertEquals("FAILED", context.get("cash.processingStatus", String.class));
        assertTrue(context.get("cash.validationErrorMessage", String.class)
                .contains("no data records"));
    }

    @Test
    void shouldAcceptConfiguredCurrenciesCaseInsensitively() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected",
                "allowedCurrencies", "EUR,USD"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                Map.of(
                        "accountCode", "ACC001",
                        "adjustmentId", "ADJ001",
                        "currency", "eur",
                        "amount", "10"
                )
        ));

        validator.execute(step, context);

        assertEquals(1, context.get("valid", List.class).size());
        assertTrue(context.get("rejected", List.class).isEmpty());
    }

    @Test
    void shouldRejectWhenAdjustmentIdIsMissing() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                Map.of(
                        "accountCode", "ACC001",
                        "currency", "EUR",
                        "amount", "100"
                )
        ));

        validator.execute(step, context);

        List<?> valid = context.get("valid", List.class);
        List<?> rejected = context.get("rejected", List.class);

        assertTrue(valid.isEmpty());
        assertEquals(1, rejected.size());
        assertEquals(
                "Missing adjustmentId",
                ((Map<?, ?>) rejected.get(0)).get("rejectionReason")
        );
    }

    @Test
    void shouldRejectWhenValidAndRejectedKeysAreEqual() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "result",
                "rejectedOutputKey", "result"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of());

        assertThrows(
                IllegalArgumentException.class,
                () -> validator.execute(step, context)
        );
    }

    @Test
    void shouldNormalizeCurrencyInValidRecords() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                Map.of(
                        "accountCode", "ACC001",
                        "adjustmentId", "ADJ001",
                        "currency", " chf ",
                        "amount", "10.00"
                )
        ));

        validator.execute(step, context);

        List<?> valid = context.get("valid", List.class);
        Map<?, ?> accepted = (Map<?, ?>) valid.get(0);

        assertEquals("CHF", accepted.get("currency"));
        assertEquals("10.00", accepted.get("amount"));
        assertTrue(context.get("rejected", List.class).isEmpty());
    }

    @Test
    void shouldPreserveOriginalCurrencyInRejectedRecords() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                Map.of(
                        "accountCode", "ACC001",
                        "adjustmentId", "ADJ001",
                        "currency", " xyz ",
                        "amount", "10.00"
                )
        ));

        validator.execute(step, context);

        List<?> rejected = context.get("rejected", List.class);
        Map<?, ?> record = (Map<?, ?>) rejected.get(0);

        assertEquals(" xyz ", record.get("currency"));
        assertEquals("Unsupported currency:  xyz ", record.get("rejectionReason"));
        assertTrue(context.get("valid", List.class).isEmpty());
    }

    @Test
    void shouldAcceptZeroAndPositiveAmountsAndRejectNegativeAmounts() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                cashRecord("100.50"),
                cashRecord("0"),
                cashRecord("0.00"),
                cashRecord("-0.00"),
                cashRecord("-0.01"),
                cashRecord("-100")
        ));

        validator.execute(step, context);

        List<?> valid = context.get("valid", List.class);
        List<?> rejected = context.get("rejected", List.class);

        assertEquals(4, valid.size());
        assertEquals(2, rejected.size());

        assertEquals("100.50", ((Map<?, ?>) valid.get(0)).get("amount"));
        assertEquals("0", ((Map<?, ?>) valid.get(1)).get("amount"));
        assertEquals("0.00", ((Map<?, ?>) valid.get(2)).get("amount"));
        assertEquals("-0.00", ((Map<?, ?>) valid.get(3)).get("amount"));

        assertEquals(
                "Amount must be zero or positive: -0.01",
                ((Map<?, ?>) rejected.get(0)).get("rejectionReason")
        );
        assertEquals(
                "Amount must be zero or positive: -100",
                ((Map<?, ?>) rejected.get(1)).get("rejectionReason")
        );
    }

    @Test
    void shouldAcceptIso4217CurrenciesBeyondTheFormerFourCurrencyAllowlist() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                cashRecordWithCurrency("JPY"),
                cashRecordWithCurrency("CAD"),
                cashRecordWithCurrency("AUD")
        ));

        validator.execute(step, context);

        assertEquals(3, context.get("valid", List.class).size());
        assertTrue(context.get("rejected", List.class).isEmpty());
    }

    @Test
    void shouldRejectNonIsoCurrencyCodesWhenStrictValidationIsEnabled() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected",
                "failOnRejected", "true"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(
                cashRecordWithCurrency("USD"),
                cashRecordWithCurrency("XYZ"),
                cashRecordWithCurrency("ABC")
        ));

        assertDoesNotThrow(() -> validator.execute(step, context));

        assertEquals(1, context.get("valid", List.class).size());
        assertEquals(2, context.get("rejected", List.class).size());
        assertEquals(3, context.get("cash.totalRecords", Integer.class));
        assertEquals(1, context.get("cash.validRecords", Integer.class));
        assertEquals(2, context.get("cash.rejectedRecords", Integer.class));
        assertEquals("PARTIAL_SUCCESS", context.get("cash.processingStatus", String.class));
        assertEquals("Unsupported currency: XYZ",
                ((Map<?, ?>) ((List<?>) context.get("rejected", List.class)).get(0))
                        .get("rejectionReason"));
        assertEquals("Unsupported currency: ABC",
                ((Map<?, ?>) ((List<?>) context.get("rejected", List.class)).get(1))
                        .get("rejectionReason"));
    }

    @Test
    void shouldRejectUnknownCurrencyInConfiguredAllowlist() {
        var step = step(Map.of(
                "inputKey", "cash",
                "validOutputKey", "valid",
                "rejectedOutputKey", "rejected",
                "allowedCurrencies", "EUR,XYZ"
        ));

        var context = new PipelineExecutionContext();
        context.put("cash", List.of(cashRecordWithCurrency("EUR")));

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> validator.execute(step, context)
        );

        assertTrue(exception.getMessage().contains(
                "not a recognized ISO 4217 code: XYZ"));
    }

    private Map<String, String> cashRecordWithCurrency(String currency) {
        return Map.of(
                "accountCode", "ACC001",
                "adjustmentId", "ADJ001",
                "currency", currency,
                "amount", "10.00"
        );
    }

    private Map<String, String> cashRecord(String amount) {
        return Map.of(
                "accountCode", "ACC001",
                "adjustmentId", "ADJ001",
                "currency", "EUR",
                "amount", amount
        );
    }

    private PipelineStep step(Map<String, String> properties) {
        return new PipelineStep(
                "cash-validation",
                "Validate cash records",
                StepType.TRANSFORM,
                1,
                new StepConfiguration(properties)
        );
    }
}
