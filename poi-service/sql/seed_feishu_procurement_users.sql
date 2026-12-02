/*
  飞书登录前：预建账号 + 挂「采购」角色（门户鉴权看 portal_user_role，不看角色组）

  「采购分组」= portal_role_group，只给角色归类；人必须挂 portal_role（如角色名「采购」）。
  本脚本第二段按下面顺序解析 role_id（执行前可先跑文末「诊断查询」确认）：
    1) role_name = N'采购'
    2) 否则：角色组 group_name = N'采购' 下的第一个角色（优先 role_name 含「采购」）

  统一备援口令明文：PmcFs2026（BCrypt 哈希见 @pwd）
  注意：陳郁馨 / 黃瀚野 若飞书为简体，请改成与飞书一致的 username。
*/

SET NOCOUNT ON;

DECLARE @pwd NVARCHAR(120) = N'$2b$10$m5vRNzLecsONnSWPJwqrgO6OeEAShSo1nFoWpzisiX0iMXpngSRji';

IF COL_LENGTH('dbo.file_vault_user', 'must_change_password') IS NULL
BEGIN
    RAISERROR(N'请先跑 file_vault_migration_007_must_change_password.sql', 16, 1);
    RETURN;
END

;WITH seed(v) AS (
    SELECT v FROM (VALUES
        (N'丁思远'),
        (N'方雨点'),
        (N'顾嘉楠'),
        (N'何小丽'),
        (N'潘咏梅'),
        (N'秦瑞'),
        (N'宋金银'),
        (N'辛帆'),
        (N'易鑫'),
        (N'张媛媛'),
        (N'崔威'),
        (N'林晓菁'),
        (N'侯双'),
        (N'蔡佳怡'),
        (N'葛晶晶'),
        (N'梁明伟'),
        (N'吕文悦'),
        (N'唐莹'),
        (N'徐晨曦'),
        (N'徐敏'),
        (N'屈淑娴'),
        (N'张奇'),
        (N'李宗洋'),
        (N'陳郁馨'),
        (N'黃瀚野'),
        (N'李跃红'),
        (N'吕晓辰'),
        (N'汤欣怡'),
        (N'王紫慧'),
        (N'薛凤')
    ) AS t(v)
)
INSERT INTO dbo.file_vault_user (
    username, password, enabled, remark, userid,
    must_change_password, login_count, created_at, updated_at
)
SELECT
    s.v,
    @pwd,
    1,
    N'飞书预开·TOP7采购',
    NULL,
    0,
    0,
    SYSUTCDATETIME(),
    SYSUTCDATETIME()
FROM seed s
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.file_vault_user u WHERE u.username = s.v
);

PRINT CONCAT(N'[OK] 账号：本次新增 ', @@ROWCOUNT, N' 人（已存在则跳过）');

/* ---------- 2) 挂「采购」角色（采购角色组里的那个角色） ---------- */
DECLARE @proc_role_id BIGINT = NULL;

SELECT TOP 1 @proc_role_id = r.id
FROM dbo.portal_role r
WHERE r.role_name = N'采购'
ORDER BY r.id;

IF @proc_role_id IS NULL
BEGIN
    SELECT TOP 1 @proc_role_id = r.id
    FROM dbo.portal_role r
    INNER JOIN dbo.portal_role_group g ON g.id = r.group_id
    WHERE g.group_name = N'采购'
    ORDER BY
        CASE WHEN r.role_name LIKE N'%采购%' THEN 0 ELSE 1 END,
        r.id;
END

IF @proc_role_id IS NULL
BEGIN
    RAISERROR(N'未找到「采购」角色：请在权限矩阵建角色「采购」并归入「采购」角色组，或改本脚本中的 role_name / group_name。', 16, 1);
    RETURN;
END

;WITH seed(v) AS (
    SELECT v FROM (VALUES
        (N'丁思远'),
        (N'方雨点'),
        (N'顾嘉楠'),
        (N'何小丽'),
        (N'潘咏梅'),
        (N'秦瑞'),
        (N'宋金银'),
        (N'辛帆'),
        (N'易鑫'),
        (N'张媛媛'),
        (N'崔威'),
        (N'林晓菁'),
        (N'侯双'),
        (N'蔡佳怡'),
        (N'葛晶晶'),
        (N'梁明伟'),
        (N'吕文悦'),
        (N'唐莹'),
        (N'徐晨曦'),
        (N'徐敏'),
        (N'屈淑娴'),
        (N'张奇'),
        (N'李宗洋'),
        (N'陳郁馨'),
        (N'黃瀚野'),
        (N'李跃红'),
        (N'吕晓辰'),
        (N'汤欣怡'),
        (N'王紫慧'),
        (N'薛凤')
    ) AS t(v)
)
INSERT INTO dbo.portal_user_role (username, role_id, granted_by, created_at)
SELECT s.v, @proc_role_id, N'sql:seed_feishu_procurement', SYSUTCDATETIME()
FROM seed s
WHERE EXISTS (SELECT 1 FROM dbo.file_vault_user u WHERE u.username = s.v AND u.enabled = 1)
  AND NOT EXISTS (
      SELECT 1 FROM dbo.portal_user_role ur
      WHERE ur.username = s.v AND ur.role_id = @proc_role_id
  );

PRINT CONCAT(N'[OK] 角色绑定：本次新增 ', @@ROWCOUNT, N' 条（role_id=', @proc_role_id, N'）');

SELECT u.id, u.username, u.enabled, r.role_name, g.group_name AS role_group_name
FROM dbo.file_vault_user u
INNER JOIN dbo.portal_user_role ur ON ur.username = u.username
INNER JOIN dbo.portal_role r ON r.id = ur.role_id
LEFT JOIN dbo.portal_role_group g ON g.id = r.group_id
WHERE u.remark = N'飞书预开·TOP7采购'
   OR ur.role_id = @proc_role_id
ORDER BY u.username;

/*
  诊断（执行主脚本前可先跑）：
  SELECT g.id, g.group_name, r.id AS role_id, r.role_name
  FROM dbo.portal_role_group g
  LEFT JOIN dbo.portal_role r ON r.group_id = g.id
  WHERE g.group_name LIKE N'%采购%'
  ORDER BY g.id, r.id;
*/