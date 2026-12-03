package com.pnkx.life.domain.po;

import com.pnkx.common.core.domain.BaseEntity;

/**
 * 家庭药箱-药品目录对象 px_medicine_catalog（NMPA 本地数据/在线API命中缓存）
 *
 * @author phy
 * @date 2026/12/03
 */
public class PxMedicineCatalog extends BaseEntity {
    private static final long serialVersionUID = 1L;

    /** 主键 */
    private Long id;

    /** 条码 */
    private String barcode;

    /** 药品名称 */
    private String name;

    /** 规格 */
    private String spec;

    /** 剂型 */
    private String dosageForm;

    /** 生产厂家 */
    private String manufacturer;

    /** 批准文号 */
    private String approvalNo;

    /** 来源：nmpa / api */
    private String source;

    public void setId(Long id) {
        this.id = id;
    }

    public Long getId() {
        return id;
    }

    public void setBarcode(String barcode) {
        this.barcode = barcode;
    }

    public String getBarcode() {
        return barcode;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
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

    public void setManufacturer(String manufacturer) {
        this.manufacturer = manufacturer;
    }

    public String getManufacturer() {
        return manufacturer;
    }

    public void setApprovalNo(String approvalNo) {
        this.approvalNo = approvalNo;
    }

    public String getApprovalNo() {
        return approvalNo;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getSource() {
        return source;
    }

    @Override
    public String toString() {
        return "PxMedicineCatalog{" +
                "id=" + id +
                ", barcode='" + barcode + '\'' +
                ", name='" + name + '\'' +
                '}';
    }
}
