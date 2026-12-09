package com.pnkx.life.service.impl;

import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.exception.ServiceException;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.life.domain.po.PxBookkeepingRecord;
import com.pnkx.life.domain.po.PxCommemorationDay;
import com.pnkx.life.domain.po.PxGiftIdea;
import com.pnkx.life.mapper.PxBookkeepingRecordMapper;
import com.pnkx.life.mapper.PxGiftIdeaMapper;
import com.pnkx.life.service.IPxCommemorationDayService;
import com.pnkx.life.service.IPxGiftIdeaService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.annotation.Resource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * 礼物想法Service业务层处理
 * <p>
 * 数据权限同库存：列表按「本人+群组成员」过滤；写操作校验协作写权限。
 * 状态单向流转 idea → decided → purchased → given，允许跨级，不回退。
 *
 * @author PHY
 */
@Service
public class PxGiftIdeaServiceImpl implements IPxGiftIdeaService {

    /** 与 px_gift_idea 列宽一致 */
    static final int NAME_MAX = 100;
    static final int RECIPIENT_MAX = 50;
    static final int REMARK_MAX = 500;
    /** 状态先后顺序，只能向后推进 */
    static final List<String> STATUS_ORDER = List.of(
            PxGiftIdea.STATUS_IDEA, PxGiftIdea.STATUS_DECIDED, PxGiftIdea.STATUS_PURCHASED, PxGiftIdea.STATUS_GIVEN);

    @Resource
    private PxGiftIdeaMapper pxGiftIdeaMapper;
    @Resource
    private IPxCommemorationDayService commemorationDayService;
    @Resource
    private PxBookkeepingRecordMapper bookkeepingRecordMapper;
    @Resource
    private DataPermissionService dataPermissionService;

    @Override
    @DataScopeSelf(module = "gift")
    public List<PxGiftIdea> selectPxGiftIdeaList(PxGiftIdea pxGiftIdea) {
        return pxGiftIdeaMapper.selectPxGiftIdeaList(pxGiftIdea);
    }

    @Override
    public PxGiftIdea selectPxGiftIdeaById(Long id) {
        return pxGiftIdeaMapper.selectPxGiftIdeaById(id);
    }

    @Override
    public List<PxGiftIdea> selectOwnedIdeas(String owner) {
        if (StringUtils.isEmpty(owner)) {
            throw new ServiceException("请先登录");
        }
        PxGiftIdea query = new PxGiftIdea();
        query.setCreateBy(owner);
        query.getParams().put(DataScopeSelf.SCOPE_ALL, false);
        query.getParams().put(DataScopeSelf.SCOPE_USER_IDS, List.of(Long.valueOf(owner)));
        return pxGiftIdeaMapper.selectPxGiftIdeaList(query);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertPxGiftIdea(PxGiftIdea pxGiftIdea) {
        normalize(pxGiftIdea);
        if (StringUtils.isEmpty(pxGiftIdea.getStatus()) || PxGiftIdea.STATUS_IDEA.equals(pxGiftIdea.getStatus())) {
            pxGiftIdea.setStatus(PxGiftIdea.STATUS_IDEA);
        } else if (!STATUS_ORDER.contains(pxGiftIdea.getStatus())) {
            throw new ServiceException("未知的礼物状态");
        }
        pxGiftIdea.setCreateTime(DateUtils.getNowDate());
        return pxGiftIdeaMapper.insertPxGiftIdea(pxGiftIdea);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updatePxGiftIdea(PxGiftIdea pxGiftIdea) {
        if (pxGiftIdea.getId() == null) {
            throw new ServiceException("缺少礼物想法ID");
        }
        PxGiftIdea before = requireLive(pxGiftIdea.getId());
        requireSharedWrite(before.getCreateBy());
        normalize(pxGiftIdea);
        pxGiftIdea.setUpdateTime(DateUtils.getNowDate());
        return pxGiftIdeaMapper.updatePxGiftIdea(pxGiftIdea);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deletePxGiftIdeaByIds(Long[] ids) {
        for (Long id : ids) {
            PxGiftIdea before = pxGiftIdeaMapper.selectPxGiftIdeaById(id);
            if (before != null) {
                requireSharedWrite(before.getCreateBy());
            }
        }
        return pxGiftIdeaMapper.deletePxGiftIdeaByIds(ids);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateStatus(Long id, String status, Long bookkeepingRecordId, String operator) {
        PxGiftIdea before = requireLive(id);
        requireSharedWrite(before.getCreateBy());
        int from = STATUS_ORDER.indexOf(before.getStatus() == null ? PxGiftIdea.STATUS_IDEA : before.getStatus());
        int to = STATUS_ORDER.indexOf(status);
        if (to < 0) {
            throw new ServiceException("未知的礼物状态");
        }
        if (from >= to) {
            throw new ServiceException("礼物状态只能向后推进（想法 → 已定 → 已购买 → 已送出）");
        }
        if (bookkeepingRecordId != null) {
            requireRecord(bookkeepingRecordId);
        } else {
            // 未指定记账单时保留已关联的那一笔
            bookkeepingRecordId = before.getBookkeepingRecordId();
        }
        return pxGiftIdeaMapper.updateStatus(id, status, bookkeepingRecordId, operator, DateUtils.getNowDate());
    }

    /** 可编辑列的整体校验：名称、目标日期必填，其余可空 */
    private void normalize(PxGiftIdea idea) {
        if (StringUtils.isEmpty(idea.getName()) || idea.getName().isBlank()) {
            throw new ServiceException("礼物名称不能为空");
        }
        idea.setName(idea.getName().trim());
        if (idea.getName().length() > NAME_MAX) {
            throw new ServiceException("礼物名称不能超过" + NAME_MAX + "字");
        }
        idea.setRecipient(optional(idea.getRecipient(), RECIPIENT_MAX, "送予对象"));
        idea.setRemark(optional(idea.getRemark(), REMARK_MAX, "备注"));
        if (idea.getOccurrenceDate() == null) {
            throw new ServiceException("请填写赠送日期");
        }
        if (idea.getBudgetAmount() != null) {
            BigDecimal amount;
            try {
                amount = idea.getBudgetAmount().setScale(2, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException e) {
                throw new ServiceException("预算金额最多两位小数");
            }
            if (amount.signum() < 0) {
                throw new ServiceException("预算金额不能为负");
            }
            idea.setBudgetAmount(amount);
        }
        if (idea.getCommemorationId() != null) {
            requireCommemoration(idea.getCommemorationId());
        }
    }

    private PxGiftIdea requireLive(Long id) {
        PxGiftIdea idea = pxGiftIdeaMapper.selectPxGiftIdeaById(id);
        if (idea == null) {
            throw new ServiceException("礼物想法不存在或已被删除");
        }
        return idea;
    }

    /** 关联的纪念日必须存在且未删除；群组协作成员的纪念日也可关联，无主历史数据按共享范围放行 */
    private void requireCommemoration(Long id) {
        PxCommemorationDay day = commemorationDayService.selectPxCommemorationDayById(id);
        if (day == null || Boolean.TRUE.equals(day.getDelFlag())) {
            throw new ServiceException("关联的纪念日不存在");
        }
        if (StringUtils.isEmpty(day.getCreateBy())) {
            // 历史数据无创建人：所在群组开启纪念日共享即可关联
            if (!dataPermissionService.canWriteOwnerless("commemoration")) {
                throw new ServiceException("纪念日未设置数据归属，且当前用户不在共享群组内，无法关联");
            }
            return;
        }
        if (!dataPermissionService.canWrite(day.getCreateBy(), "commemoration")) {
            throw new ServiceException("无权关联其他成员的纪念日");
        }
    }

    /** 关联的记账单必须存在、未删除且在可协作范围内，无主历史数据按共享范围放行 */
    private void requireRecord(Long id) {
        PxBookkeepingRecord record = bookkeepingRecordMapper.selectPxBookkeepingRecordById(id);
        if (record == null || Boolean.TRUE.equals(record.getDelFlag())) {
            throw new ServiceException("关联的账单不存在");
        }
        if (StringUtils.isEmpty(record.getCreateBy())) {
            if (!dataPermissionService.canWriteOwnerless("bookkeeping")) {
                throw new ServiceException("账单未设置数据归属，且当前用户不在共享群组内，无法关联");
            }
            return;
        }
        if (!dataPermissionService.canWrite(record.getCreateBy(), "bookkeeping")) {
            throw new ServiceException("无权关联其他成员的账单");
        }
    }

    /** 礼物数据协作写校验：无主历史数据按共享范围放行 */
    private void requireSharedWrite(String ownerId) {
        if (StringUtils.isEmpty(ownerId)) {
            if (!dataPermissionService.canWriteOwnerless("gift")) {
                throw new ServiceException("礼物数据未设置归属，且当前用户不在共享群组内，无法操作");
            }
            return;
        }
        if (!dataPermissionService.canWrite(ownerId, "gift")) {
            throw new ServiceException("无权操作其他成员的礼物数据");
        }
    }

    private static String optional(String value, int max, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new ServiceException(label + "不能超过" + max + "字");
        }
        return trimmed;
    }
}
