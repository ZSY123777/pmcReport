/*
  量产库 ProjMTR：为飞书已登录未绑定的「刘佳」建全局账号并绑定授权档案。
  open_id 来自飞书管理页（2026-12-14）。
  密码哈希与 seed_feishu_procurement_users 相同（明文 PmcFs2026，仅备用密码登录）。
*/
SET NOCOUNT ON;

DECLARE @username NVARCHAR(128) = N'刘佳';
DECLARE @open_id NVARCHAR(128) = N'ou_babb0b419a1d5a1e4db4e53db518a974';
DECLARE @pwd NVARCHAR(120) = N'$2b$10$m5vRNzLecsOnnSWPJwqrgO6OeEAShSo1nFoWpzisiX0iMXpngSRji';

IF COL_LENGTH('dbo.file_vault_user', 'must_change_password') IS NULL
BEGIN
    RAISERROR(N'缺少 must_change_password 列，请先执行 file_vault 迁移脚本', 16, 1);
    RETURN;
END

DECLARE @uid BIGINT;

SELECT @uid = id FROM dbo.file_vault_user WHERE username = @username;

IF @uid IS NULL
BEGIN
    INSERT INTO dbo.file_vault_user (
        username, password, enabled, remark, userid,
        must_change_password, login_count, created_at, updated_at
    )
    VALUES (
        @username, @pwd, 1, N'手工开通·飞书刘佳', @open_id,
        0, 0, SYSUTCDATETIME(), SYSUTCDATETIME()
    );
    SET @uid = SCOPE_IDENTITY();
    PRINT CONCAT(N'[OK] 新建 file_vault_user id=', @uid);
END
ELSE
BEGIN
    UPDATE dbo.file_vault_user
    SET userid = @open_id,
        enabled = 1,
        updated_at = SYSUTCDATETIME()
    WHERE id = @uid;
    PRINT CONCAT(N'[OK] 已存在账号 id=', @uid, N'，已写回 open_id');
END

UPDATE dbo.feishu_oauth_user
SET vault_user_id = @uid,
    updated_at = SYSUTCDATETIME()
WHERE open_id = @open_id;

IF @@ROWCOUNT = 0
    PRINT N'[!!] feishu_oauth_user 未找到该 open_id，请确认刘佳已飞书登录过';
ELSE
    PRINT N'[OK] feishu_oauth_user 已绑定 vault_user_id';

SELECT u.id, u.username, u.enabled, u.userid, fu.name AS feishu_name, fu.vault_user_id, fu.last_login_at
FROM dbo.file_vault_user u
LEFT JOIN dbo.feishu_oauth_user fu ON fu.vault_user_id = u.id
WHERE u.username = @username;