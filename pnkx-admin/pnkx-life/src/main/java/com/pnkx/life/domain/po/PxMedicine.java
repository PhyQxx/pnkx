package com.pnkx.life.domain.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pnkx.common.core.domain.BaseEntity;

import java.util.Date;

/**
 * 家庭药箱-药品档案对象 px_medicine
 *
 * @author phy
 * @date 2026/12/03
 */
public class PxMedicine extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 药品名称 */
    private String name;

    /** 条码 */
    private String barcode;

    /** 批准文号 */
    private String approvalNo;

    /** 规格 */
    private String spec;

    /** 剂型 */
    private String dosageForm;

    /** 分类（字典 px_medicine_category） */
    private String category;

    /** 存放位置（字典 px_medicine_location） */
    private String location;

    /** 归属成员（系统用户ID字符串，或直接输入的成员名；空=全家共用） */
    private String ownerUserId;

    /** 单位（盒/瓶/板/支） */
    private String unit;

    /** 生产日期 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date productionDate;

    /** 效期至 */
    @JsonFormat(pattern = "yyyy-MM-dd")
    private Date expiryDate;

    /** 当前库存（流水冗余列，由流水事务维护） */
    private Integer currentStock;

    /** 低库存阈值，0=不预警 */
    private Integer lowStockThreshold;

    /** 照片URL，逗号分隔 */
    private String images;

    /** 状态（0正常 1停用） */
    private String status;

    /** 已触发的效期提醒级别：d90/d30/d7/expired */
    private String remindStage;

    /** 上次低库存提醒时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date lowStockLastTime;

    /** 删除标志（0存在 2删除） */
    private String delFlag;

    // ---- 查询/展示辅助字段（不入库） ----

    /** 关键字（名称/条码模糊） */
    private String keyword;

    /** 效期筛选：expired 已过期 / soon 临期 / low 低库存 */
    private String expiryFlag;

    /** 日历查询起始日期 */
    private String beginDate;

    /** 日历查询结束日期 */
    private String endDate;

    /** 归属成员昵称（展示） */
    private String ownerUserName;

    /** 距到期天数（负数=已过期，SQL 计算） */
    private Integer daysLeft;

    public void setId(Long id) {
        this.id = id;
    }

    public Long getId() {
        return id;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void setBarcode(String barcode) {
        this.barcode = barcode;
    }

    public String getBarcode() {
        return barcode;
    }

    public void setApprovalNo(String approvalNo) {
        this.approvalNo = approvalNo;
    }

    public String getApprovalNo() {
        return approvalNo;
    }

    public void setSpec(String spec) {
        this.spec = spec;
    }

    public String getSpec() {
        return spec;
    }

    public void setDosageForm(String dosageForm) {
        this.dosageForm = dosageForm;
    }

    public String getDosageForm() {
        return dosageForm;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getCategory() {
        return category;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getLocation() {
        return location;
    }

    public void setOwnerUserId(String ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public String getOwnerUserId() {
        return ownerUserId;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getUnit() {
        return unit;
    }

    public void setProductionDate(Date productionDate) {
        this.productionDate = productionDate;
    }

    public Date getProductionDate() {
        return productionDate;
    }

    public void setExpiryDate(Date expiryDate) {
        this.expiryDate = expiryDate;
    }

    public Date getExpiryDate() {
        return expiryDate;
    }

    public void setCurrentStock(Integer currentStock) {
        this.currentStock = currentStock;
    }

    public Integer getCurrentStock() {
        return currentStock;
    }

    public void setLowStockThreshold(Integer lowStockThreshold) {
        this.lowStockThreshold = lowStockThreshold;
    }

    public Integer getLowStockThreshold() {
        return lowStockThreshold;
    }

    public void setImages(String images) {
        this.images = images;
    }

    public String getImages() {
        return images;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getStatus() {
        return status;
    }

    public void setRemindStage(String remindStage) {
        this.remindStage = remindStage;
    }

    public String getRemindStage() {
        return remindStage;
    }

    public void setLowStockLastTime(Date lowStockLastTime) {
        this.lowStockLastTime = lowStockLastTime;
    }

    public Date getLowStockLastTime() {
        return lowStockLastTime;
    }

    public void setDelFlag(String delFlag) {
        this.delFlag = delFlag;
    }

    public String getDelFlag() {
        return delFlag;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }

    public String getExpiryFlag() {
        return expiryFlag;
    }

    public void setExpiryFlag(String expiryFlag) {
        this.expiryFlag = expiryFlag;
    }

    public String getBeginDate() {
        return beginDate;
    }

    public void setBeginDate(String beginDate) {
        this.beginDate = beginDate;
    }

    public String getEndDate() {
        return endDate;
    }

    public void setEndDate(String endDate) {
        this.endDate = endDate;
    }

    public String getOwnerUserName() {
        return ownerUserName;
    }

    public void setOwnerUserName(String ownerUserName) {
        this.ownerUserName = ownerUserName;
    }

    public Integer getDaysLeft() {
        return daysLeft;
    }

    public void setDaysLeft(Integer daysLeft) {
        this.daysLeft = daysLeft;
    }

    @Override
    public String toString() {
        return "PxMedicine{" +
                "id=" + id +
                ", name='" + name + '\'' +
                ", barcode='" + barcode + '\'' +
                ", expiryDate=" + expiryDate +
                ", currentStock=" + currentStock +
                '}';
    }
}
