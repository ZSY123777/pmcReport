package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.LPlanBasicData;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * LPlan基础数据表Mapper
 */
@Mapper
public interface LPlanBasicDataMapper extends BaseMapper<LPlanBasicData> {

        /**
         * 根据年份查询数据
         * 
         * @param year 年份
         * @return 数据列表
         */
        @Select("SELECT * FROM lplan_basic_data WHERE year = #{year} ORDER BY id")
        List<LPlanBasicData> selectByYear(@Param("year") Integer year);

        /**
         * 根据项目、项目号和年份查询
         * 
         * @param project   项目
         * @param projectNo 项目号
         * @param year      年份
         * @return 数据
         */
        @Select("SELECT * FROM lplan_basic_data WHERE project = #{project} AND project_no = #{projectNo} AND year = #{year}")
        LPlanBasicData selectByProjectAndYear(@Param("project") String project,
                        @Param("projectNo") String projectNo,
                        @Param("year") Integer year);

        /**
         * 根据项目、项目号查询（不限制年份，用于查找其他年份的完整基础信息）
         * 返回最近的一条记录（按年份降序，id降序）
         * 
         * @param project   项目
         * @param projectNo 项目号
         * @return 数据
         */
        @Select("SELECT TOP 1 * FROM lplan_basic_data WHERE project = #{project} AND project_no = #{projectNo} ORDER BY year DESC, id DESC")
        LPlanBasicData selectByProjectAndNo(@Param("project") String project,
                        @Param("projectNo") String projectNo);

        /**
         * 只更新指定字段（归类项目、PM、MC、工厂、PIC），其他字段保持不变
         * 
         * @param id           记录ID
         * @param categoryItem 归类项目
         * @param pm           PM
         * @param mc           MC
         * @param factory      工厂
         * @param pic          PIC
         * @return 更新行数
         */
        @Update("<script>" +
                        "UPDATE lplan_basic_data SET " +
                        "<if test='categoryItem != null'>category_item = #{categoryItem},</if>" +
                        "<if test='pm != null'>pm = #{pm},</if>" +
                        "<if test='mc != null'>mc = #{mc},</if>" +
                        "<if test='factory != null'>factory = #{factory},</if>" +
                        "<if test='pic != null'>pic = #{pic},</if>" +
                        "updated_at = GETDATE() " +
                        "WHERE id = #{id}" +
                        "</script>")
        int updateProjectBasicFields(@Param("id") Long id,
                        @Param("categoryItem") String categoryItem,
                        @Param("pm") String pm,
                        @Param("mc") String mc,
                        @Param("factory") String factory,
                        @Param("pic") String pic);

        /**
         * 只更新指定字段（归类项目、PM、MC、工厂、PIC）和时间戳，其他字段保持不变
         * 
         * @param id           记录ID
         * @param categoryItem 归类项目
         * @param pm           PM
         * @param mc           MC
         * @param factory      工厂
         * @param pic          PIC
         * @param createdAt    创建时间（用于保持导入顺序）
         * @return 更新行数
         */
        @Update("<script>" +
                        "UPDATE lplan_basic_data SET " +
                        "<if test='categoryItem != null'>category_item = #{categoryItem},</if>" +
                        "<if test='pm != null'>pm = #{pm},</if>" +
                        "<if test='mc != null'>mc = #{mc},</if>" +
                        "<if test='factory != null'>factory = #{factory},</if>" +
                        "<if test='pic != null'>pic = #{pic},</if>" +
                        "created_at = #{createdAt}, " +
                        "updated_at = #{createdAt} " +
                        "WHERE id = #{id}" +
                        "</script>")
        int updateProjectBasicFieldsWithTime(@Param("id") Long id,
                        @Param("categoryItem") String categoryItem,
                        @Param("pm") String pm,
                        @Param("mc") String mc,
                        @Param("factory") String factory,
                        @Param("pic") String pic,
                        @Param("createdAt") java.time.LocalDateTime createdAt);
}
