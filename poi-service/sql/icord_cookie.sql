IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'icord_cookie')
BEGIN
    CREATE TABLE dbo.icord_cookie (
        id                 BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        cookie_key         NVARCHAR(64)   NOT NULL,
        cookies            NVARCHAR(MAX)  NOT NULL,
        alive              BIT            NOT NULL CONSTRAINT DF_icord_cookie_alive DEFAULT 1,
        source             NVARCHAR(64)   NULL,
        last_verified_at   DATETIME2      NULL,
        last_fetched_at    DATETIME2      NOT NULL CONSTRAINT DF_icord_cookie_fetched DEFAULT SYSDATETIME(),
        created_at         DATETIME2      NOT NULL CONSTRAINT DF_icord_cookie_created DEFAULT SYSDATETIME(),
        updated_at         DATETIME2      NOT NULL CONSTRAINT DF_icord_cookie_updated DEFAULT SYSDATETIME(),
        CONSTRAINT UK_icord_cookie_key UNIQUE (cookie_key)
    );
END
GO
