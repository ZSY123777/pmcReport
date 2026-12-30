package com.pva.mrp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * MRP 库存查询三张上传表：临时料号库存 / 临时料号PO / PIC OPO。
 */
@Component
public class MrpInvSchema {

    private final JdbcTemplate jdbc;

    public MrpInvSchema(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void ensureTables() {
        ensureTempStock();
        ensureTempPo();
        ensurePicOpo();
    }

    private void ensureTempStock() {
        jdbc.execute(
                "IF OBJECT_ID(N'dbo.mrp_temp_part_stock', N'U') IS NULL "
                        + "CREATE TABLE dbo.mrp_temp_part_stock ("
                        + "id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
                        + "plant NVARCHAR(40) NULL, "
                        + "lot_code NVARCHAR(80) NULL, "
                        + "parent_lot_code NVARCHAR(80) NULL, "
                        + "root_lot_code NVARCHAR(80) NULL, "
                        + "part_no NVARCHAR(80) NULL, "
                        + "rev NVARCHAR(40) NULL, "
                        + "summary NVARCHAR(500) NULL, "
                        + "qty DECIMAL(18,4) NULL, "
                        + "stock_name NVARCHAR(80) NULL, "
                        + "stock_area_name NVARCHAR(80) NULL, "
                        + "stock_location_name NVARCHAR(80) NULL, "
                        + "user_name NVARCHAR(80) NULL, "
                        + "job_num NVARCHAR(80) NULL, "
                        + "supplier_sn NVARCHAR(80) NULL, "
                        + "supplier_name NVARCHAR(200) NULL, "
                        + "order_no NVARCHAR(80) NULL, "
                        + "stock_op_type_name NVARCHAR(80) NULL, "
                        + "stock_form_name NVARCHAR(80) NULL, "
                        + "stock_form_doc_date NVARCHAR(40) NULL, "
                        + "oa_form_no NVARCHAR(80) NULL, "
                        + "wms_doc_no NVARCHAR(80) NULL, "
                        + "po_no NVARCHAR(80) NULL, "
                        + "po_line_no NVARCHAR(40) NULL, "
                        + "creat_time NVARCHAR(40) NULL, "
                        + "upload_user NVARCHAR(80) NULL, "
                        + "upload_time DATETIME NOT NULL CONSTRAINT DF_mrp_temp_part_stock_ut DEFAULT (GETDATE()), "
                        + "source_file NVARCHAR(260) NULL)");
        jdbc.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_temp_part_stock_part' "
                        + "AND object_id = OBJECT_ID(N'dbo.mrp_temp_part_stock')) "
                        + "CREATE NONCLUSTERED INDEX IX_mrp_temp_part_stock_part "
                        + "ON dbo.mrp_temp_part_stock(part_no)");
    }

    private void ensureTempPo() {
        jdbc.execute(
                "IF OBJECT_ID(N'dbo.mrp_temp_part_po', N'U') IS NULL "
                        + "CREATE TABLE dbo.mrp_temp_part_po ("
                        + "id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
                        + "project_no NVARCHAR(40) NULL, "
                        + "company_code NVARCHAR(20) NULL, "
                        + "po_year NVARCHAR(10) NULL, "
                        + "po_month NVARCHAR(10) NULL, "
                        + "po_create_date NVARCHAR(40) NULL, "
                        + "approve_status NVARCHAR(40) NULL, "
                        + "po_line NVARCHAR(20) NULL, "
                        + "po_no NVARCHAR(40) NULL, "
                        + "material_no NVARCHAR(80) NULL, "
                        + "version_no NVARCHAR(40) NULL, "
                        + "material_desc NVARCHAR(500) NULL, "
                        + "vendor_code NVARCHAR(40) NULL, "
                        + "vendor_name NVARCHAR(200) NULL, "
                        + "delivery_date NVARCHAR(40) NULL, "
                        + "po_qty DECIMAL(18,4) NULL, "
                        + "usd_amt DECIMAL(18,4) NULL, "
                        + "local_amt DECIMAL(18,4) NULL, "
                        + "delivered_qty DECIMAL(18,4) NULL, "
                        + "open_qty DECIMAL(18,4) NULL, "
                        + "net_price DECIMAL(18,6) NULL, "
                        + "currency NVARCHAR(20) NULL, "
                        + "exchange_rate DECIMAL(18,6) NULL, "
                        + "creator_name NVARCHAR(80) NULL, "
                        + "pr_applicant NVARCHAR(80) NULL, "
                        + "pr_doc_date NVARCHAR(40) NULL, "
                        + "pr_line NVARCHAR(20) NULL, "
                        + "pr_no NVARCHAR(40) NULL, "
                        + "pr_creator NVARCHAR(80) NULL, "
                        + "category NVARCHAR(80) NULL, "
                        + "cat_l1 NVARCHAR(80) NULL, "
                        + "cat_l2 NVARCHAR(80) NULL, "
                        + "cat_l3 NVARCHAR(80) NULL, "
                        + "tax_code NVARCHAR(20) NULL, "
                        + "cost_center NVARCHAR(40) NULL, "
                        + "gl_account NVARCHAR(40) NULL, "
                        + "upload_user NVARCHAR(80) NULL, "
                        + "upload_time DATETIME NOT NULL CONSTRAINT DF_mrp_temp_part_po_ut DEFAULT (GETDATE()), "
                        + "source_file NVARCHAR(260) NULL)");
        jdbc.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_temp_part_po_mat' "
                        + "AND object_id = OBJECT_ID(N'dbo.mrp_temp_part_po')) "
                        + "CREATE NONCLUSTERED INDEX IX_mrp_temp_part_po_mat "
                        + "ON dbo.mrp_temp_part_po(material_no)");
    }

    private void ensurePicOpo() {
        jdbc.execute(
                "IF OBJECT_ID(N'dbo.mrp_pic_opo', N'U') IS NULL "
                        + "CREATE TABLE dbo.mrp_pic_opo ("
                        + "id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
                        + "doc_date NVARCHAR(40) NULL, "
                        + "item_no NVARCHAR(20) NULL, "
                        + "po_no NVARCHAR(40) NULL, "
                        + "plant NVARCHAR(20) NULL, "
                        + "material_no NVARCHAR(80) NULL, "
                        + "short_text NVARCHAR(500) NULL, "
                        + "vendor_plant NVARCHAR(80) NULL, "
                        + "vendor_name NVARCHAR(200) NULL, "
                        + "po_qty DECIMAL(18,4) NULL, "
                        + "order_unit NVARCHAR(20) NULL, "
                        + "currency NVARCHAR(20) NULL, "
                        + "net_price DECIMAL(18,6) NULL, "
                        + "price_unit DECIMAL(18,4) NULL, "
                        + "storage_location NVARCHAR(40) NULL, "
                        + "open_qty DECIMAL(18,4) NULL, "
                        + "open_value DECIMAL(18,4) NULL, "
                        + "tax_code NVARCHAR(20) NULL, "
                        + "delete_flag NVARCHAR(10) NULL, "
                        + "purchase_group NVARCHAR(20) NULL, "
                        + "purchase_org NVARCHAR(20) NULL, "
                        + "line_side NVARCHAR(40) NULL, "
                        + "aux_key NVARCHAR(80) NULL, "
                        + "upload_user NVARCHAR(80) NULL, "
                        + "upload_time DATETIME NOT NULL CONSTRAINT DF_mrp_pic_opo_ut DEFAULT (GETDATE()), "
                        + "source_file NVARCHAR(260) NULL)");
        jdbc.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_pic_opo_mat' "
                        + "AND object_id = OBJECT_ID(N'dbo.mrp_pic_opo')) "
                        + "CREATE NONCLUSTERED INDEX IX_mrp_pic_opo_mat "
                        + "ON dbo.mrp_pic_opo(material_no)");
    }
}
