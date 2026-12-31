#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
从字库数据库 entry 表导出用字到文本文件（可选优化，本期主线不依赖）。

导出的文本可直接传给 build_ci_ku.py 的 --keep-chars，用于只生成字库用字的精简词库；
主线仍推荐生成完整词典（约 2~4MB），让后续新加的字也有组词。

数据库为 App 的 SQLite 文件（kids_reader.db，可从模拟器/设备
/data/data/com.kidsreader.app/databases/kids_reader.db 拉取），
读取 entry 表的 display 列并按来源去重。

用法：
  python3 scripts/export_library_chars.py --db kids_reader.db --out my_library_chars.txt
  python3 scripts/export_library_chars.py --db kids_reader.db --language zh --out my_library_chars.txt
"""
from __future__ import annotations

import argparse
import sqlite3
import sys
from pathlib import Path
from typing import List, Optional


def export_entries(db_path: Path, library: Optional[str], language: Optional[str]) -> List[str]:
    if not db_path.is_file():
        raise SystemExit(f"错误：找不到数据库文件 {db_path}")
    # 以只读方式打开，绝不修改用户数据
    conn = sqlite3.connect(f"file:{db_path.as_posix()}?mode=ro", uri=True)
    try:
        conditions: List[str] = []
        params: List[str] = []
        if library:
            conditions.append("(l.name = ? OR l.id = ?)")
            params.extend([library, library])
        if language:
            conditions.append("l.language = ?")
            params.append(language)
        where = (" WHERE " + " AND ".join(conditions)) if conditions else ""
        sql = (
            "SELECT e.display FROM entry e JOIN library l ON l.id = e.library_id"
            + where
            + " GROUP BY e.display ORDER BY MIN(e.sort_index), e.display"
        )
        rows = conn.execute(sql, params).fetchall()
        return [str(r[0]) for r in rows if r and str(r[0]).strip()]
    finally:
        conn.close()


def main(argv: Optional[List[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass

    parser = argparse.ArgumentParser(description="从字库 entry 表导出用字（display 列）")
    parser.add_argument("--db", required=True, help="kids_reader.db 路径（SQLite）")
    parser.add_argument("--out", default="my_library_chars.txt", help="输出文本路径")
    parser.add_argument("--library", default=None, help="只导出指定字库（名称或 id）")
    parser.add_argument("--language", default=None, help="只导出指定语言字库（zh / en）")
    args = parser.parse_args(argv)

    entries = export_entries(Path(args.db), args.library, args.language)
    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", encoding="utf-8", newline="\n") as f:
        for item in entries:
            f.write(item.strip() + "\n")
    sys.stderr.write(f"已导出 {len(entries)} 个条目 -> {out_path}\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
