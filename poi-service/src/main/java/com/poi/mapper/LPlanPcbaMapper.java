package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.poi.entity.LPlanPcba;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * LPlan PCBA项目表Mapper
 */
@Mapper
public interface LPlanPcbaMapper extends BaseMapper<LPlanPcba> {

    /**
     * 分页查询PCBA数据
     * 
     * @param page 分页对象
     * @return 分页结果
     */
    @Select("SELECT * FROM lplan_pcba ORDER BY created_at ASC, id ASC")
    IPage<LPlanPcba> selectPageList(Page<LPlanPcba> page);

    /**
     * 根据年份、项目、项目号和PCBA/EVB料号查询（复合主键，允许字段为空）
     * year 为 null 时不按年份过滤（兼容旧数据）
     */
    @Select("<script>" +
            "SELECT * FROM lplan_pcba WHERE 1=1 " +
            "<if test='year != null'>AND year = #{year}</if>" +
            "<choose>" +
            "<when test='project != null and project != \"\"'>AND ISNULL(project, '') = #{project}</when>" +
            "<otherwise>AND (ISNULL(project, '') = '')</otherwise>" +
            "</choose>" +
            "<choose>" +
            "<when test='projectNo != null and projectNo != \"\"'>AND ISNULL(project_no, '') = #{projectNo}</when>" +
            "<otherwise>AND (ISNULL(project_no, '') = '')</otherwise>" +
            "</choose>" +
            "<choose>" +
            "<when test='pcbaEvbPn != null and pcbaEvbPn != \"\"'>AND ISNULL(pcba_evb_pn, '') = #{pcbaEvbPn}</when>" +
            "<otherwise>AND (ISNULL(pcba_evb_pn, '') = '')</otherwise>" +
            "</choose>" +
            "</script>")
    LPlanPcba selectByCompositeKey(@Param("project") String project, @Param("projectNo") String projectNo, @Param("pcbaEvbPn") String pcbaEvbPn, @Param("year") Integer year);

    /**
     * 根据项目和项目号查询（兼容旧方法，返回列表）
     * 
     * @param project   项目
     * @param projectNo 项目号
     * @return PCBA数据列表（可能有多条，因为同一项目-项目号可能有不同的PCBA/EVB料号）
     */
    @Select("SELECT * FROM lplan_pcba WHERE project = #{project} AND project_no = #{projectNo}")
    List<LPlanPcba> selectByProjectAndNo(@Param("project") String project, @Param("projectNo") String projectNo);

    /**
     * 根据项目号查询（只根据项目号，用于删除）
     * 
     * @param projectNo 项目号
     * @return PCBA数据列表（可能有多条，因为不同项目可能有相同项目号）
     */
    @Select("SELECT * FROM lplan_pcba WHERE project_no = #{projectNo}")
    List<LPlanPcba> selectByProjectNo(@Param("projectNo") String projectNo);
    
    /**
     * 根据复合主键动态查询（用于删除，允许部分字段为空）
     * @param year 年份（可为空，空则不按年过滤）
     */
    @Select("<script>" +
            "SELECT * FROM lplan_pcba WHERE 1=1 " +
            "<if test='year != null'>AND year = #{year}</if>" +
            "<if test='project != null and project != \"\"'>AND project = #{project} </if>" +
            "<if test='projectNo != null and projectNo != \"\"'>AND project_no = #{projectNo} </if>" +
            "<if test='pcbaEvbPn != null and pcbaEvbPn != \"\"'>AND pcba_evb_pn = #{pcbaEvbPn} </if>" +
            "</script>")
    List<LPlanPcba> selectByCompositeKeyDynamic(@Param("project") String project, 
            @Param("projectNo") String projectNo, 
            @Param("pcbaEvbPn") String pcbaEvbPn,
            @Param("year") Integer year);
}
