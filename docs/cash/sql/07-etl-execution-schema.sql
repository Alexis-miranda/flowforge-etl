-- FlowForge ETL - Pipeline execution audit schema
-- Run against the FlowForgeETL_Dev database.
-- Stores pipeline-level execution state independently of business tables.
-- ExecutionId uses VARCHAR(36) consistently with docs/sql/04 and ETLStepExecution.

IF OBJECT_ID(N'dbo.ETLExecution', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ETLExecution
    (
        ExecutionId VARCHAR(36) NOT NULL,
        PipelineId NVARCHAR(200) NOT NULL,
        Status VARCHAR(20) NOT NULL,
        FailedStepId NVARCHAR(200) NULL,
        ErrorMessage NVARCHAR(MAX) NULL,
        StartedAt DATETIME2(7) NOT NULL,
        FinishedAt DATETIME2(7) NULL,
        TotalRecords INT NOT NULL CONSTRAINT DF_ETLExecution_TotalRecords DEFAULT 0,
        ValidRecords INT NOT NULL CONSTRAINT DF_ETLExecution_ValidRecords DEFAULT 0,
        RejectedRecords INT NOT NULL CONSTRAINT DF_ETLExecution_RejectedRecords DEFAULT 0,

        CONSTRAINT PK_ETLExecution
            PRIMARY KEY (ExecutionId),

        CONSTRAINT CK_ETLExecution_Status
            CHECK (Status IN ('RUNNING', 'SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED')),

        CONSTRAINT CK_ETLExecution_FinishedAt
            CHECK (
                (Status = 'RUNNING' AND FinishedAt IS NULL)
                OR
                (Status IN ('SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED') AND FinishedAt IS NOT NULL)
            ),
        CONSTRAINT CK_ETLExecution_RecordCounts
            CHECK (TotalRecords >= 0 AND ValidRecords >= 0 AND RejectedRecords >= 0
                AND TotalRecords = ValidRecords + RejectedRecords)
    );

    CREATE INDEX IX_ETLExecution_Pipeline_StartedAt
        ON dbo.ETLExecution (PipelineId, StartedAt DESC);
END;
GO

-- A worker must acquire a lease before it inserts the RUNNING execution
-- snapshot. Therefore ETLExecutionLease must not reference ETLExecution.
-- Retain released rows so fencing tokens remain monotonic.
IF OBJECT_ID(N'dbo.ETLExecutionLease', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ETLExecutionLease
    (
        ExecutionId  VARCHAR(36) NOT NULL,
        OwnerId      NVARCHAR(200) NULL,
        LeaseUntil   DATETIME2(7) NOT NULL,
        FencingToken BIGINT NOT NULL,

        CONSTRAINT PK_ETLExecutionLease
            PRIMARY KEY (ExecutionId),

        CONSTRAINT CK_ETLExecutionLease_FencingToken
            CHECK (FencingToken >= 1)
    );
END;
GO

-- Also remove the obsolete relationship when upgrading an existing database.
IF OBJECT_ID(N'dbo.FK_ETLExecutionLease_ETLExecution', N'F') IS NOT NULL
BEGIN
    ALTER TABLE dbo.ETLExecutionLease
        DROP CONSTRAINT FK_ETLExecutionLease_ETLExecution;
END;
GO
