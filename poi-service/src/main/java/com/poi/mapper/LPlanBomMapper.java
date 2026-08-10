package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.poi.entity.LPlanBom;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * LPlan BOM清单表Mapper
 */
@Mapper
public interface LPlanBomMapper extends BaseMapper<LPlanBom> {

    /**
     * 分页查询BOM数据
     * 
     * @param page 分页对象
     * @return 分页结果
     */
    @Select("SELECT * FROM lplan_bom ORDER BY created_at ASC, id ASC")
    IPage<LPlanBom> selectPageList(Page<LPlanBom> page);

    /**
     * 根据复合主键查询（唯一标识）
     * 复合主键包括：工厂、项目清单名称、使用机种、项目代码、parent PN、BOM料号、版本
     *
     * @param factory         工厂
     * @param projectListName 项目清单名称
     * @param model           使用机种
     * @param projectCode     项目代码
     * @param parentPn        parent PN
     * @param bomPn           BOM料号
     * @param version         版本
     * @return BOM数据
     */
    @Select("<script>SELECT * FROM lplan_bom WHERE 1=1 " +
            "<if test='year != null'>AND year = #{year}</if>" +
            " AND factory = #{factory} AND project_list_name = #{projectListName} AND model = #{model} " +
            " AND project_code = #{projectCode} AND parent_pn = #{parentPn} AND bom_pn = #{bomPn} AND version = #{version}</script>")
    LPlanBom selectByCompositeKey(@Param("factory") String factory,
            @Param("projectListName") String projectListName,
            @Param("model") String model,
            @Param("projectCode") String projectCode,
            @Param("parentPn") String parentPn,
            @Param("bomPn") String bomPn,
            @Param("version") String version,
            @Param("year") Integer year);

    /**
     * 根据复合主键动态查询（只使用有值的字段作为条件）
     * 用于删除操作，允许部分字段为空
     *
     * @param factory         工厂（可为空）
     * @param projectListName 项目清单名称（可为空）
     * @param model           使用机种（可为空）
     * @param projectCode     项目代码（可为空）
     * @param parentPn        parent PN（可为空）
     * @param bomPn           BOM料号（可为空）
     * @param version         版本（可为空）
     * @return BOM数据列表（可能有多条匹配）
     */
    @Select("<script>" +
            "SELECT * FROM lplan_bom WHERE 1=1 " +
            "<if test='year != null'>AND year = #{year}</if>" +
            "<if test='factory != null and factory != \"\"'>AND factory = #{factory} </if>" +
            "<if test='projectListName != null and projectListName != \"\"'>AND project_list_name = #{projectListName} </if>" +
            "<if test='model != null and model != \"\"'>AND model = #{model} </if>" +
            "<if test='projectCode != null and projectCode != \"\"'>AND project_code = #{projectCode} </if>" +
            "<if test='parentPn != null and parentPn != \"\"'>AND parent_pn = #{parentPn} </if>" +
            "<if test='bomPn != null and bomPn != \"\"'>AND bom_pn = #{bomPn} </if>" +
            "<if test='version != null and version != \"\"'>AND version = #{version} </if>" +
            "</script>")
    List<LPlanBom> selectByCompositeKeyDynamic(@Param("factory") String factory,
            @Param("projectListName") String projectListName,
            @Param("model") String model,
            @Param("projectCode") String projectCode,
            @Param("parentPn") String parentPn,
            @Param("bomPn") String bomPn,
            @Param("version") String version,
            @Param("year") Integer year);

    /**
     * 根据工厂、项目代码、制程端/PCBA料号和BOM料号查询（复杂唯一条件，用于删除）
     * 
     * @param factory        工厂
     * @param projectCode   项目代码
     * @param processPcbaPn 制程端/PCBA料号
     * @param bomPn         BOM料号
     * @return BOM数据
     */
    @Select("SELECT * FROM lplan_bom WHERE factory = #{factory} AND project_code = #{projectCode} AND process_pcba_pn = #{processPcbaPn} AND bom_pn = #{bomPn}")
    LPlanBom selectByUniqueKey(@Param("factory") String factory,
            @Param("projectCode") String projectCode,
            @Param("processPcbaPn") String processPcbaPn,
            @Param("bomPn") String bomPn);

    /**
     * 批量查询BOM数据（根据年份+复合主键列表）
     * @param year 年份（可选，null 则不过滤年份）
     */
    @Select("<script>" +
            "SELECT * FROM lplan_bom WHERE 1=1 " +
            "<if test='year != null'>AND year = #{year}</if>" +
            " AND (" +
            "<foreach collection='keys' item='key' separator=' OR '>" +
            "(factory = #{key.factory} AND project_list_name = #{key.projectListName} AND model = #{key.model} AND project_code = #{key.projectCode} " +
            "AND parent_pn = #{key.parentPn} AND bom_pn = #{key.bomPn} AND version = #{key.version})" +
            "</foreach>" +
            ")" +
            "</script>")
    List<LPlanBom> selectByCompositeKeys(@Param("keys") List<CompositeKey> keys, @Param("year") Integer year);

    /**
     * 批量插入BOM数据
     * 
     * @param bomList BOM数据列表
     * @return 插入的记录数
     */
    @Insert("<script>" +
            "INSERT INTO lplan_bom (year, factory, process, project_list_name, project_group, material_type, model, " +
            "project_code, process_pcba_pn, pcba_evb_version, top_pn, parent_pn, bom_pn, version, owner, " +
            "part_type, description, qty_bom, scrap_rate, supplier, remark, alternate_group, priority, " +
            "material_phase, main_alternate_group, created_at, updated_at, created_by, updated_by) VALUES " +
            "<foreach collection='bomList' item='bom' separator=','>" +
            "(#{bom.year}, #{bom.factory}, #{bom.process}, #{bom.projectListName}, #{bom.projectGroup}, #{bom.materialType}, " +
            "#{bom.model}, #{bom.projectCode}, #{bom.processPcbaPn}, #{bom.pcbaEvbVersion}, #{bom.topPn}, " +
            "#{bom.parentPn}, #{bom.bomPn}, #{bom.version}, #{bom.owner}, #{bom.partType}, #{bom.description}, " +
            "#{bom.qtyBom}, #{bom.scrapRate}, #{bom.supplier}, #{bom.remark}, #{bom.alternateGroup}, #{bom.priority}, " +
            "#{bom.materialPhase}, #{bom.mainAlternateGroup}, #{bom.createdAt}, #{bom.updatedAt}, #{bom.createdBy}, " +
            "#{bom.updatedBy})" +
            "</foreach>" +
            "</script>")
    int batchInsert(@Param("bomList") List<LPlanBom> bomList);

    /**
     * 批量更新BOM数据（根据ID）
     * SQL Server 使用 CASE WHEN 方式实现批量更新
     * 
     * @param bomList BOM数据列表
     * @return 更新的记录数
     */
    @Update("<script>" +
            "UPDATE lplan_bom SET " +
            "year = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.year} " +
            "</foreach>" +
            "END, " +
            "factory = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.factory} " +
            "</foreach>" +
            "END, " +
            "process = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.process} " +
            "</foreach>" +
            "END, " +
            "project_group = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.projectGroup} " +
            "</foreach>" +
            "END, " +
            "material_type = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.materialType} " +
            "</foreach>" +
            "END, " +
            "model = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.model} " +
            "</foreach>" +
            "END, " +
            "process_pcba_pn = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.processPcbaPn} " +
            "</foreach>" +
            "END, " +
            "pcba_evb_version = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.pcbaEvbVersion} " +
            "</foreach>" +
            "END, " +
            "top_pn = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.topPn} " +
            "</foreach>" +
            "END, " +
            "parent_pn = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.parentPn} " +
            "</foreach>" +
            "END, " +
            "version = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.version} " +
            "</foreach>" +
            "END, " +
            "owner = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.owner} " +
            "</foreach>" +
            "END, " +
            "part_type = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.partType} " +
            "</foreach>" +
            "END, " +
            "description = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.description} " +
            "</foreach>" +
            "END, " +
            "qty_bom = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.qtyBom} " +
            "</foreach>" +
            "END, " +
            "scrap_rate = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.scrapRate} " +
            "</foreach>" +
            "END, " +
            "supplier = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.supplier} " +
            "</foreach>" +
            "END, " +
            "remark = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.remark} " +
            "</foreach>" +
            "END, " +
            "alternate_group = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.alternateGroup} " +
            "</foreach>" +
            "END, " +
            "priority = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.priority} " +
            "</foreach>" +
            "END, " +
            "material_phase = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.materialPhase} " +
            "</foreach>" +
            "END, " +
            "main_alternate_group = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.mainAlternateGroup} " +
            "</foreach>" +
            "END, " +
            "created_at = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.createdAt} " +
            "</foreach>" +
            "END, " +
            "updated_at = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.updatedAt} " +
            "</foreach>" +
            "END, " +
            "updated_by = CASE id " +
            "<foreach collection='bomList' item='bom'>" +
            "WHEN #{bom.id} THEN #{bom.updatedBy} " +
            "</foreach>" +
            "END " +
            "WHERE id IN " +
            "<foreach collection='bomList' item='bom' open='(' separator=',' close=')'>" +
            "#{bom.id}" +
            "</foreach>" +
            "</script>")
    int batchUpdate(@Param("bomList") List<LPlanBom> bomList);

    /**
     * 清空BOM表（使用TRUNCATE TABLE）
     * 注意：TRUNCATE会删除所有数据，包括已删除标记的数据，且无法回滚
     * 
     * @return 影响的行数（通常为0，因为TRUNCATE不返回行数）
     */
    @org.apache.ibatis.annotations.Delete("TRUNCATE TABLE lplan_bom")
    int truncateBomTable();

    /**
     * 复合主键类，用于批量查询
     */
    class CompositeKey {
        private String factory;
        private String projectListName;
        private String model;
        private String projectCode;
        private String parentPn;
        private String bomPn;
        private String version;

        public CompositeKey(String factory, String projectListName, String model, String projectCode,
                           String parentPn, String bomPn, String version) {
            this.factory = factory;
            this.projectListName = projectListName;
            this.model = model;
            this.projectCode = projectCode;
            this.parentPn = parentPn;
            this.bomPn = bomPn;
            this.version = version;
        }

        // Getters
        public String getFactory() { return factory; }
        public String getProjectListName() { return projectListName; }
        public String getModel() { return model; }
        public String getProjectCode() { return projectCode; }
        public String getParentPn() { return parentPn; }
        public String getBomPn() { return bomPn; }
        public String getVersion() { return version; }
    }
}
