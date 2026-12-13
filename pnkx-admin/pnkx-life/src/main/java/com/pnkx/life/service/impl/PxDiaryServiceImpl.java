package com.pnkx.life.service.impl;

import com.pnkx.ai.AiClient;
import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxDiary;
import com.pnkx.life.mapper.PxDiaryMapper;
import com.pnkx.life.service.IPxDiaryService;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import jakarta.annotation.Resource;
import java.util.List;
import java.util.function.Consumer;

/**
 * @author PHY
 * @classname PxDiaryServiceImpl
 * @data 2021/12/30 0030 17:54
 * @description 日记Service业务层处理
 */
@Service
public class PxDiaryServiceImpl implements IPxDiaryService {

    private static final Logger logger = LoggerFactory.getLogger(PxDiaryServiceImpl.class);

    @Resource
    private PxDiaryMapper pxDiaryMapper;

    @Resource
    private AiClient aiClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.pnkx.ai.runtime.AgentRuntime agentRuntime;

    @Resource
    private DataPermissionService dataPermissionService;

    private static final String HTML_TAG_REGEX = "(<([^>]+)>)";

    /**
     * 查询日记
     *
     * @param id 日记ID
     * @return 日记
     */
    @Override
    public PxDiary selectPxDiaryById(Long id) {
        return pxDiaryMapper.selectPxDiaryById(id);
    }

    /**
     * 查询日记列表
     *
     * @param pxDiary 日记
     * @return 日记
     */
    @DataScopeSelf(onlySelf = true)
    @Override
    public List<PxDiary> selectPxDiaryList(PxDiary pxDiary) {
        return pxDiaryMapper.selectPxDiaryList(pxDiary);
    }


    /**
     * 新增日记
     *
     * @param pxDiary 日记
     * @return 结果
     */
    @Override
    public int insertPxDiary(PxDiary pxDiary) {
        pxDiary.setCreateTime(DateUtils.getNowDate());
        // create_by 用于数据权限过滤（create_by in (userId)），缺失会导致日记对本人不可见
        String userId = SecurityUtils.getUserId();
        if (StringUtils.isEmpty(pxDiary.getCreateBy()) && StringUtils.isNotEmpty(userId)) {
            pxDiary.setCreateBy(userId);
        }
        return pxDiaryMapper.insertPxDiary(pxDiary);
    }

    /**
     * 修改日记
     *
     * @param pxDiary 日记
     * @return 结果
     */
    @Override
    public int updatePxDiary(PxDiary pxDiary) {
        pxDiary.setUpdateTime(DateUtils.getNowDate());
        String userId = SecurityUtils.getUserId();
        if (StringUtils.isEmpty(pxDiary.getUpdateBy()) && StringUtils.isNotEmpty(userId)) {
            pxDiary.setUpdateBy(userId);
        }
        return pxDiaryMapper.updatePxDiary(pxDiary);
    }

    /**
     * 批量删除日记
     *
     * @param ids 需要删除的日记ID
     * @return 结果
     */
    @Override
    public int deletePxDiaryByIds(Long[] ids) {
        return pxDiaryMapper.deletePxDiaryByIds(ids);
    }

    /**
     * 删除日记信息
     *
     * @param id 日记ID
     * @return 结果
     */
    @Override
    public int deletePxDiaryById(Long id) {
        return pxDiaryMapper.deletePxDiaryById(id);
    }

    /**
     * 全局检索日记
     * @param searchCode
     * @return
     */
    @Override
    public List<PxDiary> retrieval(String searchCode) {
        PxDiary query = new PxDiary();
        query.setSearchValue(searchCode);
        // 日记始终仅本人可见，家庭空间不会扩大隐私内容范围。
        query.getParams().put(DataScopeSelf.SCOPE_ALL, false);
        query.getParams().put(DataScopeSelf.SCOPE_USER_IDS, List.of(SecurityUtils.getUserId()));
        return pxDiaryMapper.retrieval(query);
    }

    @Override
    public void aiAnalysisStream(Boolean isAll, Consumer<String> onChunk, Runnable onError) {
        PxDiary query = new PxDiary();
        query.setCreateBy(SecurityUtils.getUserId());
        if (isAll == null || !isAll) {
            query.setDate(DateUtils.getNowDate());
        }

        List<PxDiary> diaryList = pxDiaryMapper.selectPxDiaryList(query);

        StringBuilder question = new StringBuilder();
        question.append("请分析以下日记数据，总结情感趋势、生活主题和提供生活建议：\n\n");
        for (PxDiary diary : diaryList) {
            question.append("日期：").append(diary.getDate() != null ? DateUtils.parseDateToStr("yyyy-MM-dd", diary.getDate()) : "未知")
                    .append(" | 心情：").append(diary.getMood() != null ? diary.getMood() : "未记录")
                    .append(" | 天气：").append(diary.getWeather() != null ? diary.getWeather() : "未记录")
                    .append("\n");
            if (diary.getContent() != null) {
                String plainText = diary.getContent().replaceAll(HTML_TAG_REGEX, "").trim();
                if (!plainText.isEmpty()) {
                    question.append(plainText.length() > 500 ? plainText.substring(0, 500) + "..." : plainText);
                }
            }
            question.append("\n\n");
        }
        question.append("请从以下维度分析：\n");
        question.append("1. 情感趋势：整体情绪走向，是否有明显变化\n");
        question.append("2. 生活主题：日记中反复出现的关键话题\n");
        question.append("3. 建议：基于日记内容给出积极的生活建议\n");

        logger.info("AI日记流式分析，日记数量：{}", diaryList.size());
        String systemPrompt = "你是一个善于倾听和分析的AI日记助手，请用温暖、共情的语气分析用户的日记内容，用中文回复。";
        if (agentRuntime != null) {
            try {
                String userId = SecurityUtils.getUserId();
                var context = com.pnkx.ai.AiRequestContext.create(userId, null,
                        "diary-analysis-" + java.util.UUID.randomUUID(), null, java.time.Duration.ofSeconds(120));
                var request = new com.pnkx.ai.runtime.AgentRunRequest(context, "analysis",
                        com.pnkx.ai.runtime.AgentRunRequest.CHANNEL_LIFE,
                        com.pnkx.ai.AiMessages.request(systemPrompt, List.of(), question.toString()),
                        null, systemPrompt, null);
                var execution = agentRuntime.execute(request,
                        com.pnkx.ai.security.AiExecutionPrincipal.forUser(
                                Long.parseLong(userId), java.util.Set.of("analysis")));
                java.util.concurrent.atomic.AtomicBoolean failed = new java.util.concurrent.atomic.AtomicBoolean();
                execution.events().subscribe(
                        event -> {
                            switch (event.type()) {
                                case com.pnkx.ai.runtime.AiRunEvent.TEXT_DELTA -> {
                                    String text = event.data().getString("text");
                                    if (text != null && !text.isEmpty()) onChunk.accept(text);
                                }
                                case com.pnkx.ai.runtime.AiRunEvent.ERROR -> {
                                    failed.set(true);
                                    logger.error("AI日记分析失败 runId={} errorCode={}",
                                            event.runId(), event.data().getString("errorCode"));
                                    onError.run();
                                }
                                case com.pnkx.ai.runtime.AiRunEvent.DONE -> {
                                    if (!failed.get()) {
                                        try { onChunk.accept("[DONE]"); } catch (Exception ignored) {}
                                    }
                                }
                                default -> {}
                            }
                        },
                        error -> {
                            logger.error("AI日记分析失败: {}", error.getMessage());
                            onError.run();
                        }
                );
                return;
            } catch (Exception e) {
                logger.warn("AgentRuntime 日记分析启动失败，回退 AiClient: {}", e.getMessage());
            }
        }

        Flux<ChatResponse> stream = aiClient.chatStream(systemPrompt, question.toString());
        stream.subscribe(
                resp -> {
                    if (resp.getContent() != null) {
                        for (ContentBlock block : resp.getContent()) {
                            if (block instanceof TextBlock textBlock) {
                                String text = textBlock.getText();
                                if (text != null && !text.isEmpty()) {
                                    onChunk.accept(text);
                                }
                            }
                        }
                    }
                },
                error -> {
                    logger.error("AI日记分析失败: {}", error.getMessage());
                    onError.run();
                },
                () -> {
                    try {
                        onChunk.accept("[DONE]");
                    } catch (Exception ignored) {
                    }
                }
        );
    }
}
