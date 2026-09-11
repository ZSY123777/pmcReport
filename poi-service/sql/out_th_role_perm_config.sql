/* ============================================================
-- OutTH 角色权限矩阵配置（单行权威）
-- 可单独执行；亦已并入 out_th_prod_release.sql 末尾 PATCH
============================================================ */
IF OBJECT_ID(N'dbo.out_th_role_perm_config', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.out_th_role_perm_config (
        id INT NOT NULL CONSTRAINT PK_out_th_role_perm_config PRIMARY KEY,
        matrix_json NVARCHAR(MAX) NOT NULL,
        updated_by NVARCHAR(80) NULL,
        updated_at DATETIME2 NULL CONSTRAINT DF_out_th_role_perm_config_updated_at DEFAULT GETDATE()
    );
END
GO

-- 种子：与代码内默认矩阵一致（id=1）；已有行不覆盖
IF OBJECT_ID(N'dbo.out_th_role_perm_config', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM dbo.out_th_role_perm_config WHERE id = 1)
BEGIN
    INSERT INTO dbo.out_th_role_perm_config (id, matrix_json, updated_by, updated_at)
    VALUES (
        1,
        N'{
  "pmc": {
    "createMaterial": true,
    "createFormFromMaterials": true,
    "formEdit": true,
    "editUrgency": true,
    "delete": true,
    "changeStatus": false,
    "splitMerge": false,
    "extendedEntry": false,
    "accessTodo": false,
    "viewBlocked": true,
    "editBlocked": true,
    "viewCustoms": true,
    "editCustoms": false,
    "viewWarehouse": true,
    "editWarehouse": true,
    "accessFiles": false,
    "export": true
  },
  "material_admin": {
    "createMaterial": false,
    "createFormFromMaterials": true,
    "formEdit": true,
    "editUrgency": false,
    "delete": false,
    "changeStatus": true,
    "splitMerge": true,
    "extendedEntry": true,
    "accessTodo": true,
    "viewBlocked": true,
    "editBlocked": true,
    "viewCustoms": true,
    "editCustoms": true,
    "viewWarehouse": true,
    "editWarehouse": true,
    "accessFiles": true,
    "export": true
  },
  "viewer": {
    "createMaterial": false,
    "createFormFromMaterials": false,
    "formEdit": false,
    "editUrgency": false,
    "delete": false,
    "changeStatus": false,
    "splitMerge": false,
    "extendedEntry": false,
    "accessTodo": false,
    "viewBlocked": false,
    "editBlocked": false,
    "viewCustoms": false,
    "editCustoms": false,
    "viewWarehouse": false,
    "editWarehouse": false,
    "accessFiles": false,
    "export": false
  }
}',
        N'system',
        GETDATE()
    );
END
GO
