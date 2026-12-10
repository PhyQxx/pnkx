package com.pnkx.chat;

import com.pnkx.chat.knowledge.KnowledgeIndexService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** A2：分块契约——目标长度、重叠、截断标记边界与空内容。 */
class KnowledgeChunkTest {

    @Test
    void 空内容不产生分块() {
        assertTrue(KnowledgeIndexService.chunk(null).isEmpty());
        assertTrue(KnowledgeIndexService.chunk("   ").isEmpty());
    }

    @Test
    void 段落聚合不超过目标长度() {
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 30; i++) content.append("第").append(i).append("段。").append("内容".repeat(30)).append("\n");
        List<String> chunks = KnowledgeIndexService.chunk(content.toString());
        assertFalse(chunks.isEmpty());
        for (String chunk : chunks) {
            assertTrue(chunk.length() <= KnowledgeIndexService.TARGET_CHUNK + KnowledgeIndexService.MIN_CHUNK,
                    "块长 " + chunk.length() + " 超过目标容差");
        }
    }

    @Test
    void 超长单段按窗口切分并带重叠() {
        String paragraph = "测".repeat(2000);
        List<String> chunks = KnowledgeIndexService.chunk(paragraph);
        assertTrue(chunks.size() >= 2);
        for (int i = 1; i < chunks.size(); i++) {
            String prev = chunks.get(i - 1);
            // 相邻块存在重叠（尾与头共享片段）
            String tail = prev.substring(Math.max(0, prev.length() - KnowledgeIndexService.OVERLAP));
            assertTrue(chunks.get(i).startsWith(tail.substring(0, Math.min(tail.length(), 20)))
                    || chunks.get(i).contains(tail.substring(tail.length() - 20)),
                    "窗口切分应保留重叠");
        }
    }

    @Test
    void 两百块上限常量与文档一致() {
        assertEquals(200, KnowledgeIndexService.MAX_CHUNKS);
        assertEquals(200 * 1000, KnowledgeIndexService.MAX_TOTAL_CHARS);
    }
}
