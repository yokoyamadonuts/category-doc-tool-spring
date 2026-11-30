#!/bin/sh
# 結果を返して 0 で終わるが、標準エラーにも書く検証器
cat > /dev/null
echo "note" >&2
printf '{"valid":true,"categories":[],"functors":[],"naturalTransformations":[]}'
