#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
NMPA 药品目录导入器：把本地药品条码 CSV 批量导入 px_medicine_catalog（家庭药箱扫码兜底库）。

CSV 要求（UTF-8，表头可任选下列别名，缺列视为空）：
  条码/barcode、药品名称/名称/name（必填）、规格/spec、剂型/dosage_form/剂型、
  生产厂家/厂家/manufacturer、批准文号/approval_no

用法：
  python3 import_nmpa_catalog.py nmpa.csv             # 导入
  python3 import_nmpa_catalog.py nmpa.csv --dry-run   # 仅统计，不写库

行为：
  - 无条码/无名称的行跳过并计数
  - 文件内按条码去重（后行不覆盖前行）
  - 库内按 uk_barcode 去重：INSERT IGNORE，已有条目不覆盖
"""
import csv
import os
import sys

import pymysql

# ---- DB（凭据从环境变量读取，禁止硬编码入库）----
#   export NMPA_DB_HOST=127.0.0.1 NMPA_DB_PORT=3306 NMPA_DB_USER=xxx NMPA_DB_PASSWORD=xxx NMPA_DB_NAME=pnkx
DB = dict(host=os.environ.get("NMPA_DB_HOST", "127.0.0.1"),
          port=int(os.environ.get("NMPA_DB_PORT", "3306")),
          user=os.environ.get("NMPA_DB_USER", "root"),
          password=os.environ.get("NMPA_DB_PASSWORD", ""),
          database=os.environ.get("NMPA_DB_NAME", "pnkx"),
          charset="utf8mb4",
          autocommit=False)

# CSV 表头别名 -> 目录表字段
HEADER_ALIASES = {
    "barcode": "barcode", "条码": "barcode", "商品条码": "barcode", "条形码": "barcode",
    "name": "name", "名称": "name", "药品名称": "name", "通用名称": "name", "品名": "name",
    "spec": "spec", "规格": "spec",
    "dosage_form": "dosage_form", "剂型": "dosage_form", " dosage form": "dosage_form",
    "manufacturer": "manufacturer", "生产厂家": "manufacturer", "厂家": "manufacturer",
    "生产企业": "manufacturer", "厂商": "manufacturer",
    "approval_no": "approval_no", "批准文号": "approval_no", "批准文号/注册证号": "approval_no",
}
BATCH_SIZE = 500


def norm(header):
    return HEADER_ALIASES.get(header.strip().lower().lstrip("\ufeff")) or HEADER_ALIASES.get(header.strip())


def load_rows(csv_path):
    """读 CSV 并映射列，返回 [(barcode, name, spec, dosage_form, manufacturer, approval_no), ...]"""
    with open(csv_path, "r", encoding="utf-8-sig", newline="") as f:
        reader = csv.reader(f)
        header = next(reader, None)
        if not header:
            sys.exit("错误：CSV 为空")
        mapping = {}
        for i, h in enumerate(header):
            field = norm(h)
            if field:
                mapping[field] = i
        if "barcode" not in mapping or "name" not in mapping:
            sys.exit("错误：CSV 表头缺少「条码」或「药品名称」列，实际表头：%s" % ",".join(header))

        seen, rows, skipped = set(), [], 0
        for line in reader:
            def pick(field):
                idx = mapping.get(field)
                if idx is None or idx >= len(line):
                    return ""
                return line[idx].strip()
            barcode, name = pick("barcode"), pick("name")
            if not barcode or not name:
                skipped += 1
                continue
            if barcode in seen:
                continue
            seen.add(barcode)
            rows.append((barcode[:32], name[:200], pick("spec")[:100] or None,
                         pick("dosage_form")[:50] or None, pick("manufacturer")[:200] or None,
                         pick("approval_no")[:64] or None))
        return rows, skipped


def import_rows(conn, rows):
    cur = conn.cursor()
    existed = 0
    barcodes = [r[0] for r in rows]
    for i in range(0, len(barcodes), 1000):
        chunk = barcodes[i:i + 1000]
        cur.execute("SELECT COUNT(*) FROM px_medicine_catalog WHERE barcode IN (%s)"
                    % ",".join(["%s"] * len(chunk)), chunk)
        existed += cur.fetchone()[0]
    sql = ("INSERT IGNORE INTO px_medicine_catalog"
           "(barcode, name, spec, dosage_form, manufacturer, approval_no, source, create_time) "
           "VALUES (%s, %s, %s, %s, %s, %s, 'nmpa', NOW())")
    for i in range(0, len(rows), BATCH_SIZE):
        cur.executemany(sql, rows[i:i + BATCH_SIZE])
    conn.commit()
    cur.execute("SELECT COUNT(*) FROM px_medicine_catalog WHERE source='nmpa'")
    return existed, cur.fetchone()[0]


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    dry_run = "--dry-run" in sys.argv
    if not args:
        sys.exit("用法：python3 import_nmpa_catalog.py <药品目录.csv> [--dry-run]")
    csv_path = args[0]
    if not os.path.isfile(csv_path):
        sys.exit("错误：文件不存在 %s" % csv_path)
    if not DB["password"]:
        sys.exit("错误：请先设置 NMPA_DB_PASSWORD 环境变量（数据库凭据不再硬编码）")

    rows, skipped = load_rows(csv_path)
    print("读取 %d 行有效记录（文件内去重后），跳过 %d 行（缺条码/名称或重复）" % (len(rows), skipped))
    if dry_run:
        print("dry-run：不写库，共将尝试导入 %d 条" % len(rows))
        return

    conn = pymysql.connect(**DB)
    try:
        existed, total = import_rows(conn, rows)
        print("导入完成：本次新增 %d 条，跳过库内已有 %d 条；目录表 nmpa 来源现存 %d 条" % (len(rows) - existed, existed, total))
    finally:
        conn.close()


if __name__ == "__main__":
    main()
