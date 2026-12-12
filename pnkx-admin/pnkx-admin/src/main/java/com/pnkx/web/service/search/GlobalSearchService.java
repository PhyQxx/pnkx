package com.pnkx.web.service.search;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.pnkx.blog.domain.vo.PxArticleVo;
import com.pnkx.blog.service.IPxArticleService;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.life.domain.po.PxBook;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.domain.po.PxCommemorationDay;
import com.pnkx.life.domain.po.PxDiary;
import com.pnkx.life.domain.po.PxInventoryItem;
import com.pnkx.life.domain.po.PxMedicine;
import com.pnkx.life.domain.po.PxNote;
import com.pnkx.life.domain.po.PxRecipe;
import com.pnkx.life.domain.po.PxShoppingList;
import com.pnkx.life.domain.po.PxToDo;
import com.pnkx.life.domain.po.PxWebArticle;
import com.pnkx.life.service.IPxBookService;
import com.pnkx.life.service.IPxBookkeepingRecordService;
import com.pnkx.life.service.IPxCommemorationDayService;
import com.pnkx.life.service.IPxDiaryService;
import com.pnkx.life.service.IPxInventoryService;
import com.pnkx.life.service.IPxMedicineService;
import com.pnkx.life.service.IPxNoteService;
import com.pnkx.life.service.IPxRecipeService;
import com.pnkx.life.service.IPxShoppingListService;
import com.pnkx.life.service.IPxToDoService;
import com.pnkx.life.service.IPxWebArticleService;
import com.pnkx.life.service.webarticle.WebArticleUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 跨模块统一搜索：PC 顶栏、移动端 /m/search 与 AI 统一搜索共用同一份查询与归一化。
 * <p>
 * 每类最多取 10 条，归一为 {type,id,title,subtitle,route,appRoute,createdAt,tags}；
 * 结果只含当前权限范围内的数据。
 *
 * @author PHY
 */
@Service
public class GlobalSearchService {

    /** 支持的模块类型；顺序即无指定类型时的检索顺序 */
    public static final Set<String> TYPES = Set.of("article", "todo", "diary", "note", "bookkeeping",
            "commemoration", "recipe", "shopping", "book", "medicine", "webArticle", "inventory");

    @Resource
    private IPxArticleService pxArticleService;
    @Resource
    private IPxToDoService pxToDoService;
    @Resource
    private IPxBookkeepingRecordService pxBookkeepingRecordService;
    @Resource
    private IPxDiaryService pxDiaryService;
    @Resource
    private IPxNoteService noteService;
    @Resource
    private IPxCommemorationDayService commemorationDayService;
    @Resource
    private IPxRecipeService recipeService;
    @Resource
    private IPxShoppingListService shoppingListService;
    @Resource
    private IPxBookService bookService;
    @Resource
    private IPxMedicineService medicineService;
    @Resource
    private IPxWebArticleService webArticleService;
    @Resource
    private IPxInventoryService inventoryService;

    /**
     * 跨模块搜索
     *
     * @param q         关键词，为空时返回空列表
     * @param type      限定模块类型，为空或 all 表示全部
     * @param startDate 创建日期起（含）yyyy-MM-dd，可空
     * @param endDate   创建日期止（含）yyyy-MM-dd，可空
     * @param tag       标签包含，可空
     * @return 归一化后的搜索结果
     */
    public List<JSONObject> search(String q, String type, String startDate, String endDate, String tag) {
        String keyword = q == null ? "" : q.trim();
        if (keyword.isEmpty()) return new ArrayList<>();
        String userId = SecurityUtils.getUserId();
        List<JSONObject> results = new ArrayList<>();

        if (matchesType(type, "article")) {
            PxArticleVo query = new PxArticleVo();
            query.setSearchValue(keyword);
            query.setCreateBy(userId);
            pxArticleService.selectPxArticleNotContent(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "article", item.getId(), item.getTitle(), "博客文章",
                            "/blog/article", "/pages_blog/article/detail?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "todo")) {
            PxToDo query = new PxToDo();
            query.setSearchValue(keyword);
            pxToDoService.selectPxToDoList(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "todo", item.getId(), item.getContent(), item.getLabel(),
                            "/mytool/todo", "/pages_life/todo/edit?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "diary")) {
            pxDiaryService.retrieval(keyword).stream().limit(10).forEach(item -> {
                // 日记表单不写 title，绝大多数行标题为空，用正文摘要兜底避免搜索结果空白
                String title = StringUtils.isNotBlank(item.getTitle())
                        ? item.getTitle() : diaryExcerpt(item.getContent());
                addSearchResult(results, "diary", item.getId(), title,
                        DateUtils.parseDateToStr("yyyy-MM-dd", item.getDate()),
                        "/mytool/diary", "/pages_life/diary/edit?id=" + item.getId(), item, startDate, endDate, tag);
            });
        }
        if (matchesType(type, "note")) {
            noteService.searchNotes(userId, keyword, null, 10).forEach(item ->
                    addSearchResult(results, "note", item.getId(), item.getTitle(), "笔记",
                            "/note", "/pages_life/note/detail?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "bookkeeping")) {
            PxBookkeepingRecord query = new PxBookkeepingRecord();
            query.setSearchValue(keyword);
            pxBookkeepingRecordService.selectPxBookkeepingRecordAll(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "bookkeeping", item.getId(), "¥" + item.getMoney(), item.getRemark(),
                            "/mytool/bookkeeping/record", "/pages_life/bookkeeping/record/index", item, startDate, endDate, tag));
        }
        if (matchesType(type, "commemoration")) {
            PxCommemorationDay query = new PxCommemorationDay();
            query.setName(keyword);
            commemorationDayService.selectPxCommemorationDayList(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "commemoration", item.getId(), item.getName(), "纪念日",
                            "/commemorationDay", "/pages_life/commemorationDay/add?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "recipe")) {
            PxRecipe query = new PxRecipe();
            query.setTitle(keyword);
            recipeService.selectPxRecipeList(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "recipe", item.getId(), item.getTitle(), "菜谱",
                            "/mytool/recipe", "/pages_life/recipe/detail?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "shopping")) {
            PxShoppingList query = new PxShoppingList();
            query.setName(keyword);
            shoppingListService.selectPxShoppingListList(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "shopping", item.getId(), item.getName(), "购物清单",
                            "/mytool/shoppingList", "/pages_life/shoppingList/detail?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "book")) {
            PxBook query = new PxBook();
            query.setTitle(keyword);
            query.setCreateBy(userId);
            bookService.selectBookList(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "book", item.getId(), item.getTitle(), item.getAuthor(),
                            "/myapp/book", "/pages_life/book/detail?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "medicine")) {
            PxMedicine query = new PxMedicine();
            query.setKeyword(keyword);
            medicineService.selectPxMedicineList(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "medicine", item.getId(), item.getName(), item.getSpec(),
                            "/mytool/medicine", "/pages_life/medicine/detail?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "webArticle")) {
            PxWebArticle query = new PxWebArticle();
            query.setKeyword(keyword);
            webArticleService.selectPxWebArticleList(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "webArticle", item.getId(), item.getTitle(), WebArticleUtils.hostOf(item.getUrl()),
                            "/myapp/webArticle", "/pages_life/webArticle/detail?id=" + item.getId(), item, startDate, endDate, tag));
        }
        if (matchesType(type, "inventory")) {
            PxInventoryItem query = new PxInventoryItem();
            query.setKeyword(keyword);
            inventoryService.selectPxInventoryItemList(query).stream().limit(10).forEach(item ->
                    addSearchResult(results, "inventory", item.getId(), item.getName(),
                            com.pnkx.life.service.impl.PxInventoryFlowServiceImpl.plain(item.getCurrentStock())
                                    + (item.getUnit() == null ? "" : " " + item.getUnit()),
                            "/mytool/inventory", "/pages_life/inventory/detail?id=" + item.getId(), item, startDate, endDate, tag));
        }
        return results;
    }

    private static boolean matchesType(String requested, String actual) {
        return requested == null || requested.isBlank() || "all".equals(requested) || actual.equals(requested);
    }

    private static void addSearchResult(List<JSONObject> results, String type, Object id, String title,
                                        String subtitle, String route, String appRoute, Object source,
                                        String startDate, String endDate, String tag) {
        JSONObject sourceJson = (JSONObject) JSON.toJSON(source);
        String createdAt = firstNotBlank(sourceJson.getString("createTime"), sourceJson.getString("date"),
                sourceJson.getString("payTime"), sourceJson.getString("planEndTime"));
        String tags = firstNotBlank(sourceJson.getString("label"), sourceJson.getString("tags"),
                sourceJson.getString("typeName"));
        if (!matchesDate(createdAt, startDate, endDate) || !matchesTag(tags, tag)) return;
        JSONObject item = new JSONObject();
        item.put("type", type);
        item.put("id", id);
        item.put("title", title);
        item.put("subtitle", subtitle);
        item.put("route", route);
        item.put("appRoute", appRoute);
        item.put("createdAt", createdAt);
        item.put("tags", tags == null ? Collections.emptyList() : Arrays.asList(tags.split(",")));
        results.add(item);
    }

    private static boolean matchesDate(String value, String startDate, String endDate) {
        if ((startDate == null || startDate.isBlank()) && (endDate == null || endDate.isBlank())) return true;
        if (value == null || value.length() < 10) return false;
        String date = value.substring(0, 10);
        return (startDate == null || startDate.isBlank() || date.compareTo(startDate) >= 0)
                && (endDate == null || endDate.isBlank() || date.compareTo(endDate) <= 0);
    }

    private static boolean matchesTag(String tags, String requested) {
        return requested == null || requested.isBlank()
                || (tags != null && tags.toLowerCase(Locale.ROOT).contains(requested.trim().toLowerCase(Locale.ROOT)));
    }

    private static String firstNotBlank(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return null;
    }

    /**
     * 无标题日记的搜索展示文案：去掉 HTML 标签后截取正文摘要。
     */
    private static String diaryExcerpt(String content) {
        if (content == null || content.isBlank()) return "无内容";
        String plain = content.replaceAll("(<([^>]+)>)", "").replace("&nbsp;", " ").trim();
        if (plain.isEmpty()) return "无内容";
        return plain.length() > 40 ? plain.substring(0, 40) + "…" : plain;
    }
}
