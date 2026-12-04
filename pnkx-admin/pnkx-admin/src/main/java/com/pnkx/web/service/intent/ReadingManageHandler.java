package com.pnkx.web.service.intent;

import com.alibaba.fastjson.JSONObject;
import com.pnkx.ai.AiClient;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.SecurityUtils;
import com.pnkx.life.domain.po.PxBook;
import com.pnkx.life.domain.po.PxBookExcerpt;
import com.pnkx.life.service.IPxBookExcerptService;
import com.pnkx.life.service.IPxBookService;
import com.pnkx.life.service.webarticle.WebArticleUtils;
import com.pnkx.web.service.operation.BookMutationTool;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 阅读管理意图处理器：查书单、查摘录只读；添加书、改阅读状态、记录进度、新增摘录生成草稿进入持久化执行计划，确认后执行。
 * 阅读域为纯个人数据，只操作本人的书。
 */
@Component
public class ReadingManageHandler implements ConfirmableIntentHandler {

    private static final Logger logger = LoggerFactory.getLogger(ReadingManageHandler.class);
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter MONTH =
            DateTimeFormatter.ofPattern("uuuu-MM").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter CREATED = DateTimeFormatter.ofPattern("MM-dd");
    /** “第12章”“第 3 回”“12”：按序号定位章节的说法，允许前后带别的话（如“读到第10章了”） */
    private static final Pattern ORDINAL = Pattern.compile("第\\s*(\\d{1,5})\\s*[章回节幕]|^\\s*(\\d{1,5})\\s*$");
    /** 章节名常带的“第三章”“第五回”前缀 */
    private static final Pattern ORDINAL_PREFIX =
            Pattern.compile("^第[0-9零〇一二三四五六七八九十百千两]+[章回节幕卷][\\s:：、.．]*");
    private static final int MAX_LISTED = 20;
    private static final int MAX_CHAPTER_CANDIDATES = 10;
    private static final int MAX_EXCERPTS = 10;
    private static final int EXCERPT_MAX = 2000;
    private static final String PARSE_PROMPT = """
            你是阅读管理解析器。现在是 %s。从用户输入提取 JSON：
            {"action":"add_book|update_status|update_progress|add_excerpt|query|list_excerpts|unsupported",
             "bookId":null,"title":"书名或null","author":"作者或null",
             "status":"reading|finished|shelved|null","targetFinishDate":"yyyy-MM-dd或null",
             "chapter":"用户提到的章节名或序号（如 12 或 风起云涌），没提到为null",
             "content":"摘录原文或null","note":"对摘录的感想或null","keyword":"搜索词或null"}
            规则：
            往书单里加一本书（“加一本书”“记一下这本书”“想读某本书”）= add_book；
            改某本书的阅读状态或目标完成日期（读完了、先搁置、开始读）= update_status；
            记录读到哪里（“三体读到第10章了”）= update_progress；
            把一句话记成某本书的摘录 = add_excerpt，content 原样保留用户给的那句话，不要改写；
            查看书单、问某本书读到哪了、还有哪些没读完 = query；
            查某本书或某关键词的摘录 = list_excerpts。
            状态：在读/开始读=reading，读完/看完=finished，搁置/放书架/还没开始读=shelved。
            “明年3月”“今年年底”这类说法按当前日期换算成具体日期（只说到月份就取当月最后一天），格式 yyyy-MM-dd。
            用户明确给出书的编号时放 bookId，不得猜测编号。
            把网页转成书、把读书笔记发博客、搜索其他内容不属于本工具，action=unsupported。
            只返回 JSON，不要解释。
            """;

    @Resource
    private AiClient aiClient;
    @Resource
    private IPxBookService bookService;
    @Resource
    private IPxBookExcerptService excerptService;
    @Resource
    private BookMutationTool books;
    @Resource
    private LocalIntentPlanService localPlans;
    @Resource
    private AiPendingActionService pendingActionService;

    @Override
    public String intentName() {
        return "reading_manage";
    }

    @Override
    public String promptDescription() {
        return "用户想管理书单：添加书、改阅读状态（在读/读完/搁置）、记录读到第几章、记读书摘录，或查书单和摘录。写操作必须确认。"
                + "slots: {\"action\":\"add_book/update_status/update_progress/add_excerpt/query/list_excerpts\",\"bookId\":1,"
                + "\"title\":\"书名\",\"author\":\"作者\",\"status\":\"reading/finished/shelved\",\"targetFinishDate\":\"yyyy-MM-dd\","
                + "\"chapter\":\"章节名或序号\",\"content\":\"摘录原文\",\"note\":\"感想\",\"keyword\":\"搜索词\"}"
                + " 约束：把网页转成书单条目用 web_to_content；读书笔记转博客用 content_publish；记读书相关的待办用 todo。";
    }

    @Override
    public boolean handle(String question, JSONObject intentData, OutputStream out) throws IOException {
        try {
            String owner = SecurityUtils.getUserId();
            JSONObject parsed = parse(question, intentData);
            String requestId = intentData.getString("requestId");
            switch (normalize(parsed.getString("action"))) {
                case "query" -> query(parsed, owner, out);
                case "list_excerpts" -> listExcerpts(parsed, owner, out);
                case "add_book" -> addBook(parsed, requestId, owner, out);
                case "update_status" -> updateStatus(parsed, requestId, owner, out);
                case "update_progress" -> updateProgress(parsed, requestId, owner, out);
                case "add_excerpt" -> addExcerpt(parsed, requestId, owner, out);
                case "unsupported" -> reply(out, "把网页转成书单条目请先把网页收藏进来，再说“把这篇网页转成书单”；"
                        + "这里可以添加书、更新阅读状态和进度、记录摘录。");
                default -> reply(out, "阅读管理支持添加书、更新阅读状态、记录阅读进度和摘录，也可以查书单，请说明具体要做什么。");
            }
            return true;
        } catch (ServiceException e) {
            logger.warn("AI阅读操作草稿生成失败: {}", e.getMessage());
            reply(out, e.getMessage() + "，请补充说明后重试。");
            return true;
        } catch (Exception e) {
            logger.error("AI阅读操作解析失败: {}", e.getMessage(), e);
            return false;
        }
    }

    @Override
    public boolean confirm(JSONObject draft, OutputStream out) {
        try {
            return localPlans.confirm(draft, out);
        } catch (Exception e) {
            logger.error("AI阅读确认执行失败: {}", e.getMessage(), e);
            return false;
        }
    }

    private JSONObject parse(String question, JSONObject intentData) {
        JSONObject parsed = null;
        var response = aiClient.chat(String.format(PARSE_PROMPT, LocalDate.now()), question);
        if (response != null) parsed = WebArticleUtils.extractJson(response.getString("content"));
        // 解析模型未给出时退回意图识别提取到的 slots
        if (parsed == null) parsed = new JSONObject();
        for (String key : List.of("action", "bookId", "title", "author", "status", "targetFinishDate",
                "chapter", "content", "note", "keyword")) {
            if (!real(parsed.getString(key)) && real(intentData.getString(key))) {
                parsed.put(key, intentData.get(key));
            }
        }
        if (!real(parsed.getString("action"))) {
            throw new ServiceException("未能解析阅读操作，请说明要添加书、更新进度还是记录摘录");
        }
        return parsed;
    }

    private void query(JSONObject parsed, String owner, OutputStream out) throws IOException {
        PxBook query = new PxBook();
        query.setCreateBy(owner);
        String keyword = text(parsed.getString("keyword"));
        if (keyword == null) keyword = text(parsed.getString("title"));
        if (keyword != null) query.setTitle(keyword);
        String status = statusOrNull(parsed.getString("status"));
        if (status != null) query.setStatus(status);
        List<PxBook> rows = bookService.selectBookList(query);
        String scope = status == null ? "书单" : BookMutationTool.statusLabel(status) + "的书";
        if (rows.isEmpty()) {
            reply(out, status == null ? "书单里还没有匹配的书。可以说“加一本书：《书名》”。"
                    : "没有" + scope + "。");
            return;
        }
        StringBuilder msg = new StringBuilder("**我的").append(scope).append("**（共 ").append(rows.size()).append(" 本）\n\n");
        rows.stream().limit(MAX_LISTED).forEach(book -> msg.append("- ").append(describe(book)).append("\n"));
        if (rows.size() > MAX_LISTED) msg.append("仅列出前 ").append(MAX_LISTED).append(" 本。\n");
        msg.append("\n可以让我更新阅读状态、记录进度或添加摘录。");
        reply(out, msg.toString());
    }

    private void listExcerpts(JSONObject parsed, String owner, OutputStream out) throws IOException {
        PxBookExcerpt query = new PxBookExcerpt();
        query.setCreateBy(owner);
        Long bookId = parsed.getLong("bookId");
        String keyword = text(parsed.getString("keyword"));
        if (bookId == null && text(parsed.getString("title")) != null) {
            PxBook book = locateBook(parsed, owner, out);
            if (book == null) return;
            bookId = book.getId();
        }
        if (bookId != null) query.setBookId(bookId);
        if (keyword != null) query.setContent(keyword);
        List<PxBookExcerpt> rows = excerptService.selectExcerptList(query);
        if (rows.isEmpty()) {
            reply(out, bookId != null ? "这本书还没有摘录。可以说“记一句摘录到《书名》：…”。"
                    : keyword != null ? "没有找到包含“" + keyword + "”的摘录。" : "还没有读书摘录。可以说“记一句摘录到《书名》：…”。");
            return;
        }
        StringBuilder msg = new StringBuilder("**读书摘录**（共 ").append(rows.size()).append(" 条）\n\n");
        rows.stream().limit(MAX_EXCERPTS).forEach(row -> {
            msg.append("- 《").append(titleOf(row.getBookTitle())).append("》「").append(cut(row.getContent(), 80)).append("」");
            if (real(row.getChapterRef())) msg.append(" · ").append(row.getChapterRef());
            if (real(row.getNote())) msg.append(" · 感想：").append(cut(row.getNote(), 40));
            if (row.getCreateTime() != null) {
                msg.append(" · ").append(row.getCreateTime().toInstant().atZone(ZoneId.systemDefault()).format(CREATED));
            }
            msg.append("\n");
        });
        if (rows.size() > MAX_EXCERPTS) msg.append("仅列出前 ").append(MAX_EXCERPTS).append(" 条。\n");
        reply(out, msg.toString());
    }

    private void addBook(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        String title = bookTitle(parsed.getString("title"));
        if (title == null) {
            // 没有书名时不猜测，直接反问
            reply(out, "请说明书名，例如“加一本书：《三体》，作者刘慈欣，目标明年3月读完”。");
            return;
        }
        String author = text(parsed.getString("author"));
        // 同名同作者的书已在书单里：不重复添加；同名但作者不同视为另一本书
        List<PxBook> sameBook = ownedBooks(owner).stream()
                .filter(book -> title.equalsIgnoreCase(safe(book.getTitle())))
                .filter(book -> author == null || author.equalsIgnoreCase(safe(book.getAuthor())))
                .toList();
        if (!sameBook.isEmpty()) {
            reply(out, "《" + title + "》已经在书单里了：" + describe(sameBook.get(0))
                    + "。可以让我更新阅读状态、记录进度或添加摘录。");
            return;
        }
        String status = statusOrNull(parsed.getString("status"));
        LocalDate target = parseTargetDate(parsed.getString("targetFinishDate"));
        JSONObject draft = new JSONObject(true);
        draft.put("title", title);
        if (author != null) draft.put("author", author);
        draft.put("status", status == null ? "reading" : status);
        if (target != null) draft.put("targetFinishDate", target.format(DAY));
        prepare(draft, "book.create", "添加书籍", requestId, out);
        StringBuilder msg = new StringBuilder("**书籍草稿（确认后加入书单）**\n\n- 书名：《").append(title).append("》\n");
        if (author != null) msg.append("- 作者：").append(author).append("\n");
        msg.append("- 状态：").append(BookMutationTool.statusLabel(draft.getString("status"))).append("\n");
        if (target != null) msg.append("- 目标完成：").append(target.format(DAY)).append("\n");
        reply(out, msg.append("\n[PENDING_CONFIRM]").toString());
    }

    private void updateStatus(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        PxBook book = locateBook(parsed, owner, out);
        if (book == null) return;
        String status = statusOrNull(parsed.getString("status"));
        LocalDate target = parseTargetDate(parsed.getString("targetFinishDate"));
        if (status == null && target == null) {
            reply(out, "请说明要把《" + titleOf(book.getTitle()) + "》改成什么状态（在读、已读完或书架），"
                    + "或新的目标完成日期。");
            return;
        }
        boolean statusChanged = status != null && !status.equals(book.getStatus());
        boolean targetChanged = target != null && !target.equals(dayOf(book.getTargetFinishDate()));
        if (!statusChanged && !targetChanged) {
            reply(out, "《" + titleOf(book.getTitle()) + "》" + describeState(book) + "，不需要修改。");
            return;
        }
        String title = titleOf(book.getTitle());
        JSONObject draft = new JSONObject(true);
        draft.put("bookId", book.getId());
        draft.put("title", title);
        if (statusChanged) draft.put("status", status);
        if (targetChanged) draft.put("targetFinishDate", target.format(DAY));
        prepare(draft, "book.update", "更新阅读状态", requestId, out);
        StringBuilder msg = new StringBuilder("**书籍草稿（确认后更新）**\n\n- 书名：《").append(title).append("》\n");
        if (statusChanged) {
            msg.append("- 状态：").append(BookMutationTool.statusLabel(book.getStatus()))
                    .append(" → ").append(BookMutationTool.statusLabel(status)).append("\n");
        }
        if (targetChanged) {
            msg.append("- 目标完成：");
            if (book.getTargetFinishDate() != null) msg.append(dayOf(book.getTargetFinishDate()).format(DAY)).append(" → ");
            msg.append(target.format(DAY)).append("\n");
        }
        reply(out, msg.append("\n[PENDING_CONFIRM]").toString());
    }

    private void updateProgress(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        PxBook book = locateBook(parsed, owner, out);
        if (book == null) return;
        String title = titleOf(book.getTitle());
        String chapterText = text(parsed.getString("chapter"));
        if (chapterText == null) {
            // 没说读到哪：只告知当前进度
            reply(out, "《" + title + "》" + progressText(book) + "。想更新请说明读到哪里，例如“《" + title + "》读到第12章”。");
            return;
        }
        Map<String, Object> chapter = matchChapter(book, chapterText, owner, out);
        if (chapter == null) return;
        Long chapterId = ((Number) chapter.get("id")).longValue();
        if (chapterId.equals(book.getLastReadChapterId())) {
            reply(out, "《" + title + "》的阅读进度已经记在" + chapterLabel(chapter) + "了。");
            return;
        }
        JSONObject draft = new JSONObject(true);
        draft.put("bookId", book.getId());
        draft.put("title", title);
        draft.put("chapterId", chapterId);
        draft.put("chapterName", String.valueOf(chapter.get("chapter_name")));
        prepare(draft, "book.progress", "更新阅读进度", requestId, out);
        StringBuilder msg = new StringBuilder("**阅读进度草稿（确认后更新）**\n\n- 书名：《").append(title).append("》\n- 进度：");
        if (book.getLastReadChapterId() != null && real(book.getLastReadChapterName())) msg.append(chapterLabel(book)).append(" → ");
        msg.append(chapterLabel(chapter)).append("\n\n[PENDING_CONFIRM]");
        reply(out, msg.toString());
    }

    private void addExcerpt(JSONObject parsed, String requestId, String owner, OutputStream out) throws IOException {
        PxBook book = locateBook(parsed, owner, out);
        if (book == null) return;
        String content = text(parsed.getString("content"));
        if (content == null) {
            reply(out, "请告诉我摘录的原文，例如“记一句摘录到《" + titleOf(book.getTitle()) + "》：给岁月以文明”。");
            return;
        }
        if (content.length() > EXCERPT_MAX) {
            reply(out, "摘录最多 " + EXCERPT_MAX + " 字，这段有 " + content.length() + " 字，请精简后再试。");
            return;
        }
        String chapterRef = text(parsed.getString("chapter"));
        String note = text(parsed.getString("note"));
        JSONObject draft = new JSONObject(true);
        draft.put("bookId", book.getId());
        draft.put("title", titleOf(book.getTitle()));
        draft.put("content", content);
        if (chapterRef != null) draft.put("chapterRef", cut(chapterRef, 100));
        if (note != null) draft.put("note", cut(note, 500));
        prepare(draft, "book.excerpt.create", "添加摘录", requestId, out);
        StringBuilder msg = new StringBuilder("**摘录草稿（确认后保存）**\n\n- 书名：《").append(titleOf(book.getTitle())).append("》\n");
        if (chapterRef != null) msg.append("- 章节：").append(cut(chapterRef, 100)).append("\n");
        msg.append("- 摘录：「").append(content).append("」\n");
        if (note != null) msg.append("- 感想：").append(cut(note, 500)).append("\n");
        reply(out, msg.append("\n[PENDING_CONFIRM]").toString());
    }

    private void prepare(JSONObject draft, String code, String title, String requestId, OutputStream out)
            throws IOException {
        localPlans.prepare(draft, code, title);
        pendingActionService.save(requestId, intentName(), draft);
        IntentHandler.writePlanEvent(out, draft);
    }

    /** 按编号或书名定位本人的书；不能唯一确定时列出候选并返回 null。 */
    private PxBook locateBook(JSONObject parsed, String owner, OutputStream out) throws IOException {
        Long id = parsed.getLong("bookId");
        if (id != null) {
            PxBook book = bookService.selectBookById(id, owner);
            if (book == null) throw new ServiceException("书不存在或无权访问");
            return book;
        }
        String keyword = bookTitle(parsed.getString("title"));
        if (keyword == null) keyword = text(parsed.getString("keyword"));
        if (keyword == null) {
            reply(out, "请说明是哪本书，例如“《三体》读到第10章了”。");
            return null;
        }
        String title = keyword;
        List<PxBook> owned = ownedBooks(owner);
        List<PxBook> exact = owned.stream().filter(book -> title.equalsIgnoreCase(safe(book.getTitle()))).toList();
        if (exact.size() == 1) return exact.get(0);
        List<PxBook> matched = exact.isEmpty()
                ? owned.stream().filter(book -> safe(book.getTitle()).contains(title)).toList()
                : exact;
        if (matched.size() == 1) return matched.get(0);
        if (matched.isEmpty()) {
            reply(out, "书单里没有找到《" + title + "》。可以说“加一本书：《" + title + "》”先加进书单。");
        } else {
            reply(out, "找到多本匹配的书，请说明是哪一本：\n" + listBooks(matched));
        }
        return null;
    }

    /**
     * 把“第12章”“12”“风起云涌”定位到书的某一章；不能唯一确定时列出候选并返回 null。
     * 先按序号，再按章节名完全相等，最后按章节名包含匹配。
     */
    private Map<String, Object> matchChapter(PxBook book, String chapterText, String owner, OutputStream out)
            throws IOException {
        String title = titleOf(book.getTitle());
        String text = chapterText.trim();
        Matcher ordinal = ORDINAL.matcher(text);
        if (ordinal.find()) {
            int chapterNo = Integer.parseInt(ordinal.group(1) != null ? ordinal.group(1) : ordinal.group(2));
            List<Map<String, Object>> byNo = books.chapters(book.getId(), owner, chapterNo, null);
            if (byNo.size() == 1) return byNo.get(0);
            if (!byNo.isEmpty()) {
                listChapters(title, byNo, out);
                return null;
            }
            // 这个序号没有章节：章节名里的序号可能与实际不一致，再按名称找一次
            String rest = ORDINAL_PREFIX.matcher(text).replaceFirst("");
            List<Map<String, Object>> named =
                    rest.isBlank() ? List.of() : books.chapters(book.getId(), owner, null, rest);
            if (!named.isEmpty()) return pick(title, text, rest, named, out);
            reply(out, "《" + title + "》没有第 " + chapterNo + " 章" + chapterScope(book) + "。");
            return null;
        }
        String name = ORDINAL_PREFIX.matcher(text).replaceFirst("");
        List<Map<String, Object>> candidates = books.chapters(book.getId(), owner, null, name);
        if (candidates.isEmpty() && !name.equals(text)) {
            candidates = books.chapters(book.getId(), owner, null, text);
        }
        return pick(title, text, name, candidates, out);
    }

    /** 候选里唯一的那一章：名称完全相等的优先；没有或太多时回复并返回 null。 */
    private Map<String, Object> pick(String title, String text, String name, List<Map<String, Object>> candidates,
                                     OutputStream out) throws IOException {
        if (candidates.isEmpty()) {
            reply(out, "在《" + title + "》里没有找到章节「" + text + "」，可以换一种说法或告诉我章节序号，例如“第12章”。");
            return null;
        }
        List<Map<String, Object>> exact = candidates.stream()
                .filter(row -> name.equalsIgnoreCase(safe(row.get("chapter_name")).trim())
                        || text.equalsIgnoreCase(safe(row.get("chapter_name")).trim()))
                .toList();
        if (exact.size() == 1) return exact.get(0);
        if (candidates.size() == 1) return candidates.get(0);
        listChapters(title, candidates, out);
        return null;
    }

    private void listChapters(String title, List<Map<String, Object>> candidates, OutputStream out)
            throws IOException {
        StringBuilder msg = new StringBuilder("在《").append(title).append("》里找到多个匹配的章节，请说明是哪一章：\n");
        candidates.stream().limit(MAX_CHAPTER_CANDIDATES)
                .forEach(row -> msg.append("- ").append(chapterLabel(row)).append("\n"));
        if (candidates.size() > MAX_CHAPTER_CANDIDATES) msg.append("仅列出前 ").append(MAX_CHAPTER_CANDIDATES).append(" 个。\n");
        reply(out, msg.toString());
    }

    private List<PxBook> ownedBooks(String owner) {
        PxBook query = new PxBook();
        query.setCreateBy(owner);
        return bookService.selectBookList(query);
    }

    private static String listBooks(List<PxBook> books) {
        StringBuilder msg = new StringBuilder();
        books.stream().limit(MAX_LISTED).forEach(book -> msg.append("- ").append(describe(book)).append("\n"));
        return msg.toString();
    }

    /** “#12 三体 · 刘慈欣 · 在读 · 已读到第9章（共20章，约45%） · 目标 2027-03-31” */
    private static String describe(PxBook book) {
        StringBuilder text = new StringBuilder("#").append(book.getId()).append(" ").append(titleOf(book.getTitle()));
        if (real(book.getAuthor())) text.append(" · ").append(book.getAuthor());
        text.append(" · ").append(describeState(book));
        if (book.getTargetFinishDate() != null) text.append(" · 目标 ").append(dayOf(book.getTargetFinishDate()).format(DAY));
        return text.toString();
    }

    /** “在读 · 已读到第9章（共20章，约45%）” */
    private static String describeState(PxBook book) {
        return BookMutationTool.statusLabel(book.getStatus()) + " · " + progressText(book);
    }

    /** “已读到第9章（共20章，约45%）”“还没开始读（共20章）”“还没有章节” */
    static String progressText(PxBook book) {
        int count = book.getChapterCount() == null ? 0 : book.getChapterCount();
        if (count == 0) return "还没有章节";
        if (book.getLastReadChapterNo() == null) return "还没开始读（共" + count + "章）";
        int no = Math.min(book.getLastReadChapterNo(), count);
        return "已读到第" + no + "章（共" + count + "章，约" + Math.round(100.0 * no / count) + "%）";
    }

    /** “第3章「风起云涌」”；书上的最后阅读章节只有名称 */
    private static String chapterLabel(Map<String, Object> row) {
        String name = safe(row.get("chapter_name")).trim();
        return "第" + row.get("chapter_no") + "章" + (name.isEmpty() ? "" : "「" + name + "」");
    }

    private static String chapterLabel(PxBook book) {
        return "第" + book.getLastReadChapterNo() + "章「" + book.getLastReadChapterName() + "」";
    }

    private static String chapterScope(PxBook book) {
        int count = book.getChapterCount() == null ? 0 : book.getChapterCount();
        return count == 0 ? "（这本书还没有章节，可以先导入 TXT）" : "（共 " + count + " 章）";
    }

    private static String titleOf(String title) {
        return real(title) ? title.trim() : "未命名";
    }

    /** 书名去掉书名号与引号；《》里的才算书名，外面的是用户的话 */
    private static String bookTitle(String value) {
        String text = text(value);
        if (text == null) return null;
        Matcher marked = Pattern.compile("[《「“\"']\\s*(.+?)\\s*[》」”\"']").matcher(text);
        return marked.find() ? marked.group(1) : text;
    }

    /** 状态取值归一；无法识别时抛出提示而不是猜一个状态 */
    private static String statusOrNull(String value) {
        String status = normalize(value);
        if (status.isEmpty() || "null".equals(status)) return null;
        return switch (status) {
            case "reading", "在读" -> "reading";
            case "finished", "已读完", "读完" -> "finished";
            case "shelved", "书架", "已搁置", "搁置", "想读", "待读" -> "shelved";
            default -> throw new ServiceException("阅读状态只能是：在读、已读完或书架");
        };
    }

    /** 目标完成日期：yyyy-MM-dd；只给到月份时取当月最后一天；已过去的日期要求重新说明 */
    private static LocalDate parseTargetDate(String value) {
        String raw = text(value);
        if (raw == null) return null;
        LocalDate target;
        try {
            if (raw.length() == 7) {
                target = YearMonth.parse(raw, MONTH).atEndOfMonth();
            } else {
                target = LocalDate.parse(raw.substring(0, 10), DAY);
            }
        } catch (DateTimeParseException | StringIndexOutOfBoundsException e) {
            throw new ServiceException("没能识别目标完成日期，请用“明年3月31日”这样的说法");
        }
        if (!target.isAfter(LocalDate.now())) throw new ServiceException("目标完成日期 " + target.format(DAY) + " 已经过去了");
        return target;
    }

    private static LocalDate dayOf(Date date) {
        if (date == null) return null;
        return date instanceof java.sql.Date sql ? sql.toLocalDate()
                : date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static String cut(String value, int max) {
        String text = value.trim();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }

    private void reply(OutputStream out, String text) throws IOException {
        IntentHandler.writeSse(out, text);
        IntentHandler.writeSse(out, "[DONE]");
    }

    private static boolean real(String value) {
        return value != null && !value.isBlank() && !"null".equalsIgnoreCase(value);
    }

    private static String text(String value) {
        return real(value) ? value.trim() : null;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String safe(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String normalize(String value) {
        return value == null || "null".equalsIgnoreCase(value) ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
