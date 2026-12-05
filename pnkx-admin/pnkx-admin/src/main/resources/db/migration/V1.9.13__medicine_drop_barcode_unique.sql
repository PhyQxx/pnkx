-- 家庭药箱：移除条码唯一索引 uk_barcode
-- 唯一索引把空条码（''/空格）当作真实值，第二支无条码药品插入即报 Duplicate entry；
-- 且软删除（del_flag='2'）记录仍占用条码，导致同条码无法重新录入。
-- 真实条码查重改由应用层负责（PxMedicineServiceImpl 查重并返回友好提示）。
ALTER TABLE px_medicine DROP INDEX uk_barcode;
