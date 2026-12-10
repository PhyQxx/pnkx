package com.pnkx.life.service.report;

/**
 * 结构化解析门控（life 模块持有，admin 提供实现）。
 * 结构化输出只改变解析技术路径，不扩大资料读取权限；开关关闭回原解析器。
 */
public interface StructuredParseGate {

    /**
     * 当前登录用户是否允许走结构化解析路径。
     * 实现需同时校验 capabilities.structuredEnabled 与既有查询 Agent 门控/名单。
     */
    boolean structuredParseAllowed(String userId);
}
