package com.pnkx.ai.embedding;

import java.util.List;

/**
 * 向量嵌入 SPI（文档 §6.5）。独立于聊天模型能力配置：实现方自带端点/密钥/模型与维数声明，
 * 不把聊天模型 URL 当成 embedding 接口。维数改变必须使用新的 indexVersion 建索引并双读校验，
 * 禁止混写。实现必须无状态线程安全。
 */
public interface EmbeddingProvider {

    /** 提供方标识（写入向量索引记录，例如 openai/zhipu/local）。 */
    String model();

    /** 当前索引维数；与配置的模型输出维数一致，变更即新 indexVersion。 */
    int dims();

    /** 当前索引版本（随维数/模型变化产生新版本，禁止混写）。 */
    default String indexVersion() {
        return model() + "-v" + dims();
    }

    /** 批量嵌入。返回顺序与入参一致。 */
    List<float[]> embed(List<String> texts);

    /** 端点探针结果：短文本实测连通性、延迟与返回维度；ok=false 时 error 说明原因。 */
    record Health(boolean ok, long latencyMs, int returnedDims, String model, String error) {
    }

    /** 用短文本 "ping" 探测端点连通性（管理端诊断用）；默认视为不可用，实现方应覆写。 */
    default Health healthCheck() {
        return new Health(false, 0, 0, model(), "provider 未实现探针");
    }
}
