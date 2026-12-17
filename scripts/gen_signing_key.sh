#!/usr/bin/env bash
# gen_signing_key.sh — 生成首把正式签名密钥（仅在正式签名材料彻底丢失、且从未发布过正式签名版时使用）。
#
# 在你自己可信的电脑上运行。生成的密钥材料只显示在本机终端，
# 不要发到聊天、源码、Issue、日志、PR，也不要留在沙箱/CI 等可能被持久化的地方。
# 要求：bash + keytool（JDK 自带，Android SDK 也带）。
#
# 安全设计：密码/别名全部交互输入；密码通过环境变量传给 keytool，不出现在命令行参数或 shell 历史中。
set -euo pipefail

if ! command -v keytool >/dev/null 2>&1; then
  echo "ERROR: 未找到 keytool。请先安装 JDK（含 keytool）后重试。" >&2
  exit 1
fi

KS_PATH="${1:-signing.jks}"
if [ -e "$KS_PATH" ]; then
  echo "ERROR: $KS_PATH 已存在，拒绝覆盖。请换路径或先备份/删除。" >&2
  exit 1
fi

# 交互输入，避免密码进入命令行历史与进程列表。
read -rsp "keystore 密码 (store password): " STORE_PASS; echo
read -rsp "确认 keystore 密码: " CONFIRM; echo
[ "$STORE_PASS" = "$CONFIRM" ] || { echo "两次输入的 keystore 密码不一致。" >&2; exit 1; }

KEY_PASS=""
read -rsp "私钥密码 (PKCS12 不支持与 keystore 不同的密码，直接回车即可): " KEY_PASS; echo
if [ -n "$KEY_PASS" ] && [ "$KEY_PASS" != "$STORE_PASS" ]; then
  echo "提示: PKCS12 不支持不同的私钥密码，已改用 keystore 密码。" >&2
fi
KEY_PASS="$STORE_PASS"

read -rp "私钥别名 (key alias，如 adkiller-release): " ALIAS
[ -n "$ALIAS" ] || { echo "私钥别名不能为空。" >&2; exit 1; }

# 经环境变量把密码传给 keytool，避免出现在本机进程参数中。
export KS_STORE_PASS="$STORE_PASS"
export KS_KEY_PASS="$KEY_PASS"

# 生成 PKCS12 keystore（AGP/keytool 均支持）。
keytool -genkeypair -v \
  -storetype PKCS12 \
  -keystore "$KS_PATH" \
  -alias "$ALIAS" \
  -storepass:env KS_STORE_PASS \
  -keypass:env KS_KEY_PASS \
  -keyalg RSA -keysize 2048 \
  -validity 10000 \
  -dname "CN=AdKiller Release, OU=Release, O=AdKiller, L=Tokyo, C=JP"

# 校验：文件非空且可读取。
[ -s "$KS_PATH" ] || { echo "生成的 keystore 为空。" >&2; exit 1; }
keytool -list -keystore "$KS_PATH" -storepass:env KS_STORE_PASS >/dev/null \
  || { echo "keystore 无法读取，密码可能有误。" >&2; exit 1; }

# 提取证书 SHA-256 指纹：去冒号，64 位十六进制（与工作流 ANDROID_SIGNING_CERT_SHA256 一致）。
# keytool 的指纹行以制表符开头，必须用 [[:space:]] 匹配。
CERT_SHA256=$(keytool -list -v -keystore "$KS_PATH" -storepass:env KS_STORE_PASS -alias "$ALIAS" \
  | grep -m1 '^[[:space:]]*SHA256:' \
  | sed -E 's/^[^:]*:[[:space:]]*//' \
  | tr -d ':' | tr -d ' \t\n')
[ "${#CERT_SHA256}" -eq 64 ] || { echo "证书 SHA-256 提取异常: '$CERT_SHA256'" >&2; exit 1; }

# keystore 文件 Base64（单行，跨平台）。
KS_B64=$(base64 "$KS_PATH" | tr -d '\n')

echo
echo "========== 以下 5 个值仅显示在本机终端，请直接填入 GitHub 设置，勿外发 =========="
echo "ANDROID_KEYSTORE_BASE64=$KS_B64"
echo "ANDROID_KEYSTORE_PASSWORD=$STORE_PASS"
echo "ANDROID_KEY_ALIAS=$ALIAS"
echo "ANDROID_KEY_PASSWORD=$KEY_PASS"
echo "ANDROID_SIGNING_CERT_SHA256=$CERT_SHA256"
echo
echo "========== 请立即执行： ========="
echo "  1) 把 $KS_PATH 离线备份到 U 盘/加密存储（这是唯一能恢复的密钥材料）。"
echo "  2) GitHub → Settings → Secrets and variables → Actions，添加上述 5 个 Secret。"
echo "  3) Settings → Environments，创建并批准 'formal-release' Environment（所需人工审核）。"
echo "  4) 在本机用 rm 删除 $KS_PATH（已备份后），避免长期留在磁盘。"
echo "================================="
