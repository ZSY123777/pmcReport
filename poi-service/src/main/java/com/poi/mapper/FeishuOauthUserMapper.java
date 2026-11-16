package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FeishuOauthUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FeishuOauthUserMapper extends BaseMapper<FeishuOauthUser> {

    @Select("SELECT TOP 1 * FROM feishu_oauth_user WHERE open_id = #{openId}")
    FeishuOauthUser selectByOpenId(@Param("openId") String openId);

    @Select("SELECT TOP 1 * FROM feishu_oauth_user WHERE union_id = #{unionId}")
    FeishuOauthUser selectByUnionId(@Param("unionId") String unionId);

    /** 飞书企业内 user_id，正式环境即工号（如 E259C4） */
    @Select("SELECT TOP 1 * FROM feishu_oauth_user WHERE user_id = #{userId} ORDER BY id ASC")
    FeishuOauthUser selectByUserId(@Param("userId") String userId);

    @Select("SELECT TOP 1 * FROM feishu_oauth_user WHERE vault_user_id = #{vaultUserId} ORDER BY id DESC")
    FeishuOauthUser selectByVaultUserId(@Param("vaultUserId") Long vaultUserId);
}
