package com.flowforge.etl.cash.validation;

import com.flowforge.etl.core.transform.RecordMapper;

import com.flowforge.etl.core.domain.PipelineStep;
import com.flowforge.etl.core.domain.StepType;
import com.flowforge.etl.core.execution.PipelineExecutionContext;
import com.flowforge.etl.core.execution.StepExecutor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Currency;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class CashValidator implements StepExecutor {

    private static final String SOURCE_ROW_NUMBER = "_sourceRowNumber";

    @Override
    public StepType supportedType() {
        return StepType.TRANSFORM;
    }

    @Override
    public String connectorKey() {
        return "cash-validator";
    }

    @Override
    public void execute(
            PipelineStep step,
            PipelineExecutionContext context) {

        String inputKey = requiredProperty(step, "inputKey");
        String validOutputKey = requiredProperty(step, "validOutputKey");
        String rejectedOutputKey = requiredProperty(step, "rejectedOutputKey");

        if (validOutputKey.equals(rejectedOutputKey)) {
            throw new IllegalArgumentException(
                    "Valid and rejected output keys must be different");
        }

        if (inputKey.equals(validOutputKey)
                || inputKey.equals(rejectedOutputKey)) {
            throw new IllegalArgumentException(
                    "Input and output keys must be different");
        }

        List<?> records = context.getRequired(inputKey, List.class);

        Set<String> currencies = configuredCurrencies(step);

        List<Map<String, String>> validRecords = new ArrayList<>();
        List<Map<String, String>> rejectedRecords = new ArrayList<>();

        for (int index = 0; index < records.size(); index++) {
            Object record = records.get(index);

            if (!(record instanceof Map<?, ?> row)) {
                throw new IllegalArgumentException(
                        "Each input record must be a map");
            }

            Map<String, String> cashRecord = toStringMap(row);

            if (cashRecord.containsKey(SOURCE_ROW_NUMBER)) {
                throw new IllegalArgumentException(
                        "Input record uses reserved field: "
                                + SOURCE_ROW_NUMBER);
            }

            cashRecord.put(SOURCE_ROW_NUMBER, Integer.toString(index + 1));

            String rejectionReason = validate(cashRecord, currencies);

            if (rejectionReason == null) {
                cashRecord.put(
                        "currency",
                        cashRecord.get("currency").trim().toUpperCase(Locale.ROOT)
                );
                validRecords.add(Map.copyOf(cashRecord));
            } else {
                Map<String, String> rejected =
                        new LinkedHashMap<>(cashRecord);
                rejected.put("rejectionReason", rejectionReason);
                rejectedRecords.add(Map.copyOf(rejected));
            }
        }

        context.put(validOutputKey, List.copyOf(validRecords));
        context.put(rejectedOutputKey, List.copyOf(rejectedRecords));
        context.put("cash.totalRecords", records.size());
        context.put("cash.validRecords", validRecords.size());
        context.put("cash.rejectedRecords", rejectedRecords.size());
        String processingStatus = records.isEmpty() || validRecords.isEmpty()
                ? "FAILED"
                : rejectedRecords.isEmpty() ? "SUCCEEDED" : "PARTIAL_SUCCESS";
        context.put("cash.processingStatus", processingStatus);
        if ("FAILED".equals(processingStatus)) {
            context.put("cash.validationErrorMessage", records.isEmpty()
                    ? "Cash validation failed: input contains no data records"
                    : rejectionSummary(rejectedRecords));
        }
    }

    private String validate(
            Map<String, String> record,
            Set<String> currencies) {

        String account = record.get("accountCode");
        String adjustmentId = record.get("adjustmentId");
        String currency = record.get("currency");
        String amount = record.get("amount");

        if (account == null || account.isBlank()) {
            return "Missing accountCode";
        }

        if (adjustmentId == null || adjustmentId.isBlank()) {
            return "Missing adjustmentId";
        }

        if (currency == null || currency.isBlank()) {
            return "Missing currency";
        }

        if (!currencies.contains(currency.trim().toUpperCase(Locale.ROOT))) {
            return "Unsupported currency: " + currency;
        }

        if (amount == null || amount.isBlank()) {
            return "Missing amount";
        }

        try {
            BigDecimal parsedAmount = new BigDecimal(amount.trim());

            if (parsedAmount.signum() < 0) {
                return "Amount must be zero or positive: " + amount;
            }
        } catch (NumberFormatException exception) {
            return "Invalid amount: " + amount;
        }

        return null;
    }

    private Map<String, String> toStringMap(Map<?, ?> row) {
        Map<String, String> result = new LinkedHashMap<>();

        RecordMapper.forEachStringEntry(row, result::put);

        return result;
    }

    private Set<String> configuredCurrencies(PipelineStep step) {
        String value = step.configuration().get("allowedCurrencies");

        Set<String> isoCurrencies = Currency.getAvailableCurrencies().stream()
                .map(Currency::getCurrencyCode)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());

        if (value == null || value.isBlank()) {
            return isoCurrencies;
        }

        Set<String> currencies = new java.util.HashSet<>();

        for (String currency : value.split(",")) {
            String normalized = currency.trim().toUpperCase(Locale.ROOT);

            if (!normalized.isEmpty()) {
                if (!isoCurrencies.contains(normalized)) {
                    throw new IllegalArgumentException(
                            "Configured currency is not a recognized ISO 4217 code: "
                                    + normalized);
                }
                currencies.add(normalized);
            }
        }

        if (currencies.isEmpty()) {
            throw new IllegalArgumentException(
                    "At least one allowed currency must be configured");
        }

        return Set.copyOf(currencies);
    }

    private String rejectionSummary(
            List<Map<String, String>> rejectedRecords) {
        String details = rejectedRecords.stream()
                .limit(10)
                .map(record -> "row "
                        + record.get(SOURCE_ROW_NUMBER)
                        + ": " + record.get("rejectionReason"))
                .collect(java.util.stream.Collectors.joining("; "));

        String remainder = rejectedRecords.size() > 10
                ? "; and " + (rejectedRecords.size() - 10) + " more"
                : "";

        return "Cash validation failed: "
                + rejectedRecords.size()
                + " invalid record(s): " + details + remainder;
    }

    private String requiredProperty(PipelineStep step, String name) {
        String value = step.configuration().get(name);

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    "Missing or blank configuration property: " + name);
        }

        return value;
    }
}