package com.poi.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ModelProdSalesPageManager;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ModelProdSalesPageManagerMapper extends BaseMapper<ModelProdSalesPageManager> {

    @InterceptorIgnore(blockAttack = "true")
    @Select("SELECT username, granted_by AS grantedBy, created_at AS createdAt "
            + "FROM model_prod_sales_page_manager ORDER BY username ASC")
    List<ModelProdSalesPageManager> selectAllOrdered();

    @Select("SELECT COUNT(1) FROM model_prod_sales_page_manager "
            + "WHERE LOWER(LTRIM(RTRIM(username))) = LOWER(LTRIM(RTRIM(#{username})))")
    int countByUsername(@Param("username") String username);

    @InterceptorIgnore(blockAttack = "true")
    @Delete("DELETE FROM model_prod_sales_page_manager")
    int deleteAll();
}
