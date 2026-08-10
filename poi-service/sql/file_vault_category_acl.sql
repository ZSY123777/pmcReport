-- ============================================================
-- 【已合并】本文件逻辑已并入 file_vault_migration_003_category_acl.sql
-- 请按顺序执行 migration 脚本，或直接执行 file_vault_prod_release.sql
-- ============================================================
--
-- 步骤 5 / 6：目录 ACL
--   - file_vault_category.owner_username（若缺则补）
--   - file_vault_category_acl 表
--   - can_move / can_replace 追加
--   - can_edit 旧字段迁移
--
-- 保留本文件仅为兼容旧文档引用，内容与 migration_003 相同。
-- ============================================================

SET NOCOUNT ON;
PRINT N'[提示] 执行 file_vault_category_acl.sql（兼容入口）→ 转发 migration_003';
GO

:r .\file_vault_migration_002_category_owner.sql
GO

:r .\file_vault_migration_003_category_acl.sql
GO
