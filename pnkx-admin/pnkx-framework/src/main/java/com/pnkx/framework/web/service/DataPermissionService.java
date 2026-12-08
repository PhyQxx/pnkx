package com.pnkx.framework.web.service;

import java.util.Collections;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.pnkx.common.core.domain.entity.SysUser;
import com.pnkx.common.core.domain.model.LoginUser;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.system.service.ISysDataGroupService;

/**
 * 数据权限服务：供业务层显式获取当前登录用户的可见数据范围。
 * <p>
 * 用于无法使用 {@link com.pnkx.common.annotation.DataScopeSelf} 注解的场景
 * （例如参数为 Map、无参数的聚合统计查询）。
 *
 * @author pnkx
 */
@Service
public class DataPermissionService {

    /**
     * 管理员角色标识
     */
    private static final String ADMIN_ROLE_KEY = "admin";

    @Autowired
    private ISysDataGroupService dataGroupService;

    /**
     * 当前登录用户是否拥有全部数据权限（超管 / admin 角色）
     */
    public boolean isDataScopeAll() {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (StringUtils.isNull(loginUser)) {
            return false;
        }
        SysUser user = loginUser.getUser();
        if (StringUtils.isNull(user)) {
            return false;
        }
        if (user.isAdmin()) {
            return true;
        }
        if (loginUser.getPermissions() != null && loginUser.getPermissions().contains(ADMIN_ROLE_KEY)) {
            return true;
        }
        if (user.getRoles() != null) {
            return user.getRoles().stream()
                    .anyMatch(r -> ADMIN_ROLE_KEY.equals(r.getRoleKey()));
        }
        return false;
    }

    /**
     * 获取当前登录用户可见的 userId 集合（自己 + 所在群组成员）。
     * 管理员返回 null（调用方据此跳过过滤）。
     *
     * @return 可见 userId 集合；为 null 表示不限数据权限
     */
    public List<Long> getVisibleUserIds() {
        if (isDataScopeAll()) {
            return null;
        }
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (StringUtils.isNull(loginUser) || StringUtils.isNull(loginUser.getUser())) {
            return Collections.emptyList();
        }
        Long userId = loginUser.getUser().getUserId();
        if (StringUtils.isNull(userId)) {
            return Collections.emptyList();
        }
        return dataGroupService.selectVisibleUserIds(userId);
    }

    /** 按业务共享域获取可见用户；管理员仍返回 null。 */
    public List<Long> getVisibleUserIds(String module) {
        if (isDataScopeAll()) return null;
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (StringUtils.isNull(loginUser) || StringUtils.isNull(loginUser.getUser())
                || StringUtils.isNull(loginUser.getUser().getUserId())) return Collections.emptyList();
        return dataGroupService.selectVisibleUserIds(loginUser.getUser().getUserId(), module);
    }

    /** 当前用户是否可以协作写入指定所有者的共享业务数据。 */
    public boolean canWrite(String ownerId, String module) {
        if (ownerId == null || module == null || module.isBlank()) return false;
        Long current = SecurityUtils.getLoginUser().getUser().getUserId();
        if (isDataScopeAll() || String.valueOf(current).equals(ownerId)) return true;
        try {
            return dataGroupService.canShare(current, Long.valueOf(ownerId), module);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * 历史无主数据（create_by 为空）是否可按共享范围读取：
     * 所在任一群组开启了该模块共享即可见（任意成员角色，含 viewer）。
     */
    public boolean canReadOwnerless(String module) {
        if (isDataScopeAll()) return true;
        Long current = currentUserId();
        return current != null && dataGroupService.canUseOwnerlessData(current, module, false);
    }

    /**
     * 历史无主数据（create_by 为空）是否可按共享范围协作写入：
     * 所在群组角色须为 owner/admin/member 且模块已共享。
     */
    public boolean canWriteOwnerless(String module) {
        if (isDataScopeAll()) return true;
        Long current = currentUserId();
        return current != null && dataGroupService.canUseOwnerlessData(current, module, true);
    }

    private Long currentUserId() {
        try {
            LoginUser loginUser = SecurityUtils.getLoginUser();
            if (loginUser == null || loginUser.getUser() == null) return null;
            return loginUser.getUser().getUserId();
        } catch (Exception e) {
            return null;
        }
    }
}
