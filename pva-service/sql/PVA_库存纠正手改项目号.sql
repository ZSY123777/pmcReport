/*
  手改项目名与清单一致、但 ProjectNo 仍是旧 PR/错号时，按清单 canonical（ProjectNo 或 ProjectCode）回写。
  执行前请确认 VersionNo；默认当月 202609。
*/
DECLARE @VersionNo NVARCHAR(20) = N'202609';

UPDATE t
SET t.ProjectNo = COALESCE(
        NULLIF(LTRIM(RTRIM(p.ProjectNo)), N''),
        NULLIF(LTRIM(RTRIM(p.ProjectCode)), N''))
FROM dbo.PVA_RdInventory t
INNER JOIN dbo.PVA_ProjectList p
    ON LTRIM(RTRIM(t.ProjectName)) = LTRIM(RTRIM(p.ProjectName))
WHERE t.VersionNo = @VersionNo
  AND ISNULL(t.ProjectManual, 0) = 1
  AND NULLIF(LTRIM(RTRIM(t.ProjectName)), N'') IS NOT NULL
  AND COALESCE(
        NULLIF(LTRIM(RTRIM(p.ProjectNo)), N''),
        NULLIF(LTRIM(RTRIM(p.ProjectCode)), N'')) IS NOT NULL
  AND ISNULL(LTRIM(RTRIM(t.ProjectNo)), N'') <> COALESCE(
        NULLIF(LTRIM(RTRIM(p.ProjectNo)), N''),
        NULLIF(LTRIM(RTRIM(p.ProjectCode)), N''), N'');

SELECT @@ROWCOUNT AS UpdatedRows;
