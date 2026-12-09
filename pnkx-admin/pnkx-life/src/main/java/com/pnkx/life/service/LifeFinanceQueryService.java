package com.pnkx.life.service;

import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.service.impl.BookkeepingDuplicates;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Owner-scoped, read-only ledger projections; never expose balances, images or raw transaction references. */
@Service
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
public class LifeFinanceQueryService {
    private static final ZoneId ZONE=ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String JOIN=" from px_bookkeeping_record r left join px_bookkeeping_classification c on c.id=r.type and c.create_by=r.create_by and c.del_flag=0"
            +" left join px_bookkeeping_account a on a.id=r.account and a.create_by=r.create_by and a.del_flag=0"
            +" left join px_bookkeeping_account oa on oa.id=r.other_account and oa.create_by=r.create_by and oa.del_flag=0";
    private static final String DIRECTION="case when r.type=0 then 'transfer' when c.type_difference='0' then 'income' when c.type_difference='1' then 'expense' else 'unknown' end";
    private final JdbcTemplate db;
    public LifeFinanceQueryService(JdbcTemplate db){this.db=db;}
    private record Scope(String where,List<Object> args,String start,String end) {}

    public Object query(Map<String,Object> input) {
        Scope scope=scope(input);int page=integer(input,"page",1,50),size=integer(input,"pageSize",1,20);
        List<Object> args=new ArrayList<>(scope.args());args.add(size+1);args.add((page-1)*size);
        var rows=db.queryForList("select cast(r.id as char) id,date_format(r.pay_time,'%Y-%m-%d %H:%i:%s') payTime,r.money amount,"
                +DIRECTION+" direction,cast(c.id as char) categoryId,left(c.type_name,100) categoryName,"
                +"cast(a.id as char) accountId,left(a.account_name,100) accountName,cast(oa.id as char) toAccountId,left(oa.account_name,100) toAccountName"
                +JOIN+scope.where()+" order by r.pay_time desc,r.id desc limit ? offset ?",args.toArray());
        var out=summary(scope,"bookkeeping_query");out.put("items",rows.stream().limit(size).map(LifeFinanceQueryService::moneyStrings).toList());
        out.put("page",page);out.put("pageSize",size);out.put("hasMore",rows.size()>size);
        out.put("truncated",rows.size()>size||Boolean.TRUE.equals(out.get("categoriesTruncated")));return out;
    }

    public Object monthly(String month) {
        YearMonth period=YearMonth.parse(month);
        return summary(scope(Map.of("startDate",period.atDay(1).toString(),"endDate",period.atEndOfMonth().toString(),
                "direction","all","categoryId","","accountId","","keyword","")),"spending_query");
    }

    public Object options(Map<String,Object> input) {
        String kind=text(input,"kind",16),direction=text(input,"direction",16),keyword=text(input,"keyword",100);
        if(!Set.of("categories","accounts").contains(kind)||!Set.of("all","income","expense").contains(direction))throw new IllegalArgumentException();
        int page=integer(input,"page",1,50),size=integer(input,"pageSize",1,20);
        String sql;List<Object> args=new ArrayList<>(List.of(owner()));
        if("categories".equals(kind)) {
            sql="select cast(c.id as char) id,left(c.type_name,100) name,c.type_difference directionCode,"
                    +"cast(p.id as char) parentId,left(p.type_name,100) parentName from px_bookkeeping_classification c"
                    +" left join px_bookkeeping_classification p on p.id=c.type_parent_id and p.create_by=c.create_by and p.del_flag=0"
                    +" where c.create_by=? and c.del_flag=0 and c.type_level='1' and c.type_difference in ('0','1')";
            if(!keyword.isEmpty()){sql+=" and c.type_name like ?";args.add("%"+keyword+"%");}
            if(!"all".equals(direction)){sql+=" and c.type_difference=?";args.add("income".equals(direction)?"0":"1");}
            sql+=" order by c.order_num,c.id";
        }else{
            if(!"all".equals(direction))throw new IllegalArgumentException("账户候选不接受收支类型筛选");
            sql="select cast(id as char) id,left(account_name,100) name from px_bookkeeping_account where create_by=? and del_flag=0";
            if(!keyword.isEmpty()){sql+=" and account_name like ?";args.add("%"+keyword+"%");}sql+=" order by id";
        }
        args.add(size+1);args.add((page-1)*size);var rows=db.queryForList(sql+" limit ? offset ?",args.toArray());
        return Map.of("source","bookkeeping_options","scope","本人有效候选","kind",kind,"items",rows.stream().limit(size).toList(),
                "page",page,"pageSize",size,"hasMore",rows.size()>size,"namesMaxChars",100);
    }

    public Object duplicates(Map<String,Object> input) {
        String start=text(input,"startDate",10),end=text(input,"endDate",10),keyword=text(input,"keyword",100);
        Scope scope=scope(Map.of("startDate",start,"endDate",end,"keyword",keyword,"direction","all","categoryId","","accountId",""));
        var rows=db.query("select r.id,r.money,date_format(r.pay_time,'%Y-%m-%d %H:%i:%s') payTime,r.remark,r.create_by"
                +JOIN+scope.where()+" and (r.type is null or r.type<>0) order by r.pay_time desc,r.id desc limit 1001",(rs,n)->{
                    var record=new PxBookkeepingRecord();record.setId(rs.getLong("id"));record.setMoney(rs.getBigDecimal("money"));
                    String time=rs.getString("payTime");
                    record.setPayTime(time==null?null:Date.from(LocalDateTime.parse(time,TIME).atZone(ZONE).toInstant()));
                    record.setRemark(rs.getString("remark"));record.setCreateBy(rs.getString("create_by"));return record;
                },scope.args().toArray());
        var scanned=rows.stream().limit(1000).toList();var groups=BookkeepingDuplicates.group(scanned,ZONE);
        var views=groups.stream().limit(10).map(group -> Map.of("reason",group.reason(),"groupSize",group.records().size(),
                "records",group.records().stream().limit(10).map(record->{
                    Map<String,Object> view=new LinkedHashMap<>();view.put("id",record.getId().toString());
                    view.put("amount",record.getMoney()==null?null:record.getMoney().toPlainString());
                    view.put("payTime",record.getPayTime()==null?null:TIME.format(record.getPayTime().toInstant().atZone(ZONE)));return view;
                }).toList(),"recordsTruncated",group.records().size()>10)).toList();
        return Map.of("source","bookkeeping_duplicates","scope","本人未删除、非转账账单","startDate",start,"endDate",end,
                "scannedCount",scanned.size(),"scanTruncated",rows.size()>1000,"groups",views,"groupsTruncated",groups.size()>10,
                "notice","仅为已扫描账单中的疑似重复候选，不代表已确认重复，不会删除账单；截断时请缩小日期或关键词范围");
    }

    private Map<String,Object> summary(Scope scope,String source) {
        var totals=db.queryForMap("select count(*) recordCount,coalesce(sum(case when r.type<>0 and c.type_difference='0' then r.money else 0 end),0) income,"
                +"coalesce(sum(case when r.type<>0 and c.type_difference='1' then r.money else 0 end),0) expense,"
                +"coalesce(sum(case when r.type=0 then 1 else 0 end),0) transferCount,"
                +"coalesce(sum(case when r.type=0 then r.money else 0 end),0) transferAmount,"
                +"coalesce(sum(case when r.money is null then 1 else 0 end),0) missingAmountCount,"
                +"coalesce(sum(case when (r.type is null or r.type<>0) and (c.id is null or c.type_difference not in ('0','1') or c.type_difference is null or r.money is null) then 1 else 0 end),0) unclassifiedCount"
                +JOIN+scope.where(),scope.args().toArray());
        var categories=db.queryForList("select cast(c.id as char) categoryId,left(c.type_name,100) categoryName,c.type_difference directionCode,sum(r.money) amount,count(*) recordCount"
                +JOIN+scope.where()+" and r.type<>0 and r.money is not null and c.type_difference in ('0','1') group by c.id,c.type_name,c.type_difference order by sum(r.money) desc,c.id limit 21",scope.args().toArray());
        Map<String,Object> out=new LinkedHashMap<>(moneyStrings(totals));out.put("source",source);out.put("scope","本人未删除账单");
        out.put("startDate",scope.start());out.put("endDate",scope.end());out.put("unit","元（沿用账本口径，无独立币种字段）");
        out.put("categories",categories.stream().limit(20).map(LifeFinanceQueryService::moneyStrings).toList());out.put("categoriesTruncated",categories.size()>20);
        out.put("totalsComplete",true);out.put("truncated",categories.size()>20);out.put("basis","汇总覆盖全部同条件记录，转账不计收支；失效或非本人分类、缺失金额不推断收支，计入未分类数量");return out;
    }
    private Scope scope(Map<String,Object> input) {
        String start=text(input,"startDate",10),end=text(input,"endDate",10),direction=text(input,"direction",16),keyword=text(input,"keyword",100);
        LocalDate from=LocalDate.parse(start),to=LocalDate.parse(end);
        if(to.isBefore(from)||ChronoUnit.DAYS.between(from,to)>90||!Set.of("all","income","expense","transfer").contains(direction))throw new IllegalArgumentException();
        Long category=id(input,"categoryId"),account=id(input,"accountId");
        String where=" where r.create_by=? and r.del_flag=0 and r.pay_time>=? and r.pay_time<?";
        List<Object> args=new ArrayList<>(List.of(owner(),start,to.plusDays(1).toString()));
        if(!keyword.isEmpty()){where+=" and (r.remark like ? or c.type_name like ? or a.account_name like ? or oa.account_name like ?)";for(int i=0;i<4;i++)args.add("%"+keyword+"%");}
        if(category!=null){where+=" and c.id=?";args.add(category);}
        if(account!=null){where+=" and (a.id=? or oa.id=?)";args.add(account);args.add(account);}
        if("transfer".equals(direction))where+=" and r.type=0";
        else if(!"all".equals(direction)){where+=" and r.type<>0 and c.type_difference=?";args.add("income".equals(direction)?"0":"1");}
        return new Scope(where,args,start,end);
    }
    private static Map<String,Object> moneyStrings(Map<String,Object> row) {
        Map<String,Object> out=new LinkedHashMap<>();row.forEach((key,value)->out.put(key,value instanceof BigDecimal number?number.toPlainString():value));return out;
    }
    private static String owner(){String value=SecurityUtils.getUserId();if(value==null||value.isBlank())throw new IllegalArgumentException();return value;}
    private static String text(Map<String,Object> input,String key,int max){if(!(input.get(key) instanceof String value)||value.length()>max)throw new IllegalArgumentException();return value.trim();}
    private static Long id(Map<String,Object> input,String key){String value=text(input,key,19);if(value.isEmpty())return null;if(!value.matches("[1-9][0-9]{0,18}"))throw new IllegalArgumentException();return Long.parseLong(value);}
    private static int integer(Map<String,Object> input,String key,int min,int max){if(!(input.get(key) instanceof Number n)||n.doubleValue()!=n.intValue()||n.intValue()<min||n.intValue()>max)throw new IllegalArgumentException();return n.intValue();}
}
