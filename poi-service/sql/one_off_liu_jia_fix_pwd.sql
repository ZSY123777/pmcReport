SET QUOTED_IDENTIFIER ON;
SET ANSI_NULLS ON;

UPDATE dbo.file_vault_user
SET password = N'$2b$10$m5vRNzLecsONnSWPJwqrgO6OeEAShSo1nFoWpzisiX0iMXpngSRji',
    updated_at = SYSUTCDATETIME()
WHERE id = 10077;

SELECT id, username, LEN(password) AS pwd_len, userid
FROM dbo.file_vault_user
WHERE id = 10077;