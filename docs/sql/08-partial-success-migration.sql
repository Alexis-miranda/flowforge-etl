IF COL_LENGTH(N'dbo.ETLExecution', N'TotalRecords') IS NULL
    ALTER TABLE dbo.ETLExecution ADD TotalRecords INT NOT NULL
        CONSTRAINT DF_ETLExecution_TotalRecords DEFAULT 0;
IF COL_LENGTH(N'dbo.ETLExecution', N'ValidRecords') IS NULL
    ALTER TABLE dbo.ETLExecution ADD ValidRecords INT NOT NULL
        CONSTRAINT DF_ETLExecution_ValidRecords DEFAULT 0;
IF COL_LENGTH(N'dbo.ETLExecution', N'RejectedRecords') IS NULL
    ALTER TABLE dbo.ETLExecution ADD RejectedRecords INT NOT NULL
        CONSTRAINT DF_ETLExecution_RejectedRecords DEFAULT 0;
GO

IF EXISTS (SELECT 1 FROM sys.check_constraints
           WHERE name = N'CK_ETLExecution_Status'
             AND parent_object_id = OBJECT_ID(N'dbo.ETLExecution'))
    ALTER TABLE dbo.ETLExecution DROP CONSTRAINT CK_ETLExecution_Status;
GO
ALTER TABLE dbo.ETLExecution WITH CHECK ADD CONSTRAINT CK_ETLExecution_Status
    CHECK (Status IN ('RUNNING', 'SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED'));
GO

IF NOT EXISTS (SELECT 1 FROM sys.check_constraints
               WHERE name = N'CK_ETLExecution_RecordCounts'
                 AND parent_object_id = OBJECT_ID(N'dbo.ETLExecution'))
    ALTER TABLE dbo.ETLExecution WITH CHECK ADD CONSTRAINT CK_ETLExecution_RecordCounts
        CHECK (TotalRecords >= 0 AND ValidRecords >= 0 AND RejectedRecords >= 0
            AND TotalRecords = ValidRecords + RejectedRecords);
GO

IF EXISTS (SELECT 1 FROM sys.check_constraints
           WHERE name = N'CK_ETLExecution_FinishedAt'
             AND parent_object_id = OBJECT_ID(N'dbo.ETLExecution'))
    ALTER TABLE dbo.ETLExecution DROP CONSTRAINT CK_ETLExecution_FinishedAt;
GO
ALTER TABLE dbo.ETLExecution WITH CHECK ADD CONSTRAINT CK_ETLExecution_FinishedAt
    CHECK (
        (Status = 'RUNNING' AND FinishedAt IS NULL)
        OR (Status IN ('SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED')
            AND FinishedAt IS NOT NULL AND FinishedAt >= StartedAt)
    );
GO
