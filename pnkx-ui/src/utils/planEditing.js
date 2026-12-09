const schemas={
 'todo.create':[{key:'content',label:'待办内容',multiline:true},{key:'planStartTime',label:'开始时间',datetime:true},{key:'planEndTime',label:'截止时间',datetime:true},{key:'label',label:'标签'}],
 'note.create':[{key:'title',label:'笔记标题'},{key:'content',label:'笔记内容',multiline:true}],
 'diary.create':[{key:'date',label:'日期',date:true},{key:'mood',label:'心情'},{key:'content',label:'日记内容',multiline:true}],
 'commemoration.create':[{key:'name',label:'纪念日名称'},{key:'date',label:'日期',date:true},{key:'repeat',label:'每年重复',boolean:true}],
 'bookkeeping.create':[{key:'money',label:'金额（元）'},{key:'remark',label:'备注',multiline:true}],
 'content.publish':[{key:'title',label:'草稿标题'},{key:'content',label:'草稿正文',multiline:true},{key:'tags',label:'文章标签（逗号分隔）'}],
 // 以下与后端 PlanEditables 配套：这里列出的字段必须是后端放行字段的子集；引用类字段（编号、指纹）不开放
 'budget.set':[{key:'amount',label:'金额（元）'}],
 'reminder.create':[{key:'title',label:'提醒标题'},{key:'remindTime',label:'提醒时间',datetime:true}],
 'book.create':[{key:'title',label:'书名'},{key:'author',label:'作者'},{key:'targetFinishDate',label:'目标读完日期',date:true},{key:'remark',label:'备注',multiline:true}],
 'book.excerpt.create':[{key:'content',label:'摘录内容',multiline:true},{key:'note',label:'想法',multiline:true}],
 // 入库到已有库存项时只改数量：单位、保质期属于档案，不在入库草稿里改
 'inventory.add':[{key:'quantity',label:'数量'},{key:'unit',label:'单位'},{key:'expiryDate',label:'保质期至',date:true}],
 'inventory.use':[{key:'quantity',label:'取用数量'}],
 'inventory.adjust':[{key:'targetQuantity',label:'清点后数量'}],
 'gift.idea.create':[{key:'name',label:'礼物'},{key:'recipient',label:'送给'},{key:'occurrenceDate',label:'赠送日期',date:true},{key:'budgetAmount',label:'预算（元）'},{key:'remark',label:'备注',multiline:true}]
};
export function editableFields(plan){if(plan?.status!=='awaiting_confirmation'||plan.steps?.length!==1)return[];const step=plan.steps[0];let fields=schemas[step.tool_code]||[];let args;try{args=JSON.parse(step.input_json||'{}')}catch{return[]}if(step.tool_code==='inventory.add'&&args.itemId!=null)fields=fields.filter(f=>f.key==='quantity');return fields.map(f=>f.key==='planEndTime'&&args.dueDate?{key:'dueDate',label:'截止日期',date:true}:f)}
export function draftValues(plan){let input;try{input=JSON.parse(plan.steps[0].input_json||'{}')}catch{input={}}return Object.fromEntries(editableFields(plan).map(f=>[f.key,input[f.key]??(f.boolean?false:'')]))}
export function revisionBody(plan,values){return {...planActionBody(plan),fields:Object.fromEntries(editableFields(plan).map(f=>[f.key,values[f.key]===''?null:values[f.key]]))}}

// Confirmation always describes the exact loaded preview, never a session's latest draft.
export function planActionBody(plan, sessionId) {
  const rawRevision = plan?.revision
  const revision = Number(rawRevision)
  if (rawRevision == null || rawRevision === '' || !Number.isSafeInteger(revision) || revision < 0) throw new Error('请刷新预览后确认版本。')
  const body = { expectedRevision: revision }
  if (plan.agentSessionId) {
    if (sessionId && sessionId !== plan.agentSessionId) throw new Error('请在原会话打开该预览后操作。')
    body.sessionId = sessionId || plan.agentSessionId
  }
  return body
}
