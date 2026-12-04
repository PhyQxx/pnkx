-- 家庭药箱：归属成员支持直接输入成员名（无账号家人）
-- owner_user_id 由 BIGINT 改为 varchar：既存系统用户ID（列表 join sys_user 显示昵称），
-- 也存自定义名称（join 不中时 coalesce 显示输入值本身）
ALTER TABLE px_medicine
    MODIFY COLUMN owner_user_id varchar(50) NULL COMMENT '归属成员（系统用户ID或自定义名称，空=全家共用）';
