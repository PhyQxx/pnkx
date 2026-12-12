package com.pnkx.framework.web.service;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;

import com.pnkx.common.core.domain.entity.SysUser;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.system.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.pnkx.common.constant.Constants;
import com.pnkx.common.core.domain.model.LoginUser;
import com.pnkx.common.core.redis.RedisCache;
import com.pnkx.common.utils.ServletUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.common.utils.ip.AddressUtils;
import com.pnkx.common.utils.ip.IpUtils;
import com.pnkx.common.utils.uuid.IdUtils;
import eu.bitwalker.useragentutils.UserAgent;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import javax.crypto.SecretKey;

/**
 * token验证处理
 *
 * @author phy
 */
@Component
public class TokenService {
    private static final Logger log = LoggerFactory.getLogger(TokenService.class);

    // 令牌自定义标识
    @Value("${token.header}")
    private String header;

    // 令牌秘钥
    @Value("${token.secret}")
    private String secret;

    // 令牌有效期（默认30分钟）
    @Value("${token.expireTime}")
    private int expireTime;

    protected static final long MILLIS_SECOND = 1000;

    protected static final long MILLIS_MINUTE = 60 * MILLIS_SECOND;

    private static final Long MILLIS_MINUTE_TEN = 20 * 60 * 1000L;

    @Autowired
    private RedisCache redisCache;
    @Resource
    private SysUserMapper userMapper;

    /**
     * 获取当前登录人
     *
     * @return 当前登录人信息
     */
    public SysUser getLoginSysUser(HttpServletRequest request) {
        LoginUser loginUser = getLoginUser(request);
        return loginUser == null ? null : loginUser.getUser();
    }

    /**
     * 获取用户身份信息
     *
     * @return 用户信息
     */
    public SysUser verifyTokenUserId(HttpServletRequest request) {
        // 获取请求携带的令牌
        String token = getToken(request);
        if (StringUtils.isNotEmpty(token)) {
            Claims claims = parseToken(token);
            // 解析对应的权限以及用户信息
            Long userId = ((Integer) claims.get(Constants.JWT_USERID)).longValue();
            return userMapper.selectUserById(userId);
        }
        return null;
    }

    /**
     * 获取用户身份信息
     *
     * @return 结果
     */
    public LoginUser getLoginUser(HttpServletRequest request) {
        // JWT 过滤器与内部集成令牌过滤器都会把已认证身份放入
        // SecurityContext。优先从这里读取，使无 Redis 会话的集成令牌
        // 与原有 tokenService.getLoginUser(request) 调用完全兼容。
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof LoginUser loginUser) {
            return loginUser;
        }

        // 兼容 JWT 过滤器建立 SecurityContext 之前的首次解析，以及旧调用链。
        return getLoginUserFromToken(request);
    }

    /**
     * 仅从请求 JWT 与 Redis 会话中读取身份。
     *
     * JWT 过滤器使用此方法，避免过滤器顺序变化时把集成令牌已经放入
     * SecurityContext 的身份误当成 JWT 会话并刷新 Redis。
     */
    public LoginUser getLoginUserFromToken(HttpServletRequest request) {
        // 获取请求携带的令牌
        String token = getToken(request);
        if (StringUtils.isNotEmpty(token)) {
            Claims claims = parseToken(token);
            // 解析对应的权限以及用户信息
            String uuid = (String) claims.get(Constants.LOGIN_USER_KEY);
            String userKey = getTokenKey(uuid);
            Object obj = redisCache.getCacheObject(userKey);
            if (obj instanceof LoginUser) {
                return (LoginUser) obj;
            } else if (obj instanceof com.alibaba.fastjson2.JSONObject) {
                return ((com.alibaba.fastjson2.JSONObject) obj).toJavaObject(LoginUser.class);
            }
            return null;
        }
        return null;
    }

    /**
     * 直接根据令牌字符串获取用户身份（用于 WebSocket 握手等无法携带请求头的场景）
     *
     * @param token 令牌，可含 Bearer 前缀
     * @return 用户信息，无效或过期返回 null
     */
    public LoginUser getLoginUserByToken(String token) {
        if (StringUtils.isEmpty(token)) {
            return null;
        }
        if (token.startsWith(Constants.TOKEN_PREFIX)) {
            token = token.replace(Constants.TOKEN_PREFIX, "");
        }
        try {
            Claims claims = parseToken(token);
            String uuid = (String) claims.get(Constants.LOGIN_USER_KEY);
            Object obj = redisCache.getCacheObject(getTokenKey(uuid));
            if (obj instanceof LoginUser loginUser) {
                return loginUser;
            }
            if (obj instanceof com.alibaba.fastjson2.JSONObject jsonObject) {
                return jsonObject.toJavaObject(LoginUser.class);
            }
            return null;
        } catch (Exception e) {
            log.warn("解析令牌失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 设置用户身份信息
     */
    public void setLoginUser(LoginUser loginUser) {
        if (StringUtils.isNotNull(loginUser) && StringUtils.isNotEmpty(loginUser.getToken())) {
            refreshToken(loginUser);
        }
    }

    /**
     * 删除用户身份信息
     */
    public void delLoginUser(String token) {
        if (StringUtils.isNotEmpty(token)) {
            String userKey = getTokenKey(token);
            redisCache.deleteObject(userKey);
        }
    }

    /**
     * 创建令牌
     *
     * @param loginUser 用户信息
     * @return 令牌
     */
    public String createToken(LoginUser loginUser) {
        String token = IdUtils.fastUUID();
        loginUser.setToken(token);
        setUserAgent(loginUser);
        refreshToken(loginUser);
        Map<String, Object> claims = new HashMap<>();
        claims.put(Constants.LOGIN_USER_KEY, token);
        claims.put(Constants.JWT_USERID, loginUser.getUser().getUserId());
        return createToken(claims);
    }

    /**
     * 创建令牌
     *
     * @param token  token
     * @param sysUser 用户id
     * @return 令牌
     */
    public String createToken(String token, SysUser sysUser) {
        LoginUser loginUser = new LoginUser();
        loginUser.setLoginTime(DateUtils.getNowDate().getTime());
        loginUser.setUser(sysUser);
        loginUser.setToken(token);
        setUserAgent(loginUser);
        refreshToken(loginUser);
        Map<String, Object> claims = new HashMap<>();
        claims.put(Constants.LOGIN_USER_KEY, token);
        claims.put(Constants.JWT_USERID, loginUser.getUser().getUserId());
        return createToken(claims);
    }

    /**
     * 验证令牌有效期，相差不足20分钟，自动刷新缓存
     *
     * @param loginUser
     * @return 令牌
     */
    public void verifyToken(LoginUser loginUser) {
        long expireTime = loginUser.getExpireTime();
        long currentTime = System.currentTimeMillis();
        if (expireTime - currentTime <= MILLIS_MINUTE_TEN) {
            refreshToken(loginUser);
        }
    }

    /**
     * 刷新令牌有效期
     *
     * @param loginUser 登录信息
     */
    public void refreshToken(LoginUser loginUser) {
        loginUser.setLoginTime(System.currentTimeMillis());
        loginUser.setExpireTime(loginUser.getLoginTime() + expireTime * MILLIS_MINUTE);
        // 根据uuid将loginUser缓存
        String userKey = getTokenKey(loginUser.getToken());
        redisCache.setCacheObject(userKey, loginUser, expireTime, TimeUnit.MINUTES);
    }

    /**
     * 设置用户代理信息
     *
     * @param loginUser 登录信息
     */
    public void setUserAgent(LoginUser loginUser) {
        UserAgent userAgent = UserAgent.parseUserAgentString(ServletUtils.getRequest().getHeader("User-Agent"));
        String ip = IpUtils.getIpAddr(ServletUtils.getRequest());
        loginUser.setIpaddr(ip);
        loginUser.setLoginLocation(AddressUtils.getRealAddressByIP(ip));
        loginUser.setBrowser(userAgent.getBrowser().getName());
        loginUser.setOs(userAgent.getOperatingSystem().getName());
    }

    /**
     * 获取密钥
     */
    private SecretKey getSecretKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 从数据声明生成令牌
     *
     * @param claims 数据声明
     * @return 令牌
     */
    private String createToken(Map<String, Object> claims) {
        return Jwts.builder()
                .claims(claims)
                .signWith(getSecretKey(), Jwts.SIG.HS512)
                .compact();
    }

    /**
     * 从令牌中获取数据声明
     *
     * @param token 令牌
     * @return 数据声明
     */
    private Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(getSecretKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    /**
     * 从令牌中获取用户名
     *
     * @param token 令牌
     * @return 用户名
     */
    public String getUserNameFromToken(String token) {
        Claims claims = parseToken(token);
        return claims.getSubject();
    }


    /**
     * 从request中获取user_key
     *
     * @param request request
     * @return user_key
     */
    public String getUserKeyFromRequest(HttpServletRequest request) {
        String token = getToken(request);
        Claims claims = parseToken(token);
        return (String) claims.get(Constants.LOGIN_USER_KEY);
    }

    /**
     * 获取请求token
     *
     * @param request
     * @return token
     */
    private String getToken(HttpServletRequest request) {
        String token = request.getHeader(header);
        if (StringUtils.isNotEmpty(token) && token.startsWith(Constants.TOKEN_PREFIX)) {
            token = token.replace(Constants.TOKEN_PREFIX, "");
        }
        return token;
    }

    private String getTokenKey(String uuid) {
        return Constants.LOGIN_TOKEN_KEY + uuid;
    }
}
