-- ============================================================
-- V1.9.10 读书摘录
--   书单、进度与目标已有 px_book 承载，摘录此前完全没有。
--   摘录挂在书下面，纯个人数据（create_by 隔离），随书的删除一并软删。
--   风格：CREATE TABLE IF NOT EXISTS 幂等，可重复执行。
-- ============================================================

CREATE TABLE IF NOT EXISTS px_book_excerpt (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  book_id BIGINT NOT NULL COMMENT '所属书 px_book.id',
  content VARCHAR(2000) NOT NULL COMMENT '摘录正文',
  chapter_ref VARCHAR(100) NULL COMMENT '章节名或页码引用',
  note VARCHAR(500) NULL COMMENT '个人感想',
  del_flag CHAR(1) NOT NULL DEFAULT '0' COMMENT '删除标志（0存在 1删除）',
  create_by VARCHAR(64) NULL COMMENT '创建者',
  create_time DATETIME NULL COMMENT '创建时间',
  update_by VARCHAR(64) NULL COMMENT '更新者',
  update_time DATETIME NULL COMMENT '更新时间',
  remark VARCHAR(500) NULL COMMENT '备注',
  KEY idx_book_id (book_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin COMMENT='我的书城-读书摘录';
