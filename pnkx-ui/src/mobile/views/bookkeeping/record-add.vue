<template>
    <div
        class="add-record"
        :class="{ 'add-record--compact': isCompact }"
        data-test="quick-entry-page"
    >
        <div class="add-record__frame">
            <!-- 1. 类型栏 · 44px -->
            <header class="add-record__header-row">
                <div class="add-record__type-tabs" role="tablist" aria-label="记账类型">
                    <button
                        v-for="tab in typeTabs"
                        :key="tab.value"
                        type="button"
                        role="tab"
                        class="add-record__tab-item"
                        :class="{ active: active === tab.value }"
                        :aria-selected="active === tab.value ? 'true' : 'false'"
                        @click="handleTabChange(tab.value)"
                    >
                        <span>{{ tab.label }}</span>
                    </button>
                    <div class="add-record__tab-indicator" :style="indicatorStyle" aria-hidden="true" />
                </div>

                <div class="add-record__header-actions">
                    <button
                        ref="aiTrigger"
                        type="button"
                        class="add-record__ai-toggle"
                        :class="{ active: showAiPopup }"
                        aria-label="AI 智能记账"
                        @click="openAiSheet($event)"
                    >
                        <van-icon name="bulb-o" class="add-record__ai-van-icon" />
                        <span class="add-record__ai-toggle-text">AI</span>
                    </button>

                    <button
                        v-if="recordForm.id"
                        type="button"
                        class="add-record__delete-btn"
                        aria-label="删除记录"
                        :disabled="forbiddenState || isSubmitting"
                        @click="handleDelete"
                    >
                        <van-icon name="delete-o" />
                    </button>
                </div>
            </header>

            <!-- 主表单区（无滚动流） -->
            <main class="add-record__form" data-test="quick-entry-form">
                <!-- 2. 一级分类 · 56px（转账无分类） -->
                <section v-if="active !== '2'" class="add-record__row add-record__row--category" aria-label="一级分类">
                    <!-- 加载态等高骨架 -->
                    <div v-if="categoryLoading" class="add-record__category-skeleton" aria-busy="true">
                        <span v-for="n in 4" :key="n" class="add-record__skeleton-pill" />
                    </div>

                    <!-- 无权限态 -->
                    <div
                        v-else-if="categoryForbidden"
                        class="add-record__inline-status add-record__inline-status--forbidden"
                        role="alert"
                    >
                        <van-icon name="lock" />
                        <span class="add-record__inline-status-text">暂无权限访问分类数据</span>
                    </div>

                    <!-- 失败态原地重试 -->
                    <div
                        v-else-if="categoryError"
                        class="add-record__inline-status add-record__inline-status--error"
                        role="alert"
                    >
                        <van-icon name="warning-o" />
                        <span class="add-record__inline-status-text">{{ categoryError }}</span>
                        <button type="button" class="add-record__retry-btn" @click="retryCategories">重试</button>
                    </div>

                    <!-- 空态 -->
                    <div v-else-if="categoryEmpty" class="add-record__inline-status" role="status">
                        <van-icon name="info-o" />
                        <span class="add-record__inline-status-text">暂无可用分类</span>
                    </div>

                    <!-- 正常态：一行四列（左 3 一级分类 + 第 4 格固定全部分类） -->
                    <div v-else class="add-record__category-grid">
                        <button
                            v-for="(category, index) in visiblePrimaryCategories"
                            :key="category.id"
                            type="button"
                            class="add-record__category-item"
                            :class="{ selected: isPrimarySelected(category) }"
                            :aria-pressed="isPrimarySelected(category) ? 'true' : 'false'"
                            :title="category.typeName"
                            @click="handleSelectPrimaryType(category, $event)"
                        >
                            <span class="add-record__category-icon" :class="'add-record__cat-tone--' + (index % 4)">
                                <mobile-data-icon
                                    :icon="category.typeIcon"
                                    default-vant="bill-o"
                                    :size="20"
                                />
                            </span>
                            <span class="add-record__category-label">{{ category.typeName }}</span>
                            <span v-if="isPrimarySelected(category)" class="add-record__selected-mark" aria-hidden="true">✓</span>
                        </button>

                        <button
                            type="button"
                            class="add-record__category-item add-record__category-item--all"
                            aria-label="全部分类"
                            @click="openAllCategoriesSheet($event)"
                        >
                            <span class="add-record__category-icon add-record__cat-tone--neutral">
                                <mobile-data-icon icon="apps-o" default-vant="apps-o" :size="20" />
                            </span>
                            <span class="add-record__category-label">全部分类</span>
                        </button>
                    </div>
                </section>

                <!-- 3. 金额 · 64px -->
                <section class="add-record__row add-record__row--amount" aria-label="记账金额">
                    <div class="add-record__amount-display">
                        <div class="add-record__amount-main">
                            <bookkeeping-amount
                                class="add-record__amount-value"
                                :class="amountSizeClass"
                                :value="recordForm.money"
                                :type-difference="active"
                            />
                        </div>
                        <div
                            class="add-record__amount-process"
                            :title="money"
                            :aria-label="money ? '输入算式 ' + money : '未输入算式'"
                        >{{ displayExpression }}</div>
                    </div>
                </section>

                <!-- 4. 主要字段 · 44px -->
                <section class="add-record__row add-record__row--primary" aria-label="主要字段">
                    <template v-if="active !== '2'">
                        <!-- 当前分类入口 -->
                        <button
                            type="button"
                            class="add-record__field-chip add-record__current-category"
                            :class="{ 'is-error': !!categoryError || categoryForbidden }"
                            :disabled="categoryLoading || categoryForbidden"
                            :title="currentCategoryName || '选择分类'"
                            :aria-label="'当前分类：' + (currentCategoryName || '未选择')"
                            data-test="current-category-trigger"
                            @click="openCurrentCategorySheet($event)"
                        >
                            <span class="add-record__chip-icon">
                                <mobile-data-icon
                                    :icon="currentCategoryIconSpec.icon"
                                    :fallback-icon="currentCategoryIconSpec.fallbackIcon"
                                    :default-vant="currentCategoryIconSpec.defaultVant"
                                    :size="18"
                                />
                            </span>
                            <span class="add-record__chip-text">{{ currentCategoryName || (categoryEmpty ? '暂无可用分类' : '选择分类') }}</span>
                            <van-icon class="add-record__chip-arrow" name="arrow" />
                        </button>

                        <!-- 账户入口 -->
                        <div v-if="accountLoading" class="add-record__field-skeleton" aria-busy="true" />
                        <div v-else-if="accountForbidden" class="add-record__field-status add-record__field-status--forbidden" role="alert">
                            <van-icon name="lock" />
                            <span>账户无权限</span>
                        </div>
                        <div v-else-if="accountError" class="add-record__field-status add-record__field-status--error" role="alert">
                            <span class="add-record__field-status-msg">账户失败</span>
                            <button type="button" class="add-record__retry-btn add-record__retry-btn--sm" @click="retryAccounts">重试</button>
                        </div>
                        <button
                            v-else
                            type="button"
                            class="add-record__field-chip add-record__account-select"
                            :title="temporaryForm.account || (accountEmpty ? '暂无可用账户' : '选择账户')"
                            :aria-label="'账户：' + (temporaryForm.account || (accountEmpty ? '暂无可用账户' : '未选择'))"
                            data-test="account-trigger"
                            @click="openAccountPicker('account', $event)"
                        >
                            <van-icon class="add-record__chip-icon" name="balance-o" />
                            <span class="add-record__chip-text">{{ temporaryForm.account || (accountEmpty ? '暂无可用账户' : '选择账户') }}</span>
                            <van-icon class="add-record__chip-arrow" name="arrow" />
                        </button>
                    </template>

                    <!-- 转账模式：转出账户 + 转入账户 -->
                    <template v-else>
                        <div v-if="accountLoading" class="add-record__field-skeleton add-record__field-skeleton--full" aria-busy="true" />
                        <div v-else-if="accountForbidden" class="add-record__field-status add-record__field-status--forbidden add-record__field-status--full" role="alert">
                            <van-icon name="lock" />
                            <span>暂无权限访问账户数据</span>
                        </div>
                        <div v-else-if="accountError" class="add-record__field-status add-record__field-status--error add-record__field-status--full" role="alert">
                            <van-icon name="warning-o" />
                            <span class="add-record__field-status-msg">{{ accountError }}</span>
                            <button type="button" class="add-record__retry-btn add-record__retry-btn--sm" @click="retryAccounts">重试</button>
                        </div>
                        <template v-else>
                            <button
                                type="button"
                                class="add-record__field-chip add-record__account-select"
                                :class="{ 'is-error': isSameTransferAccount }"
                                :title="temporaryForm.account || (accountEmpty ? '暂无可用账户' : '选择转出账户')"
                                :aria-label="'转出账户：' + (temporaryForm.account || (accountEmpty ? '暂无可用账户' : '未选择'))"
                                data-test="transfer-out-trigger"
                                @click="openAccountPicker('out', $event)"
                            >
                                <van-icon class="add-record__chip-icon" name="balance-o" />
                                <span class="add-record__chip-prefix">出</span>
                                <span class="add-record__chip-text">{{ temporaryForm.account || (accountEmpty ? '暂无可用账户' : '选择转出账户') }}</span>
                                <van-icon class="add-record__chip-arrow" name="arrow" />
                            </button>

                            <button
                                type="button"
                                class="add-record__field-chip add-record__account-select"
                                :class="{ 'is-error': isSameTransferAccount }"
                                :title="temporaryForm.otherAccountName || (accountEmpty ? '暂无可用账户' : '选择转入账户')"
                                :aria-label="'转入账户：' + (temporaryForm.otherAccountName || (accountEmpty ? '暂无可用账户' : '未选择'))"
                                data-test="transfer-in-trigger"
                                @click="openAccountPicker('in', $event)"
                            >
                                <van-icon class="add-record__chip-icon" name="exchange" />
                                <span class="add-record__chip-prefix">入</span>
                                <span class="add-record__chip-text">{{ temporaryForm.otherAccountName || (accountEmpty ? '暂无可用账户' : '选择转入账户') }}</span>
                                <van-icon class="add-record__chip-arrow" name="arrow" />
                            </button>
                        </template>
                    </template>
                </section>

                <!-- 5. 扩展字段 · 44px -->
                <section
                    class="add-record__row add-record__row--extended"
                    :class="{ 'add-record__row--extended-transfer': active === '2' }"
                    aria-label="扩展字段"
                >
                    <button
                        v-if="active !== '2'"
                        type="button"
                        class="add-record__field-chip add-record__ext-chip"
                        :title="selectedCommemorationName"
                        :aria-label="'关联纪念日：' + selectedCommemorationName"
                        data-test="commemoration-trigger"
                        @click="openCommemorationPicker($event)"
                    >
                        <van-icon class="add-record__chip-icon" name="gift-o" />
                        <span class="add-record__chip-text">{{ selectedCommemorationName }}</span>
                    </button>

                    <button
                        ref="remarkTrigger"
                        type="button"
                        class="add-record__field-chip add-record__ext-chip add-record__remark-chip"
                        :class="{ 'is-filled': Boolean(recordForm.remark && recordForm.remark.trim()) }"
                        :title="recordForm.remark || '填备注'"
                        :aria-label="recordForm.remark ? '备注：' + recordForm.remark : '填备注'"
                        data-test="remark-trigger"
                        @click="openRemarkSheet($event)"
                    >
                        <van-icon class="add-record__chip-icon" name="notes-o" />
                        <span class="add-record__chip-text">{{ remarkSummary }}</span>
                    </button>

                    <button
                        type="button"
                        class="add-record__field-chip add-record__ext-chip add-record__attach-chip"
                        :class="{ 'is-filled': imageList.length > 0 }"
                        :aria-label="imageList.length > 0 ? '附件，已上传 ' + imageList.length + ' 张' : '上传附件'"
                        data-test="attachment-trigger"
                        @click="openAttachmentSheet($event)"
                    >
                        <van-icon class="add-record__chip-icon" name="photograph" />
                        <span class="add-record__attach-label">
                            {{ imageList.length > 0 ? '附件 ' + imageList.length : '附件' }}
                        </span>
                    </button>
                </section>
            </main>

            <!-- 6. 数字键盘 · 220px（紧凑 204px）+ 底部安全区（正常文档流末行） -->
            <footer class="add-record__calculator" data-test="quick-entry-keypad">
                <calculator
                    :disabled="keypadSuspended"
                    :submit-disabled="isSubmitBlocked"
                    :submitting="isSubmitting"
                    :compact="isCompact"
                    @getInputValue="handleCalculatorInput"
                    @confirm="handleSave"
                />
            </footer>
        </div>

        <!-- 分类选择层（全部分类 / 二级选择，分页固定可见） -->
        <van-popup
            :show="showCategoryPopup"
            position="bottom"
            round
            teleport="body"
            @update:show="onCategoryPopupToggle"
        >
            <div class="add-record__picker" role="dialog" aria-modal="true" :aria-label="categoryPickerTitle" data-test="category-sheet">
                <div class="add-record__picker-header">
                    <button type="button" class="add-record__picker-cancel" @click="cancelCategorySheet">取消</button>
                    <span class="add-record__picker-title">{{ categoryPickerTitle }}</span>
                    <button
                        type="button"
                        class="add-record__picker-confirm"
                        :disabled="!canConfirmCategory"
                        @click="confirmCategorySheet"
                    >确定</button>
                </div>

                <div v-if="categoryStep === 'secondary'" class="add-record__picker-subbar">
                    <button
                        type="button"
                        class="add-record__back-primary-btn"
                        data-test="back-to-primary-btn"
                        @click="backToPrimaryStep"
                    >
                        <van-icon name="arrow-left" />
                        <span>返回一级分类（第 {{ primaryPage }} 页）</span>
                    </button>
                </div>

                <div class="add-record__picker-body">
                    <!-- Step 1: 一级分类（含最近使用） -->
                    <template v-if="categoryStep === 'primary'">
                        <div v-if="allCategoryChoices.length === 0" class="add-record__picker-empty">暂无可用分类</div>
                        <button
                            v-for="item in pagedPrimaryChoices"
                            :key="item._key"
                            type="button"
                            class="add-record__picker-item"
                            :class="{ selected: isBrowsingPrimarySelected(item) }"
                            @click="selectPrimaryInSheet(item)"
                        >
                            <span class="add-record__picker-item-left">
                                <span class="add-record__picker-item-icon">
                                    <mobile-data-icon
                                        :icon="categoryItemIconSpec(item).icon"
                                        :fallback-icon="categoryItemIconSpec(item).fallbackIcon"
                                        :default-vant="categoryItemIconSpec(item).defaultVant"
                                        :size="20"
                                    />
                                </span>
                                <span class="add-record__picker-item-name">{{ item.typeName }}</span>
                                <span v-if="item.children && item.children.length" class="add-record__picker-count">
                                    {{ item.children.length }} 项
                                </span>
                            </span>
                            <span class="add-record__picker-item-right">
                                <span v-if="isBrowsingPrimarySelected(item)" class="add-record__selected-badge">已选</span>
                                <van-icon v-if="item.children && item.children.length" name="arrow" />
                                <van-icon v-else-if="isBrowsingPrimarySelected(item)" name="success" />
                            </span>
                        </button>
                    </template>

                    <!-- Step 2: 二级分类列表 -->
                    <template v-else>
                        <div v-if="currentBrowsingChildren.length === 0" class="add-record__picker-empty">该分类下暂无子项</div>
                        <button
                            v-for="child in pagedSecondaryChoices"
                            :key="child.id"
                            type="button"
                            class="add-record__picker-item"
                            :class="{ selected: temporarySecondaryType === child.id }"
                            @click="selectSecondaryItem(child)"
                        >
                            <span class="add-record__picker-item-left">
                                <span class="add-record__picker-item-icon">
                                    <mobile-data-icon
                                        :icon="secondaryChildIconSpec(child).icon"
                                        :fallback-icon="secondaryChildIconSpec(child).fallbackIcon"
                                        :default-vant="secondaryChildIconSpec(child).defaultVant"
                                        :size="20"
                                    />
                                </span>
                                <span class="add-record__picker-item-name">{{ child.typeName }}</span>
                            </span>
                            <span class="add-record__picker-item-right">
                                <span v-if="temporarySecondaryType === child.id" class="add-record__selected-badge">已选</span>
                                <van-icon v-if="temporarySecondaryType === child.id" name="success" />
                            </span>
                        </button>
                    </template>
                </div>

                <!-- 固定可见分页条 -->
                <div class="add-record__pager" data-test="category-pager">
                    <button
                        type="button"
                        class="add-record__pager-btn"
                        :disabled="activeCategoryPage <= 1"
                        @click="stepCategoryPage(-1)"
                    >上一页</button>
                    <span class="add-record__pager-info" data-test="category-page-info">
                        第 {{ activeCategoryPage }} / {{ activeCategoryTotalPages }} 页
                    </span>
                    <button
                        type="button"
                        class="add-record__pager-btn"
                        :disabled="activeCategoryPage >= activeCategoryTotalPages"
                        @click="stepCategoryPage(1)"
                    >下一页</button>
                </div>
            </div>
        </van-popup>

        <!-- 账户选择弹层（分页固定可见） -->
        <van-popup
            :show="showAccountPopup"
            position="bottom"
            round
            teleport="body"
            @update:show="onAccountPopupToggle"
        >
            <div class="add-record__picker" role="dialog" aria-modal="true" :aria-label="accountPickerTitle" data-test="account-sheet">
                <div class="add-record__picker-header">
                    <button type="button" class="add-record__picker-cancel" @click="closeAccountPopup">取消</button>
                    <span class="add-record__picker-title">{{ accountPickerTitle }}</span>
                    <button
                        type="button"
                        class="add-record__picker-confirm"
                        :disabled="!temporaryAccountId"
                        @click="confirmAccount"
                    >确定</button>
                </div>

                <div class="add-record__picker-body">
                    <div v-if="accountForbidden" class="add-record__picker-empty">暂无权限访问账户数据</div>
                    <div v-else-if="accountError" class="add-record__picker-empty">
                        <span>{{ accountError }}</span>
                        <button type="button" class="add-record__retry-btn" @click="retryAccounts">重试</button>
                    </div>
                    <div v-else-if="flatAccounts.length === 0" class="add-record__picker-empty">暂无可用账户</div>
                    <button
                        v-for="account in pagedAccounts"
                        :key="account.id"
                        type="button"
                        class="add-record__account-item"
                        :class="{ selected: temporaryAccountId === account.id }"
                        @click="selectAccountItem(account)"
                    >
                        <div class="add-record__account-item-main">
                            <span class="add-record__account-item-name">{{ account.accountName }}</span>
                            <span v-if="account.groupName" class="add-record__account-item-group">{{ account.groupName }}</span>
                        </div>
                        <div class="add-record__account-item-right">
                            <span class="add-record__account-item-amount">¥{{ account.balance || 0 }}</span>
                            <span v-if="temporaryAccountId === account.id" class="add-record__selected-badge">已选</span>
                            <van-icon v-if="temporaryAccountId === account.id" name="success" />
                        </div>
                    </button>
                </div>

                <div class="add-record__pager" data-test="account-pager">
                    <button
                        type="button"
                        class="add-record__pager-btn"
                        :disabled="accountPage <= 1"
                        @click="accountPage = Math.max(1, accountPage - 1)"
                    >上一页</button>
                    <span class="add-record__pager-info">第 {{ accountPage }} / {{ accountTotalPages }} 页</span>
                    <button
                        type="button"
                        class="add-record__pager-btn"
                        :disabled="accountPage >= accountTotalPages"
                        @click="accountPage = Math.min(accountTotalPages, accountPage + 1)"
                    >下一页</button>
                </div>
            </div>
        </van-popup>

        <!-- 纪念日选择弹层（分页固定可见，空列表仍可选不关联） -->
        <van-popup
            :show="showCommemorationPopup"
            position="bottom"
            round
            teleport="body"
            @update:show="onCommemorationPopupToggle"
        >
            <div class="add-record__picker" role="dialog" aria-modal="true" aria-label="关联纪念日" data-test="commemoration-sheet">
                <div class="add-record__picker-header">
                    <button type="button" class="add-record__picker-cancel" @click="closeCommemorationPopup">取消</button>
                    <span class="add-record__picker-title">关联纪念日</span>
                    <button type="button" class="add-record__picker-confirm" @click="confirmCommemoration">确定</button>
                </div>

                <div class="add-record__picker-body">
                    <div v-if="commemorationError" class="add-record__picker-hint">
                        <span>{{ commemorationError }}</span>
                        <button type="button" class="add-record__retry-btn add-record__retry-btn--sm" @click="loadCommemorationDays">重试</button>
                    </div>
                    <button
                        v-for="option in pagedCommemorations"
                        :key="String(option.id)"
                        type="button"
                        class="add-record__picker-item"
                        :class="{ selected: temporaryCommemorationId === option.id }"
                        @click="selectCommemorationOption(option)"
                    >
                        <span class="add-record__picker-item-name">{{ option.name }}</span>
                        <span class="add-record__picker-item-right">
                            <span v-if="temporaryCommemorationId === option.id" class="add-record__selected-badge">已选</span>
                            <van-icon v-if="temporaryCommemorationId === option.id" name="success" />
                        </span>
                    </button>
                    <div v-if="commemorationDays.length === 0 && !commemorationError" class="add-record__picker-footnote">
                        暂无纪念日记录，可直接选择「不关联纪念日」
                    </div>
                </div>

                <div class="add-record__pager" data-test="commemoration-pager">
                    <button
                        type="button"
                        class="add-record__pager-btn"
                        :disabled="commemorationPage <= 1"
                        @click="commemorationPage = Math.max(1, commemorationPage - 1)"
                    >上一页</button>
                    <span class="add-record__pager-info">第 {{ commemorationPage }} / {{ commemorationTotalPages }} 页</span>
                    <button
                        type="button"
                        class="add-record__pager-btn"
                        :disabled="commemorationPage >= commemorationTotalPages"
                        @click="commemorationPage = Math.min(commemorationTotalPages, commemorationPage + 1)"
                    >下一页</button>
                </div>
            </div>
        </van-popup>

        <!-- 备注编辑层（跟随系统键盘可视高度） -->
        <van-popup
            :show="showRemarkPopup"
            position="bottom"
            round
            teleport="body"
            @update:show="onRemarkPopupToggle"
        >
            <div
                class="add-record__editor-sheet"
                :style="editorSheetStyle"
                role="dialog"
                aria-modal="true"
                aria-label="编辑备注"
                data-test="remark-sheet"
            >
                <div class="add-record__picker-header">
                    <button type="button" class="add-record__picker-cancel" @click="cancelRemarkSheet">取消</button>
                    <span class="add-record__picker-title">编辑备注</span>
                    <button type="button" class="add-record__picker-confirm" data-test="remark-confirm" @click="confirmRemarkSheet">完成</button>
                </div>
                <div class="add-record__editor-body">
                    <textarea
                        ref="remarkTextarea"
                        v-model="remarkDraft"
                        class="add-record__remark-textarea"
                        placeholder="输入备注信息（最多 200 字）"
                        maxlength="200"
                        rows="4"
                        data-test="remark-textarea"
                    />
                    <div class="add-record__editor-meta">
                        <span>取消将保留打开前的备注</span>
                        <span>{{ remarkDraft.length }}/200</span>
                    </div>
                </div>
            </div>
        </van-popup>

        <!-- AI 记账独立编辑层 -->
        <van-popup
            :show="showAiPopup"
            position="bottom"
            round
            teleport="body"
            @update:show="onAiPopupToggle"
        >
            <div
                class="add-record__editor-sheet"
                :style="editorSheetStyle"
                role="dialog"
                aria-modal="true"
                aria-label="AI 智能记账"
                data-test="ai-sheet"
            >
                <div class="add-record__picker-header">
                    <button type="button" class="add-record__picker-cancel" @click="closeAiSheet">取消</button>
                    <span class="add-record__picker-title">AI 智能记账</span>
                    <button
                        type="button"
                        class="add-record__picker-confirm add-record__ai-parse-btn"
                        :class="{ disabled: aiParsing }"
                        :disabled="aiParsing"
                        @click="handleAiParse"
                    >{{ aiParsing ? '解析中...' : '解析' }}</button>
                </div>
                <div class="add-record__editor-body">
                    <input
                        ref="aiInput"
                        v-model="aiInputText"
                        type="text"
                        placeholder="说点什么，如：午餐花了25元"
                        class="add-record__ai-input"
                        @keyup.enter="handleAiParse"
                    >
                    <div v-if="aiError" class="add-record__editor-error" role="alert">
                        <van-icon name="warning-o" />
                        <span>{{ aiError }}</span>
                    </div>
                    <div v-else class="add-record__editor-meta">
                        <span>解析成功将自动回填，失败保留当前文本</span>
                    </div>
                </div>
            </div>
        </van-popup>

        <!-- 附件预览与上传层 -->
        <van-popup
            :show="showAttachmentPopup"
            position="bottom"
            round
            teleport="body"
            @update:show="onAttachmentPopupToggle"
        >
            <div class="add-record__picker" role="dialog" aria-modal="true" aria-label="附件预览与上传" data-test="attachment-sheet">
                <div class="add-record__picker-header">
                    <button type="button" class="add-record__picker-cancel" @click="closeAttachmentSheet">关闭</button>
                    <span class="add-record__picker-title">附件（{{ imageList.length }}）</span>
                    <button
                        type="button"
                        class="add-record__picker-confirm"
                        :disabled="uploading"
                        @click="handleCamera"
                    >{{ uploading ? '上传中' : '上传' }}</button>
                </div>

                <div class="add-record__attach-body">
                    <div v-if="imageList.length === 0" class="add-record__picker-empty">
                        暂无附件，点击右上角或下方按钮添加图片
                    </div>
                    <div v-else class="add-record__attach-viewer">
                        <div class="add-record__attach-stage">
                            <img
                                :src="imageList[activeAttachmentIndex]"
                                class="add-record__attach-img"
                                :alt="'附件 ' + (activeAttachmentIndex + 1)"
                                @click="handlePreviewImage(activeAttachmentIndex)"
                            >
                        </div>
                        <div class="add-record__attach-controls">
                            <button
                                type="button"
                                class="add-record__pager-btn"
                                :disabled="activeAttachmentIndex <= 0"
                                @click="activeAttachmentIndex = Math.max(0, activeAttachmentIndex - 1)"
                            >上一张</button>
                            <span class="add-record__pager-info" data-test="attachment-index">
                                {{ activeAttachmentIndex + 1 }} / {{ imageList.length }}
                            </span>
                            <button
                                type="button"
                                class="add-record__pager-btn"
                                :disabled="activeAttachmentIndex >= imageList.length - 1"
                                @click="activeAttachmentIndex = Math.min(imageList.length - 1, activeAttachmentIndex + 1)"
                            >下一张</button>
                            <button
                                type="button"
                                class="add-record__attach-remove-btn"
                                aria-label="删除当前附件"
                                @click="removeAttachment(activeAttachmentIndex)"
                            >删除</button>
                        </div>
                    </div>
                    <div class="add-record__attach-footer">
                        <button
                            type="button"
                            class="add-record__upload-btn"
                            :disabled="uploading"
                            @click="handleCamera"
                        >
                            <van-icon name="photograph" />
                            <span>{{ uploading ? '正在上传...' : '选择并上传图片' }}</span>
                        </button>
                    </div>
                </div>
            </div>
        </van-popup>

        <!-- 隐藏文件选择 -->
        <input
            ref="fileInput"
            type="file"
            accept="image/*"
            multiple
            style="display: none"
            @change="onFileChange"
        >
    </div>
</template>

<script>
import { getClassificationList } from '@/api/px/life/bookkeeping/classification'
import { getAccountList } from '@/api/px/life/bookkeeping/account'
import { addRecord, aiParse, delRecord, getRecord, updateRecord } from '@/api/px/life/bookkeeping/record'
import { listDay } from '@/api/px/life/commemorationDay'
import { uploadImage } from '@/api/system/image'
import { isForbidden } from '@/utils/request'
import { showImagePreview } from 'vant'
import 'vant/es/image-preview/style'
import { getCategoryIconSpec, isRecentCategoryGroup } from '@/mobile/utils/icon'
import { mConfirm, mError, mLoading, mSuccess, closeToast, showToast } from '@/mobile/utils/ui'
import MobileDataIcon from '@/mobile/components/MobileDataIcon.vue'
import Calculator from './components/Calculator.vue'
import BookkeepingAmount from '@/components/BookkeepingAmount/index.vue'

export default {
    name: 'MBookkeepingRecordAdd',
    components: { BookkeepingAmount, Calculator, MobileDataIcon },
    data() {
        return {
            typeTabs: [
                { label: '支出', value: '1' },
                { label: '收入', value: '0' },
                { label: '转账', value: '2' }
            ],
            active: '1',
            money: '',
            temporaryForm: {
                primaryType: '',
                secondaryType: '',
                account: '',
                otherAccountName: ''
            },
            recordForm: {
                id: null,
                money: 0,
                payTime: new Date(),
                remark: '',
                type: '',
                typeObject: null,
                account: '',
                otherAccount: '',
                commemorationDayId: null,
                typeDifference: '1'
            },
            accountPickerMode: 'account',
            typeColumns: [],
            accountColumns: [],
            imageList: [],
            activeAttachmentIndex: 0,
            uploading: false,

            // 竞态序号（类型快速切换时只消费当前请求）
            loadSeq: 0,
            categoryLoading: false,
            accountLoading: false,
            categoryError: '',
            accountError: '',
            commemorationError: '',
            categoryForbidden: false,
            accountForbidden: false,
            recordForbidden: false,
            isInitializing: false,
            isSubmitting: false,

            // 分类选择层状态（分页 + 取消恢复快照）
            showCategoryPopup: false,
            categoryStep: 'primary', // 'primary' | 'secondary'
            browsingPrimary: null,
            primaryPage: 1,
            secondaryPage: 1,
            temporarySecondaryType: '',
            categorySnapshot: null,

            // 账户选择层状态（分页）
            showAccountPopup: false,
            temporaryAccountId: '',
            accountPage: 1,

            // 纪念日选择层状态（分页）
            commemorationDays: [],
            showCommemorationPopup: false,
            temporaryCommemorationId: null,
            commemorationPage: 1,

            // 备注 & AI 独立编辑层（与数字键盘互斥）
            keypadSuspended: false,
            showRemarkPopup: false,
            remarkDraft: '',
            showAiPopup: false,
            aiInputText: '',
            aiParsing: false,
            aiError: '',
            showAttachmentPopup: false,

            // 焦点回归 & 视口适配
            lastTriggerEl: null,
            viewportHeight: typeof window !== 'undefined' ? window.innerHeight : 844,
            visualViewportHeight: typeof window !== 'undefined' ? window.innerHeight : 844
        }
    },
    computed: {
        isCompact() {
            return this.viewportHeight <= 700
        },
        listPageSize() {
            return Math.max(4, Math.min(6, Math.floor((this.viewportHeight * 0.42) / 52)))
        },
        editorSheetStyle() {
            const maxH = Math.max(220, Math.floor(this.visualViewportHeight * 0.72))
            return { maxHeight: `${maxH}px` }
        },
        forbiddenState() {
            if (this.recordForbidden || this.accountForbidden) return true
            return this.active !== '2' && this.categoryForbidden
        },
        isSubmitBlocked() {
            if (this.forbiddenState) return true
            if (this.accountLoading) return true
            if (this.active !== '2' && this.categoryLoading) return true
            return false
        },
        indicatorStyle() {
            const index = this.typeTabs.findIndex(tab => tab.value === this.active)
            const step = 100 / this.typeTabs.length
            return `left: ${index * step}%;`
        },
        // 后端合成的「最近使用」分组（进入全部分类后可见）
        recentCategoryGroup() {
            return this.typeColumns.find(item => isRecentCategoryGroup(item)) || null
        },
        // 真实一级分类列表（按接口顺序，不含合成的「最近使用」）
        realPrimaryCategories() {
            return this.typeColumns.filter(item => !isRecentCategoryGroup(item))
        },
        categoryEmpty() {
            return !this.categoryLoading && !this.categoryError && !this.categoryForbidden && this.allCategoryChoices.length === 0
        },
        accountEmpty() {
            return !this.accountLoading && !this.accountError && !this.accountForbidden && this.flatAccounts.length === 0
        },
        // 主屏一级分类：最多 3 格 + 第 4 格固定全部分类；若选中第 4 个及以后，替换第 3 格并保持前两格稳定
        visiblePrimaryCategories() {
            const list = this.realPrimaryCategories
            if (list.length <= 3) return list
            const selectedIdx = list.findIndex(item => this.isPrimarySelected(item))
            if (selectedIdx >= 3) {
                return [list[0], list[1], list[selectedIdx]]
            }
            return list.slice(0, 3)
        },
        // 全部分类步进列表：若有带子项的「最近使用」，置顶展示
        allCategoryChoices() {
            const items = []
            if (this.recentCategoryGroup && Array.isArray(this.recentCategoryGroup.children) && this.recentCategoryGroup.children.length > 0) {
                items.push({
                    ...this.recentCategoryGroup,
                    _key: '__recent__',
                    _isRecent: true
                })
            }
            this.realPrimaryCategories.forEach(item => {
                items.push({
                    ...item,
                    _key: `cat-${item.id}`,
                    _isRecent: false
                })
            })
            return items
        },
        primaryTotalPages() {
            return Math.max(1, Math.ceil(this.allCategoryChoices.length / this.listPageSize))
        },
        pagedPrimaryChoices() {
            const start = (this.primaryPage - 1) * this.listPageSize
            return this.allCategoryChoices.slice(start, start + this.listPageSize)
        },
        currentBrowsingChildren() {
            return (this.browsingPrimary && Array.isArray(this.browsingPrimary.children)) ? this.browsingPrimary.children : []
        },
        secondaryTotalPages() {
            return Math.max(1, Math.ceil(this.currentBrowsingChildren.length / this.listPageSize))
        },
        pagedSecondaryChoices() {
            const start = (this.secondaryPage - 1) * this.listPageSize
            return this.currentBrowsingChildren.slice(start, start + this.listPageSize)
        },
        activeCategoryPage() {
            return this.categoryStep === 'primary' ? this.primaryPage : this.secondaryPage
        },
        activeCategoryTotalPages() {
            return this.categoryStep === 'primary' ? this.primaryTotalPages : this.secondaryTotalPages
        },
        categoryPickerTitle() {
            if (this.categoryStep === 'secondary' && this.browsingPrimary) {
                return `选择分类 · ${this.browsingPrimary.typeName}`
            }
            return '全部分类'
        },
        canConfirmCategory() {
            if (this.categoryStep === 'secondary') return Boolean(this.temporarySecondaryType)
            return Boolean(this.recordForm.type || this.temporaryForm.primaryType)
        },
        // 当前选中的真实分类节点与所属一级分类
        selectedCategoryMatch() {
            const targetId = this.recordForm.type
            if (targetId !== '' && targetId !== null && targetId !== undefined) {
                for (const parent of this.realPrimaryCategories) {
                    if (parent.children && parent.children.length) {
                        const child = parent.children.find(c => c.id === targetId)
                        if (child) return { node: child, parent }
                    }
                    if (parent.id === targetId) {
                        return { node: parent, parent: null }
                    }
                }
                // 兜底检查最近使用子项
                if (this.recentCategoryGroup && this.recentCategoryGroup.children) {
                    const recentChild = this.recentCategoryGroup.children.find(c => c.id === targetId)
                    if (recentChild) {
                        const parent = this.realPrimaryCategories.find(p => p.id === recentChild.typeParentId) || null
                        return { node: recentChild, parent }
                    }
                }
            }
            if (this.recordForm.typeObject) {
                const parent = this.realPrimaryCategories.find(p => p.id === this.recordForm.typeObject.typeParentId) || null
                return { node: this.recordForm.typeObject, parent }
            }
            return { node: null, parent: null }
        },
        currentCategoryName() {
            return (this.selectedCategoryMatch.node && this.selectedCategoryMatch.node.typeName) || ''
        },
        currentCategoryIconSpec() {
            return getCategoryIconSpec(this.selectedCategoryMatch.node, this.selectedCategoryMatch.parent)
        },
        // 金额动态字号，长金额优先缩字号保持完整显示
        amountSizeClass() {
            const len = String(this.recordForm.money || 0).length
            if (len > 14) return 'is-xs'
            if (len > 10) return 'is-sm'
            if (len > 7) return 'is-md'
            return ''
        },
        // 算式展示：正常完整显示，超长省略前段保留末尾
        displayExpression() {
            const raw = String(this.money || '')
            if (raw.length <= 24) return raw
            return '…' + raw.slice(-22)
        },
        // 扁平化账户列表用于分页选择
        flatAccounts() {
            const list = []
            for (const group of this.accountColumns) {
                const groupName = group.accountName || group.typeName || group.dictLabel || ''
                if (Array.isArray(group.children) && group.children.length > 0) {
                    for (const acc of group.children) {
                        list.push({ ...acc, groupName })
                    }
                } else if (group.id) {
                    list.push({ ...group, groupName: '' })
                }
            }
            return list
        },
        accountTotalPages() {
            return Math.max(1, Math.ceil(this.flatAccounts.length / this.listPageSize))
        },
        pagedAccounts() {
            const start = (this.accountPage - 1) * this.listPageSize
            return this.flatAccounts.slice(start, start + this.listPageSize)
        },
        accountPickerTitle() {
            if (this.accountPickerMode === 'out') return '选择转出账户'
            if (this.accountPickerMode === 'in') return '选择转入账户'
            return '选择账户'
        },
        isSameTransferAccount() {
            return this.active === '2'
                && Boolean(this.recordForm.account)
                && Boolean(this.recordForm.otherAccount)
                && this.recordForm.account === this.recordForm.otherAccount
        },
        commemorationOptions() {
            return [{ id: null, name: '不关联纪念日' }].concat(
                this.commemorationDays.map(item => ({ id: item.id, name: item.name }))
            )
        },
        commemorationTotalPages() {
            return Math.max(1, Math.ceil(this.commemorationOptions.length / this.listPageSize))
        },
        pagedCommemorations() {
            const start = (this.commemorationPage - 1) * this.listPageSize
            return this.commemorationOptions.slice(start, start + this.listPageSize)
        },
        selectedCommemorationName() {
            if (this.recordForm.commemorationDayId === null || this.recordForm.commemorationDayId === undefined) {
                return '不关联纪念日'
            }
            const hit = this.commemorationDays.find(item => item.id === this.recordForm.commemorationDayId)
            return hit ? hit.name : '不关联纪念日'
        },
        remarkSummary() {
            const text = String(this.recordForm.remark || '').trim()
            if (!text) return '填备注'
            return text.split(/\r?\n/)[0]
        }
    },
    watch: {
        active(newAction) {
            if (this.isInitializing) return
            this.recordForm.typeDifference = newAction
            this.temporaryForm.primaryType = ''
            this.temporaryForm.secondaryType = ''
            this.temporaryForm.account = ''
            this.temporaryForm.otherAccountName = ''
            this.recordForm.account = ''
            this.recordForm.otherAccount = ''
            this.recordForm.typeObject = null
            this.temporaryAccountId = ''
            this.temporarySecondaryType = ''
            this.categoryError = ''
            this.categoryForbidden = false
            if (newAction === '2') {
                this.recordForm.type = 0
                this.typeColumns = []
            } else {
                this.recordForm.type = ''
            }
            this.loadListsAndSetDefault()
        }
    },
    mounted() {
        this.updateViewportMetrics()
        window.addEventListener('resize', this.updateViewportMetrics)
        window.addEventListener('keydown', this.handleGlobalKeydown)
        if (window.visualViewport) {
            window.visualViewport.addEventListener('resize', this.updateViewportMetrics)
        }

        const query = this.$route.query || {}
        if (query.recordId) {
            this.recordForm.id = query.recordId
        }
        if (query.date && !query.recordId) {
            this.recordForm.payTime = new Date(query.date + 'T12:00:00')
        }
        this.initData().then(() => {
            if (query.text) {
                this.aiInputText = String(query.text)
                this.openAiSheet()
                this.handleAiParse()
            }
        })
    },
    beforeUnmount() {
        window.removeEventListener('resize', this.updateViewportMetrics)
        window.removeEventListener('keydown', this.handleGlobalKeydown)
        if (window.visualViewport) {
            window.visualViewport.removeEventListener('resize', this.updateViewportMetrics)
        }
    },
    methods: {
        updateViewportMetrics() {
            this.viewportHeight = window.innerHeight || 844
            this.visualViewportHeight = (window.visualViewport && window.visualViewport.height) || this.viewportHeight
        },
        handleGlobalKeydown(e) {
            if (e.key !== 'Escape') return
            if (this.showRemarkPopup) {
                e.preventDefault()
                this.cancelRemarkSheet()
            } else if (this.showAiPopup) {
                e.preventDefault()
                this.closeAiSheet()
            } else if (this.showCategoryPopup) {
                e.preventDefault()
                this.cancelCategorySheet()
            } else if (this.showAccountPopup) {
                e.preventDefault()
                this.closeAccountPopup()
            } else if (this.showCommemorationPopup) {
                e.preventDefault()
                this.closeCommemorationPopup()
            } else if (this.showAttachmentPopup) {
                e.preventDefault()
                this.closeAttachmentSheet()
            }
        },
        rememberTrigger(event) {
            const target = (event && event.currentTarget) || document.activeElement
            this.lastTriggerEl = target && typeof target.focus === 'function' ? target : null
        },
        restoreFocus() {
            const el = this.lastTriggerEl
            this.lastTriggerEl = null
            if (el && typeof el.focus === 'function') {
                this.$nextTick(() => {
                    try { el.focus() } catch { /* ignore */ }
                })
            }
        },
        isPrimarySelected(category) {
            if (!category) return false
            return this.temporaryForm.primaryType === category.id || this.temporaryForm.primaryType === category.typeName
        },
        isBrowsingPrimarySelected(item) {
            if (item._isRecent) return false
            return this.isPrimarySelected(item)
        },
        categoryItemIconSpec(item) {
            return getCategoryIconSpec(item, null)
        },
        secondaryChildIconSpec(child) {
            let parent = this.browsingPrimary
            if (!parent || isRecentCategoryGroup(parent)) {
                parent = this.realPrimaryCategories.find(p => p.id === child.typeParentId) || null
            }
            return getCategoryIconSpec(child, parent)
        },
        async initData() {
            this.loadCommemorationDays()
            if (!this.recordForm.id) {
                await this.loadListsAndSetDefault()
                return
            }
            this.isInitializing = true
            try {
                const res = await getRecord(this.recordForm.id)
                const data = res.data || {}
                this.active = (data.typeObject && data.typeObject.typeDifference)
                    || (data.otherAccount ? '2' : '1')
                this.recordForm = {
                    ...data,
                    payTime: new Date(data.payTime || new Date())
                }
                this.money = String(this.recordForm.money || 0)
                this.recordForm.typeDifference = this.active
                this.imageList = data.images ? data.images.split(',').filter(Boolean) : []
                if (data.typeObject) {
                    this.temporaryForm.primaryType = data.typeObject.typeParentId || data.typeObject.id
                    this.temporaryForm.secondaryType = data.typeObject.id
                    this.temporarySecondaryType = data.typeObject.id
                }
                if (data.account) {
                    this.temporaryForm.account = data.accountObject ? data.accountObject.accountName : data.accountName
                    this.recordForm.account = data.account
                    this.temporaryAccountId = data.account
                }
                if (data.otherAccount) {
                    this.recordForm.otherAccount = data.otherAccount
                    this.temporaryForm.otherAccountName = data.otherAccountObject
                        ? data.otherAccountObject.accountName : ''
                }
            } catch (error) {
                if (isForbidden(error)) {
                    this.recordForbidden = true
                }
                console.error('初始化数据失败:', error)
            } finally {
                this.isInitializing = false
            }
            await this.loadListsAndSetDefault()
        },
        async loadCommemorationDays() {
            this.commemorationError = ''
            try {
                const res = await listDay({ pageNum: 1, pageSize: 100 })
                this.commemorationDays = res.rows || res.data || []
            } catch (e) {
                this.commemorationDays = []
                this.commemorationError = '纪念日加载失败'
            }
        },
        async loadCategories(seq, reqActive) {
            if (reqActive === '2') {
                this.typeColumns = []
                this.categoryLoading = false
                this.categoryError = ''
                this.categoryForbidden = false
                return
            }
            this.categoryLoading = true
            this.categoryError = ''
            this.categoryForbidden = false
            try {
                const response = await getClassificationList({ typeDifference: reqActive })
                if (seq !== this.loadSeq || reqActive !== this.active) return
                this.typeColumns = response.data || []
                localStorage.setItem('typeColumns', JSON.stringify(this.typeColumns))
            } catch (err) {
                if (seq !== this.loadSeq || reqActive !== this.active) return
                this.typeColumns = []
                if (isForbidden(err)) {
                    this.categoryForbidden = true
                } else {
                    this.categoryError = '分类加载失败'
                }
            } finally {
                if (seq === this.loadSeq && reqActive === this.active) {
                    this.categoryLoading = false
                }
            }
        },
        async loadAccounts(seq, reqActive) {
            this.accountLoading = true
            this.accountError = ''
            this.accountForbidden = false
            try {
                const params = reqActive === '2' ? {} : { typeDifference: reqActive }
                const response = await getAccountList(params)
                if (seq !== this.loadSeq || reqActive !== this.active) return
                this.accountColumns = response.data || []
                localStorage.setItem('accountColumns', JSON.stringify(this.accountColumns))
            } catch (err) {
                if (seq !== this.loadSeq || reqActive !== this.active) return
                this.accountColumns = []
                if (isForbidden(err)) {
                    this.accountForbidden = true
                } else {
                    this.accountError = '账户加载失败'
                }
            } finally {
                if (seq === this.loadSeq && reqActive === this.active) {
                    this.accountLoading = false
                }
            }
        },
        async loadListsAndSetDefault() {
            const seq = ++this.loadSeq
            const reqActive = this.active
            await Promise.all([
                this.loadCategories(seq, reqActive),
                this.loadAccounts(seq, reqActive)
            ])
            if (seq !== this.loadSeq || reqActive !== this.active) return
            this.setDefaultSelection()
        },
        async retryCategories() {
            const seq = ++this.loadSeq
            const reqActive = this.active
            await this.loadCategories(seq, reqActive)
            if (seq === this.loadSeq && reqActive === this.active) {
                this.setDefaultSelection()
            }
        },
        async retryAccounts() {
            const seq = ++this.loadSeq
            const reqActive = this.active
            await this.loadAccounts(seq, reqActive)
            if (seq === this.loadSeq && reqActive === this.active) {
                this.setDefaultSelection()
            }
        },
        setDefaultSelection() {
            if (this.active === '2') {
                this.setDefaultTransferAccounts()
                return
            }
            if (!this.recordForm.type) {
                // 若有「最近使用」真实子项，选中其首项并解析真实一级；否则取第一个真实一级分类的首项/叶子
                const recentFirst = this.recentCategoryGroup
                    && Array.isArray(this.recentCategoryGroup.children)
                    && this.recentCategoryGroup.children[0]
                if (recentFirst) {
                    this.applyCategoryNode(recentFirst)
                } else if (this.realPrimaryCategories.length > 0) {
                    const firstPrimary = this.realPrimaryCategories[0]
                    if (firstPrimary.children && firstPrimary.children.length > 0) {
                        this.applyCategoryNode(firstPrimary.children[0], firstPrimary)
                    } else {
                        this.applyCategoryNode(firstPrimary, null)
                    }
                }
            } else {
                // 编辑或已有选中时，确保 primaryType 对齐真实一级分类
                const match = this.selectedCategoryMatch
                if (match.parent) {
                    this.temporaryForm.primaryType = match.parent.id
                } else if (match.node) {
                    this.temporaryForm.primaryType = match.node.typeParentId || match.node.id
                }
            }

            if (!this.recordForm.account && this.flatAccounts.length > 0) {
                const firstAccount = this.flatAccounts[0]
                this.temporaryForm.account = firstAccount.accountName
                this.recordForm.account = firstAccount.id
                this.temporaryAccountId = firstAccount.id
            } else if (this.recordForm.account && !this.temporaryForm.account) {
                const found = this.findAccountById(this.recordForm.account)
                if (found) this.temporaryForm.account = found.accountName
            }
        },
        setDefaultTransferAccounts() {
            if (this.flatAccounts.length === 0) return
            if (!this.recordForm.account) {
                const out = this.flatAccounts[0]
                this.recordForm.account = out.id
                this.temporaryForm.account = out.accountName
            }
            if (!this.recordForm.otherAccount) {
                const inAcc = this.flatAccounts.find(a => a.id !== this.recordForm.account) || this.flatAccounts[0]
                this.recordForm.otherAccount = inAcc.id
                this.temporaryForm.otherAccountName = inAcc.accountName
            }
        },
        applyCategoryNode(node, explicitParent = null) {
            if (!node) return
            let parent = explicitParent
            if (!parent || isRecentCategoryGroup(parent)) {
                parent = this.realPrimaryCategories.find(
                    p => p.id === node.typeParentId || (p.children && p.children.some(c => c.id === node.id))
                ) || null
            }
            this.temporaryForm.primaryType = parent ? parent.id : node.id
            this.temporaryForm.secondaryType = node.id
            this.temporarySecondaryType = node.id
            this.recordForm.type = node.id
            this.recordForm.typeObject = node
        },
        handleTabChange(value) {
            if (this.active === value) return
            this.active = value
            this.recordForm.typeDifference = value
        },

        // ---- 分类选择层 ----
        saveCategorySnapshot() {
            this.categorySnapshot = {
                primaryType: this.temporaryForm.primaryType,
                secondaryType: this.temporaryForm.secondaryType,
                type: this.recordForm.type,
                typeObject: this.recordForm.typeObject,
                temporarySecondaryType: this.temporarySecondaryType
            }
        },
        restoreCategorySnapshot() {
            if (!this.categorySnapshot) return
            this.temporaryForm.primaryType = this.categorySnapshot.primaryType
            this.temporaryForm.secondaryType = this.categorySnapshot.secondaryType
            this.recordForm.type = this.categorySnapshot.type
            this.recordForm.typeObject = this.categorySnapshot.typeObject
            this.temporarySecondaryType = this.categorySnapshot.temporarySecondaryType
            this.categorySnapshot = null
        },
        handleSelectPrimaryType(category, event) {
            if (!category) return
            if (category.children && category.children.length > 0) {
                this.rememberTrigger(event)
                this.saveCategorySnapshot()
                this.browsingPrimary = category
                const idx = this.allCategoryChoices.findIndex(item => item.id === category.id)
                this.primaryPage = idx >= 0 ? Math.floor(idx / this.listPageSize) + 1 : 1
                const currentChild = category.children.find(c => c.id === this.recordForm.type)
                this.temporarySecondaryType = currentChild ? currentChild.id : category.children[0].id
                const childIdx = category.children.findIndex(c => c.id === this.temporarySecondaryType)
                this.secondaryPage = childIdx >= 0 ? Math.floor(childIdx / this.listPageSize) + 1 : 1
                this.categoryStep = 'secondary'
                this.showCategoryPopup = true
            } else {
                // 叶子节点直接选中
                this.applyCategoryNode(category, null)
            }
        },
        openAllCategoriesSheet(event) {
            this.rememberTrigger(event)
            this.saveCategorySnapshot()
            this.categoryStep = 'primary'
            this.browsingPrimary = null
            const selectedIdx = this.allCategoryChoices.findIndex(item => !item._isRecent && this.isPrimarySelected(item))
            this.primaryPage = selectedIdx >= 0 ? Math.floor(selectedIdx / this.listPageSize) + 1 : 1
            this.showCategoryPopup = true
        },
        openCurrentCategorySheet(event) {
            const match = this.selectedCategoryMatch
            if (match.parent && match.parent.children && match.parent.children.length > 0) {
                this.handleSelectPrimaryType(match.parent, event)
                return
            }
            this.openAllCategoriesSheet(event)
        },
        selectPrimaryInSheet(item) {
            if (item.children && item.children.length > 0) {
                this.browsingPrimary = item
                const existing = item.children.find(c => c.id === this.recordForm.type)
                this.temporarySecondaryType = existing ? existing.id : item.children[0].id
                this.secondaryPage = 1
                this.categoryStep = 'secondary'
            } else {
                this.applyCategoryNode(item, null)
                this.categorySnapshot = null
                this.showCategoryPopup = false
                this.restoreFocus()
            }
        },
        backToPrimaryStep() {
            // 返回一级分类保留所在页 primaryPage
            this.categoryStep = 'primary'
        },
        selectSecondaryItem(child) {
            this.temporarySecondaryType = child.id
            this.applyCategoryNode(child, this.browsingPrimary)
            this.categorySnapshot = null
            this.showCategoryPopup = false
            this.restoreFocus()
        },
        confirmCategorySheet() {
            if (this.categoryStep === 'secondary' && this.browsingPrimary) {
                const child = (this.browsingPrimary.children || []).find(c => c.id === this.temporarySecondaryType)
                if (child) {
                    this.applyCategoryNode(child, this.browsingPrimary)
                }
            }
            this.categorySnapshot = null
            this.showCategoryPopup = false
            this.restoreFocus()
        },
        cancelCategorySheet() {
            this.restoreCategorySnapshot()
            this.showCategoryPopup = false
            this.restoreFocus()
        },
        onCategoryPopupToggle(val) {
            if (!val && this.showCategoryPopup) {
                this.cancelCategorySheet()
            }
        },
        stepCategoryPage(delta) {
            if (this.categoryStep === 'primary') {
                this.primaryPage = Math.max(1, Math.min(this.primaryTotalPages, this.primaryPage + delta))
            } else {
                this.secondaryPage = Math.max(1, Math.min(this.secondaryTotalPages, this.secondaryPage + delta))
            }
        },

        // ---- 账户选择层 ----
        openAccountPicker(mode, event) {
            this.rememberTrigger(event)
            this.accountPickerMode = mode
            this.temporaryAccountId = mode === 'in'
                ? (this.recordForm.otherAccount || '')
                : (this.recordForm.account || '')
            const idx = this.flatAccounts.findIndex(a => a.id === this.temporaryAccountId)
            this.accountPage = idx >= 0 ? Math.floor(idx / this.listPageSize) + 1 : 1
            this.showAccountPopup = true
        },
        findAccountById(id) {
            return this.flatAccounts.find(a => a.id === id) || null
        },
        applyAccountSelection(account) {
            if (!account) return
            if (this.accountPickerMode === 'in') {
                this.temporaryForm.otherAccountName = account.accountName
                this.recordForm.otherAccount = account.id
            } else {
                this.temporaryForm.account = account.accountName
                this.recordForm.account = account.id
            }
        },
        selectAccountItem(account) {
            this.temporaryAccountId = account.id
            this.applyAccountSelection(account)
            this.showAccountPopup = false
            this.restoreFocus()
        },
        confirmAccount() {
            if (this.temporaryAccountId) {
                this.applyAccountSelection(this.findAccountById(this.temporaryAccountId))
            }
            this.showAccountPopup = false
            this.restoreFocus()
        },
        closeAccountPopup() {
            this.showAccountPopup = false
            this.restoreFocus()
        },
        onAccountPopupToggle(val) {
            if (!val && this.showAccountPopup) {
                this.closeAccountPopup()
            }
        },

        // ---- 纪念日选择层 ----
        openCommemorationPicker(event) {
            this.rememberTrigger(event)
            this.temporaryCommemorationId = this.recordForm.commemorationDayId ?? null
            const idx = this.commemorationOptions.findIndex(o => o.id === this.temporaryCommemorationId)
            this.commemorationPage = idx >= 0 ? Math.floor(idx / this.listPageSize) + 1 : 1
            this.showCommemorationPopup = true
        },
        selectCommemorationOption(option) {
            this.temporaryCommemorationId = option.id
            this.recordForm.commemorationDayId = option.id
            this.showCommemorationPopup = false
            this.restoreFocus()
        },
        confirmCommemoration() {
            this.recordForm.commemorationDayId = this.temporaryCommemorationId
            this.showCommemorationPopup = false
            this.restoreFocus()
        },
        closeCommemorationPopup() {
            this.showCommemorationPopup = false
            this.restoreFocus()
        },
        onCommemorationPopupToggle(val) {
            if (!val && this.showCommemorationPopup) {
                this.closeCommemorationPopup()
            }
        },

        // ---- 备注编辑层（先暂停自绘数字键盘再聚焦文本输入） ----
        openRemarkSheet(event) {
            this.rememberTrigger(event)
            this.keypadSuspended = true
            this.remarkDraft = String(this.recordForm.remark || '')
            this.showRemarkPopup = true
            this.$nextTick(() => {
                if (this.$refs.remarkTextarea) {
                    this.$refs.remarkTextarea.focus()
                }
            })
        },
        confirmRemarkSheet() {
            this.recordForm.remark = this.remarkDraft
            this.showRemarkPopup = false
            this.keypadSuspended = false
            this.restoreFocus()
        },
        cancelRemarkSheet() {
            this.showRemarkPopup = false
            this.keypadSuspended = false
            this.restoreFocus()
        },
        onRemarkPopupToggle(val) {
            if (!val && this.showRemarkPopup) {
                this.cancelRemarkSheet()
            }
        },

        // ---- AI 独立编辑层（先暂停自绘数字键盘再聚焦文本输入） ----
        openAiSheet(event) {
            this.rememberTrigger(event)
            this.keypadSuspended = true
            this.aiError = ''
            this.showAiPopup = true
            this.$nextTick(() => {
                if (this.$refs.aiInput) {
                    this.$refs.aiInput.focus()
                }
            })
        },
        closeAiSheet() {
            this.showAiPopup = false
            this.keypadSuspended = false
            this.restoreFocus()
        },
        onAiPopupToggle(val) {
            if (!val && this.showAiPopup) {
                this.closeAiSheet()
            }
        },
        async handleAiParse() {
            if (!this.aiInputText.trim()) {
                this.aiError = '请输入记账描述'
                showToast('请输入记账描述')
                return
            }
            if (this.aiParsing) return
            this.aiParsing = true
            this.aiError = ''
            try {
                const res = await aiParse(this.aiInputText)
                const data = res.data
                if (!data || !data.money) {
                    this.aiError = '未能识别有效金额，请补充描述后重试'
                    showToast('未能识别，请重新描述')
                    return
                }

                if (data.type !== undefined && data.type !== null) {
                    const newActive = String(data.type)
                    if (newActive !== this.active) {
                        this.isInitializing = true
                        this.active = newActive
                        this.recordForm.typeDifference = newActive
                        this.isInitializing = false
                        await this.loadListsAndSetDefault()
                    }
                }

                this.recordForm.money = parseFloat(data.money) || 0
                this.money = String(this.recordForm.money)

                if (data.typeId) {
                    this.recordForm.type = data.typeId
                    let matched = false
                    for (const parent of this.realPrimaryCategories) {
                        if (parent.children) {
                            const child = parent.children.find(c => c.id === data.typeId)
                            if (child) {
                                this.applyCategoryNode(child, parent)
                                matched = true
                                break
                            }
                        }
                        if (parent.id === data.typeId) {
                            this.applyCategoryNode(parent, null)
                            matched = true
                            break
                        }
                    }
                    if (!matched) {
                        this.temporaryForm.primaryType = data.typeId
                    }
                }

                const parsedAccountId = data.accountId || (typeof data.account === 'number' ? data.account : null)
                if (parsedAccountId) {
                    this.recordForm.account = parsedAccountId
                    this.temporaryAccountId = parsedAccountId
                    const acc = this.findAccountById(parsedAccountId)
                    if (acc) {
                        this.temporaryForm.account = acc.accountName
                    } else if (data.accountName) {
                        this.temporaryForm.account = data.accountName
                    }
                } else if (data.accountName) {
                    this.temporaryForm.account = data.accountName
                } else if (typeof data.account === 'string' && data.account) {
                    this.temporaryForm.account = data.account
                }

                if (data.remark) {
                    this.recordForm.remark = data.remark
                }

                mSuccess('AI识别成功')
                this.closeAiSheet()
            } catch (error) {
                console.error('AI解析失败:', error)
                this.aiError = '解析失败，原文本已保留，请重试'
                showToast('解析失败，请重试')
            } finally {
                this.aiParsing = false
            }
        },

        // ---- 附件层 ----
        openAttachmentSheet(event) {
            this.rememberTrigger(event)
            if (this.activeAttachmentIndex >= this.imageList.length) {
                this.activeAttachmentIndex = Math.max(0, this.imageList.length - 1)
            }
            this.showAttachmentPopup = true
        },
        closeAttachmentSheet() {
            this.showAttachmentPopup = false
            this.restoreFocus()
        },
        onAttachmentPopupToggle(val) {
            if (!val && this.showAttachmentPopup) {
                this.closeAttachmentSheet()
            }
        },
        handleCamera() {
            if (this.$refs.fileInput) this.$refs.fileInput.click()
        },
        async onFileChange(e) {
            const files = Array.from(e.target.files || [])
            e.target.value = ''
            if (!files.length) return
            this.uploading = true
            mLoading('上传中...')
            try {
                for (const file of files) {
                    const uploadResult = await this.uploadImage(file)
                    if (uploadResult && uploadResult.url) {
                        this.imageList.push(uploadResult.url)
                    }
                }
                this.activeAttachmentIndex = Math.max(0, this.imageList.length - 1)
                closeToast()
            } catch (error) {
                closeToast()
                mError('上传失败')
            } finally {
                this.uploading = false
            }
        },
        uploadImage(file) {
            const formData = new FormData()
            formData.append('file', file)
            formData.append('fileType', 'bookkeeping')
            return uploadImage(formData)
        },
        removeAttachment(index) {
            this.imageList.splice(index, 1)
            this.activeAttachmentIndex = Math.max(0, Math.min(this.activeAttachmentIndex, this.imageList.length - 1))
        },
        handlePreviewImage(index) {
            showImagePreview({
                images: this.imageList,
                startPosition: index,
                loop: true
            })
        },

        // ---- 计算器 / 删除 / 提交 ----
        handleCalculatorInput(text, result) {
            this.money = text
            this.recordForm.money = parseFloat(result) || 0
        },
        async handleDelete() {
            if (this.forbiddenState || this.isSubmitting) return
            try {
                await mConfirm('删除提示', '是否删除该条记录？')
            } catch {
                return
            }
            this.isSubmitting = true
            try {
                await delRecord(this.recordForm.id)
                mSuccess('删除成功')
                this.$router.back()
            } catch (err) {
                mError(isForbidden(err) ? '暂无权限删除该记录' : '删除失败，请重试')
            } finally {
                this.isSubmitting = false
            }
        },
        async handleSave() {
            if (this.isSubmitting || this.isSubmitBlocked) return

            if (this.active === '2') {
                if (!this.recordForm.account) {
                    showToast('请选择转出账户')
                    return
                }
                if (!this.recordForm.otherAccount) {
                    showToast('请选择转入账户')
                    return
                }
                if (this.recordForm.account === this.recordForm.otherAccount) {
                    showToast('转出账户与转入账户不能相同')
                    return
                }
            } else {
                if (!this.recordForm.type) {
                    if (this.temporaryForm.primaryType) {
                        this.recordForm.type = this.temporaryForm.primaryType
                    } else {
                        showToast('请选择分类')
                        return
                    }
                }
                if (!this.recordForm.account) {
                    showToast('请选择账户')
                    return
                }
            }

            if (!this.recordForm.money || this.recordForm.money === 0) {
                showToast('请输入金额')
                return
            }

            this.isSubmitting = true
            mLoading('保存中')

            try {
                const payload = {
                    ...this.recordForm,
                    type: this.active === '2' ? 0 : this.recordForm.type,
                    typeDifference: this.active,
                    payTime: this.parseTime(this.recordForm.payTime) || this.parseTime(new Date()),
                    images: this.imageList.join(',')
                }

                if (payload.id) {
                    await updateRecord(payload)
                    closeToast()
                    mSuccess('修改成功')
                } else {
                    await addRecord(payload)
                    closeToast()
                    mSuccess('新增成功')
                }
                this.$router.back()
            } catch (error) {
                closeToast()
                if (isForbidden(error)) {
                    this.recordForbidden = true
                    mError('暂无权限保存记录，草稿已保留')
                } else {
                    mError('保存失败，内容已保留，请重试')
                }
            } finally {
                this.isSubmitting = false
            }
        }
    }
}
</script>

<style lang="scss" scoped>
.add-record {
    flex: 1;
    min-height: 0;
    height: 100%;
    display: flex;
    flex-direction: column;
    background: var(--pnkx-bg);
    overflow: hidden;

    &__frame {
        flex: 1;
        min-height: 0;
        width: 100%;
        max-width: 560px;
        margin: 0 auto;
        display: flex;
        flex-direction: column;
        overflow: hidden;
    }

    // 1. 类型栏 · 44px
    &__header-row {
        height: 44px;
        min-height: 44px;
        flex-shrink: 0;
        display: flex;
        align-items: center;
        gap: 6px;
        padding: 0 12px;
        background: var(--pnkx-surface);
        border-bottom: 1px solid var(--pnkx-border-soft);
    }

    &__type-tabs {
        display: grid;
        grid-template-columns: repeat(3, minmax(0, 1fr));
        position: relative;
        flex: 1;
        height: 44px;
    }

    &__tab-item {
        border: none;
        background: transparent;
        height: 44px;
        min-height: 44px;
        padding: 0;
        font-size: 14px;
        font-weight: 500;
        color: var(--pnkx-text-secondary);
        cursor: pointer;
        display: flex;
        align-items: center;
        justify-content: center;
        transition: color 0.18s ease;

        &:focus-visible {
            outline: 2px solid var(--pnkx-primary);
            outline-offset: -2px;
        }

        &.active {
            color: var(--pnkx-primary);
            font-weight: 700;
        }
    }

    &__tab-indicator {
        position: absolute;
        bottom: 0;
        left: 0;
        width: calc(100% / 3);
        height: 3px;
        border-radius: 2px;
        background: var(--pnkx-primary);
        transition: left 0.2s ease;
    }

    &__header-actions {
        display: flex;
        align-items: center;
        gap: 4px;
        flex-shrink: 0;
    }

    &__ai-toggle {
        border: 1px solid var(--pnkx-border-soft);
        min-width: 52px;
        height: 44px;
        padding: 0 10px;
        border-radius: 10px;
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        font-size: 13px;
        font-weight: 600;
        display: inline-flex;
        align-items: center;
        justify-content: center;
        gap: 4px;
        cursor: pointer;

        &:focus-visible {
            outline: 2px solid var(--pnkx-primary);
            outline-offset: -2px;
        }

        &.active {
            background: var(--pnkx-primary);
            color: var(--pnkx-text-inverse);
            border-color: var(--pnkx-primary);
        }
    }

    &__ai-van-icon {
        font-size: 15px;
    }

    &__delete-btn {
        border: 1px solid transparent;
        width: 44px;
        height: 44px;
        border-radius: 10px;
        background: var(--pnkx-danger-soft);
        color: var(--pnkx-danger);
        font-size: 17px;
        display: inline-flex;
        align-items: center;
        justify-content: center;
        cursor: pointer;

        &:disabled {
            opacity: 0.45;
            cursor: not-allowed;
        }

        &:focus-visible {
            outline: 2px solid var(--pnkx-danger);
            outline-offset: -2px;
        }
    }

    // 主表单流（无滚动，间距 8px，紧凑档 4px）
    &__form {
        flex: 1;
        min-height: 0;
        padding: 8px 12px 0;
        display: flex;
        flex-direction: column;
        gap: 8px;
        overflow: hidden;
    }

    &--compact {
        .add-record__form {
            padding-top: 4px;
            gap: 4px;
        }
    }

    &__row {
        flex-shrink: 0;
    }

    // 2. 一级分类 · 56px
    &__row--category {
        height: 56px;
    }

    &__category-grid {
        display: grid;
        grid-template-columns: repeat(4, minmax(0, 1fr));
        gap: 6px;
        height: 56px;
    }

    &__category-item {
        position: relative;
        border: 1px solid var(--pnkx-border-soft);
        background: var(--pnkx-surface);
        height: 56px;
        min-height: 44px;
        padding: 4px 4px 3px;
        border-radius: 12px;
        display: flex;
        flex-direction: column;
        align-items: center;
        justify-content: center;
        gap: 2px;
        cursor: pointer;
        transition: background-color 0.15s ease, border-color 0.15s ease;

        &:focus-visible {
            outline: 2px solid var(--pnkx-primary);
            outline-offset: -2px;
        }

        &.selected {
            background: var(--pnkx-primary-soft);
            border-color: var(--pnkx-primary);

            .add-record__category-label {
                color: var(--pnkx-primary);
                font-weight: 700;
            }
        }

        &--all {
            grid-column: 4;
            background: var(--pnkx-surface-muted);
        }
    }

    &__category-icon {
        width: 28px;
        height: 28px;
        border-radius: 8px;
        display: inline-flex;
        align-items: center;
        justify-content: center;
        flex-shrink: 0;
    }

    // Direction C 语义令牌底板（替换固定 hex）
    &__cat-tone {
        &--0 { background: var(--pnkx-primary-soft); color: var(--pnkx-primary); }
        &--1 { background: var(--pnkx-success-soft); color: var(--pnkx-success); }
        &--2 { background: var(--pnkx-warning-soft); color: var(--pnkx-warning); }
        &--3 { background: var(--pnkx-info-soft); color: var(--pnkx-info); }
        &--neutral { background: var(--pnkx-surface); color: var(--pnkx-text-secondary); }
    }

    &__category-label {
        font-size: 11px;
        line-height: 1.2;
        color: var(--pnkx-text);
        max-width: 100%;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__selected-mark {
        position: absolute;
        top: 3px;
        right: 5px;
        font-size: 10px;
        font-weight: 700;
        color: var(--pnkx-primary);
        line-height: 1;
    }

    &__category-skeleton {
        display: grid;
        grid-template-columns: repeat(4, minmax(0, 1fr));
        gap: 6px;
        height: 56px;
    }

    &__skeleton-pill {
        display: block;
        height: 56px;
        border-radius: 12px;
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border-soft);
    }

    &__inline-status {
        height: 56px;
        padding: 0 12px;
        border-radius: 12px;
        border: 1px solid var(--pnkx-border-soft);
        background: var(--pnkx-surface);
        color: var(--pnkx-text-secondary);
        font-size: 13px;
        display: flex;
        align-items: center;
        gap: 8px;

        &--error {
            background: var(--pnkx-danger-soft);
            border-color: var(--pnkx-danger);
            color: var(--pnkx-danger);
        }

        &--forbidden {
            background: var(--pnkx-warning-soft);
            border-color: var(--pnkx-warning);
            color: var(--pnkx-warning);
        }
    }

    &__inline-status-text {
        flex: 1;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__retry-btn {
        border: 1px solid currentColor;
        background: var(--pnkx-surface);
        color: var(--pnkx-primary);
        min-height: 36px;
        min-width: 56px;
        padding: 0 12px;
        border-radius: 8px;
        font-size: 12px;
        font-weight: 600;
        cursor: pointer;

        &--sm {
            min-height: 32px;
            min-width: 48px;
            padding: 0 8px;
        }
    }

    // 3. 金额 · 64px（固定保留两行空间）
    &__row--amount {
        height: 64px;
    }

    &__amount-display {
        height: 64px;
        padding: 6px 14px;
        box-sizing: border-box;
        border-radius: 12px;
        background: var(--pnkx-surface);
        border: 1px solid var(--pnkx-border-soft);
        display: flex;
        flex-direction: column;
        justify-content: center;
        overflow: hidden;
    }

    &__amount-main {
        display: flex;
        align-items: baseline;
        min-height: 36px;
        overflow: hidden;
    }

    &__amount-value {
        font-size: 32px;
        font-weight: 700;
        line-height: 1.1;
        max-width: 100%;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;

        &.is-md { font-size: 26px; }
        &.is-sm { font-size: 22px; }
        &.is-xs { font-size: 18px; }
    }

    &__amount-process {
        height: 16px;
        line-height: 16px;
        font-size: 12px;
        color: var(--pnkx-text-muted);
        font-variant-numeric: tabular-nums;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    // 4. 主要字段 · 44px
    &__row--primary {
        height: 44px;
        display: grid;
        grid-template-columns: repeat(2, minmax(0, 1fr));
        gap: 8px;
    }

    // 5. 扩展字段 · 44px
    &__row--extended {
        height: 44px;
        display: grid;
        grid-template-columns: minmax(0, 1fr) minmax(0, 1.3fr) auto;
        gap: 6px;

        &-transfer {
            grid-template-columns: minmax(0, 1fr) auto;
        }
    }

    &__field-chip {
        height: 44px;
        min-height: 44px;
        padding: 0 10px;
        border-radius: 10px;
        border: 1px solid var(--pnkx-border-soft);
        background: var(--pnkx-surface);
        color: var(--pnkx-text);
        display: flex;
        align-items: center;
        gap: 6px;
        min-width: 0;
        cursor: pointer;
        text-align: left;
        transition: background-color 0.15s ease, border-color 0.15s ease;

        &:focus-visible {
            outline: 2px solid var(--pnkx-primary);
            outline-offset: -2px;
        }

        &:active:not(:disabled) {
            background: var(--pnkx-primary-soft);
        }

        &:disabled {
            opacity: 0.55;
            cursor: not-allowed;
        }

        &.is-filled {
            border-color: var(--pnkx-primary);
            background: var(--pnkx-primary-soft);
        }

        &.is-error {
            border-color: var(--pnkx-danger);
        }
    }

    &__chip-icon {
        color: var(--pnkx-primary);
        font-size: 16px;
        flex-shrink: 0;
        display: inline-flex;
        align-items: center;
        justify-content: center;
    }

    &__chip-prefix {
        font-size: 11px;
        font-weight: 700;
        color: var(--pnkx-primary);
        background: var(--pnkx-primary-soft);
        border-radius: 4px;
        padding: 1px 4px;
        flex-shrink: 0;
    }

    &__chip-text {
        flex: 1;
        min-width: 0;
        font-size: 13px;
        font-weight: 500;
        color: var(--pnkx-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    &__chip-arrow {
        color: var(--pnkx-text-muted);
        font-size: 13px;
        flex-shrink: 0;
    }

    &__attach-chip {
        min-width: 72px;
        justify-content: center;
        padding: 0 10px;
    }

    &__attach-label {
        font-size: 12px;
        font-weight: 600;
        color: var(--pnkx-text);
        white-space: nowrap;
    }

    &__field-skeleton {
        height: 44px;
        border-radius: 10px;
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border-soft);

        &--full {
            grid-column: 1 / -1;
        }
    }

    &__field-status {
        height: 44px;
        padding: 0 8px;
        border-radius: 10px;
        border: 1px solid var(--pnkx-border-soft);
        font-size: 12px;
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 6px;
        min-width: 0;

        &--full {
            grid-column: 1 / -1;
            justify-content: flex-start;
        }

        &--error {
            background: var(--pnkx-danger-soft);
            border-color: var(--pnkx-danger);
            color: var(--pnkx-danger);
        }

        &--forbidden {
            background: var(--pnkx-warning-soft);
            border-color: var(--pnkx-warning);
            color: var(--pnkx-warning);
        }
    }

    &__field-status-msg {
        flex: 1;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
    }

    // 6. 数字键盘（独占正常文档流末行，顶部剩余空间自动留白，底部扣除一次安全区）
    &__calculator {
        flex-shrink: 0;
        margin-top: auto;
        padding: 0 12px var(--pnkx-safe-bottom, env(safe-area-inset-bottom, 0px));
        background: var(--pnkx-surface);
        border-top: 1px solid var(--pnkx-border-soft);
    }

    // ---- 弹层公共样式 ----
    &__picker,
    &__editor-sheet {
        background: var(--pnkx-surface);
        color: var(--pnkx-text);
        border-radius: 16px 16px 0 0;
        overflow: hidden;
        display: flex;
        flex-direction: column;
        padding-bottom: var(--pnkx-safe-bottom, env(safe-area-inset-bottom, 0px));
    }

    &__picker-header {
        display: flex;
        align-items: center;
        justify-content: space-between;
        min-height: 48px;
        padding: 2px 8px;
        border-bottom: 1px solid var(--pnkx-border-soft);
        flex-shrink: 0;
    }

    &__picker-cancel,
    &__picker-confirm {
        border: none;
        background: transparent;
        min-width: 56px;
        min-height: 44px;
        padding: 0 10px;
        font-size: 14px;
        font-weight: 600;
        cursor: pointer;

        &:disabled {
            opacity: 0.45;
            cursor: not-allowed;
        }
    }

    &__picker-cancel {
        color: var(--pnkx-text-secondary);
    }

    &__picker-confirm {
        color: var(--pnkx-primary);
    }

    &__picker-title {
        flex: 1;
        text-align: center;
        font-size: 15px;
        font-weight: 700;
        color: var(--pnkx-text);
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
        padding: 0 6px;
    }

    &__picker-subbar {
        padding: 4px 12px;
        background: var(--pnkx-surface-muted);
        border-bottom: 1px solid var(--pnkx-border-soft);
        flex-shrink: 0;
    }

    &__back-primary-btn {
        border: none;
        background: transparent;
        color: var(--pnkx-primary);
        min-height: 44px;
        padding: 0 4px;
        font-size: 13px;
        font-weight: 600;
        display: inline-flex;
        align-items: center;
        gap: 4px;
        cursor: pointer;
    }

    &__picker-body {
        display: flex;
        flex-direction: column;
        padding: 4px 0;
    }

    &__picker-item,
    &__account-item {
        border: none;
        border-bottom: 1px solid var(--pnkx-border-soft);
        background: transparent;
        width: 100%;
        min-height: 48px;
        padding: 10px 16px;
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 10px;
        font-size: 14px;
        color: var(--pnkx-text);
        text-align: left;
        cursor: pointer;

        &:last-child {
            border-bottom: none;
        }

        &.selected {
            background: var(--pnkx-primary-soft);
            color: var(--pnkx-primary);
        }

        &:active {
            background: var(--pnkx-surface-muted);
        }
    }

    &__picker-item-left {
        display: flex;
        align-items: center;
        gap: 10px;
        min-width: 0;
        flex: 1;
    }

    &__picker-item-icon {
        width: 30px;
        height: 30px;
        border-radius: 8px;
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-primary);
        display: inline-flex;
        align-items: center;
        justify-content: center;
        flex-shrink: 0;
    }

    &__picker-item-name {
        font-size: 14px;
        font-weight: 500;
        color: inherit;
        word-break: break-word;
    }

    &__picker-count {
        font-size: 12px;
        color: var(--pnkx-text-muted);
        flex-shrink: 0;
    }

    &__picker-item-right,
    &__account-item-right {
        display: inline-flex;
        align-items: center;
        gap: 6px;
        flex-shrink: 0;
        color: var(--pnkx-primary);
    }

    &__selected-badge {
        font-size: 11px;
        font-weight: 700;
        padding: 2px 6px;
        border-radius: 999px;
        background: var(--pnkx-primary);
        color: var(--pnkx-text-inverse);
    }

    &__account-item-main {
        display: flex;
        flex-direction: column;
        gap: 2px;
        min-width: 0;
        flex: 1;
    }

    &__account-item-name {
        font-size: 14px;
        font-weight: 500;
        color: var(--pnkx-text);
        word-break: break-word;
    }

    &__account-item-group {
        font-size: 11px;
        color: var(--pnkx-text-muted);
    }

    &__account-item-amount {
        font-size: 13px;
        font-weight: 600;
        color: var(--pnkx-text-secondary);
        font-variant-numeric: tabular-nums;
    }

    &__picker-empty {
        padding: 28px 16px;
        text-align: center;
        color: var(--pnkx-text-muted);
        font-size: 13px;
        display: flex;
        flex-direction: column;
        align-items: center;
        gap: 10px;
    }

    &__picker-hint {
        padding: 8px 16px;
        background: var(--pnkx-danger-soft);
        color: var(--pnkx-danger);
        font-size: 12px;
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
    }

    &__picker-footnote {
        padding: 10px 16px;
        font-size: 12px;
        color: var(--pnkx-text-muted);
        text-align: center;
    }

    // 固定分页条
    &__pager {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 8px;
        padding: 8px 12px;
        border-top: 1px solid var(--pnkx-border-soft);
        background: var(--pnkx-surface-muted);
        flex-shrink: 0;
    }

    &__pager-btn {
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface);
        color: var(--pnkx-text);
        min-height: 44px;
        min-width: 76px;
        padding: 0 12px;
        border-radius: 10px;
        font-size: 13px;
        font-weight: 600;
        cursor: pointer;

        &:disabled {
            opacity: 0.42;
            cursor: not-allowed;
        }
    }

    &__pager-info {
        font-size: 13px;
        font-weight: 600;
        color: var(--pnkx-text-secondary);
        font-variant-numeric: tabular-nums;
    }

    // 备注 / AI 编辑层
    &__editor-body {
        padding: 12px 14px 14px;
        display: flex;
        flex-direction: column;
        gap: 8px;
    }

    &__remark-textarea {
        width: 100%;
        box-sizing: border-box;
        padding: 10px 12px;
        border-radius: 10px;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        font-size: 14px;
        line-height: 1.5;
        resize: none;
        outline: none;

        &:focus {
            border-color: var(--pnkx-primary);
        }
    }

    &__ai-input {
        width: 100%;
        height: 44px;
        box-sizing: border-box;
        padding: 0 14px;
        border-radius: 10px;
        border: 1px solid var(--pnkx-border);
        background: var(--pnkx-surface-muted);
        color: var(--pnkx-text);
        font-size: 14px;
        outline: none;

        &:focus {
            border-color: var(--pnkx-primary);
        }
    }

    &__editor-meta {
        display: flex;
        align-items: center;
        justify-content: space-between;
        font-size: 12px;
        color: var(--pnkx-text-muted);
    }

    &__editor-error {
        display: flex;
        align-items: center;
        gap: 6px;
        padding: 8px 10px;
        border-radius: 8px;
        background: var(--pnkx-danger-soft);
        color: var(--pnkx-danger);
        font-size: 12px;
    }

    // 附件预览层
    &__attach-body {
        padding: 12px 14px 14px;
        display: flex;
        flex-direction: column;
        gap: 12px;
    }

    &__attach-viewer {
        display: flex;
        flex-direction: column;
        gap: 10px;
    }

    &__attach-stage {
        height: 180px;
        border-radius: 12px;
        background: var(--pnkx-surface-muted);
        border: 1px solid var(--pnkx-border-soft);
        display: flex;
        align-items: center;
        justify-content: center;
        overflow: hidden;
    }

    &__attach-img {
        max-width: 100%;
        max-height: 100%;
        object-fit: contain;
        cursor: pointer;
    }

    &__attach-controls {
        display: flex;
        align-items: center;
        justify-content: space-between;
        gap: 6px;
    }

    &__attach-remove-btn {
        border: 1px solid var(--pnkx-danger);
        background: var(--pnkx-danger-soft);
        color: var(--pnkx-danger);
        min-height: 44px;
        min-width: 56px;
        padding: 0 10px;
        border-radius: 10px;
        font-size: 13px;
        font-weight: 600;
        cursor: pointer;
    }

    &__attach-footer {
        display: flex;
    }

    &__upload-btn {
        width: 100%;
        min-height: 44px;
        border-radius: 10px;
        border: 1px dashed var(--pnkx-primary);
        background: var(--pnkx-primary-soft);
        color: var(--pnkx-primary);
        font-size: 14px;
        font-weight: 600;
        display: flex;
        align-items: center;
        justify-content: center;
        gap: 6px;
        cursor: pointer;

        &:disabled {
            opacity: 0.5;
            cursor: not-allowed;
        }
    }
}

@media (min-width: 600px) {
    .add-record {
        &__frame {
            border-left: 1px solid var(--pnkx-border-soft);
            border-right: 1px solid var(--pnkx-border-soft);
            background: var(--pnkx-bg);
        }
    }
}
</style>
