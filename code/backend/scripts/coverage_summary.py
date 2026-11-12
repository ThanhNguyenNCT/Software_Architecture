"""Tóm tắt coverage JaCoCo theo module (T47).

Chạy sau `./mvnw verify`:  python scripts/coverage_summary.py [target/site/jacoco/jacoco.csv]
In bảng Markdown: line và branch coverage theo module (package con trực tiếp của vn.edu.hcmut.tmc).
CI ghi bảng này vào job summary; số liệu dùng cho báo cáo Mục 14 (T62).
"""
import csv
import sys
from collections import defaultdict

ROOT = "vn.edu.hcmut.tmc"


def pct(covered, missed):
    total = covered + missed
    return f"{covered / total * 100:.1f}%" if total else "–"


def main(path):
    agg = defaultdict(lambda: [0, 0, 0, 0])  # line missed, line covered, branch missed, branch covered
    with open(path, newline="", encoding="utf-8") as f:
        for row in csv.DictReader(f):
            pkg = row["PACKAGE"]
            module = pkg[len(ROOT) + 1:].split(".")[0] if pkg.startswith(ROOT + ".") else "(root)"
            a = agg[module]
            a[0] += int(row["LINE_MISSED"])
            a[1] += int(row["LINE_COVERED"])
            a[2] += int(row["BRANCH_MISSED"])
            a[3] += int(row["BRANCH_COVERED"])

    total = [sum(a[i] for a in agg.values()) for i in range(4)]
    print("| Module | Line | Branch | Dòng (đã chạy / tổng) |")
    print("|---|---|---|---|")
    for module in sorted(agg):
        lm, lc, bm, bc = agg[module]
        print(f"| `{module}` | {pct(lc, lm)} | {pct(bc, bm)} | {lc} / {lc + lm} |")
    lm, lc, bm, bc = total
    print(f"| **Tổng** | **{pct(lc, lm)}** | **{pct(bc, bm)}** | {lc} / {lc + lm} |")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "target/site/jacoco/jacoco.csv")
