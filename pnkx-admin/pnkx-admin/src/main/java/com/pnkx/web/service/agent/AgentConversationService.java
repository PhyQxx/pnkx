package com.pnkx.web.service.agent;

import com.alibaba.fastjson2.*;
import com.pnkx.ai.*;
import com.pnkx.common.exception.ServiceException;
import io.agentscope.core.message.*;
import io.agentscope.core.model.*;
import io.agentscope.core.state.*;
import io.agentscope.core.tool.*;
import io.agentscope.core.util.JsonUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import reactor.core.publisher.*;
import reactor.core.scheduler.Schedulers;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.*;

/** Durable AgentState with short SQL transactions, per-session leases and clear-generation fencing. */
@Service
public class AgentConversationService {
    public static class Failure extends RuntimeException {public Failure(String message){super(message);}}
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final AgentContextCompactor compactor;
    @Value("${ai.agent.conversation.enabled:false}") private boolean enabled;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private AiFeatureConfigService features;
    public AgentConversationService(JdbcTemplate db,PlatformTransactionManager manager,AgentContextCompactor compactor) {
        this.db=db;this.tx=new TransactionTemplate(manager);this.compactor=compactor;
    }
    public boolean enabled(){return features==null?enabled:features.current().conversationEnabled();}
    public boolean enabled(AiRequestContext context){return features==null?enabled:features.forRequest(context).conversationEnabled();}

    public LifeAssistantAgent.PlanReply call(AiRequestContext context,Long modelId,String mode,String question,
                                              String requestedPlanId,Function<Turn,LifeAssistantAgent.PlanReply> action) {
        validate(context.userId(),context.sessionId());validateId(context.turnId());
        if(question==null||question.isBlank()||question.length()>12000)throw new Failure("请输入1至12000字的问题");
        String fingerprint=hash(JSON.toJSONString(Arrays.asList(modelId,mode,question,requestedPlanId)));
        Turn turn;
        try {turn=begin(context,fingerprint,question);}
        catch(Failure failure){throw failure;}
        catch(Exception unavailable){throw new Failure("会话状态读取失败，请稍后重试");}
        if(turn.cached!=null)return turn.cached;
        try {
            LifeAssistantAgent.PlanReply reply=action.apply(turn);
            finish(turn,reply);
            return reply;
        } catch(Exception error) {
            fail(turn);
            if(error instanceof Failure failure)throw failure;
            throw new Failure("本轮会话未完成，请重试或发起新请求；不会自动重放工具操作");
        } finally {turn.closed=true;}
    }

    private Turn begin(AiRequestContext context,String fingerprint,String question) {
        return tx.execute(status->{
            context.remaining();ensureRow(context.userId(),context.sessionId());
            var row=locked(context.userId(),context.sessionId());
            if (((Number)row.get("epoch")).longValue() > 0) throw new Failure("该会话已清空，请新建会话后继续");
            var receipts=db.queryForList("select input_hash,status,response_json from px_ai_agent_turn where owner_id=? and session_id=? and turn_id=?",
                    context.userId(),context.sessionId(),context.turnId());
            if(!receipts.isEmpty()) {
                var receipt=receipts.get(0);
                if(!fingerprint.equals(receipt.get("input_hash")))throw new Failure("请求编号已用于其他内容，请重新发送");
                if("succeeded".equals(receipt.get("status"))) {
                    JSONObject reply=JSON.parseObject((String)receipt.get("response_json"));
                    return new Turn(context,null,0,question,null,null,
                            new LifeAssistantAgent.PlanReply(reply.getString("text"),reply.getJSONObject("plan")));
                }
                throw new Failure("cleared".equals(receipt.get("status"))?"该请求所属会话已清空，请重新发送":
                        "running".equals(receipt.get("status"))&&truth(row.get("leased"))?"该请求仍在处理中，请稍后查看":
                        "该请求未完成，请使用新请求编号重新发送");
            }
            if(truth(row.get("leased")))throw new Failure("当前会话正在处理另一条请求，请稍后再试");
            String token=UUID.randomUUID().toString();long epoch=((Number)row.get("epoch")).longValue();
            long micros=Math.min(3600000000L,context.remaining().toMillis()*1000+30000000L);
            db.update("update px_ai_agent_session set lease_token=?,lease_until=timestampadd(MICROSECOND,?,now(6)),active_turn_id=?,update_time=now(6) where owner_id=? and session_id=?",
                    token,micros,context.turnId(),context.userId(),context.sessionId());
            db.update("insert into px_ai_agent_turn(owner_id,session_id,turn_id,epoch,input_hash,status) values(?,?,?,?,?,'running')",
                    context.userId(),context.sessionId(),context.turnId(),epoch,fingerprint);
            long displayCursor = db.queryForObject("select coalesce(max(id),0) from px_ai_chat_message where owner_id=? and session_id=?",
                    Long.class,context.userId(),context.sessionId());
            AgentState state=row.get("state_json")==null?bootstrap(context,question):
                    JsonUtils.getJsonCodec().fromJson((String)row.get("state_json"),AgentState.class);
            if (row.get("state_json") != null) mergeDisplay(context,state,((Number)row.get("display_cursor")).longValue(),displayCursor);
            if (!context.userId().equals(state.getUserId()) || !context.sessionId().equals(state.getSessionId()))
                throw new Failure("会话状态归属校验失败");
            Turn turn = new Turn(context,token,epoch,question,state,(String)row.get("last_plan_id"),null);
            turn.displayCursor = displayCursor;
            return turn;
        });
    }

    private AgentState bootstrap(AiRequestContext context,String question) {
        // Display history is untrusted USER/ASSISTANT data, never a source of tool results or SYSTEM rules.
        var rows=db.queryForList("select role,content from px_ai_chat_message where owner_id=? and session_id=? and (turn_id is null or turn_id<>?) order by id desc limit 20",
                context.userId(),context.sessionId(),context.turnId());
        Collections.reverse(rows);
        return AgentState.builder().userId(context.userId()).sessionId(context.sessionId())
                .context(AiMessages.history(rows)).build();
    }

    private void mergeDisplay(AiRequestContext context,AgentState state,long cursor,long through) {
        var rows=db.queryForList("select m.role,m.content from px_ai_chat_message m where m.owner_id=? and m.session_id=? and m.id>? and m.id<=?"
                +" and (m.turn_id is null or m.turn_id<>?) and not exists(select 1 from px_ai_agent_turn t where t.owner_id=m.owner_id and t.session_id=m.session_id and t.turn_id=m.turn_id and t.status='succeeded') order by m.id limit 65",
                context.userId(),context.sessionId(),cursor,through,context.turnId());
        if(rows.size()>64)throw new Failure("待同步历史较多，请新建会话后继续");
        for(var row:rows) {
            MsgRole role="user".equals(row.get("role"))?MsgRole.USER:MsgRole.ASSISTANT;
            state.contextMutable().add(Msg.builder().role(role).textContent((String)row.get("content")).build());
        }
    }

    private void finish(Turn turn,LifeAssistantAgent.PlanReply reply) {
        if(reply==null||reply.text()==null||reply.text().length()>50000)throw new Failure("回复未完成或过长，请缩小问题范围后重试");
        AgentState snapshot;
        if(turn.completed) snapshot=turn.stage.get(turn.context.userId(),turn.context.sessionId(),"agent_state",AgentState.class)
                .orElseThrow(()->new Failure("会话状态未生成"));
        else {
            snapshot=copy(turn.baseline);
            snapshot.contextMutable().add(Msg.builder().role(MsgRole.USER).textContent(turn.question).build());
            snapshot.contextMutable().add(Msg.builder().role(MsgRole.ASSISTANT).textContent(reply.text()).build());
        }
        snapshot.contextMutable().removeIf(AgentContextCompactor::isSummary);
        String state=JsonUtils.getJsonCodec().toJson(snapshot);
        if(state.length()>1500000)throw new Failure("会话状态过大，请新建会话后继续");
        String response=new JSONObject().fluentPut("text",reply.text()).fluentPut("plan",reply.plan()).toJSONString();
        tx.execute(status->{
            // The lease includes a short commit grace period; no new model/tool work is allowed after its AI deadline.
            assertLease(turn,true);
            writeDisplay(turn,"user",turn.question,null);
            writeDisplay(turn,"assistant",reply.text(),reply.plan()==null?null:reply.plan().getString("id"));
            if(turn.archive!=null)db.update("insert into px_ai_agent_archive(id,owner_id,session_id,messages_json) values(?,?,?,?)",
                    UUID.randomUUID().toString(),turn.context.userId(),turn.context.sessionId(),turn.archive);
            db.update("update px_ai_agent_session set state_json=?,display_cursor=?,state_version=state_version+1,last_plan_id=coalesce(?,last_plan_id),lease_token=null,lease_until=null,active_turn_id=null,update_time=now(6) where owner_id=? and session_id=?",
                    state,turn.displayCursor,reply.plan()==null?null:reply.plan().getString("id"),turn.context.userId(),turn.context.sessionId());
            db.update("update px_ai_agent_turn set status='succeeded',response_json=? where owner_id=? and session_id=? and turn_id=? and epoch=?",
                    response,turn.context.userId(),turn.context.sessionId(),turn.context.turnId(),turn.epoch);
            return null;
        });
    }

    private void writeDisplay(Turn turn,String role,String content,String planId) {
        db.update("insert into px_ai_chat_message(owner_id,session_id,role,content,plan_id,turn_id) values(?,?,?,?,?,?)"
                +" on duplicate key update content=VALUES(content),plan_id=VALUES(plan_id)",
                turn.context.userId(),turn.context.sessionId(),role,content,planId,turn.context.turnId());
    }

    private void fail(Turn turn) {
        try {tx.execute(status->{
            var row=locked(turn.context.userId(),turn.context.sessionId());
            if(turn.token.equals(row.get("lease_token"))&&turn.epoch==((Number)row.get("epoch")).longValue()) {
                db.update("update px_ai_agent_turn set status='failed' where owner_id=? and session_id=? and turn_id=? and status='running'",
                        turn.context.userId(),turn.context.sessionId(),turn.context.turnId());
                db.update("update px_ai_agent_session set lease_token=null,lease_until=null,active_turn_id=null where owner_id=? and session_id=?",
                        turn.context.userId(),turn.context.sessionId());
            }return null;
        });}catch(Exception ignored){ /* a dead process is fenced by lease expiry */ }
    }

    public <T> T historyWrite(String owner,String session,String turnId,Supplier<T> action) {
        validate(owner,session);
        return tx.execute(status->{
            if(enabled())ensureRow(owner,session);
            var gates=db.queryForList("select epoch from px_ai_agent_session where owner_id=? and session_id=? for update",owner,session);
            if(!gates.isEmpty()) {
                if (((Number)gates.get(0).get("epoch")).longValue() > 0) throw new Failure("会话已清空，旧消息不能写回历史");
                if(turnId==null)throw new Failure("请更新聊天客户端后重试，消息缺少请求编号");
                validateId(turnId);
                var rows=db.queryForList("select status from px_ai_agent_turn where owner_id=? and session_id=? and turn_id=?",owner,session,turnId);
                if(!rows.isEmpty()&&"cleared".equals(rows.get(0).get("status")))throw new Failure("会话已清空，旧请求不能写回历史");
            }
            return action.get();
        });
    }

    public int clear(String owner,String session,IntSupplier clearDisplay) {
        validate(owner,session);
        return tx.execute(status->{
            if (!enabled() && db.queryForList("select epoch from px_ai_agent_session where owner_id=? and session_id=?",owner,session).isEmpty())
                return clearDisplay.getAsInt();
            ensureRow(owner,session);locked(owner,session);
            db.update("update px_ai_agent_session set epoch=epoch+1,state_version=state_version+1,state_json=null,last_plan_id=null,lease_token=null,lease_until=null,active_turn_id=null,update_time=now(6) where owner_id=? and session_id=?",owner,session);
            db.update("update px_ai_agent_turn set status='cleared',response_json=null where owner_id=? and session_id=?",owner,session);
            db.update("delete from px_ai_agent_archive where owner_id=? and session_id=?",owner,session);
            return clearDisplay.getAsInt();
        });
    }

    /** Called inside a plan's transaction: clear and draft creation cannot cross the same session lock. */
    public void guardDraftWrite(AiRequestContext context) {
        if(!enabled(context))return;
        var row=locked(context.userId(),context.sessionId());
        if(!context.turnId().equals(row.get("active_turn_id"))||!truth(row.get("leased")))
            throw new Failure("会话已清空或请求已结束，不能继续生成草稿");
    }

    private void assertLease(Turn turn,boolean lock) {
        var row=lock?locked(turn.context.userId(),turn.context.sessionId()):
                db.queryForMap("select epoch,lease_token,lease_until>now(6) as leased from px_ai_agent_session where owner_id=? and session_id=?",
                        turn.context.userId(),turn.context.sessionId());
        if(turn.closed||!turn.token.equals(row.get("lease_token"))||turn.epoch!=((Number)row.get("epoch")).longValue()||!truth(row.get("leased")))
            throw new Failure("会话已清空或请求租约已失效，请重新发送");
    }
    private void ensureRow(String owner,String session){db.update("insert ignore into px_ai_agent_session(owner_id,session_id) values(?,?)",owner,session);}
    private Map<String,Object> locked(String owner,String session){return db.queryForMap("select *,lease_until>now(6) as leased from px_ai_agent_session where owner_id=? and session_id=? for update",owner,session);}
    private static boolean truth(Object value){return Boolean.TRUE.equals(value)||value instanceof Number n&&n.intValue()!=0;}
    private static void validate(String owner,String session){validateId(owner);validateId(session);}
    private static void validateId(String value){if(value==null||!value.matches("[A-Za-z0-9_-]{1,64}"))throw new Failure("用户、会话或请求编号无效");}
    private static String hash(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
    private static AgentState copy(AgentState state){return JsonUtils.getJsonCodec().fromJson(JsonUtils.getJsonCodec().toJson(state),AgentState.class);}

    public final class Turn {
        final AiRequestContext context;
        final String token;
        final long epoch;
        final String question;
        final String lastPlanId;
        final LifeAssistantAgent.PlanReply cached;
        final InMemoryAgentStateStore stage=new InMemoryAgentStateStore();
        AgentState baseline;
        String archive;
        long displayCursor;
        boolean completed;
        volatile boolean closed;
        Turn(AiRequestContext context,String token,long epoch,String question,AgentState state,String lastPlanId,LifeAssistantAgent.PlanReply cached) {
            this.context=context;this.token=token;this.epoch=epoch;this.question=question;this.baseline=state;this.lastPlanId=lastPlanId;this.cached=cached;
        }
        public AgentStateStore store(){return stage;}
        public String lastPlanId(){return lastPlanId;}
        public void prepare(Model model) {
            assertLease(this,false);
            archive=compactor.prepare(baseline,model,context,question);
            stage.save(context.userId(),context.sessionId(),"agent_state",copy(baseline));
        }
        public void completed(){completed=true;}
        public Model model(Model delegate) {
            return new Model() {
                public String getModelName(){return delegate.getModelName();}
                public Flux<ChatResponse> stream(List<Msg> messages,List<ToolSchema> tools,GenerateOptions options) {
                    return Mono.fromRunnable(()->{context.remaining();assertLease(Turn.this,false);})
                            .subscribeOn(Schedulers.boundedElastic()).thenMany(Flux.defer(()->delegate.stream(messages,tools,options)));
                }
            };
        }
        public AgentTool tool(AgentTool delegate) {
            return new AgentTool() {
                public String getName(){return delegate.getName();}
                public String getDescription(){return delegate.getDescription();}
                public Map<String,Object> getParameters(){return delegate.getParameters();}
                public boolean isReadOnly(){return delegate.isReadOnly();}
                public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
                    return Mono.fromRunnable(()->{context.remaining();assertLease(Turn.this,false);})
                            .subscribeOn(Schedulers.boundedElastic()).then(Mono.defer(()->delegate.callAsync(param)));
                }
            };
        }
    }
}
