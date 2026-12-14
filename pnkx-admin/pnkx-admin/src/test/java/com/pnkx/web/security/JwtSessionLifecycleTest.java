package com.pnkx.web.security;

import com.pnkx.common.core.domain.entity.SysUser;
import com.pnkx.common.core.domain.model.LoginUser;
import com.pnkx.common.core.redis.RedisCache;
import com.pnkx.framework.security.filter.JwtAuthenticationTokenFilter;
import com.pnkx.framework.web.service.PermissionService;
import com.pnkx.framework.web.service.TokenService;
import jakarta.servlet.FilterChain;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class JwtSessionLifecycleTest {
    private static final String VISITS = "admin:visits:list";
    private final RedisCache redis = mock(RedisCache.class);
    private final TokenService tokens = spy(new TokenService());
    private final JwtAuthenticationTokenFilter filter = new JwtAuthenticationTokenFilter();
    private final PermissionService permissions = new PermissionService();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(tokens, "redisCache", redis);
        ReflectionTestUtils.setField(tokens, "header", "Authorization");
        ReflectionTestUtils.setField(tokens, "secret", "test-only-secret-".repeat(5));
        ReflectionTestUtils.setField(tokens, "expireTime", 60);
        ReflectionTestUtils.setField(filter, "tokenService", tokens);
        ReflectionTestUtils.setField(permissions, "tokenService", tokens);
        doNothing().when(tokens).setUserAgent(any());
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void activeSessionsKeepExistingPermissionsOnly() throws Exception {
        assertActivePermissions(Set.of("*:*:*"), true);
        assertActivePermissions(Set.of(VISITS), true);
        assertActivePermissions(Set.of(), false);
    }

    @Test
    void absentOrRevokedSessionIsNotRecreatedBySignedToken() throws Exception {
        String token = issue(session(Set.of("*:*:*")));
        runFilter(token, (req, res) -> assertNull(SecurityContextHolder.getContext().getAuthentication()));
        verify(redis, never()).setCacheObjectIfPresent(anyString(), any(), anyLong(), any());
        verify(redis, never()).setCacheObject(anyString(), any(), anyInt(), any());
    }

    @Test
    void legacyOrExpiredSessionRequiresFreshLogin() throws Exception {
        LoginUser user = session(null);
        String token = issue(user);
        when(redis.getCacheObject(anyString())).thenReturn(user);
        runFilter(token, (req, res) -> assertNull(SecurityContextHolder.getContext().getAuthentication()));
        user.setPermissions(Set.of("*:*:*"));
        user.setExpireTime(System.currentTimeMillis() - 1);
        runFilter(token, (req, res) -> assertNull(SecurityContextHolder.getContext().getAuthentication()));
    }

    @Test
    void renewalRequiresSessionToStillExist() throws Exception {
        LoginUser user = session(Set.of(VISITS));
        String token = issue(user);
        when(redis.getCacheObject(anyString())).thenReturn(user);
        user.setExpireTime(System.currentTimeMillis() + 60_000);
        when(redis.setCacheObjectIfPresent(anyString(), same(user), eq(60L), eq(TimeUnit.MINUTES))).thenReturn(true);
        runFilter(token, (req, res) -> assertTrue(permissions.hasPermi(VISITS)));
        SecurityContextHolder.clearContext();
        user.setExpireTime(System.currentTimeMillis() + 60_000);
        when(redis.setCacheObjectIfPresent(anyString(), same(user), eq(60L), eq(TimeUnit.MINUTES))).thenReturn(false);
        runFilter(token, (req, res) -> assertNull(SecurityContextHolder.getContext().getAuthentication()));
        verify(redis, never()).setCacheObject(anyString(), any(), anyInt(), any());
    }

    @Test
    void invalidTokenDoesNotHitSessionStoreOrAuthenticate() throws Exception {
        runFilter("not-a-valid-token", (req, res) -> assertNull(SecurityContextHolder.getContext().getAuthentication()));
        verifyNoInteractions(redis);
    }

    private void assertActivePermissions(Set<String> grants, boolean allowed) throws Exception {
        SecurityContextHolder.clearContext();
        LoginUser user = session(grants);
        String token = issue(user);
        when(redis.getCacheObject(anyString())).thenReturn(user);
        runFilter(token, (req, res) -> {
            assertSame(user, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
            assertEquals(allowed, permissions.hasPermi(VISITS));
        });
    }

    private LoginUser session(Set<String> grants) {
        SysUser sysUser = new SysUser();
        sysUser.setUserId(7L);
        return new LoginUser(sysUser, grants);
    }

    private String issue(LoginUser user) {
        String token = tokens.createToken(user);
        clearInvocations(redis);
        return token;
    }

    private void runFilter(String token, FilterChain chain) throws Exception {
        var request = new MockHttpServletRequest("GET", "/admin/analytics/report");
        request.addHeader("Authorization", "Bearer " + token);
        // PermissionService obtains the request via the MVC request context.
        var context = new org.springframework.web.context.request.ServletRequestAttributes(request);
        try {
            org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(context);
            filter.doFilter(request, new MockHttpServletResponse(), chain);
        } finally {
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }
}
