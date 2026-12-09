package com.pnkx.life.service;

import com.pnkx.common.utils.SecurityUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Bounded projections for the assistant. Owner predicates and soft-delete filters precede LIMIT. */
@Service
public class LifeSupplyQueryService {
    private final JdbcTemplate db;
    public LifeSupplyQueryService(JdbcTemplate db) {this.db=db;}

    public Object shopping(Map<String,Object> input) {
        String owner=owner(), keyword=text(input,"keyword",100),state=text(input,"state",16);
        Long list=id(input,"listId");
        if(!Set.of("all","needed","available","purchased").contains(state))throw new IllegalArgumentException();
        String sql="select i.id,i.list_id listId,left(l.name,100) listName,left(i.name,160) name,"
                +"left(i.quantity,100) quantity,i.fulfillment_state state,i.checked,"
                +"(char_length(i.name)>160 or char_length(i.quantity)>100 or char_length(l.name)>100) truncated "
                +"from px_shopping_item i join px_shopping_list l on l.id=i.list_id "
                +"where l.create_by=? and l.del_flag='0' and i.del_flag='0'";
        List<Object> args=new ArrayList<>(List.of(owner));
        if(list!=null){sql+=" and l.id=?";args.add(list);}
        if(!keyword.isEmpty()){sql+=" and i.name like ?";args.add("%"+keyword+"%");}
        if(!"all".equals(state)){sql+=" and i.fulfillment_state=?";args.add(state);}
        var result=page("shopping_query","本人清单内商品",sql+" order by l.id desc,i.sort_order asc,i.id desc",args,input);
        var lists=db.queryForList("select cast(id as char) id,left(name,100) name from px_shopping_list where create_by=? and del_flag='0' order by id desc limit 21",owner);
        result.put("listCandidates",lists.stream().limit(20).toList());result.put("listsHasMore",lists.size()>20);
        if(list!=null && !db.queryForList("select id from px_shopping_list where id=? and create_by=? and del_flag='0'",list,owner).isEmpty()) {
            try {result.put("list",new SupplyDraftSnapshots(db).list(list,owner,false));}
            catch(com.pnkx.common.exception.ServiceException unavailable){result.put("draftUnavailable",unavailable.getMessage());}
        }
        result.put("quantityBasis","数量保留原录入文本，不与库存单位直接换算或自动抵扣");return result;
    }

    public Object inventory(Map<String,Object> input) {
        String keyword=text(input,"keyword",100),category=text(input,"category",50),flag=text(input,"flag",16);
        if(!Set.of("all","low","soon","expired").contains(flag))throw new IllegalArgumentException();
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
        String sql="select id,left(name,160) name,left(unit,32) unit,left(category,50) category,"
                +"current_stock currentStock,low_stock_threshold lowStockThreshold,expiry_date expiryDate,"
                +"(char_length(name)>160 or char_length(unit)>32 or char_length(category)>50) truncated "
                +"from px_inventory_item where create_by=? and del_flag='0' and status='0'";
        List<Object> args=new ArrayList<>(List.of(owner()));
        if(!keyword.isEmpty()){sql+=" and name like ?";args.add("%"+keyword+"%");}
        if(!category.isEmpty()){sql+=" and category=?";args.add(category);}
        switch(flag) {
            case "low" -> sql+=" and low_stock_threshold>0 and current_stock<=low_stock_threshold";
            case "soon" -> {sql+=" and expiry_date>=? and expiry_date<=?";args.add(today);args.add(today.plusDays(30));}
            case "expired" -> {sql+=" and expiry_date<?";args.add(today);}
        }
        var result=page("inventory_query","本人有效库存",sql+" order by expiry_date is null,expiry_date asc,id desc",args,input);
        result.put("asOfDate",today.toString());result.put("soonDays",30);return result;
    }

    public Object recipes(Map<String,Object> input) {
        String owner=owner(),keyword=text(input,"keyword",100);Long id=id(input,"recipeId");
        String sql="select id,left(title,160) title,servings,(char_length(title)>160) truncated from px_recipe where create_by=? and del_flag='0'";
        List<Object> args=new ArrayList<>(List.of(owner));
        if(id!=null){sql+=" and id=?";args.add(id);}
        if(!keyword.isEmpty()){sql+=" and title like ?";args.add("%"+keyword+"%");}
        var result=page("recipe_query","本人菜谱",sql+" order by id desc",args,input);
        if(id!=null && !((List<?>)result.get("items")).isEmpty()) {
            // Recheck the parent owner inside the ingredient query; do not fetch an arbitrary recipe's ingredients.
            var ingredients=db.queryForList("select g.id,left(g.name,120) name,left(g.quantity,100) quantity,"
                    +"(char_length(g.name)>120 or char_length(g.quantity)>100) truncated "
                    +"from px_recipe_ingredient g join px_recipe r on r.id=g.recipe_id "
                    +"where r.id=? and r.create_by=? and r.del_flag='0' and g.del_flag='0' order by g.id limit 21",id,owner);
            result.put("ingredients",ingredients.stream().limit(20).toList());result.put("ingredientsHasMore",ingredients.size()>20);
            try {result.put("recipeSnapshot",new SupplyDraftSnapshots(db).recipe(id,owner,false).snapshot());}
            catch(com.pnkx.common.exception.ServiceException unavailable){result.put("draftUnavailable",unavailable.getMessage());}
        }
        result.put("quantityBasis","配料数量为原始文本，份数仅作参考；不自动换算或扣减库存");return result;
    }

    public Object meals(Map<String,Object> input) {
        String start=text(input,"startDate",10),end=text(input,"endDate",10),type=text(input,"mealType",8);
        LocalDate from=LocalDate.parse(start),to=LocalDate.parse(end);
        if(to.isBefore(from)||ChronoUnit.DAYS.between(from,to)>90||!Set.of("all","1","2","3","4").contains(type))throw new IllegalArgumentException();
        String sql="select m.id,m.plan_date planDate,m.meal_type mealType,left(m.title,160) title,m.servings,"
                +"r.id recipeId,left(r.title,160) recipeTitle,(r.id is not null) recipeAvailable,"
                +"(char_length(m.title)>160 or char_length(r.title)>160) truncated "
                +"from px_meal_plan m left join px_recipe r on r.id=m.recipe_id and r.create_by=m.create_by and r.del_flag='0' "
                +"where m.create_by=? and m.del_flag='0' and m.plan_date>=? and m.plan_date<=?";
        List<Object> args=new ArrayList<>(List.of(owner(),from,to));
        if(!"all".equals(type)){sql+=" and m.meal_type=?";args.add(Integer.parseInt(type));}
        return page("meal_query","本人餐饮计划",sql+" order by m.plan_date,m.meal_type,m.sort_order,m.id",args,input);
    }

    private Map<String,Object> page(String source,String scope,String sql,List<Object> args,Map<String,Object> input) {
        int page=integer(input,"page",1,50),size=integer(input,"pageSize",1,20);
        args.add(size+1);args.add((page-1)*size);
        var rows=db.queryForList(sql+" limit ? offset ?",args.toArray());
        Map<String,Object> result=new LinkedHashMap<>();result.put("source",source);result.put("scope",scope);
        result.put("items",rows.stream().limit(size).map(this::project).toList());result.put("page",page);result.put("pageSize",size);result.put("hasMore",rows.size()>size);
        return result;
    }
    private Map<String,Object> project(Map<String,Object> row) {
        Map<String,Object> out=new LinkedHashMap<>();
        row.forEach((key,value)->{
            Object safe=value;
            if(value instanceof java.sql.Date date)safe=date.toLocalDate().toString();
            if((key.equalsIgnoreCase("truncated")||key.equalsIgnoreCase("recipeAvailable"))&&value instanceof Number n)safe=n.intValue()!=0;
            out.put(key,safe);
        });
        return out;
    }
    private String owner() {
        String owner=SecurityUtils.getUserId();if(owner==null||owner.isBlank())throw new IllegalArgumentException();return owner;
    }
    private static String text(Map<String,Object> input,String key,int max) {
        if(!(input.get(key) instanceof String value)||value.length()>max)throw new IllegalArgumentException();return value.trim();
    }
    private static Long id(Map<String,Object> input,String key) {
        String value=text(input,key,19);if(value.isEmpty())return null;
        if(!value.matches("[1-9][0-9]{0,18}"))throw new IllegalArgumentException();return Long.parseLong(value);
    }
    private static int integer(Map<String,Object> input,String key,int min,int max) {
        if(!(input.get(key) instanceof Number n)||n.doubleValue()!=n.intValue()||n.intValue()<min||n.intValue()>max)throw new IllegalArgumentException();return n.intValue();
    }
}
