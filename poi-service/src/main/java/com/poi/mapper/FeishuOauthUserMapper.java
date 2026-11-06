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

    @Select("SELECT TOP 1 * FROM feishu_oauth_user WHERE vault_user_id = #{vaultUserId} ORDER BY id DESC")
    FeishuOauthUser selectByVaultUserId(@Param("vaultUserId") Long vaultUserId);
}
