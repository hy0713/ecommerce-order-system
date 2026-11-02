#!/usr/bin/env bash
# 兼容旧路径；启动和停止逻辑统一由根目录脚本维护。
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
exec bash "$ROOT/start-all.sh" "$@"
