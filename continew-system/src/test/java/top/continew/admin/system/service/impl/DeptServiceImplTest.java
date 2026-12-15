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

package top.continew.admin.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.req.DeptReq;
import top.continew.admin.system.model.resp.DeptResp;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.UserService;
import top.continew.starter.core.exception.BusinessException;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.sql.Connection;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;

/**
 * 部门业务实现单元测试。
 *
 * <p>覆盖目标组织范围校验（SELF/DEPT/DEPT_AND_CHILD/CUSTOM/ALL、租户管理员资源豁免与
 * 非豁免失败关闭、资源不可用失败关闭、禁用目标拒绝）、对象范围与目标域分离后的同源锁定复核、
 * 新增与更新的名称查重、新增时祖先链拼接、更新时祖级列表只由服务端拼接、系统内置部门禁用与变更上级保护、禁用联动下级与
 * 启用联动上级校验、自环与祖先环拒绝、移动时下级祖级链重写与损坏层级整笔拒绝、禁用后提交再
 * 踢出在线用户，以及删除守卫（范围校验/系统内置/下级存在/用户关联）与角色部门关联的级联清理。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@ExtendWith(MockitoExtension.class)
class DeptServiceImplTest {

    @Mock
    private DeptMapper deptMapper;
    @Mock
    private RoleDeptService roleDeptService;
    @Mock
    private DataSource dataSource;
    @Mock
    private DataResourceService dataResourceService;
    @Mock
    private UserService userService;
    @Mock
    private OnlineUserService onlineUserService;

    @Spy
    @InjectMocks
    private DeptServiceImpl deptService;

    private MockedStatic<SpringUtil> springUtilMock;
    private MockedStatic<UserContextHolder> userContextHolderMock;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            DeptDO.class.getName()), DeptDO.class);
        ReflectionTestUtils.setField(deptService, "baseMapper", deptMapper);
        // CheckUtils 的静态块经 SpringUtil 取 Bean 校验器，以本地 Validator 供给
        springUtilMock = mockStatic(SpringUtil.class);
        springUtilMock.when(() -> SpringUtil.getBean(Validator.class))
            .thenReturn(Validation.buildDefaultValidatorFactory().getValidator());
        lenient().when(dataResourceService.getByKey(anyString())).thenReturn(resource(false));
    }

    @AfterEach
    void tearDown() {
        springUtilMock.close();
        if (userContextHolderMock != null) {
            userContextHolderMock.close();
        }
    }

    @Test
    void shouldRejectManageableDeptMissing() {
        List<Long> deptIds = List.of(2L);

        BusinessException exception = assertThrows(BusinessException.class,
            () -> deptService.checkManageableDepts(deptIds, DataResourceConstants.USER));
        assertEquals("所选部门不存在、已删除或不属于当前租户", exception.getMessage());
    }

    @Test
    void shouldAllowDeptInDeptScope() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        this.stubUserContext(DataScopeEnum.DEPT, 2L, "qa_scope");

        deptService.checkManageableDepts(List.of(2L), DataResourceConstants.USER);
    }

    @Test
    void shouldAllowDeptInSelfScope() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        this.stubUserContext(DataScopeEnum.SELF, 2L, "qa_scope");

        deptService.checkManageableDepts(List.of(2L), DataResourceConstants.USER);
    }

    @Test
    void shouldRejectDeptOutsideDeptScope() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        this.stubUserContext(DataScopeEnum.DEPT, 1L, "qa_scope");
        List<Long> deptIds = List.of(2L);

        BusinessException exception = assertThrows(BusinessException.class,
            () -> deptService.checkManageableDepts(deptIds, DataResourceConstants.USER));
        assertEquals("所选部门超出当前用户可管理的组织范围", exception.getMessage());
    }

    @Test
    void shouldAllowDescendantInDeptAndChildScope() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        this.stubUserContext(DataScopeEnum.DEPT_AND_CHILD, 1L, "qa_scope");

        deptService.checkManageableDepts(List.of(2L), DataResourceConstants.USER);
    }

    @Test
    void shouldRejectSiblingInDeptAndChildScope() {
        this.stubLockedDepts(dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L));
        this.stubUserContext(DataScopeEnum.DEPT_AND_CHILD, 1L, "qa_scope");

        this.expectManageableRejected(3L, DataResourceConstants.USER);
    }

    @Test
    void shouldAllowDeptInCustomScope() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        when(roleDeptService.listDeptIdByRoleIdsForUpdate(Set.of(9L), Set.of(2L)))
            .thenReturn(List.of(2L));
        this.stubUserContext(DataScopeEnum.CUSTOM, 1L, "qa_scope");

        deptService.checkManageableDepts(List.of(2L), DataResourceConstants.USER);

        verify(roleDeptService).listDeptIdByRoleIdsForUpdate(Set.of(9L), Set.of(2L));
    }

    @Test
    void shouldRejectDeptOutsideCustomScope() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        when(roleDeptService.listDeptIdByRoleIdsForUpdate(Set.of(9L), Set.of(2L)))
            .thenReturn(List.of());
        this.stubUserContext(DataScopeEnum.CUSTOM, 1L, "qa_scope");

        this.expectManageableRejected(2L, DataResourceConstants.USER);
    }

    @Test
    void shouldUnionCustomAndDeptScopes() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        when(roleDeptService.listDeptIdByRoleIdsForUpdate(Set.of(9L), Set.of(2L)))
            .thenReturn(List.of(2L));
        this.stubUserContext(1L, new RoleContext(9L, "custom", DataScopeEnum.CUSTOM),
            new RoleContext(10L, "dept", DataScopeEnum.DEPT));

        deptService.checkManageableDepts(List.of(2L), DataResourceConstants.USER);
    }

    @Test
    void shouldAllowSuperAdminToManageAnyDept() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        this.stubUserContext(DataScopeEnum.DEPT, 1L, "super_admin");

        deptService.checkManageableDepts(List.of(2L), DataResourceConstants.USER);

        verify(roleDeptService, never()).listDeptIdByRoleIdsForUpdate(any(), any());
    }

    @Test
    void shouldAllowAllScopeToManageAnyDept() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        this.stubUserContext(DataScopeEnum.ALL, 1L, "qa_scope");

        deptService.checkManageableDepts(List.of(2L), DataResourceConstants.USER);

        verify(roleDeptService, never()).listDeptIdByRoleIdsForUpdate(any(), any());
    }

    @Test
    void shouldAllowTenantAdminWhenResourceExempt() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        when(dataResourceService.getByKey(DataResourceConstants.USER)).thenReturn(resource(true));
        this.stubUserContext(DataScopeEnum.SELF, 1L, "admin");

        deptService.checkManageableDepts(List.of(2L), DataResourceConstants.USER);

        verify(roleDeptService, never()).listDeptIdByRoleIdsForUpdate(any(), any());
    }

    @Test
    void shouldRejectTenantAdminOutsideScopeWhenNotExempt() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        when(dataResourceService.getByKey(DataResourceConstants.USER)).thenReturn(resource(false));
        this.stubUserContext(DataScopeEnum.SELF, 1L, "admin");

        this.expectManageableRejected(2L, DataResourceConstants.USER);
    }

    @Test
    void shouldRejectTenantAdminAllScopeWithoutRules() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        when(dataResourceService.getByKey(DataResourceConstants.USER)).thenReturn(resource(false));
        this.stubUserContext(DataScopeEnum.ALL, 1L, "admin");

        BusinessException exception = this.expectManageableRejected(2L,
            DataResourceConstants.USER);
        assertEquals("所选部门超出当前用户可管理的组织范围", exception.getMessage());
    }

    @Test
    void shouldRejectDeptResourceAllScopeWithoutDeptId() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        this.stubUserContext(DataScopeEnum.ALL, null, "qa_scope");

        BusinessException exception = this.expectManageableRejected(2L,
            DataResourceConstants.DEPT);
        assertEquals("用户上下文缺失或损坏", exception.getMessage());
    }

    @Test
    void shouldRejectDisabledTargetDept() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.DISABLE, 1L));
        this.stubUserContext(DataScopeEnum.ALL, 1L, "qa_scope");

        BusinessException exception = this.expectManageableRejected(2L,
            DataResourceConstants.USER);
        assertEquals("目标部门已禁用，请选择启用状态的部门", exception.getMessage());
    }

    @Test
    void shouldRejectTargetWhenResourceUnavailable() {
        this.stubLockedDepts(dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L));
        when(dataResourceService.getByKey(DataResourceConstants.USER)).thenReturn(null);
        this.stubUserContext(DataScopeEnum.DEPT, 2L, "qa_scope");

        BusinessException exception = this.expectManageableRejected(2L,
            DataResourceConstants.USER);
        assertEquals("数据资源不存在或已停用：system.user", exception.getMessage());
    }

    @Test
    void shouldBuildManageableTreeWithNavigationAncestors() {
        when(deptMapper.selectByIdsInternal(Set.of(2L))).thenReturn(List.of(dept(2L, "研发部", false,
            DisEnableStatusEnum.ENABLE, 1L)));
        when(deptMapper.selectByIdsInternal(Set.of(1L))).thenReturn(List.of(dept(1L, "研发中心", false,
            DisEnableStatusEnum.ENABLE, 0L)));
        this.stubUserContext(DataScopeEnum.DEPT, 2L, "qa_scope");

        List<DeptResp> tree = deptService.listManageableDeptTree(DataResourceConstants.USER);

        assertEquals(1, tree.size());
        DeptResp root = tree.get(0);
        assertEquals(1L, root.getId());
        assertTrue(root.getNavigationOnly());
        assertEquals(1, root.getChildren().size());
        DeptResp leaf = root.getChildren().get(0);
        assertEquals(2L, leaf.getId());
        assertNotEquals(Boolean.TRUE, leaf.getNavigationOnly());
    }

    @Test
    void shouldBuildFullTreeForExemptTenantAdmin() {
        when(deptMapper.selectAllInternal()).thenReturn(List.of(dept(1L, "研发中心", false,
            DisEnableStatusEnum.ENABLE, 0L),
            dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L)));
        when(dataResourceService.getByKey(DataResourceConstants.USER)).thenReturn(resource(true));
        this.stubUserContext(DataScopeEnum.SELF, 2L, "admin");

        List<DeptResp> tree = deptService.listManageableDeptTree(DataResourceConstants.USER);

        assertEquals(1, tree.size());
        assertNotEquals(Boolean.TRUE, tree.get(0).getNavigationOnly());
        assertEquals(1, tree.get(0).getChildren().size());
    }

    @Test
    void shouldRejectAllScopeTreeWithoutDeptId() {
        this.stubUserContext(DataScopeEnum.ALL, null, "qa_scope");

        BusinessException exception = assertThrows(BusinessException.class,
            () -> deptService.listManageableDeptTree(DataResourceConstants.DEPT));
        assertEquals("用户上下文缺失或损坏", exception.getMessage());
    }

    @Test
    void shouldRejectTreeWhenResourceUnavailable() {
        when(dataResourceService.getByKey(DataResourceConstants.DEPT)).thenReturn(null);
        this.stubUserContext(DataScopeEnum.DEPT, 2L, "qa_scope");

        BusinessException exception = assertThrows(BusinessException.class,
            () -> deptService.listManageableDeptTree(DataResourceConstants.DEPT));
        assertEquals("数据资源不存在或已停用：system.dept", exception.getMessage());
    }

    @Test
    void shouldBuildFullTenantTreeForRoleConfiguration() {
        when(deptMapper.selectAllInternal()).thenReturn(List.of(dept(1L, "研发中心", false,
            DisEnableStatusEnum.ENABLE, 0L),
            dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L)));

        List<DeptResp> tree = deptService.listTenantDeptTree();

        assertEquals(1, tree.size());
        assertEquals(1L, tree.get(0).getId());
        assertNotEquals(Boolean.TRUE, tree.get(0).getNavigationOnly());
    }

    @Test
    void shouldAppendAncestorsFromParentOnCreate() {
        doNothing().when(deptService).checkManageableDepts(anyCollection(), anyString());
        DeptDO parent = new DeptDO();
        parent.setId(5L);
        parent.setParentId(0L);
        parent.setAncestors("0");
        when(deptMapper.selectByIdForUpdate(5L)).thenReturn(parent);
        DeptReq req = new DeptReq();
        req.setName("研发部");
        req.setParentId(5L);

        deptService.beforeCreate(req);

        verify(deptService).checkManageableDepts(List.of(5L), DataResourceConstants.DEPT);
        assertEquals("0,5", req.getAncestors());
    }

    @Test
    void shouldRejectMissingParentOnCreate() {
        doNothing().when(deptService).checkManageableDepts(anyCollection(), anyString());
        DeptReq req = new DeptReq();
        req.setName("研发部");
        req.setParentId(5L);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeCreate(req));
        assertEquals("上级部门不存在", exception.getMessage());
    }

    @Test
    void shouldRejectCreateWhenParentAncestorsCorrupted() {
        doNothing().when(deptService).checkManageableDepts(anyCollection(), anyString());
        DeptDO parent = new DeptDO();
        parent.setId(5L);
        parent.setParentId(1L);
        parent.setAncestors("broken");
        when(deptMapper.selectByIdForUpdate(5L)).thenReturn(parent);
        DeptReq req = new DeptReq();
        req.setName("研发部");
        req.setParentId(5L);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeCreate(req));
        assertEquals("部门层级数据已损坏，操作已拒绝", exception.getMessage());
    }

    @Test
    void shouldRejectDuplicateNameOnCreate() {
        doNothing().when(deptService).checkManageableDepts(anyCollection(), anyString());
        DeptDO parent = new DeptDO();
        parent.setId(0L);
        parent.setParentId(-1L);
        parent.setAncestors("-1");
        when(deptMapper.selectByIdForUpdate(0L)).thenReturn(parent);
        when(deptMapper.countByName("研发部", 0L, null)).thenReturn(1);
        DeptReq req = new DeptReq();
        req.setName("研发部");
        req.setParentId(0L);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeCreate(req));
        assertEquals("名称为 [研发部] 的部门已存在", exception.getMessage());
    }

    @Test
    void shouldRejectDisableSystemDept() {
        DeptDO oldDept = dept(1L, "研发中心", true, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(oldDept);
        this.stubUserContext(DataScopeEnum.DEPT, 1L, "qa_scope");
        DeptReq req = deptReq("研发中心", 0L, DisEnableStatusEnum.DISABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 1L));
        assertEquals("[研发中心] 是系统内置部门，不允许禁用", exception.getMessage());
    }

    @Test
    void shouldRejectParentChangeForSystemDept() {
        DeptDO oldDept = dept(1L, "研发中心", true, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(oldDept);
        this.stubUserContext(DataScopeEnum.DEPT, 1L, "qa_scope");
        DeptReq req = deptReq("研发中心", 2L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 1L));
        assertEquals("[研发中心] 是系统内置部门，不允许变更上级部门", exception.getMessage());
    }

    @Test
    void shouldRejectSelfMove() {
        DeptReq req = deptReq("研发中心", 1L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 1L));
        assertEquals("部门不能移动到自身或其下级部门", exception.getMessage());
    }

    @Test
    void shouldRejectMoveIntoDescendant() {
        DeptDO oldDept = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        DeptDO newParent = dept(3L, "研发一部", false, DisEnableStatusEnum.ENABLE, 1L);
        newParent.setAncestors("0,1");
        when(deptMapper.selectByIdsForUpdate(anyCollection()))
            .thenReturn(List.of(oldDept, newParent));
        this.stubUserContext(DataScopeEnum.DEPT, 1L, "qa_scope");
        DeptReq req = deptReq("研发中心", 3L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 1L));
        assertEquals("部门不能移动到自身或其下级部门", exception.getMessage());
    }

    @Test
    void shouldRejectMoveOutsideManageableScope() {
        DeptDO oldDept = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        DeptDO newParent = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        when(deptMapper.selectByIdsForUpdate(anyCollection()))
            .thenReturn(List.of(oldDept, newParent));
        this.stubUserContext(DataScopeEnum.DEPT, 1L, "qa_scope");
        DeptReq req = deptReq("研发中心", 3L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 1L));
        assertEquals("所选部门超出当前用户可管理的组织范围", exception.getMessage());
    }

    @Test
    void shouldRejectUpdateWhenDeptMissing() {
        this.stubLockedDepts();
        DeptReq req = deptReq("研发部", 2L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 9L));
        assertEquals("所选部门不存在、已删除或不属于当前租户", exception.getMessage());
    }

    @Test
    void shouldRejectNullParentOnUpdate() {
        DeptDO oldDept = dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L);
        oldDept.setAncestors("0,1");
        this.stubLockedDepts(oldDept);
        DeptReq req = deptReq("研发部", null, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 2L));
        assertEquals("上级部门不存在", exception.getMessage());
    }

    @Test
    void shouldLockMoveRowsInAscendingOrder() {
        DeptDO oldDept = dept(9L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L);
        oldDept.setAncestors("0,1");
        DeptDO newParent = dept(2L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        newParent.setAncestors("0");
        when(deptMapper.selectByIdsForUpdate(anyCollection()))
            .thenReturn(List.of(newParent, oldDept));
        this.stubScopedDepts(oldDept);
        this.stubUserContext(DataScopeEnum.ALL, 9L, "qa_scope");
        stubDatabaseTypeFallback();
        DeptReq req = deptReq("研发部", 2L, DisEnableStatusEnum.ENABLE);

        deptService.beforeUpdate(req, 9L);

        ArgumentCaptor<Collection<Long>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(deptMapper).selectByIdsForUpdate(captor.capture());
        assertEquals(List.of(2L, 9L), List.copyOf(captor.getValue()));
    }

    @Test
    void shouldRewriteDescendantAncestorsOnMove() {
        DeptDO oldDept = dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L);
        oldDept.setAncestors("0,1");
        DeptDO newParent = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        newParent.setAncestors("0");
        when(deptMapper.selectByIdsForUpdate(anyCollection()))
            .thenReturn(List.of(oldDept, newParent));
        this.stubUserContext(DataScopeEnum.ALL, 2L, "qa_scope");
        stubDatabaseTypeFallback();
        DeptDO child = dept(4L, "研发一部", false, DisEnableStatusEnum.ENABLE, 2L);
        child.setAncestors("0,1,2");
        when(deptMapper.selectDescendantsMysqlForUpdate(2L)).thenReturn(List.of(child));
        this.stubScopedDepts(oldDept, child);
        DeptReq req = deptReq("研发部", 3L, DisEnableStatusEnum.ENABLE);

        deptService.beforeUpdate(req, 2L);

        assertEquals("0,3", req.getAncestors());
        ArgumentCaptor<Collection<DeptDO>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(deptMapper).updateById(captor.capture());
        assertEquals("0,3,2", captor.getValue().iterator().next().getAncestors());
    }

    @Test
    void shouldIgnoreClientAncestorsWhenParentUnchanged() {
        DeptDO oldDept = dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L);
        oldDept.setAncestors("0,1");
        DeptDO parent = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        parent.setAncestors("0");
        when(deptMapper.selectByIdsForUpdate(anyCollection())).thenReturn(List.of(parent, oldDept));
        this.stubUserContext(DataScopeEnum.ALL, 2L, "qa_scope");
        this.stubScopedDepts(oldDept);
        DeptReq req = deptReq("研发一部", 1L, DisEnableStatusEnum.ENABLE);
        req.setAncestors("0,99999");

        deptService.beforeUpdate(req, 2L);

        assertNull(req.getAncestors());
    }

    @Test
    void shouldRejectMoveWhenDescendantOutsideObjectScope() {
        DeptDO oldDept = dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L);
        oldDept.setAncestors("0,1");
        DeptDO newParent = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        newParent.setAncestors("0");
        when(deptMapper.selectByIdsForUpdate(anyCollection()))
            .thenReturn(List.of(oldDept, newParent));
        when(roleDeptService.listDeptIdByRoleIdsForUpdate(Set.of(9L), Set.of(3L)))
            .thenReturn(List.of(3L));
        stubDatabaseTypeFallback();
        DeptDO child = dept(4L, "研发一部", false, DisEnableStatusEnum.ENABLE, 2L);
        child.setAncestors("0,1,2");
        when(deptMapper.selectDescendantsMysqlForUpdate(2L)).thenReturn(List.of(child));
        this.stubScopedDepts(oldDept);
        this.stubUserContext(DataScopeEnum.CUSTOM, 1L, "qa_scope");
        DeptReq req = deptReq("研发部", 3L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 2L));
        assertEquals("所选部门不在当前用户可操作的部门范围内", exception.getMessage());
        verify(deptMapper, never()).updateById(anyCollection());
        assertNull(req.getAncestors());
    }

    @Test
    void shouldRejectMoveWhenObjectScopeMissing() {
        DeptDO oldDept = dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L);
        oldDept.setAncestors("0,1");
        DeptDO newParent = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        newParent.setAncestors("0");
        when(deptMapper.selectByIdsForUpdate(anyCollection()))
            .thenReturn(List.of(oldDept, newParent));
        this.stubScopedDepts();
        this.stubUserContext(DataScopeEnum.ALL, 2L, "qa_scope");
        stubDatabaseTypeFallback();
        DeptReq req = deptReq("研发部", 3L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 2L));
        assertEquals("所选部门不在当前用户可操作的部门范围内", exception.getMessage());
        verify(deptMapper, never()).updateById(anyCollection());
        assertNull(req.getAncestors());
    }

    @Test
    void shouldRejectMoveWhenDescendantHierarchyCorrupted() {
        DeptDO oldDept = dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L);
        oldDept.setAncestors("0,1");
        DeptDO newParent = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        newParent.setAncestors("0");
        when(deptMapper.selectByIdsForUpdate(anyCollection()))
            .thenReturn(List.of(oldDept, newParent));
        stubDatabaseTypeFallback();
        DeptDO child = dept(4L, "研发一部", false, DisEnableStatusEnum.ENABLE, 2L);
        child.setAncestors("0,1,3");
        when(deptMapper.selectDescendantsMysqlForUpdate(2L)).thenReturn(List.of(child));
        this.stubScopedDepts(oldDept, child);
        this.stubUserContext(DataScopeEnum.ALL, 2L, "qa_scope");
        DeptReq req = deptReq("研发部", 3L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 2L));
        assertEquals("部门层级数据已损坏，操作已拒绝", exception.getMessage());
        verify(deptMapper, never()).updateById(anyCollection());
        assertNull(req.getAncestors());
    }

    @Test
    void shouldRejectMoveWhenMovedHierarchyCorrupted() {
        DeptDO oldDept = dept(2L, "研发部", false, DisEnableStatusEnum.ENABLE, 1L);
        oldDept.setAncestors("0,2");
        DeptDO newParent = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        newParent.setAncestors("0");
        when(deptMapper.selectByIdsForUpdate(anyCollection()))
            .thenReturn(List.of(oldDept, newParent));
        stubDatabaseTypeFallback();
        when(deptMapper.selectDescendantsMysqlForUpdate(2L)).thenReturn(List.of());
        this.stubScopedDepts(oldDept);
        this.stubUserContext(DataScopeEnum.ALL, 2L, "qa_scope");
        DeptReq req = deptReq("研发部", 3L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 2L));
        assertEquals("部门层级数据已损坏，操作已拒绝", exception.getMessage());
        verify(deptMapper, never()).updateById(anyCollection());
    }

    @Test
    void shouldRejectDisableWithEnabledChildren() {
        DeptDO oldDept = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(oldDept);
        this.stubScopedDepts(oldDept);
        this.stubUserContext(DataScopeEnum.DEPT, 1L, "qa_scope");
        stubDatabaseTypeFallback();
        when(deptMapper.selectDescendantsMysqlForUpdate(1L)).thenReturn(List.of(childDept(
            DisEnableStatusEnum.ENABLE)));
        DeptReq req = deptReq("研发中心", 0L, DisEnableStatusEnum.DISABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 1L));
        assertEquals("禁用 [研发中心] 前，请先禁用其所有下级部门", exception.getMessage());
    }

    @Test
    void shouldRejectEnableWithDisabledParent() {
        DeptDO oldDept = dept(2L, "研发一部", false, DisEnableStatusEnum.DISABLE, 1L);
        this.stubLockedDepts(oldDept);
        this.stubScopedDepts(oldDept);
        this.stubUserContext(DataScopeEnum.DEPT, 2L, "qa_scope");
        stubDatabaseTypeFallback();
        when(deptMapper.selectDescendantsMysqlForUpdate(2L)).thenReturn(List.of());
        DeptDO parent = dept(1L, "研发中心", false, DisEnableStatusEnum.DISABLE, 0L);
        when(deptMapper.selectByIdForUpdate(1L)).thenReturn(parent);
        DeptReq req = deptReq("研发一部", 1L, DisEnableStatusEnum.ENABLE);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeUpdate(req, 2L));
        assertEquals("启用 [研发一部] 前，请先启用其所有上级部门", exception.getMessage());
    }

    @Test
    void shouldKickOutOnlineUsersAfterDisable() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        ReflectionTestUtils.setField(deptService, "onlineUserService", onlineUserService);
        DeptDO entity = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        entity.setId(3L);
        DeptReq req = deptReq("市场部", 0L, DisEnableStatusEnum.DISABLE);
        when(userService.listIdByDeptId(3L)).thenReturn(List.of(11L, 12L));

        deptService.afterUpdate(req, entity);

        verify(onlineUserService).kickOut(11L);
        verify(onlineUserService).kickOut(12L);
    }

    @Test
    void shouldKickOutOnlyAfterCommit() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        ReflectionTestUtils.setField(deptService, "onlineUserService", onlineUserService);
        DeptDO entity = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        entity.setId(3L);
        DeptReq req = deptReq("市场部", 0L, DisEnableStatusEnum.DISABLE);
        when(userService.listIdByDeptId(3L)).thenReturn(List.of(11L));
        TransactionSynchronizationManager.initSynchronization();
        try {
            deptService.afterUpdate(req, entity);

            // 回滚不会触发 afterCommit，会话不能提前失效
            verifyNoInteractions(onlineUserService);

            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
            verify(onlineUserService).kickOut(11L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldNotKickOutUsersAfterEnable() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        ReflectionTestUtils.setField(deptService, "onlineUserService", onlineUserService);
        DeptDO entity = dept(3L, "市场部", false, DisEnableStatusEnum.ENABLE, 0L);
        entity.setId(3L);
        DeptReq req = deptReq("市场部", 0L, DisEnableStatusEnum.ENABLE);

        deptService.afterUpdate(req, entity);

        verifyNoInteractions(onlineUserService);
    }

    @Test
    void shouldRejectDeleteSystemDept() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        DeptDO systemDept = dept(1L, "研发中心", true, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(systemDept);
        this.stubScopedDepts(systemDept);
        this.stubUserContext(DataScopeEnum.ALL, 1L, "qa_scope");
        List<Long> ids = List.of(1L);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeDelete(ids));
        assertEquals("所选部门 [研发中心] 是系统内置部门，不允许删除", exception.getMessage());
        verifyNoInteractions(roleDeptService);
    }

    @Test
    void shouldRejectDeleteOutsideScope() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        DeptDO dept = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(dept);
        this.stubScopedDepts();
        this.stubUserContext(DataScopeEnum.DEPT, 2L, "qa_scope");

        List<Long> ids = List.of(1L);
        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeDelete(ids));
        assertEquals("所选部门不在当前用户可操作的部门范围内", exception.getMessage());
        verify(deptMapper).selectByIdsForUpdateScoped(anyCollection());
        verifyNoInteractions(roleDeptService);
    }

    @Test
    void shouldRejectDeleteWhenDeptMissing() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        this.stubLockedDepts();

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeDelete(List.of(9L)));
        assertEquals("所选部门不存在、已删除或不属于当前租户", exception.getMessage());
        verifyNoInteractions(roleDeptService);
    }

    @Test
    void shouldRejectDeleteWhenObjectScopeMissing() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        DeptDO dept = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(dept);
        this.stubScopedDepts();
        this.stubUserContext(DataScopeEnum.ALL, 1L, "qa_scope");

        List<Long> ids = List.of(1L);
        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeDelete(ids));
        assertEquals("所选部门不在当前用户可操作的部门范围内", exception.getMessage());
        verifyNoInteractions(roleDeptService);
    }

    @Test
    void shouldRejectDeleteWithChildren() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        DeptDO dept = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(dept);
        this.stubScopedDepts(dept);
        this.stubUserContext(DataScopeEnum.ALL, 1L, "qa_scope");
        stubDatabaseTypeFallback();
        when(deptMapper.selectDescendantsMysqlForUpdate(1L)).thenReturn(List.of(childDept(
            DisEnableStatusEnum.ENABLE)));
        List<Long> ids = List.of(1L);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeDelete(ids));
        assertEquals("所选部门存在下级部门，不允许删除", exception.getMessage());
    }

    @Test
    void shouldRejectDeleteWithUsers() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        ReflectionTestUtils.setField(deptService, "onlineUserService", onlineUserService);
        DeptDO dept = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(dept);
        this.stubScopedDepts(dept);
        this.stubUserContext(DataScopeEnum.ALL, 1L, "qa_scope");
        stubDatabaseTypeFallback();
        when(deptMapper.selectDescendantsMysqlForUpdate(1L)).thenReturn(List.of());
        when(userService.countByDeptIds(List.of(1L))).thenReturn(3L);
        List<Long> ids = List.of(1L);

        BusinessException exception = assertThrows(BusinessException.class, () -> deptService
            .beforeDelete(ids));
        assertEquals("所选部门存在用户关联，请解除关联后重试", exception.getMessage());
        verify(roleDeptService, never()).deleteByDeptIds(any());
    }

    @Test
    void shouldDeleteRoleDeptRelationAfterChecksPass() {
        ReflectionTestUtils.setField(deptService, "userService", userService);
        DeptDO dept = dept(1L, "研发中心", false, DisEnableStatusEnum.ENABLE, 0L);
        this.stubLockedDepts(dept);
        this.stubScopedDepts(dept);
        this.stubUserContext(DataScopeEnum.ALL, 1L, "qa_scope");
        stubDatabaseTypeFallback();
        when(deptMapper.selectDescendantsMysqlForUpdate(1L)).thenReturn(List.of());
        when(userService.countByDeptIds(List.of(1L))).thenReturn(0L);

        deptService.beforeDelete(List.of(1L));

        verify(roleDeptService).deleteByDeptIds(List.of(1L));
    }

    @Test
    void shouldReturnEmptyListForEmptyDeptNames() {
        assertEquals(List.of(), deptService.listByNames(List.of()));
        assertEquals(0, deptService.countByNames(Set.of()));
    }

    private BusinessException expectManageableRejected(long deptId, String resourceKey) {
        List<Long> deptIds = List.of(deptId);
        return assertThrows(BusinessException.class, () -> deptService.checkManageableDepts(deptIds,
            resourceKey));
    }

    private void stubUserContext(DataScopeEnum dataScope, Long deptId, String roleCode) {
        this.stubUserContext(deptId, new RoleContext(9L, roleCode, dataScope));
    }

    private void stubUserContext(Long deptId, RoleContext... roles) {
        userContextHolderMock = mockStatic(UserContextHolder.class);
        TenantExtensionProperties tenantProperties = mock(TenantExtensionProperties.class);
        springUtilMock.when(() -> SpringUtil.getBean(TenantExtensionProperties.class))
            .thenReturn(tenantProperties);
        UserContext context = new UserContext();
        context.setId(1L);
        context.setDeptId(deptId);
        context.setRoles(Set.of(roles));
        userContextHolderMock.when(UserContextHolder::getContext).thenReturn(context);
    }

    private DeptDO dept(Long id, String name, boolean isSystem, DisEnableStatusEnum status,
        Long parentId) {
        DeptDO dept = new DeptDO();
        dept.setId(id);
        dept.setName(name);
        dept.setIsSystem(isSystem);
        dept.setStatus(status);
        dept.setParentId(parentId);
        dept.setAncestors("0," + parentId);
        return dept;
    }

    private DeptDO childDept(DisEnableStatusEnum status) {
        DeptDO child = new DeptDO();
        child.setId(99L);
        child.setStatus(status);
        return child;
    }

    private DeptReq deptReq(String name, Long parentId, DisEnableStatusEnum status) {
        DeptReq req = new DeptReq();
        req.setName(name);
        req.setParentId(parentId);
        req.setStatus(status);
        return req;
    }

    private void stubLockedDepts(DeptDO... depts) {
        when(deptMapper.selectByIdsForUpdate(anyCollection())).thenReturn(List.of(depts));
    }

    private void stubScopedDepts(DeptDO... depts) {
        when(deptMapper.selectByIdsForUpdateScoped(anyCollection())).thenReturn(List.of(depts));
    }

    private void stubDatabaseTypeFallback() {
        // MetaUtils 经 DataSource 元数据识别数据库类型；返回不可识别的产品名使其回落默认 MySQL
        try {
            Connection connection = mock(Connection.class);
            java.sql.DatabaseMetaData metaData = mock(java.sql.DatabaseMetaData.class);
            doReturn(connection).when(dataSource).getConnection();
            doReturn("Unknown-Database").when(metaData).getDatabaseProductName();
            doReturn(metaData).when(connection).getMetaData();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static DataResourceDO resource(boolean adminExempt) {
        DataResourceDO resource = new DataResourceDO();
        resource.setAdminExempt(adminExempt);
        return resource;
    }
}
