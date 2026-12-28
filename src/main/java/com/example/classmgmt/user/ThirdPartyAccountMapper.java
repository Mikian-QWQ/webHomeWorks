package com.example.classmgmt.user;

import org.apache.ibatis.annotations.*;

@Mapper
public interface ThirdPartyAccountMapper {
    @Select("SELECT user_id FROM third_party_account WHERE provider='GITHUB' AND provider_user_id=#{id}")
    Long lookup(String id);

    @Insert("""
        INSERT INTO third_party_account(user_id,provider,provider_user_id,provider_login)
        VALUES (#{userId},'GITHUB',#{id},#{login})
        """)
    void insert(@Param("userId") long userId, @Param("id") String id, @Param("login") String login);

    @Select("SELECT provider_login FROM third_party_account WHERE user_id=#{userId} AND provider='GITHUB'")
    String githubLogin(long userId);

    @Delete("DELETE FROM third_party_account WHERE user_id=#{userId} AND provider='GITHUB'")
    int unlinkGithub(long userId);
}
