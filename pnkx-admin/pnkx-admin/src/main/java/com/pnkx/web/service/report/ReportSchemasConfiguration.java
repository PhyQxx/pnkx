package com.pnkx.web.service.report;

import com.pnkx.ai.structured.OutputSchemaRegistry;
import com.pnkx.life.service.report.BookkeepingBatchParseResult;
import com.pnkx.life.service.report.BookkeepingParseResult;
import com.pnkx.life.service.report.IntentDecision;
import com.pnkx.life.service.report.ReportDraft;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;

/** 装配期注册锁定输出 Schema；未注册的 schemaKey 在运行期一律拒绝。 */
@Configuration
public class ReportSchemasConfiguration {

    @Resource
    private OutputSchemaRegistry outputSchemaRegistry;

    @PostConstruct
    public void registerSchemas() {
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("report.v1", ReportDraft.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("intent.v1", IntentDecision.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("bookkeeping.single.v1", BookkeepingParseResult.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("bookkeeping.batch.v1", BookkeepingBatchParseResult.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("web.convert.v1",
                        com.pnkx.web.service.intent.dto.WebConvertPayload.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("diary.mood.v1",
                        com.pnkx.web.service.intent.dto.DiaryMoodPayload.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("finance.anomaly.v1",
                        com.pnkx.web.service.intent.dto.FinanceAnomalyPayload.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("intent.todo.v1",
                        com.pnkx.web.service.intent.dto.TodoParsePayload.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("intent.diary.v1",
                        com.pnkx.web.service.intent.dto.DiaryWritePayload.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("intent.note.v1",
                        com.pnkx.web.service.intent.dto.NoteParsePayload.class, 1));
        outputSchemaRegistry.register(
                new OutputSchemaRegistry.SchemaDefinition("intent.budget.v1",
                        com.pnkx.web.service.intent.dto.BudgetManagePayload.class, 1));
    }
}
