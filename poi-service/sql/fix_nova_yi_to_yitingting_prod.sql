-- 一次性运维修复（ProjMTR）：nova.yi → 易婷婷
-- 背景：user 表已改名但 token/excel_files/portal 未同步，导致产销「确认」判非本人。
-- 执行环境：生产 ProjMTR；须 SET QUOTED_IDENTIFIER ON（sqlcmd 加 -I）。
-- 已于 2026-10-13 执行，本文件仅留档。

SET NOCOUNT ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_NULLS ON;
SET XACT_ABORT ON;
BEGIN TRAN;

UPDATE dbo.excel_files SET uploader_username = N'易婷婷' WHERE uploader_username = N'nova.yi';

DELETE p FROM dbo.portal_user_role p
WHERE p.username = N'nova.yi'
  AND EXISTS (
    SELECT 1 FROM dbo.portal_user_role x
    WHERE x.username = N'易婷婷' AND x.role_id = p.role_id
  );
UPDATE dbo.portal_user_role SET username = N'易婷婷' WHERE username = N'nova.yi';

DELETE o FROM dbo.out_th_page_admin o
WHERE LOWER(o.username) = LOWER(N'nova.yi')
  AND EXISTS (
    SELECT 1 FROM dbo.out_th_page_admin x
    WHERE LOWER(x.username) = LOWER(N'易婷婷')
  );
UPDATE dbo.out_th_page_admin SET username = N'易婷婷' WHERE username = N'nova.yi';

UPDATE dbo.file_vault_category SET owner_username = N'易婷婷' WHERE owner_username = N'nova.yi';
UPDATE dbo.file_vault_item SET owner_username = N'易婷婷' WHERE owner_username = N'nova.yi';
UPDATE dbo.file_vault_category_acl SET username = N'易婷婷' WHERE username = N'nova.yi';

UPDATE dbo.file_vault_token
SET status = N'revoked'
WHERE status = N'active'
  AND (username = N'nova.yi' OR user_id = 9);

INSERT INTO dbo.file_vault_login_log(user_id, username, action, success, message, created_at)
VALUES (9, N'易婷婷', N'profile_change', 1,
        N'运维修复：姓名 nova.yi → 易婷婷（同步 excel_files/portal/out_th 并吊销旧 token）',
        SYSUTCDATETIME());

COMMIT;
GO
