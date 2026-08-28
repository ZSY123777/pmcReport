"""Fuzzy / normalized text matching for OCR + Playwright UI labels."""

from __future__ import annotations

import re
import unicodedata
from difflib import SequenceMatcher
from typing import Any

# Common OCR / UI confusions (after NFKC)
_CONFUSABLES = str.maketrans(
    {
        "０": "0",
        "１": "1",
        "２": "2",
        "３": "3",
        "４": "4",
        "５": "5",
        "６": "6",
        "７": "7",
        "８": "8",
        "９": "9",
        "（": "(",
        "）": ")",
        "【": "[",
        "】": "]",
        "「": "[",
        "」": "]",
        "，": ",",
        "。": ".",
        "：": ":",
        "；": ";",
        "！": "!",
        "？": "?",
        "／": "/",
        "－": "-",
        "—": "-",
        "–": "-",
        "　": " ",
        "·": "",
        "•": "",
        "〇": "0",
        "○": "o",
        "Ο": "o",
        "о": "o",
        "О": "o",
        "Ｉ": "i",
        "ｌ": "l",
        "｜": "i",
    }
)

# Canonical key -> display / OCR variants (keys are normalize_text results)
_ALIAS_GROUPS: list[set[str]] = [
    {"icord", "ic0rd", "lcord", "icord入口", "icord门户", "i cord"},
    {"excel导出", "excelexport", "导出excel", "导出为excel", "excel下载"},
    {"工单信息苏州", "工单信息(苏州)", "工单信息（苏州）", "工单信息-苏州", "苏州工单信息"},
    {"外发泰国", "外发泰国-台账", "外发泰国台账", "outth", "外发th"},
    {"生产", "生产管理", "生产中心"},
    {"查询", "搜索", "search"},
    {"登录", "登陆", "signin", "sign in", "log in", "login"},
    {"管理中心登录", "文件库登录", "请输入真实姓名与密码"},
]


def normalize_text(text: str) -> str:
    """NFKC + lowercase + strip noise so OCR / UI variants compare fairly."""
    s = unicodedata.normalize("NFKC", text or "")
    s = s.translate(_CONFUSABLES)
    s = s.lower().strip()
    # Drop whitespace so "Excel 导出" ~= "Excel导出"
    s = re.sub(r"\s+", "", s)
    s = re.sub(r"[_\-·•|/\\,，.。:：;；!！?？]+", "", s)
    # Mild OCR letter/digit swaps only for short latin labels (e.g. iCoRD / iC0RD)
    if len(s) <= 12 and re.fullmatch(r"[a-z0-9]+", s or "") and sum(ch.isdigit() for ch in s) <= 2:
        s = s.replace("0", "o").replace("1", "i").replace("|", "i")
    return s


def _alias_variants(norm: str) -> set[str]:
    out = {norm}
    for group in _ALIAS_GROUPS:
        group_norms = {normalize_text(x) for x in group}
        if norm in group_norms or any(norm and (norm in g or g in norm) for g in group_norms if len(g) >= 2):
            out |= group_norms
            out |= {normalize_text(x) for x in group}
    return {x for x in out if x}


def text_variants(text: str) -> list[str]:
    """Human-readable candidates to try with Playwright get_by_text."""
    raw = (text or "").strip()
    if not raw:
        return []
    variants: list[str] = [raw]
    # Fullwidth / halfwidth punctuation
    variants.append(raw.replace("(", "（").replace(")", "）"))
    variants.append(raw.replace("（", "(").replace("）", ")"))
    variants.append(re.sub(r"\s+", "", raw))
    variants.append(re.sub(r"\s+", " ", raw))
    # Case variants for latin
    if re.search(r"[A-Za-z]", raw):
        variants.extend([raw.lower(), raw.upper(), raw.title()])
        # iCoRD style
        if normalize_text(raw) in {"icord", "ic0rd", "lcord"}:
            variants.extend(["iCoRD", "iCord", "icord", "ICORD", "iCORD"])
    if "Excel" in raw or "excel" in raw.lower():
        variants.extend(["Excel导出", "Excel 导出", "Excel导出", "导出Excel"])
    if "苏州" in raw:
        variants.extend(["工单信息(苏州)", "工单信息（苏州）", "工单信息苏州"])
    if "外发泰国" in raw:
        variants.extend(["外发泰国-台账", "外发泰国", "OutTH"])
    if raw in {"物料"}:
        variants.extend(["数据与计划", "物料总需求"])

    out: list[str] = []
    seen: set[str] = set()
    for item in variants:
        key = item.strip()
        if not key:
            continue
        marker = key.lower()
        if marker in seen:
            continue
        seen.add(marker)
        out.append(key)
    return out


def similarity(a: str, b: str) -> float:
    na, nb = normalize_text(a), normalize_text(b)
    if not na or not nb:
        return 0.0
    if na == nb:
        return 1.0
    a_aliases = _alias_variants(na)
    b_aliases = _alias_variants(nb)
    if a_aliases & b_aliases:
        return 0.96
    if na in nb or nb in na:
        ratio = min(len(na), len(nb)) / max(len(na), len(nb))
        return 0.82 + 0.16 * ratio
    # Token containment for compound labels
    if len(na) >= 2 and len(nb) >= 2:
        seq = SequenceMatcher(None, na, nb).ratio()
        # Bonus if shared long substring
        shared = 0
        shorter, longer = (na, nb) if len(na) <= len(nb) else (nb, na)
        for i in range(len(shorter)):
            for j in range(i + 2, len(shorter) + 1):
                if shorter[i:j] in longer:
                    shared = max(shared, j - i)
        if shared:
            seq = max(seq, shared / max(len(na), len(nb)) + 0.35)
        return float(seq)
    return float(SequenceMatcher(None, na, nb).ratio())


def score_match(query: str, candidate: str, confidence: float = 1.0) -> float:
    """Higher is better. Combines exact / fuzzy similarity with OCR confidence."""
    q = (query or "").strip()
    c = (candidate or "").strip()
    if not q or not c:
        return -1.0
    sim = similarity(q, c)
    conf = float(confidence if confidence is not None else 1.0)
    if normalize_text(q) == normalize_text(c):
        return 3.0 + conf
    if sim >= 0.95:
        return 2.4 + conf * sim
    if sim >= 0.82:
        return 1.6 + conf * sim
    if sim >= 0.72:
        return 1.0 + conf * sim
    # Substring on raw lower (keeps old behavior as weak signal)
    if q.lower() in c.lower() or c.lower() in q.lower():
        return 0.9 + conf * 0.5
    return -1.0


def find_best_text(
    elements: list[dict[str, Any]],
    query: str,
    *,
    min_confidence: float = 0.35,
    min_similarity: float = 0.72,
) -> dict[str, Any] | None:
    """Pick best OCR/DOM element for query; attaches matchScore / matchSimilarity."""
    q = (query or "").strip()
    if not q:
        return None
    best: dict[str, Any] | None = None
    best_score = -1.0
    for el in elements:
        text = str(el.get("text") or "")
        conf = float(el.get("confidence") or 1.0)
        if conf < min_confidence:
            continue
        sim = similarity(q, text)
        score = score_match(q, text, conf)
        if score < 0:
            continue
        if sim < min_similarity and normalize_text(q) not in normalize_text(text) and normalize_text(text) not in normalize_text(q):
            # allow alias / high score_match even if SequenceMatcher is lower
            if score < 1.5:
                continue
        if score > best_score:
            best = dict(el)
            best["matchScore"] = score
            best["matchSimilarity"] = sim
            best_score = score
    return best


def best_candidate(query: str, candidates: list[str], *, min_similarity: float = 0.72) -> tuple[str | None, float]:
    best_text: str | None = None
    best_sim = -1.0
    for item in candidates:
        sim = similarity(query, item)
        if sim > best_sim:
            best_sim = sim
            best_text = item
    if best_text is None or best_sim < min_similarity:
        return None, best_sim
    return best_text, best_sim


def resolve_login_display_name(username: str) -> str:
    return (username or "").strip()


def login_name_candidates(username: str) -> list[str]:
    """Expand login text; for admin keep ONLY literal ``admin`` (never 管理员 / 其他人)."""
    raw = (username or "").strip()
    out: list[str] = []
    parts = re.split(r"[,，;|/]+", raw) if raw else ["admin"]
    for part in parts:
        name = resolve_login_display_name(part)
        if name and name not in out:
            out.append(name)
    if not out:
        out.append("admin")
    lowered = {x.lower() for x in out}
    if "admin" in lowered or "administrator" in lowered:
        return ["admin"]
    return out


def rank_registered_names(query: str, registered: list[str], *, min_similarity: float = 0.62) -> list[tuple[str, float]]:
    """Return registered names ranked by fuzzy score (best first)."""
    scored: list[tuple[str, float]] = []
    for name in registered or []:
        sim = similarity(query, name)
        if sim >= min_similarity:
            scored.append((name, sim))
    scored.sort(key=lambda x: x[1], reverse=True)
    return scored
