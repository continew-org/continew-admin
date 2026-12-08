/*
 * Copyright (c) 2022-present Charles7c Authors. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package top.continew.admin.system.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.junit.jupiter.api.Test;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.starter.extension.datapermission.annotation.DataPermission;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;

/**
 * 数据权限 Mapper 拦截范围契约测试。
 *
 * <p>
 * 只把已接入 {@link DataPermission} 的方法视为受保护：用户 Mapper 的列表查询（含联表分页）与
 * 角色成员分页已标注；单 ID 删除虽已标注，但参数绑定阶段失败，运行不可用，不计入已覆盖。
 * selectById、selectCount、updateById、deleteByIds、身份读取与唯一字段冲突探测均未标注，
 * 不计入已覆盖范围。服务层删除使用 deleteByIds，因此批量删除的拦截缺口需由 Starter 补齐。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DataPermissionMapperScopeTest {

    @Test
    void listQueriesAndSingleDeleteAreAnnotated() throws Exception {
        assertThat(annotation(UserMapper.class.getMethod("selectList", Wrapper.class)))
            .isNotNull();
        assertThat(annotation(UserMapper.class.getMethod("selectList", IPage.class,
            Wrapper.class))).isNotNull();
        assertThat(annotation(UserMapper.class.getMethod("deleteById", Serializable.class)))
            .isNotNull();
        assertThat(annotation(UserMapper.class.getMethod("selectUserPage", IPage.class,
            QueryWrapper.class))).isNotNull();
        assertThat(annotation(UserMapper.class.getMethod("selectUserList",
            QueryWrapper.class))).isNotNull();
    }

    @Test
    void roleMemberPageIsScoped() throws Exception {
        assertThat(annotation(UserRoleMapper.class.getMethod("selectUserPage", IPage.class,
            QueryWrapper.class))).isNotNull();
        assertThat(annotation(UserRoleMapper.class.getMethod("selectScopedUserIdByRoleId",
            Long.class))).isNotNull();
        assertThat(annotation(UserMapper.class.getMethod("selectUniqueConflicts", List.class,
            List.class, List.class))).as("唯一字段冲突探测必须按全租户查询").isNull();
    }

    @Test
    void remainingCrudMethodsAreNotCovered() throws Exception {
        assertThat(annotation(UserMapper.class.getMethod("selectById", Serializable.class)))
            .isNull();
        assertThat(annotation(UserMapper.class.getMethod("selectCount", Wrapper.class))).isNull();
        assertThat(annotation(UserMapper.class.getMethod("deleteByIds", Collection.class)))
            .isNull();
        assertThat(annotation(UserMapper.class.getMethod("selectByUsername", String.class)))
            .isNull();
        assertThat(UserMapper.class.getMethods())
            .filteredOn(method -> method.getName().equals("updateById"))
            .allSatisfy(method -> assertThat(annotation(method)).isNull());
    }

    private static DataPermission annotation(Method method) {
        return method.getAnnotation(DataPermission.class);
    }
}
