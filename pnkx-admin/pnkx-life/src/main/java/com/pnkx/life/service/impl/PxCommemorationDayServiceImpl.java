package com.pnkx.life.service.impl;

import com.pnkx.common.annotation.DataScopeSelf;
import com.pnkx.common.utils.DateUtils;
import com.pnkx.common.utils.StringUtils;
import com.pnkx.life.domain.po.PxCommemorationDay;
import com.pnkx.life.mapper.PxCommemorationDayMapper;
import com.pnkx.life.service.IPxCommemorationDayService;
import com.pnkx.life.service.IPxLifeReminderService;
import com.pnkx.common.utils.SecurityUtils;
import org.springframework.stereotype.Service;
import com.pnkx.framework.web.service.DataPermissionService;
import com.pnkx.common.exception.ServiceException;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * @author PHY
 * @classname PxCommemorationDayServiceImpl
 * @data 2021/11/29 16:33
 * @description 描述
 */
@Service
public class PxCommemorationDayServiceImpl implements IPxCommemorationDayService {
    @Resource
    private PxCommemorationDayMapper pxCommemorationDayMapper;
    @Resource
    private IPxLifeReminderService lifeReminderService;
    @Resource private DataPermissionService dataPermissionService;

    /**
     * 查询纪念日
     *
     * @param id 纪念日ID
     * @return 纪念日
     */
    @Override
    public PxCommemorationDay selectPxCommemorationDayById(Long id) {
        var day=pxCommemorationDayMapper.selectPxCommemorationDayById(id);
        if(day==null || Boolean.TRUE.equals(day.getDelFlag()))throw new ServiceException("记录不存在或无权查看");
        var visible=dataPermissionService.getVisibleUserIds("commemoration");
        if(visible!=null){
            if(StringUtils.isEmpty(day.getCreateBy())){
                // 历史数据无创建人：所在群组开启纪念日共享即可见（可见成员不止自己）
                if(visible.size()<=1)throw new ServiceException("记录不存在或无权查看");
            }else if(visible.stream().noneMatch(uid->String.valueOf(uid).equals(day.getCreateBy()))){
                throw new ServiceException("记录不存在或无权查看");
            }
        }
        return day;
    }

    /**
     * 查询纪念日列表
     *
     * @param pxCommemorationDay 纪念日
     * @return 纪念日
     */
    @Override
    @DataScopeSelf(module = "commemoration")
    public List<PxCommemorationDay> selectPxCommemorationDayList(PxCommemorationDay pxCommemorationDay) {
        return pxCommemorationDayMapper.selectPxCommemorationDayList(pxCommemorationDay);
    }


    /**
     * 新增纪念日
     *
     * @param pxCommemorationDay 纪念日
     * @return 结果
     */
    @Override
    public int insertPxCommemorationDay(PxCommemorationDay pxCommemorationDay) {
        pxCommemorationDay.setCreateBy(SecurityUtils.getUserId());
        pxCommemorationDay.setDelFlag(false);
        pxCommemorationDay.setCreateTime(DateUtils.getNowDate());
        return pxCommemorationDayMapper.insertPxCommemorationDay(pxCommemorationDay);
    }

    /**
     * 修改纪念日
     *
     * @param pxCommemorationDay 纪念日
     * @return 结果
     */
    @Override
    public int updatePxCommemorationDay(PxCommemorationDay pxCommemorationDay) {
        var before=pxCommemorationDayMapper.selectPxCommemorationDayById(pxCommemorationDay.getId());
        requireSharedWrite(before);
        pxCommemorationDay.setCreateBy(before.getCreateBy());
        pxCommemorationDay.setCreateTime(before.getCreateTime());
        pxCommemorationDay.setUpdateBy(SecurityUtils.getUserId());
        pxCommemorationDay.setUpdateTime(DateUtils.getNowDate());
        return pxCommemorationDayMapper.updatePxCommemorationDay(pxCommemorationDay);
    }

    /**
     * 批量删除纪念日
     *
     * @param ids 需要删除的纪念日ID
     * @return 结果
     */
    @Override
    public int deletePxCommemorationDayByIds(Long[] ids) {
        for (Long id : ids) requireSharedWrite(pxCommemorationDayMapper.selectPxCommemorationDayById(id));
        int rows = pxCommemorationDayMapper.deletePxCommemorationDayByIds(ids);
        for (Long id : ids) lifeReminderService.unbindReminder("commemoration", id, SecurityUtils.getUserId());
        return rows;
    }

    /**
     * 删除纪念日信息
     *
     * @param id 纪念日ID
     * @return 结果
     */
    @Override
    public int deletePxCommemorationDayById(Long id) {
        requireSharedWrite(pxCommemorationDayMapper.selectPxCommemorationDayById(id));
        int rows = pxCommemorationDayMapper.deletePxCommemorationDayById(id);
        lifeReminderService.unbindReminder("commemoration", id, SecurityUtils.getUserId());
        return rows;
    }

    /**
     * APP首页查询纪念日列表
     * @param pxCommemorationDay
     * @return
     */
    @DataScopeSelf(module = "commemoration")
    @Override
    public List<PxCommemorationDay> getCommemorationDayList(PxCommemorationDay pxCommemorationDay) {
        return pxCommemorationDayMapper.getCommemorationDayList(pxCommemorationDay);
    }

    private void requireSharedWrite(PxCommemorationDay day) {
        if (day == null || Boolean.TRUE.equals(day.getDelFlag()))
            throw new ServiceException("记录不存在或无权操作");
        if (StringUtils.isEmpty(day.getCreateBy())) {
            // 历史数据无创建人：所在群组开启纪念日共享且为可写角色即可操作
            if (!dataPermissionService.canWriteOwnerless("commemoration")) {
                throw new ServiceException("纪念日未设置数据归属，且当前用户不在共享群组内，无法操作");
            }
            return;
        }
        if (!dataPermissionService.canWrite(day.getCreateBy(), "commemoration"))
            throw new ServiceException("记录不存在或无权操作");
    }
}
