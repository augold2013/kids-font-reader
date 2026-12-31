#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
组词词库生成脚本（构建期工具，不进入 App 运行期，不打进 APK）。

输入：THUOCL 分类词表（每行「词<TAB>词频DF」，UTF-8），支持多个文件或目录批量合并。
处理：
  1. 解析词与词频（兼容浮点 DF、行首 BOM、空行与 # 注释行）；
  2. 只保留纯中文词（\\u4e00-\\u9fff），并限制词长；
  3. 不适龄黑名单（见文首 BLACKLIST_TERMS，子串/词素匹配）整词丢弃；
  4. 多来源合并（同词词频累加），倒排为 字 -> [(词频, 词)]；
  5. 默认索引词首字；开启 --also-index-nonhead 后非首字也可查（儿童识字更自然，推荐开启）；
  6. 每个字按词频降序（同频按词排序稳定）去重取前 --max-per-char 个；
  7. 输出紧凑 JSON（UTF-8，ensure_ascii=False）到 app/src/main/assets/words/ci_ku.json，
     stderr 打印「生成X字/Y条组词」。

用法示例：
  python3 scripts/build_ci_ku.py --dict thuocl --out app/src/main/assets/words/ci_ku.json
  python3 scripts/build_ci_ku.py --dict thuocl/THUOCL_food.txt thuocl/THUOCL_animal.txt \\
      --out app/src/main/assets/words/ci_ku.json --also-index-nonhead
  # 可选优化（本期主线不需要）：只索引字库用字
  python3 scripts/export_library_chars.py --db app.db --out my_library_chars.txt
  python3 scripts/build_ci_ku.py --dict thuocl --out ci_ku.json --keep-chars my_library_chars.txt
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from collections import defaultdict
from pathlib import Path
from typing import Dict, Iterable, Iterator, List, Optional, Set, Tuple

# ============================================================================
# 不适龄黑名单（集合常量，置顶便于增补；子串匹配：整词任意位置命中即丢弃）
# ============================================================================
BLACKLIST_TERMS = frozenset({
    # 色情 / 低俗
    "色情", "情色", "黄片", "黄网", "扫黄", "涉黄", "黄色网站", "黄色小说", "黄色视频",
    "裸体", "裸照", "裸露", "淫秽", "淫荡", "性爱", "性交", "做爱", "强奸", "轮奸",
    "卖淫", "嫖娼", "妓女", "妓院", "猥亵", "性感", "自慰", "生殖器", "避孕套", "安全套",
    "调情", "色欲", "偷情", "通奸",
    # 赌博
    "赌", "博彩", "六合彩", "彩票", "老虎机",
    # 毒品 / 药物滥用
    "毒", "海洛因", "冰毒", "鸦片", "大麻", "吗啡", "可卡因", "摇头丸", "迷药",
    # 暴力 / 恐怖
    "暴力", "暴行", "暴徒", "暴乱", "暴动", "施暴", "家暴", "恐怖", "恐吓", "血腥",
    "血淋淋", "尸体", "碎尸", "屠杀", "枪杀", "自杀", "谋杀", "杀人", "凶杀", "绑架",
    "劫持", "爆炸", "炸弹", "炸药", "地雷", "枪支", "枪械", "手枪", "步枪", "子弹",
    "弹药", "炮弹", "炮轰", "抢劫", "盗窃", "拐卖", "虐待",
    # 烟酒
    "香烟", "吸烟", "抽烟", "烟草", "雪茄", "啤酒", "白酒", "葡萄酒", "红酒", "烈酒",
    "饮酒", "酗酒", "醉酒", "酒鬼", "酒吧", "酒驾", "醉驾",
    # 其他不宜出现在儿童词库的词
    "死亡", "地狱", "魔鬼", "诅咒", "迷信", "邪教", "诈骗", "行贿", "受贿", "贪污",
})
_BLACKLIST_RE = re.compile("|".join(re.escape(t) for t in sorted(BLACKLIST_TERMS, key=len, reverse=True)))

# 仅纯中文词：基本区汉字（\u4e00-\u9fff），不含拼音、数字、拉丁字母、空格与标点
PURE_ZH_RE = re.compile(r"^[\u4e00-\u9fff]+$")
KEEP_CHAR_RE = re.compile(r"[\u4e00-\u9fff]")


def collect_dict_files(dict_args: List[List[str]]) -> List[Path]:
    """把 --dict 传入的文件/目录展开为有序文件列表（目录内按文件名排序，可多次传入）。"""
    files: List[Path] = []
    for group in dict_args:
        for raw in group:
            p = Path(raw)
            if p.is_dir():
                files.extend(sorted(f for f in p.iterdir() if f.is_file() and f.suffix.lower() in (".txt", ".tsv")))
            elif p.is_file():
                files.append(p)
            else:
                raise SystemExit(f"错误：找不到词表路径 {raw}")
    if not files:
        raise SystemExit("错误：没有可读取的 THUOCL 词表文件")
    return files


def parse_thuocl(path: Path) -> Iterator[Tuple[str, float]]:
    """逐行解析 THUOCL 词表：词<TAB>词频DF（兼容浮点、空格分隔、BOM、注释与空行）。"""
    with path.open("r", encoding="utf-8-sig", errors="ignore") as f:
        for lineno, line in enumerate(f, 1):
            s = line.strip()
            if not s or s.startswith("#"):
                continue
            word = ""
            freq_s = ""
            if "\t" in s:
                parts = [p.strip() for p in s.split("\t") if p.strip() != ""]
                if len(parts) >= 2:
                    word, freq_s = parts[0], parts[-1]
            else:
                parts = s.rsplit(None, 1)
                if len(parts) == 2:
                    word, freq_s = parts[0].strip(), parts[1].strip()
            if not word:
                continue
            try:
                freq = float(freq_s)
            except ValueError:
                continue
            if freq != freq:  # NaN
                continue
            yield word, freq


def load_keep_chars(spec: Optional[str]) -> Optional[Set[str]]:
    """--keep-chars：支持传入文件路径（如 export_library_chars.py 的产物）或直接传字符串。"""
    if not spec:
        return None
    p = Path(spec)
    text = p.read_text(encoding="utf-8", errors="ignore") if p.is_file() else spec
    chars = set(KEEP_CHAR_RE.findall(text))
    return chars if chars else set()


def build_index(
    files: List[Path],
    *,
    max_per_char: int = 24,
    min_word_len: int = 2,
    max_word_len: int = 4,
    also_index_nonhead: bool = False,
    keep_chars: Optional[Set[str]] = None,
) -> Tuple[Dict[str, List[str]], Dict[str, int]]:
    """解析并合并全部词表，返回 (字->组词列表, 统计信息)。"""
    word_freq: Dict[str, float] = {}
    total_lines = 0
    for f in files:
        for word, freq in parse_thuocl(f):
            total_lines += 1
            if len(word) < min_word_len or len(word) > max_word_len:
                continue
            if not PURE_ZH_RE.match(word):
                continue
            if _BLACKLIST_RE.search(word):
                continue
            word_freq[word] = word_freq.get(word, 0.0) + freq

    # 倒排：字 -> {词: 词频}
    per_char: Dict[str, Dict[str, float]] = defaultdict(dict)
    for word, freq in word_freq.items():
        if also_index_nonhead:
            chars = set(word)
        else:
            chars = {word[0]}
        for ch in chars:
            if keep_chars is not None and ch not in keep_chars:
                continue
            # 同一个字下同一个词只保留一次（多来源已合并词频）
            per_char[ch][word] = freq

    result: Dict[str, List[str]] = {}
    for ch in sorted(per_char.keys()):
        ranked = sorted(per_char[ch].items(), key=lambda kv: (-kv[1], kv[0]))[:max_per_char]
        if ranked:
            result[ch] = [w for w, _ in ranked]

    stats = {
        "files": len(files),
        "lines": total_lines,
        "unique_words": len(word_freq),
        "chars": len(result),
        "entries": sum(len(v) for v in result.values()),
    }
    return result, stats


def parse_args(argv: Optional[List[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="从 THUOCL 词表生成儿童组词词库 ci_ku.json（构建期工具）",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument(
        "--dict",
        action="append",
        nargs="+",
        required=True,
        metavar="PATH",
        help="THUOCL 词表文件或目录，可多次传入（目录内读取全部 .txt/.tsv）",
    )
    parser.add_argument("--format", default="thuocl", choices=["thuocl"], help="输入词表格式")
    parser.add_argument("--out", required=True, help="输出 JSON 路径（如 app/src/main/assets/words/ci_ku.json）")
    parser.add_argument("--max-per-char", type=int, default=24, help="每个字最多保留的组词数")
    parser.add_argument("--min-word-len", type=int, default=2, help="最短词长（字符数）")
    parser.add_argument("--max-word-len", type=int, default=4, help="最长词长（字符数）")
    parser.add_argument(
        "--also-index-nonhead",
        action="store_true",
        help="除词首字外，词中其他字也能查到该词（推荐开启）",
    )
    parser.add_argument(
        "--keep-chars",
        default=None,
        help="可选优化：只索引指定用字（传文本文件路径或字串），主线生成完整词典时不要传",
    )
    return parser.parse_args(argv)


def main(argv: Optional[List[str]] = None) -> int:
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass

    args = parse_args(argv)
    if args.max_per_char <= 0 or args.min_word_len <= 0 or args.max_word_len < args.min_word_len:
        sys.stderr.write("错误：词长或每字词数参数非法\n")
        return 2

    files = collect_dict_files(args.dict)
    keep_chars = load_keep_chars(args.keep_chars)
    result, stats = build_index(
        files,
        max_per_char=args.max_per_char,
        min_word_len=args.min_word_len,
        max_word_len=args.max_word_len,
        also_index_nonhead=args.also_index_nonhead,
        keep_chars=keep_chars,
    )

    out_path = Path(args.out)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with out_path.open("w", encoding="utf-8", newline="\n") as f:
        json.dump(result, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")

    size_bytes = out_path.stat().st_size
    sys.stderr.write(
        f"生成{stats['chars']}字/{stats['entries']}条组词"
        f"（读取 {stats['files']} 个文件 {stats['lines']} 行，唯一词 {stats['unique_words']} 个，"
        f"输出 {size_bytes / 1024:.1f} KB -> {out_path}）\n"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
