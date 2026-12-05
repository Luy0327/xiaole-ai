#!/data/data/ai.antigem/files/usr/bin/bash
# scan-brand-residuals.sh — 品牌残留三段式扫描（小乐 AI 阶段 1 验收门槛）
#
# 用法: scripts/scan-brand-residuals.sh
# 门槛: 「真残留」必须清零；「豁免」仅限 brand-residuals-allowlist.txt 所列文件；
#       「误报」为噪声词内嵌匹配，忽略并可据此收紧模式。
#
# 匹配模式（标识符感知，避免 metadata/beta 等噪声）:
#   P1 (?<![A-Za-z0-9_])eta[A-Z_]      标识符开头 eta + 大写/下划线   (etaUiInForeground, etaVoiceSurfaceDismissal)
#   P2 _eta(?![A-Za-z0-9_])            标识符结尾 _eta                (overlay_result_open_eta)
#   P3 (?<![A-Za-z0-9_])Eta[A-Z]       标识符开头 Eta + 大写          (EtaApp)
#   P4 overlay_result_open_eta         已知资源键
#   P5 独立品牌词 Eta / ETA            散文指称（豁免清单放行）
# 扫描范围: git 跟踪+未跟踪文本文件（尊重 .gitignore），排除 build/、.git/ 与二进制。

set -u
cd "$(dirname "$0")/.." || exit 2
ALLOW="scripts/brand-residuals-allowlist.txt"

PATTERNS='(?<![A-Za-z0-9_])eta[A-Z_]|_eta(?![A-Za-z0-9_])|(?<![A-Za-z0-9_])Eta[A-Z]|overlay_result_open_eta|(?<![A-Za-z0-9_])(Eta|ETA)(?![A-Za-z0-9_])'

tmp=$(mktemp -d) || exit 2
trap 'rm -rf "$tmp"' EXIT

# 文件清单: 跟踪+未跟踪，排除 build/ 与 .git/
git ls-files -co --exclude-standard \
  | grep -Ev '^(build/|app/build/|\.git/)' \
  | grep -Ev '\.(png|jpg|jpeg|webp|gif|so|tgz|jar|aar|apk|keystore|jks|ttf|otf|mp3|mp4)$' \
  > "$tmp/files"

: > "$tmp/raw"
while IFS= read -r f; do
  [ -f "$f" ] || continue
  grep -IPn "$PATTERNS" "$f" 2>/dev/null | sed "s|^|$f:|" >> "$tmp/raw" || true
done < "$tmp/files"

# 分类: 豁免(文件在清单) / 真残留(标识符模式 P1-P4) / 误报(仅 P5 且非豁免文件 → 也是真残留;
#        噪声词内嵌已由前瞻后顾排除，若仍有命中归误报供模式收紧)
: > "$tmp/exempt"; : > "$tmp/true"; : > "$tmp/falsepos"
while IFS= read -r line; do
  f=${line%%:*}
  if grep -qxF "$f" "$ALLOW" 2>/dev/null || grep -qE "^${f%%/*}/" "$ALLOW" 2>/dev/null || grep -qxF "${f%%/*}/" "$ALLOW" 2>/dev/null; then
    echo "$line" >> "$tmp/exempt"
    continue
  fi
  # 命中行文本里是否只在噪声词(meta/beta/theta/zeta/feta)内部
  if echo "$line" | grep -IPq '(meta|beta|theta|zeta|feta)[A-Za-z]*.*(eta\[|eta[A-Z_])' ; then
    echo "$line" >> "$tmp/falsepos"
  else
    echo "$line" >> "$tmp/true"
  fi
done < "$tmp/raw"

echo "== 真残留（必须清零）: $(wc -l < "$tmp/true") =="
cat "$tmp/true"
echo
echo "== 豁免（allowlist）: $(wc -l < "$tmp/exempt") =="
cat "$tmp/exempt"
echo
echo "== 误报（噪声，可收紧模式）: $(wc -l < "$tmp/falsepos") =="
cat "$tmp/falsepos"
echo
if [ -s "$tmp/true" ]; then
  echo "结果: FAIL — 真残留未清零"
  exit 1
fi
echo "结果: PASS — 真残留清零"
