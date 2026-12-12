package com.pnkx.life.service;

import com.alibaba.fastjson2.JSON;
import com.pnkx.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Server-owned source fingerprints. Raw source rows never leave this service. */
@Service
public class SupplyDraftSnapshots {
    private final JdbcTemplate db;
    public SupplyDraftSnapshots(JdbcTemplate db) {this.db=db;}
    public record Target(String id,String name,String snapshot) {}

    public Target list(long id,String owner,boolean lock) {
        var rows=rows("select * from px_shopping_list where id=? and create_by=? and del_flag='0'"+(lock?" for update":""),id,owner);
        if(rows.size()!=1)throw new ServiceException("购物清单不存在或不属于本人，请重新查询");
        var items=rows("select * from px_shopping_item where list_id=? and del_flag='0' order by id limit 1001"+(lock?" for update":""),id);
        if(items.size()>1000)throw new ServiceException("清单商品超过1000条，请使用较小清单准备草稿");
        return new Target(Long.toString(id),Objects.toString(rows.getFirst().get("name"),""),hash(rows,items));
    }
    public Target recipe(long id,String owner,boolean lock) {
        var rows=rows("select * from px_recipe where id=? and create_by=? and del_flag='0'"+(lock?" for update":""),id,owner);
        if(rows.size()!=1)throw new ServiceException("菜谱不存在或不属于本人，请重新查询");
        var parts=rows("select * from px_recipe_ingredient where recipe_id=? and del_flag='0' order by id limit 201"+(lock?" for update":""),id);
        if(parts.size()>200)throw new ServiceException("菜谱配料超过200条，请使用较小菜谱准备草稿");
        return new Target(Long.toString(id),Objects.toString(rows.getFirst().get("title"),""),hash(rows,parts));
    }
    public void checkList(long id,String expected,String owner,boolean lock) {
        if(!list(id,owner,lock).snapshot().equals(expected))throw new ServiceException("购物清单或商品已变化，请重新查询并生成草稿");
    }
    public void checkRecipe(long id,String expected,String owner,boolean lock) {
        if(!recipe(id,owner,lock).snapshot().equals(expected))throw new ServiceException("菜谱或配料已变化，请重新查询并生成草稿");
    }
    public void checkItems(long listId,List<String> names) {
        var existing=db.queryForList("select name from px_shopping_item where list_id=? and del_flag='0' and fulfillment_state='needed'",listId);
        Set<String> pending=new HashSet<>();existing.forEach(row->pending.add(name(Objects.toString(row.get("name"),""))));
        Set<String> added=new HashSet<>();
        for(String value:names) {
            if(!added.add(name(value)))throw new ServiceException("草稿中有同名商品，请合并数量后重新生成");
            if(pending.contains(name(value)))throw new ServiceException("清单已有同名待购商品，请先核对已有数量；本轮不会自动合并或重复添加");
        }
    }
    public static String name(String value) {return value.strip().toLowerCase(Locale.ROOT);}
    private List<Map<String,Object>> rows(String sql,Object... args) {
        return db.query(sql,(rs,n)->{
            Map<String,Object> row=new TreeMap<>();var metadata=rs.getMetaData();
            for(int i=1;i<=metadata.getColumnCount();i++) {
                int type=metadata.getColumnType(i);
                // Preserve database wall time, independent of each JVM's default timezone.
                Object value=switch(type) {
                    case java.sql.Types.TIMESTAMP,java.sql.Types.TIMESTAMP_WITH_TIMEZONE,java.sql.Types.DATE,java.sql.Types.TIME -> rs.getString(i);
                    default -> rs.getObject(i);
                };
                row.put(metadata.getColumnLabel(i),value);
            }
            return row;
        },args);
    }
    private static String hash(Object... values) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.toJSONBytes(canonical(Arrays.asList(values)))));
        } catch(java.security.NoSuchAlgorithmException impossible) {throw new IllegalStateException(impossible);}
    }
    private static Object canonical(Object value) {
        if(value instanceof Map<?,?> map){var out=new TreeMap<String,Object>();map.forEach((k,v)->out.put(k.toString(),canonical(v)));return out;}
        if(value instanceof List<?> list)return list.stream().map(SupplyDraftSnapshots::canonical).toList();
        return value;
    }
}
