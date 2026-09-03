-- 工单号表（飞书机器人「帮我查询工单」落库）
-- 数据库：ProjMTR
IF OBJECT_ID(N'dbo.WorkOrder', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.WorkOrder (
        OrderNo NVARCHAR(64) NOT NULL PRIMARY KEY
    );
END
GO
