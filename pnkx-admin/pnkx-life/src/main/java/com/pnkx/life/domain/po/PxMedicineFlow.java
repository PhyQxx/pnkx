package com.pnkx.life.domain.po;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pnkx.common.core.domain.BaseEntity;

import java.util.Date;

/**
 * 家庭药箱-库存流水对象 px_medicine_flow
 *
 * @author phy
 * @date 2026/12/03
 */
public class PxMedicineFlow extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 药品档案ID */
    private Long medicineId;

    /** 类型：purchase购入 use取用 dispose报废 adjust盘点校正 */
    private String type;

    /** 带符号变动量：购入为正，取用/报废为负，adjust按差值 */
    private Integer quantity;

    /** 取用/操作关联成员用户ID */
    private Long flowUserId;

    /** 发生时间 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date flowTime;

    // ---- 查询/展示辅助字段（不入库） ----

    /** 药品名称（展示） */
    private String medicineName;

    /** 成员昵称（展示） */
    private String flowUserName;

    /** 流水类型筛选 */
    private String flowType;

    public void setId(Long id) {
        this.id = id;
    }

    public Long getId() {
        return id;
    }

    public void setMedicineId(Long medicineId) {
        this.medicineId = medicineId;
    }

    public Long getMedicineId() {
        return medicineId;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getType() {
        return type;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setFlowUserId(Long flowUserId) {
        this.flowUserId = flowUserId;
    }

    public Long getFlowUserId() {
        return flowUserId;
    }

    public void setFlowTime(Date flowTime) {
        this.flowTime = flowTime;
    }

    public Date getFlowTime() {
        return flowTime;
    }

    public String getMedicineName() {
        return medicineName;
    }

    public void setMedicineName(String medicineName) {
        this.medicineName = medicineName;
    }

    public String getFlowUserName() {
        return flowUserName;
    }

    public void setFlowUserName(String flowUserName) {
        this.flowUserName = flowUserName;
    }

    public String getFlowType() {
        return flowType;
    }

    public void setFlowType(String flowType) {
        this.flowType = flowType;
    }

    @Override
    public String toString() {
        return "PxMedicineFlow{" +
                "id=" + id +
                ", medicineId=" + medicineId +
                ", type='" + type + '\'' +
                ", quantity=" + quantity +
                '}';
    }
}
