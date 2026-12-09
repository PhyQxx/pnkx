// Both clients keep the same presentation contract; parity is checked by the Node tests.
export const planLabels = { awaiting_confirmation: '待确认', pending: '等待执行', running: '执行中', succeeded: '已完成', failed: '执行失败', partially_succeeded: '部分完成', compensated: '已撤销', cancelled: '已取消' };
export const toolLabels = { 'todo.create': '创建待办', 'todo.update': '修改待办', 'todo.complete': '完成待办', 'todo.delete': '删除待办', 'meal.create': '安排餐饮', 'shopping.generate': '生成采购清单', 'shopping.add': '添加购物商品', 'note.create': '创建笔记', 'diary.create': '记录日记', 'commemoration.create': '创建纪念日', 'bookkeeping.create': 'AI记账', 'content.publish': '生成内容草稿', 'recipe.create': '创建菜谱', 'shopping.manage': '修改购物商品', 'assignment.transfer': '转派事项', 'budget.set': '设置预算', 'budget.delete': '删除预算', 'bookkeeping.update': '修改账单', 'bookkeeping.delete': '删除账单', 'reminder.create': '新建提醒', 'reminder.toggle': '切换提醒开关', 'reminder.delete': '删除提醒', 'web_to_content.convert': '整理已收藏网页', 'book.create': '添加书籍', 'book.update': '更新阅读状态', 'book.progress': '更新阅读进度', 'book.excerpt.create': '添加读书摘录', 'inventory.add': '登记入库', 'inventory.use': '记录取用', 'inventory.adjust': '盘点校正', 'gift.idea.create': '添加礼物想法', 'gift.idea.status': '更新礼物状态' };
export const planFilters = [{key:'all',label:'全部'},{key:'attention',label:'待处理'},{key:'running',label:'执行中'},{key:'history',label:'已结束'}];
export function parsePlanValue(value) { if(value && typeof value==='object') return value; try {return JSON.parse(value || '{}') || {}} catch{return {}} }
export function needsAttention(status){return ['awaiting_confirmation','failed','partially_succeeded'].includes(status)}
export function matchesPlan(plan,filter,query='') { const status=plan.status; const match=filter==='all'||(filter==='attention'&&needsAttention(status))||(filter==='running'&&status==='running')||(filter==='history'&&['succeeded','compensated','cancelled'].includes(status)); return match && String(plan.title||'').toLocaleLowerCase().includes(query.trim().toLocaleLowerCase()); }
export function planTone(status){return status==='succeeded'?'success':['failed','partially_succeeded'].includes(status)?'danger':['awaiting_confirmation','running'].includes(status)?'primary':'info'}
export function planHint(status){return ({awaiting_confirmation:'核对内容后确认，确认前不会写入业务记录。',running:'正在执行，请刷新查看结果。服务中断后，运行租约到期才可继续。',partially_succeeded:'部分步骤已完成，继续执行只处理剩余步骤。',failed:'本次执行未完成，可查看原因后重试。',succeeded:'所有步骤已完成，可以核对已创建内容。',cancelled:'计划已取消，不会继续执行。',compensated:'本计划支持的创建结果已撤销。'})[status]||'查看步骤与执行结果。'}
export function planActionLabel(status){return needsAttention(status)?'查看并处理':status==='running'?'查看进度':'查看结果'}
// 状态值的显示名：书籍阅读状态与礼物想法状态共用草稿的 status 字段
const statusLabels={reading:'在读',finished:'已读完',shelved:'书架',idea:'想法',decided:'已定',purchased:'已购买',given:'已送出'};
const weekNames=['周一','周二','周三','周四','周五','周六','周日'];
// 周期提醒规则的中文描述，同后端 ReminderRepeat.describe：不重复 / 每天 / 每 3 天 / 每周一、周三、周五 / 每 2 月 1日、15日
export function repeatRuleText(type,interval,days){if(!type||type==='none')return type===undefined?undefined:'不重复';const list=String(days||'').split(',').filter(Boolean);const every=!interval||Number(interval)===1;if(type==='daily')return every?'每天':`每 ${interval} 天`;if(type==='weekly')return (every?'每':`每 ${interval} 周 `)+list.map(d=>weekNames[Number(d)-1]||d).join('、');if(type==='monthly')return (every?'每月':`每 ${interval} 月 `)+list.map(d=>d+'日').join('、');return type}
// 引用编号统一显示成 #12
function refText(value){return value===null||value===undefined||value===''||value==='null'?undefined:'#'+value}
export function planFields(raw){const a=parsePlanValue(raw),fields=[];const add=(label,value)=>{if(value!==null&&value!==undefined&&value!==''&&value!=='null')fields.push({label,value:String(value)})};
// 按草稿字段判断所属工具：同名字段（title / status / itemId）在不同工具里含义不同
const book=a.bookId!==undefined||['reading','finished','shelved'].includes(a.status);
const budget=a.month!==undefined||a.budgetId!==undefined||a.amount!==undefined;
const inventory=a.quantity!==undefined||a.targetQuantity!==undefined||a.unit!==undefined||a.category!==undefined||a.expiryDate!==undefined;
add('标题',book||Array.isArray(a.ingredients)?undefined:a.title);add('书名',book?a.title:undefined);add('名称',a.name);add('内容',a.content);add('新内容',a.newContent);add('心情',a.mood);add('文件夹编号',a.folderId);add('日期',a.date||a.dueDate);if(a.mealType!==undefined){add('餐次',({1:'早餐',2:'午餐',3:'晚餐',4:'加餐'})[a.mealType]||a.mealType);add('菜谱',a.recipeTitle||(a.recipeId!==undefined?'#'+a.recipeId:undefined));add('餐饮备注',a.notes)}add('开始时间',a.planStartTime);add('截止时间',a.planEndTime);add('标签',a.label);if(a.type==='0'||a.type==='1')add('收支类型',a.type==='1'?'支出':'收入');if(a.money!==undefined&&a.money!==null&&a.money!=='')add('金额（元）',a.money);if(!budget)add('分类',a.typeName);add('大类',a.primaryTypeName);add('账户',a.accountName);add('备注',a.remark);add('支付时间',a.payTime);add('来源',a.sourceTitle);add('文章标签',a.tags);if(Array.isArray(a.privacyRisks)&&a.privacyRisks.length)add('隐私警告',a.privacyRisks.join('、'));if(typeof a.repeat==='boolean')add('重复规则',a.repeat?'每年重复':'不重复');if(!Array.isArray(a.ingredients))add('份数',a.servings);if(a.startDate)add('日期范围',`${a.startDate} 至 ${a.endDate||'未指定'}`);if(a.listName)add('目标清单',`${a.listName}${a.createList?'（确认后新建）':'（已有清单）'}`);else add('清单编号',a.listId);if(Array.isArray(a.items))a.items.forEach((item,i)=>add(`商品 ${i+1}`,`${item.name||'未命名'}${item.quantity&&item.quantity!=='null'?' · '+item.quantity:''}`));if(Array.isArray(a.targets))a.targets.forEach((t,i)=>add(`目标待办 ${i+1}`,`#${t.id} ${t.content||'未命名'}${t.done?'（已完成）':''}`));
if(Array.isArray(a.targets))a.targets.forEach((t,i)=>{add(`目标 ${i+1} 原开始时间`,t.planStartTime);add(`目标 ${i+1} 原截止时间`,t.planEndTime);add(`目标 ${i+1} 原标签`,t.label)});
// 菜谱：创建菜谱（recipe.create）在草稿顶层，网页转菜谱在 payload 里
const recipe=p=>{add('菜名',p.title);add('份数',p.servings);(Array.isArray(p.ingredients)?p.ingredients:[]).forEach((ing,i)=>add(`食材 ${i+1}`,`${ing.name||'未命名'}${ing.quantity&&ing.quantity!=='null'?' · '+ing.quantity:''}`));add('做法',p.notes);add('来源链接',p.url)};
if(Array.isArray(a.ingredients))recipe(a);
// ---- 预算 ----
if(budget){add('预算月份',a.month);add('预算分类',a.typeName);add('预算编号',refText(a.budgetId));add('金额（元）',a.amount)}
// ---- 账单修改 / 删除：changes 是要改的字段 ----
if(a.recordId!==undefined){add('账单编号',refText(a.recordId));const c=a.changes&&typeof a.changes==='object'?a.changes:{};add('新金额（元）',c.money);add('分类编号',refText(c.typeId));add('新消费时间',c.payTime);add('新备注',c.remark);add('账户编号',refText(c.accountId))}
// ---- 提醒 ----
if(a.reminderId!==undefined)add('提醒编号',refText(a.reminderId));add('提醒时间',a.remindTime);if(a.repeatType!==undefined)add('重复规则',repeatRuleText(a.repeatType,a.repeatInterval,a.repeatDays));if(typeof a.enabled==='boolean')add('提醒状态',a.enabled?'开启':'暂停');
// ---- 阅读管理：添加书籍 / 更新阅读状态 / 更新进度 / 添加摘录 ----
if(book){add('书籍编号',refText(a.bookId));add('作者',a.author);add('简介',a.description);add('阅读状态',statusLabels[a.status]||a.status);add('目标读完日期',a.targetFinishDate);add('读到章节',a.chapterName||a.chapterRef);add('想法',a.note)}
// ---- 网页转内容：payload 是整理出的笔记 / 菜谱 / 书籍 ----
if(a.articleId!==undefined){add('网页编号',refText(a.articleId));add('网页标题',a.articleTitle);add('来源网站',a.articleHost);if(a.truncated===true)add('正文','长文已截断，仅保留前一部分');const p=a.payload&&typeof a.payload==='object'?a.payload:{};if(p.servings!==undefined||Array.isArray(p.ingredients))recipe(p);else{add('标题',p.title);add('内容',p.content);add('作者',p.author);add('状态',statusLabels[p.status]||p.status);add('目标读完日期',p.targetFinishDate);add('备注',p.remark);add('来源链接',p.url)}}
// ---- 家庭库存：品类 / 存放位置在草稿里是字典值，优先显示随草稿保存的显示名 ----
if(inventory){add('库存项编号',refText(a.itemId));add('数量',a.quantity===undefined?undefined:`${a.quantity}${a.unit?' '+a.unit:''}`);add('单位',a.quantity===undefined?a.unit:undefined);add('目标库存',a.targetQuantity);add('品类',a.categoryLabel||a.category);add('存放位置',a.locationLabel||a.location);add('保质期至',a.expiryDate);add('低库存阈值',a.lowStockThreshold)}
// ---- 礼物准备 ----
if(a.ideaId!==undefined||a.recipient!==undefined||a.occurrenceDate!==undefined||a.budgetAmount!==undefined){add('礼物想法编号',refText(a.ideaId));add('送给',a.recipient);add('纪念日',a.occasion);add('纪念日编号',refText(a.commemorationId));add('赠送日期',a.occurrenceDate);add('预算（元）',a.budgetAmount);add('新状态',statusLabels[a.status]||a.status);add('关联账单编号',refText(a.bookkeepingRecordId))}
// ---- 购物商品修改 / 分工转派（既有工具，补齐字段） ----
if(a.itemId!==undefined&&!inventory){add('商品编号',refText(a.itemId));const t=a.target&&typeof a.target==='object'?a.target:{};add('商品',t.name);add('清单',t.listName);if(a.action==='claim')add('操作','认领');else if(a.action==='release')add('操作','释放认领');else if(a.action==='fulfillment')add('操作',a.state==='purchased'?'改为已买到':'改为待购')}
if(a.sourceId!==undefined&&a.assignee!==undefined){add('事项',`${a.sourceType==='todo'?'待办':'购物商品'} #${a.sourceId}`);add('原负责人',a.expectedAssignee);add('新负责人',a.assignee);add('原因',a.reason)}
return fields}
