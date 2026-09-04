IF OBJECT_ID(N'dbo.PVA_MaterialProject', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_MaterialProject
    (
        MaterialNo NVARCHAR(100) NULL,
        ProjectNo NVARCHAR(100) NULL,
        MatchType NVARCHAR(50) NULL,
        UploadTime DATETIME NOT NULL CONSTRAINT DF_PVA_MaterialProject_UploadTime DEFAULT (GETDATE())
    );
END
GO

IF COL_LENGTH(N'dbo.PVA_MaterialProject', N'VersionNo') IS NOT NULL
    ALTER TABLE dbo.PVA_MaterialProject DROP COLUMN VersionNo;
GO

IF COL_LENGTH(N'dbo.PVA_MaterialProject', N'ProjectName') IS NOT NULL
    ALTER TABLE dbo.PVA_MaterialProject DROP COLUMN ProjectName;
GO

IF COL_LENGTH(N'dbo.PVA_MaterialProject', N'MatchType') IS NULL
    ALTER TABLE dbo.PVA_MaterialProject ADD MatchType NVARCHAR(50) NULL;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_PVA_MaterialProject_Material'
                 AND object_id = OBJECT_ID(N'dbo.PVA_MaterialProject'))
    CREATE NONCLUSTERED INDEX IX_PVA_MaterialProject_Material
        ON dbo.PVA_MaterialProject(MaterialNo);
GO

-- 把「项目号」列里填的项目名称，按项目清单换成正式项目号
UPDATE mp
SET mp.ProjectNo = x.ProjectNo
FROM dbo.PVA_MaterialProject mp
CROSS APPLY (
    SELECT TOP 1 LTRIM(RTRIM(pl.ProjectNo)) AS ProjectNo
    FROM dbo.PVA_ProjectList pl
    WHERE NULLIF(LTRIM(RTRIM(pl.ProjectNo)), N'') IS NOT NULL
      AND (
            LTRIM(RTRIM(pl.ProjectNo)) = LTRIM(RTRIM(mp.ProjectNo))
         OR LTRIM(RTRIM(pl.ProjectName)) = LTRIM(RTRIM(mp.ProjectNo))
         OR LTRIM(RTRIM(pl.ProjectCode)) = LTRIM(RTRIM(mp.ProjectNo))
         OR LTRIM(RTRIM(pl.ProjectAlias)) = LTRIM(RTRIM(mp.ProjectNo))
      )
    ORDER BY CASE
        WHEN LTRIM(RTRIM(pl.ProjectNo)) = LTRIM(RTRIM(mp.ProjectNo)) THEN 0
        WHEN LTRIM(RTRIM(pl.ProjectName)) = LTRIM(RTRIM(mp.ProjectNo)) THEN 1
        ELSE 2
    END
) x
WHERE LTRIM(RTRIM(mp.ProjectNo)) <> x.ProjectNo;
GO
