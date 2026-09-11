#!/usr/bin/env bash
# 前台直接运行 markdown_reader，用于开发调试（不经 systemd）

set -euo pipefail

SCRIPTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(dirname "$SCRIPTS_DIR")"
UV_BIN="$HOME/.local/bin/uv"

PORT="${PORT:-5008}"
TARGET_DIR="${TARGET_DIR:-/home/he/code/1_Notebook/Notebook/markdown}"

cd "$PROJECT_DIR"
exec "$UV_BIN" run python src/markdown_reader.py --target_folder "$TARGET_DIR" --port "$PORT"
