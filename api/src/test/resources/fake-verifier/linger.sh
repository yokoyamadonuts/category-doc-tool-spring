#!/bin/sh
# 結果を書いて 0 で終わるが、標準出力と標準エラーを握った子が後に残り、少し後に標準エラーへ書く検証器
cat > /dev/null
printf '{"valid":true,"categories":[],"functors":[],"naturalTransformations":[]}'
{ sleep 2; echo "late" >&2; } &
exit 0
