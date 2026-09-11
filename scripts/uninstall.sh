#!/usr/bin/env bash
# 卸载 markdown_reader 的 systemd 用户服务

set -euo pipefail

SERVICE_NAME="markdown-reader"
SERVICE_FILE="$HOME/.config/systemd/user/${SERVICE_NAME}.service"

green()  { printf '\033[0;32m%s\033[0m\n' "$*"; }
yellow() { printf '\033[0;33m%s\033[0m\n' "$*"; }

if [[ ! -f "$SERVICE_FILE" ]]; then
    yellow "服务未安装 (未找到 $SERVICE_FILE)，无需卸载"
    exit 0
fi

yellow ">> 停止服务..."
systemctl --user stop "${SERVICE_NAME}" 2>/dev/null || true

yellow ">> 禁用开机自启..."
systemctl --user disable "${SERVICE_NAME}" 2>/dev/null || true

yellow ">> 删除服务文件: $SERVICE_FILE"
rm -f "$SERVICE_FILE"

yellow ">> 重载 systemd 用户配置..."
systemctl --user daemon-reload
systemctl --user reset-failed "${SERVICE_NAME}" 2>/dev/null || true

green "✓ 已卸载: ${SERVICE_NAME}"
