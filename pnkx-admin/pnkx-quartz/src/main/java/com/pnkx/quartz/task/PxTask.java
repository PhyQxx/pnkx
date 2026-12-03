package com.pnkx.quartz.task;

import com.pnkx.common.constant.RedisConstants;
import com.pnkx.chat.domain.po.PxChatMessageInfo;
import com.pnkx.life.mapper.PxCardUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.List;

/**
 * 定时任务调度测试
 *
 * @author phy
 */
@Component("pxTask")
public class PxTask {
    @Resource
    private PxCardUserMapper pxCardUserMapper;
    @Resource
    private RedisTemplate redisTemplate;

    private static Logger logger = LoggerFactory.getLogger(PxTask.class);

    /**
     * 定时清理在线聊天室缓存
     */
    public void cleanChat() {
        ValueOperations<String, List<PxChatMessageInfo>> operations = redisTemplate.opsForValue();
        operations.set(RedisConstants.PX_CHAT_MEMBER, new ArrayList<>());
        operations.set(RedisConstants.PX_CHAT_MESSAGE, new ArrayList<>());
    }

    /**
     * 定时发放卡券
     */
    public void grantCard() {
        pxCardUserMapper.regularGrantCard();
    }
}
